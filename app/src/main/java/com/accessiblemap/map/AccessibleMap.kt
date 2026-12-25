package com.accessiblemap.map

import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.accessiblemap.audio.Earcon
import com.accessiblemap.audio.Voice
import com.accessiblemap.net.Overture
import com.accessiblemap.settings.Settings
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point

/**
 * A set of map layers queried together, with a touch radius (dp).
 * [namedOnly]: only features that have a name count (to find the nearest *named* road, area, river).
 */
class QueryGroup(val kind: String, val layers: List<String>, val radiusDp: Float = 0f, val namedOnly: Boolean = false)

/** What to say for the spot under the finger. [key] stops repeats while the finger stays on it. */
data class Spoken(val key: String, val text: String, val earcon: Earcon = Earcon.NONE)

typealias Describer = (hits: Map<String, Feature>) -> Spoken?

/** Lets screens drive the map: move, zoom, ask what is at the centre. */
class MapController {
    var map: MapLibreMap? = null
        internal set
    var style: Style? = null
        internal set
    internal var view: MapView? = null
    internal var overlay: ExploreOverlay? = null
    internal var groups: List<QueryGroup> = emptyList()
    internal var describer: Describer = { null }
    /** Extra words appended while exploring, given the touched point (e.g. "40 metres, 2 o'clock"). */
    var suffix: ((LatLng) -> String?)? = null
    /** Places from Google while Google Maps is on; null = use the open map's own places. */
    var googlePlaces: List<Feature>? = null
    private var lastKey: String? = null
    private var lastQuery = 0L
    private var exploreOn = true

    /** What the finger last touched (for "Lock"), and when. */
    var lastHits: Map<String, Feature> = emptyMap(); private set
    var lastTouch: LatLng? = null; private set
    var lastTouchAt = 0L; private set

    /** The line we are locked on, or null. While locked, scrolling moves along the line. */
    var lock: LineLock? = null
        private set

    /** Set by a screen to allow "hold 3 seconds to lock"; told when a lock starts. */
    var onHoldLock: ((LineLock?) -> Unit)? = null
        set(v) { field = v; overlay?.onHold = if (v == null) null else { x, y -> holdLock(x, y) } }

    private fun holdLock(x: Float, y: Float) {
        val m = map ?: return
        Voice.play(Earcon.DONE)
        describeAt(x, y)
        val at = m.projection.fromScreenLocation(PointF(x, y))
        onHoldLock?.invoke(lockFrom(lastHits, at))
    }

    private fun lockFrom(hits: Map<String, Feature>, at: LatLng): LineLock? {
        val l = LineLock.pick(this, hits) ?: return null
        l.refresh()
        if (!l.start(at.latitude, at.longitude)) return null
        unlock()
        lock = l
        l.draw()
        overlay?.lockDrag = { phase, dx, dy -> onLockDrag(phase, dx, dy) }
        overlay?.visibility = View.VISIBLE
        return l
    }

    /** Lock on what the finger touched in the last 30 s, else on what is at the map centre. */
    fun lockLine(): LineLock? {
        val m = map ?: return null
        val v = view ?: return null
        val recent = SystemClock.uptimeMillis() - lastTouchAt < 30000 && lastTouch != null
        val hits: Map<String, Feature>
        val at: LatLng
        if (recent && lastHits.isNotEmpty()) { hits = lastHits; at = lastTouch!! }
        else {
            describeAt(v.width / 2f, v.height / 2f)
            hits = lastHits
            at = m.cameraPosition.target ?: return null
        }
        return lockFrom(hits, at)
    }

    fun unlock() {
        lock?.remove()
        lock = null
        overlay?.lockDrag = null
        overlay?.visibility = if (exploreOn) View.VISIBLE else View.GONE
    }

    private var lastRefresh = 0L
    private var endSaid = false
    private var gesture: LockDrag? = null
    private fun onLockDrag(phase: Int, dx: Float, dy: Float) {
        val l = lock ?: return
        when (phase) {
            0 -> {
                endSaid = false; Voice.stop()
                val density = view?.resources?.displayMetrics?.density ?: 1f
                gesture = LockDrag(l.hx, l.hy, slop = 12.0 * density)
            }
            1 -> {
                val px = gesture?.move(dx, dy) ?: return
                if (px == 0.0) return
                val ok = l.walkPixels(px)
                val now = SystemClock.uptimeMillis()
                if (!ok) {
                    if (now - lastRefresh > 400) { lastRefresh = now; l.refresh() }
                    if (!endSaid) { endSaid = true; Voice.play(Earcon.EDGE); Voice.speak("End of ${l.label} here") }
                } else endSaid = false
            }
            // with auto speak on, places beside the line are announced by it
            2 -> { l.refresh(); if (!endSaid) Voice.speak(l.summary(withPlaces = !Settings.autoSpeak)) }
        }
    }

