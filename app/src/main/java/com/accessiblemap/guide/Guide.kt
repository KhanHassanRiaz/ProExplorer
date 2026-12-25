package com.accessiblemap.guide

import android.location.Location
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.accessiblemap.audio.Earcon
import com.accessiblemap.audio.Voice
import com.accessiblemap.geo.Geo
import com.accessiblemap.net.Place
import com.accessiblemap.net.Route
import com.accessiblemap.net.Routing
import com.accessiblemap.sensors.Compass
import com.accessiblemap.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Spoken direction toward a bearing: clock position with the compass, else north/east… */
fun directionWord(bearing: Double): String {
    val h = Compass.heading
    return if (Settings.useCompass && h != null) "at ${Geo.clock(bearing, h)}" else Geo.compassWord(bearing)
}

/**
 * Live guidance toward a place:
 *  - AIM: distance + direction, re-spoken as they change.
 *  - ROUTE: walking turn-by-turn on OSM paths, with "in 40 metres, turn left" warnings
 *    and automatic re-routing when you leave the route.
 */
class Guide(
    private val scope: CoroutineScope,
    private val onRouteChanged: (Route?) -> Unit,
    private val onTargetChanged: (Place?) -> Unit,
) {
    enum class Mode { NONE, AIM, ROUTE }

    var mode by mutableStateOf(Mode.NONE); private set
    var target by mutableStateOf<Place?>(null); private set
    var route by mutableStateOf<Route?>(null); private set
    var stepIndex by mutableIntStateOf(0); private set
    var status by mutableStateOf(""); private set

    private var last: Location? = null
    private var lastSpokenAt = 0L
    private var lastBucket = -1
    private var lastDir = ""
    private var warnedStep = -1
    private var offRoute = 0
    private var lastReroute = 0L
    private var loading = false

    private fun say(s: String, queue: Boolean = false) {
        status = s
        if (queue) Voice.queue(s) else Voice.speak(s)
        lastSpokenAt = SystemClock.uptimeMillis()
    }

    fun stop(announce: Boolean = true) {
        val was = mode
        mode = Mode.NONE
        route = null
        target = null
        onRouteChanged(null)
        onTargetChanged(null)
        if (announce && was != Mode.NONE) say("Guidance stopped")
    }

    // ---------------- aim ----------------

    fun startAim(p: Place, me: Location?) {
        stop(false)
        target = p
        mode = Mode.AIM
        onTargetChanged(p)
        lastBucket = -1; lastDir = ""
        Voice.play(Earcon.DONE)
        if (me == null) say("Aiming at ${p.name}. Waiting for your location.")
        else { last = me; aimUpdate(force = true) }
    }

    private fun aimUpdate(force: Boolean = false) {
        val p = target ?: return
        val me = last ?: return
        val d = Geo.distance(me.latitude, me.longitude, p.lat, p.lon)
        if (d < 12) {
            Voice.play(Earcon.DONE)
            say("You have arrived at ${p.name}")
            mode = Mode.NONE; target = null; onTargetChanged(null)
            return
        }
        val dir = directionWord(Geo.bearing(me.latitude, me.longitude, p.lat, p.lon))
        val bucket = when {
            d < 50 -> (d / 10).toInt()
            d < 200 -> 100 + (d / 25).toInt()
            else -> 1000 + (d / 100).toInt()
        }
        val now = SystemClock.uptimeMillis()
        val changed = bucket != lastBucket || dir != lastDir
        if (force || (changed && now - lastSpokenAt > 4000) || now - lastSpokenAt > 25000) {
            lastBucket = bucket; lastDir = dir
            say("${p.name}, ${Geo.formatDistance(d)}, $dir")
        }
    }

    // ---------------- route ----------------

    fun startRoute(p: Place, me: Location?) {
        if (me == null) { say("Need your location for walking directions. Waiting for GPS."); return }
        stop(false)
        target = p
        onTargetChanged(p)
        last = me
        fetchRoute(me, first = true)
    }

    private fun fetchRoute(me: Location, first: Boolean) {
        val p = target ?: return
        if (loading) return
        loading = true
        if (first) say("Finding a walking route to ${p.name}")
        scope.launch {
            try {
                val r = Routing.walk(me.latitude, me.longitude, p.lat, p.lon)
                route = r
                mode = Mode.ROUTE
                onRouteChanged(r)
                offRoute = 0
                warnedStep = -1
                val mins = (r.seconds / 60).roundToInt().coerceAtLeast(1)
                val start = r.steps.firstOrNull()
                stepIndex = if (r.steps.size > 1) 1 else 0
                Voice.play(Earcon.DONE)
                val head = start?.let { "${it.instruction}, ${directionWord(it.bearingAfter)}" } ?: ""
                say((if (first) "Route to ${p.name}: " else "New route: ") +
                    "${Geo.formatDistance(r.distance)}, about $mins minutes walking, ${r.steps.size} steps. $head.")
                r.steps.getOrNull(stepIndex)?.let { next ->
                    say("Then, after ${Geo.formatDistance(start?.distance ?: 0.0)}, ${next.instruction}", queue = true)
                }
            } catch (e: Exception) {
                if (first) { say("Could not find a walking route. ${e.message ?: ""}"); stop(false) }
            } finally {
                loading = false
                lastReroute = SystemClock.uptimeMillis()
            }
        }
    }

    private fun routeUpdate(me: Location) {
        val r = route ?: return
        val s = r.steps.getOrNull(stepIndex) ?: return
        val d = Geo.distance(me.latitude, me.longitude, s.lat, s.lon)
        val now = SystemClock.uptimeMillis()

        if (d < (if (s.type == "arrive") 12.0 else 15.0)) {
            Voice.play(if (s.type == "arrive") Earcon.DONE else Earcon.WAY)
            if (s.type == "arrive") {
                say("${s.instruction}: ${target?.name ?: ""}")
                mode = Mode.NONE; route = null; target = null
                onRouteChanged(null); onTargetChanged(null)
                return
            }
            say("Now, ${s.instruction.replaceFirstChar { it.lowercase() }}")
            stepIndex++
            r.steps.getOrNull(stepIndex)?.let { n ->
                say("Then, after ${Geo.formatDistance(s.distance)}, ${n.instruction}", queue = true)
            }
            return
        }
        if (d < 50 && warnedStep != stepIndex) {
            warnedStep = stepIndex
            Voice.play(Earcon.WAY)
            say("In ${Geo.formatDistance(d)}, ${s.instruction.replaceFirstChar { it.lowercase() }}")
            return
        }
        // left the route?
        if (Routing.distanceToPath(me.latitude, me.longitude, r.path) > 40) offRoute++ else offRoute = 0
        if (offRoute >= 3 && now - lastReroute > 20000) {
            offRoute = 0
            say("You are off the route. Finding a new route.")
            fetchRoute(me, first = false)
            return
        }
        if (now - lastSpokenAt > 30000) {
            say("Next: ${s.instruction.replaceFirstChar { it.lowercase() }}, in ${Geo.formatDistance(d)}, " +
                directionWord(Geo.bearing(me.latitude, me.longitude, s.lat, s.lon)))
        }
    }

    // ---------------- inputs ----------------

    fun onLocation(loc: Location) {
        last = loc
        when (mode) {
            Mode.AIM -> aimUpdate()
            Mode.ROUTE -> routeUpdate(loc)
            Mode.NONE -> {}
        }
    }

    /** Called every couple of seconds so turning the phone updates the clock direction. */
    fun tick() { if (mode == Mode.AIM) aimUpdate() }

    fun repeat() {
        val me = last
        when (mode) {
            Mode.AIM -> aimUpdate(force = true)
            Mode.ROUTE -> {
                val s = route?.steps?.getOrNull(stepIndex)
                if (s != null && me != null) {
                    val d = Geo.distance(me.latitude, me.longitude, s.lat, s.lon)
                    say("Next: ${s.instruction.replaceFirstChar { it.lowercase() }}, in ${Geo.formatDistance(d)}, " +
                        directionWord(Geo.bearing(me.latitude, me.longitude, s.lat, s.lon)) +
                        ". Destination ${target?.name ?: ""}, " +
                        Geo.formatDistance(Geo.distance(me.latitude, me.longitude, target!!.lat, target!!.lon)) + " away.")
                }
            }
            Mode.NONE -> say("No guidance running")
        }
    }
}