    /** Forward (+1) or back (-1) along the locked line by a third of the screen. */
    fun lockStep(dir: Int): String? {
        val l = lock ?: return null
        var ok = l.walkScreens(dir / 3.0)
        if (!ok) { l.refresh(); ok = l.walkScreens(dir / 3.0) }
        l.refresh()
        return (if (ok) "" else "End of ${l.label} here. ") + l.summary()
    }

    val center: LatLng? get() = map?.cameraPosition?.target
    val zoom: Double get() = map?.cameraPosition?.zoom ?: 0.0

    /** When false, the finger pans/zooms the map instead of exploring. */
    fun setExploreEnabled(enabled: Boolean) {
        exploreOn = enabled
        overlay?.exploreOn = enabled
        overlay?.visibility = if (enabled || lock != null) View.VISIBLE else View.GONE
    }

    /** Hide the map from TalkBack while a list is shown on top of it. */
    fun setHiddenFromAccessibility(hidden: Boolean) {
        view?.parent?.let {
            (it as View).importantForAccessibility =
                if (hidden) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
    }

    fun moveTo(lat: Double, lon: Double, zoom: Double? = null, then: (() -> Unit)? = null) {
        val m = map ?: return
        val update = if (zoom != null) CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), zoom)
        else CameraUpdateFactory.newLatLng(LatLng(lat, lon))
        m.animateCamera(update, 600, object : MapLibreMap.CancelableCallback {
            override fun onCancel() {}
            override fun onFinish() { then?.let { view?.postDelayed(it, 700) } }
        })
    }

    /** Call [action] every time the map has finished drawing something new. */
    fun addOnDrawn(action: () -> Unit) { view?.addOnDidBecomeIdleListener { action() } }

    /** Run once after the map has finished moving and drawing (tiles loaded). */
    fun whenIdle(action: () -> Unit) {
        val v = view ?: return
        var l: MapView.OnDidBecomeIdleListener? = null
        l = MapView.OnDidBecomeIdleListener {
            l?.let { v.removeOnDidBecomeIdleListener(it) }
            action()
        }
        v.addOnDidBecomeIdleListener(l)
    }

    fun fitBounds(west: Double, south: Double, east: Double, north: Double, paddingPx: Int = 40) {
        val m = map ?: return
        if (east - west > 300) { // spans the whole world
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng((north + south) / 2, ((west + east) / 2 + 540) % 360 - 180), 0.0))
            return
        }
        val b = LatLngBounds.from(north, east, south, west)
        m.moveCamera(CameraUpdateFactory.newLatLngBounds(b, paddingPx))
    }

    /** Move by a third of the screen. dx/dy in -1..1 (dy = -1 means north). */
    fun pan(dx: Int, dy: Int, then: (() -> Unit)? = null) {
        val m = map ?: return
        val v = view ?: return
        val p = PointF(v.width / 2f + dx * v.width / 3f, v.height / 2f + dy * v.height / 3f)
        val target = m.projection.fromScreenLocation(p)
        moveTo(target.latitude, target.longitude, null, then)
    }

    fun zoomBy(delta: Double, then: (() -> Unit)? = null) {
        val m = map ?: return
        m.animateCamera(CameraUpdateFactory.zoomBy(delta), 400, object : MapLibreMap.CancelableCallback {
            override fun onCancel() {}
            override fun onFinish() { then?.let { view?.postDelayed(it, 700) } }
        })
    }

    /** What is under the given screen point (pixels in the map view). */
    fun describeAt(x: Float, y: Float): Spoken? {
        val m = map ?: return null
        val density = view?.resources?.displayMetrics?.density ?: 1f
        val hits = LinkedHashMap<String, Feature>()
        for (g in groups) {
            val r = g.radiusDp * density
            val found: List<Feature> = try {
                if (r <= 0f) m.queryRenderedFeatures(PointF(x, y), *g.layers.toTypedArray())
                else m.queryRenderedFeatures(RectF(x - r, y - r, x + r, y + r), *g.layers.toTypedArray())
            } catch (e: Exception) { emptyList() }
                .let { l -> if (g.namedOnly) l.filter { it.name() != null } else l }
            if (found.isEmpty()) continue
            hits[g.kind] = nearest(m, found, x, y)
        }
        lastHits = hits
        return describer(hits)
    }

    fun describeCenter(): Spoken? {
        val v = view ?: return null
        return describeAt(v.width / 2f, v.height / 2f)
    }

    private fun nearest(m: MapLibreMap, list: List<Feature>, x: Float, y: Float): Feature {
        if (list.size == 1) return list[0]
        var best = list[0]
        var bestD = Float.MAX_VALUE
        for (f in list) {
            val d = screenDistance(m, f.geometry(), x, y) ?: continue
            if (d < bestD) { bestD = d; best = f }
        }
        return best
    }

    /** Squared screen distance from (x, y) to a point or line (null for areas). */
    private fun screenDistance(m: MapLibreMap, g: org.maplibre.geojson.Geometry?, x: Float, y: Float): Float? {
        fun lines(pts: List<Point>): Float {
            var best = Float.MAX_VALUE
            var prev: PointF? = null
            for (p in pts) {
                val s = m.projection.toScreenLocation(LatLng(p.latitude(), p.longitude()))
                val a = prev
                val d = if (a == null) (s.x - x) * (s.x - x) + (s.y - y) * (s.y - y) else {
                    val dx = s.x - a.x; val dy = s.y - a.y
                    val len = dx * dx + dy * dy
                    val t = if (len == 0f) 0f else (((x - a.x) * dx + (y - a.y) * dy) / len).coerceIn(0f, 1f)
                    val px = a.x + t * dx - x; val py = a.y + t * dy - y
                    px * px + py * py
                }
                if (d < best) best = d
                prev = s
            }
            return best
        }
        return when (g) {
            is Point -> lines(listOf(g))
            is org.maplibre.geojson.LineString -> lines(g.coordinates())
            is org.maplibre.geojson.MultiLineString -> g.coordinates().minOfOrNull { lines(it) }
            else -> null
        }
    }

    internal fun explore(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        if (now - lastQuery < 60) return
        lastQuery = now
        val s = describeAt(x, y)
        lastTouchAt = now
        lastTouch = map?.projection?.fromScreenLocation(PointF(x, y))
        val key = s?.key ?: ""
        if (key == lastKey) return
        lastKey = key
        if (s == null) { Voice.stop(); return }
        Voice.play(s.earcon)
        val extra = suffix?.let { f -> map?.projection?.fromScreenLocation(PointF(x, y))?.let(f) }
        Voice.speak(if (extra != null) "${s.text}, $extra" else s.text)
    }

    internal fun exploreEnd() { lastKey = null }
}

/**
 * MapLibre map + explore-by-touch overlay. North always up (rotation off) so
 * "north/south/east/west" stays true for the listener.
 */
@Composable
fun AccessibleMap(
    controller: MapController,
    styleJson: String,
    startLat: Double,
    startLon: Double,
    startZoom: Double,
    groups: List<QueryGroup>,
    describer: Describer,
    modifier: Modifier = Modifier,
    onStyleLoaded: (MapLibreMap, Style) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember { MapView(context).apply { onCreate(null) } }
    val overlay = remember { ExploreOverlay(context) }
    controller.view = mapView
    controller.overlay = overlay
    controller.groups = groups
    controller.describer = describer
    overlay.onExplore = { x, y -> controller.explore(x, y) }
    overlay.onExploreEnd = { controller.exploreEnd() }
    controller.onHoldLock = controller.onHoldLock

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            val state = lifecycle.currentState
            if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
            controller.map = null
            controller.style = null
        }
    }

    LaunchedEffect(styleJson) {
        mapView.getMapAsync { map ->
            controller.map = map
            map.uiSettings.isRotateGesturesEnabled = false
            map.uiSettings.isTiltGesturesEnabled = false
            map.uiSettings.isCompassEnabled = false
            if (map.style == null) {
                map.cameraPosition = CameraPosition.Builder()
                    .target(LatLng(startLat, startLon)).zoom(startZoom).build()
            }
            map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                controller.style = style
                onStyleLoaded(map, style)
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = {
            FrameLayout(it).apply {
                val mp = ViewGroup.LayoutParams.MATCH_PARENT
                (mapView.parent as? ViewGroup)?.removeView(mapView)
                (overlay.parent as? ViewGroup)?.removeView(overlay)
                addView(mapView, FrameLayout.LayoutParams(mp, mp))
                addView(overlay, FrameLayout.LayoutParams(mp, mp))
            }
        }
    )
}

/** Read a string property, preferring English / Latin names so the voice can read them. */
private val EN_KEYS = arrayOf("name:en", "name_en", "name:latin", "name_int", "name", "@name")
private val UR_KEYS = arrayOf("name:ur", "name_ur", "name", "name:en", "name_en", "@name")

fun Feature.name(): String? {
    for (k in if (Settings.urdu) UR_KEYS else EN_KEYS) {
        if (hasNonNullValueForProperty(k)) {
            val v = getStringProperty(k)
            if (!v.isNullOrBlank()) return v
        }
    }
    return null
}

/** What sort of place this is, for speech: OpenStreetMap, Google or Overture features. */
fun Feature.placeKind(): String =
    (str("subclass") ?: str("class"))?.replace('_', ' ') ?: Overture.kindWord(str("basic_category"))

fun Feature.str(k: String): String? =
    if (hasNonNullValueForProperty(k)) getProperty(k)?.let { if (it.isJsonPrimitive) it.asString else null } else null

fun Feature.num(k: String): Double? =
    if (hasNonNullValueForProperty(k)) getProperty(k)?.let { if (it.isJsonPrimitive && it.asJsonPrimitive.isNumber) it.asDouble else it.asString.toDoubleOrNull() } else null
