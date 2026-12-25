package com.accessiblemap.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.accessiblemap.audio.Earcon
import com.accessiblemap.audio.Voice
import com.accessiblemap.geo.Geo
import com.accessiblemap.map.Announcer
import com.accessiblemap.map.GoogleLayer
import com.accessiblemap.map.onScreen
import com.accessiblemap.net.Google
import com.accessiblemap.net.Overture
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.conflate
import androidx.compose.runtime.snapshotFlow
import com.accessiblemap.map.AccessibleMap
import com.accessiblemap.map.LiveStyle
import com.accessiblemap.map.MapPlaces
import com.accessiblemap.map.MapController
import com.accessiblemap.net.Osm
import com.accessiblemap.net.Place
import com.accessiblemap.ui.BigButton
import com.accessiblemap.ui.ButtonRow
import com.accessiblemap.ui.HC
import com.accessiblemap.ui.ListRow
import com.accessiblemap.ui.Screen
import com.accessiblemap.ui.SearchField
import com.accessiblemap.ui.SectionHeading
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.accessiblemap.ui.MapScreen
import com.accessiblemap.ui.SlimSearch
import com.accessiblemap.net.Search
import com.accessiblemap.ui.SmallButton
import com.accessiblemap.ui.SmallRow
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalView
import com.accessiblemap.guide.Guide
import com.accessiblemap.guide.directionWord
import com.accessiblemap.sensors.Compass
import com.accessiblemap.settings.Settings
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point

private enum class Panel { NONE, SEARCH, NEARBY, AREAS, PLACE, STEPS }

fun zoomWords(z: Double): String = when {
    z < 4 -> "continent level"
    z < 7 -> "country level"
    z < 10 -> "region level"
    z < 13 -> "city level"
    z < 15.5 -> "neighbourhood level"
    z < 17.5 -> "street level"
    else -> "building level"
}

/**
 * Live street map of anywhere (OpenStreetMap). Also used for a city opened from
 * Explore the World ([cityName] set), which adds the city's "Areas" list.
 */
@Composable
fun LiveMapScreen(
    title: String = "Live Map",
    startLat: Double? = null,
    startLon: Double? = null,
    startZoom: Double = 16.0,
    cityName: String? = null,
    cityRadius: Int = 10000,
    /** Live map of a country, continent or the world: fit this box (west, south, east, north). */
    bbox: DoubleArray? = null,
) {
    val isHome = cityName == null && bbox == null
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { MapController() }
    var query by remember { mutableStateOf("") }
    var panel by remember { mutableStateOf(Panel.NONE) }
    var status by remember { mutableStateOf("") }
    var explore by remember { mutableStateOf(true) }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var streets by remember { mutableStateOf<List<Place>>(emptyList()) }
    var me by remember { mutableStateOf<Location?>(null) }
    var listFrom by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var centredOnMe by remember { mutableStateOf(startLat != null) }
    var hasPermission by remember { mutableStateOf(hasLocationPermission(context)) }
    var selected by remember { mutableStateOf<Place?>(null) }
    var returnPanel by remember { mutableStateOf(Panel.NONE) }
    val empty = remember { FeatureCollection.fromFeatures(emptyList()) }
    val guide = remember {
        Guide(scope,
            onRouteChanged = { r ->
                val src = controller.style?.getSourceAs<GeoJsonSource>("route")
                if (r == null) src?.setGeoJson(empty)
                else src?.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(r.path.map { Point.fromLngLat(it[0], it[1]) })))
            },
            onTargetChanged = { p ->
                val src = controller.style?.getSourceAs<GeoJsonSource>("target")
                if (p == null) src?.setGeoJson(empty) else src?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)))
            })
    }
    val view = LocalView.current
    var full by remember { mutableStateOf(false) }
    var lockedOn by remember { mutableStateOf<String?>(null) }
    var googleTiles by remember { mutableStateOf<String?>(null) }    // set while Google Maps is showing
    var googleCredit by remember { mutableStateOf("") }
    var googleProblem by remember { mutableStateOf("") }
    var resultsFrom by remember { mutableStateOf("") }
    val googleLayer = remember { GoogleLayer(controller) }
    var moved by remember { mutableStateOf(0) }                      // counts map movements / redraws
    var listening by remember { mutableStateOf(false) }
    val density = context.resources.displayMetrics.density
    val announcer = remember { Announcer(middle = 30 * density) }
    fun announceLock(l: com.accessiblemap.map.LineLock?) {
        if (l == null) {
            if (controller.lock == null) lockedOn = null
            val s = "No road, canal, river or railway here. Touch one on the map, or hold your finger on it for 3 seconds."
            status = s; Voice.info(s)
        } else {
            lockedOn = l.label
            val s = "Locked on ${l.label}, ${l.kind}. Scroll up or down with two fingers, or use Forward and Back, " +
                "to move along it. Forward goes ${l.forwardWord()}."
            status = s; Voice.info(s)
        }
    }
    LaunchedEffect(Unit) { controller.onHoldLock = { announceLock(it) } }
    fun setFull(on: Boolean) {
        full = on
        val win = (context as? android.app.Activity)?.window ?: return
        val ctl = WindowCompat.getInsetsController(win, view)
        if (on) {
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        } else ctl.show(WindowInsetsCompat.Type.systemBars())
        Voice.speak(if (on) "Full screen map. Use the Exit full screen button at the top, or go back, to see the buttons again."
                    else "Full screen off")
    }
    BackHandler(enabled = full) { setFull(false) }
    DisposableEffect(Unit) {
        Compass.start(context)
        onDispose {
            Compass.stop(); guide.stop(false); view.keepScreenOn = false
            (context as? android.app.Activity)?.window?.let {
                WindowCompat.getInsetsController(it, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    LaunchedEffect(guide.mode) {
        view.keepScreenOn = guide.mode != Guide.Mode.NONE
        while (guide.mode == Guide.Mode.AIM) { delay(2000); guide.tick() }
    }

    fun say(s: String) { status = s; Voice.info(s) }

    // ---- which Overture release has the newest shops and banks ----
    LaunchedEffect(Unit) {
        try {
            val latest = Overture.latestRelease()
            if (latest != Settings.overtureRelease) Settings.updateOvertureRelease(latest)
        } catch (e: CancellationException) { throw e
        } catch (_: Exception) {}          // no internet: keep the last one known
    }
    // search and address come from Google whenever it is on, even if its map cannot be drawn
    val useGoogle = Settings.googleMaps && Settings.googleKey.isNotBlank()

    // ---- Google Maps on / off ----
    LaunchedEffect(Settings.googleMaps, Settings.googleKey, Settings.urdu) {
        val key = Settings.googleKey
        if (Settings.googleMaps && key.isNotBlank()) {
            try {
                val url = Google.tileUrl(key, Settings.urdu)
                controller.googlePlaces = emptyList()
                googleProblem = ""
                googleTiles = url
                say("Google Maps on. Touch and Lock still follow the roads of the open map.")
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                googleTiles = null
                googleLayer.clear()
                say("This key cannot draw Google's map: ${e.message ?: "no internet"}. " +
                    "Google is tried for search and address only. The map stays open source.")
            }
        } else {
            googleTiles = null
            googleLayer.clear()
        }
    }
    // the map is redrawn when the source changes: a lock belongs to the old drawing
    LaunchedEffect(googleTiles, Settings.overtureRelease) {
        if (lockedOn != null) { controller.unlock(); lockedOn = null }
        announcer.reset()
    }
    LaunchedEffect(googleTiles) {
        if (googleTiles == null) return@LaunchedEffect
        // one movement at a time: a request already sent is never thrown away half way
        snapshotFlow { moved }.conflate().collect {
            delay(600)
            try {
                if (!googleLayer.load(Settings.googleKey, Settings.urdu)) return@collect
                val m = controller.map ?: return@collect
                val box = m.projection.visibleRegion.latLngBounds
                googleCredit = Google.copyright(Settings.googleKey, m.cameraPosition.zoom.toInt(),
                    box.latitudeNorth, box.latitudeSouth, box.longitudeEast, box.longitudeWest)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                val why = "Google places did not load: ${e.message ?: "no internet"}"
                if (why != googleProblem) { googleProblem = why; say(why) }
            }
        }
    }

    // ---- Auto speak: say what has newly come on screen once the map is still ----
    LaunchedEffect(moved, Settings.autoSpeak, panel) {
        if (!Settings.autoSpeak || panel != Panel.NONE) return@LaunchedEffect
        delay(700)
        var waits = 0
        // never talk over another message or the finger that is exploring
        while (waits++ < 40 && (Voice.busy() || SystemClock.uptimeMillis() - controller.lastTouchAt < 1500)) delay(300)
        val l = controller.lock
        val text = announcer.next(controller.onScreen(), l?.hx ?: 0.0, l?.hy ?: 1.0) ?: return@LaunchedEffect
        status = text
        Voice.speak(text)
    }

    // ---- which city or town are we in? Announced when it changes (map moved, or you moved) ----
    var cityNow by remember { mutableStateOf<String?>(null) }
    var cityCheckedAt by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var cityBusy by remember { mutableStateOf(false) }
    fun checkCity(lat: Double, lon: Double, you: Boolean) {
        if (cityBusy) return
        cityCheckedAt?.let { if (Geo.distance(it.first, it.second, lat, lon) < 1500) return }
        cityBusy = true
        cityCheckedAt = lat to lon
        scope.launch {
            try {
                val c = Osm.cityAt(lat, lon)
                if (c != null && c != cityNow) {
                    val first = cityNow == null
                    cityNow = c
                    val msg = when {
                        first && you -> "You are in $c"
                        first -> "Map is in $c"
                        you -> "You are now in $c"
                        else -> "Map is now in $c"
                    }
                    status = msg
                    Voice.queue(msg)
                }
            } catch (_: Exception) {
            } finally { cityBusy = false }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermission = hasLocationPermission(context)
        if (!hasPermission) say("Location permission not given. You can still search and explore the map.")
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        if (bbox != null) say("$title, live map. Slide a finger to hear countries, cities, seas and roads. Zoom in to see more.")
        else if (cityName != null) say("$cityName. Slide a finger on the map to explore, or open Areas for the list of its areas.")
        else say("Live map. Slide a finger on the map to hear streets and places.")
    }

    DisposableEffect(hasPermission) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = LocationListener { loc ->
            val first = me == null
            me = loc
            guide.onLocation(loc)
            if (isHome && centredOnMe) checkCity(loc.latitude, loc.longitude, you = true)
            controller.style?.getSourceAs<GeoJsonSource>("me")
                ?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(loc.longitude, loc.latitude)))
            if (first && !centredOnMe) {
                centredOnMe = true
                controller.moveTo(loc.latitude, loc.longitude, 17.0)
            }
        }
        if (hasPermission) startLocation(lm, listener)
        onDispose { lm.removeUpdates(listener) }
    }

    fun centerOrMe(): Pair<Double, Double>? =
        controller.center?.let { it.latitude to it.longitude } ?: me?.let { it.latitude to it.longitude }

    fun describeCenterAfterMove(prefix: String) {
        Voice.info(prefix)
        val d = controller.describeCenter()
        if (d != null) Voice.infoQueue("Centre: ${d.text}")
    }

    fun showOnMap(p: Place) {
        panel = Panel.NONE
        controller.setHiddenFromAccessibility(false)
        Voice.info("${p.name}, ${p.kind}. Moving the map there.")
        controller.moveTo(p.lat, p.lon, 18.0)
        controller.whenIdle { Voice.play(Earcon.EDGE) }
    }

    fun distanceText(p: Place): String {
        val mine = me?.let { it.latitude to it.longitude }
        // lists made around the map centre: measure from you only if you are near that centre
        val useMe = mine != null && (listFrom == null ||
            Geo.distance(mine.first, mine.second, listFrom!!.first, listFrom!!.second) < 1500.0)
        val (lat, lon) = (if (useMe) mine else listFrom ?: centerOrMe()) ?: return p.kind
        val d = Geo.distance(lat, lon, p.lat, p.lon)
        val dir = Geo.compassWord(Geo.bearing(lat, lon, p.lat, p.lon))
        val from = if (useMe) "from you" else "from map centre"
        return "${p.kind}, ${Geo.formatDistance(d)} $dir $from"
    }

    fun showPanel(p: Panel) {
        panel = p
        controller.setHiddenFromAccessibility(p != Panel.NONE)
    }

    // Back closes what is open over the map (place → its list → map) instead of leaving the screen
    BackHandler(enabled = !full && panel != Panel.NONE) {
        if (panel == Panel.PLACE && returnPanel != Panel.NONE && returnPanel != Panel.PLACE) {
            showPanel(returnPanel); Voice.speak("List")
        } else {
            showPanel(Panel.NONE); Voice.speak("Map")
        }
    }

    fun openPlace(p: Place) {
        selected = p
        returnPanel = panel
        showPanel(Panel.PLACE)
        Voice.info("${p.name}. ${distanceText(p)}. Choose: walking directions, aim at it, or show on map.")
    }

    controller.suffix = if (Settings.sayDistance) { ll ->
        me?.let { m ->
            val d = Geo.distance(m.latitude, m.longitude, ll.latitude, ll.longitude)
            "${Geo.formatDistance(d)}, ${directionWord(Geo.bearing(m.latitude, m.longitude, ll.latitude, ll.longitude))}"
        }
    } else null

    MapScreen(title, showTitle = !full) {
        if (!full) SlimSearch(query, { query = it }, "Search place, street or city", onSearch = {
            if (query.isBlank()) return@SlimSearch
            say("Searching $query")
            val q = query.trim()
            val c = centerOrMe()
            // instant matches from the map on the phone, read now on the main thread
            val local = if (c == null) emptyList()
                else try { MapPlaces.search(controller, q, c.first, c.second, cityNow) } catch (e: Exception) { emptyList() }
            scope.launch {
                try {
                    val fromGoogle = if (!useGoogle) emptyList() else try {
                        Google.search(Settings.googleKey, q, c?.first, c?.second, Settings.urdu)
                    } catch (e: CancellationException) { throw e
                    } catch (e: Exception) { emptyList() }
                    results = fromGoogle.ifEmpty { Search.find(q, c?.first, c?.second, c?.let { Osm.countryNear(it.first, it.second) }, local) }
                    listFrom = null
                    streets = emptyList()
                    showPanel(Panel.SEARCH)
                    val source = if (fromGoogle.isNotEmpty()) " from Google Maps" else ""
                    resultsFrom = source
                    say(if (results.isEmpty()) "Nothing found for $query. Try another spelling."
                        else "${results.size} results$source, nearest and best match first. First: ${results[0].name}, ${distanceText(results[0])}.")
                } catch (e: Exception) { say("Search failed. Check internet connection.") }
            }
        })
        if (!full) Text(
            status, color = HC.Fg, fontSize = 14.sp, maxLines = 2,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 1.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            AccessibleMap(
                controller = controller,
                styleJson = LiveStyle.json(Settings.urdu, googleTiles = googleTiles,
                    overtureRelease = Settings.overtureRelease.ifEmpty { null }),
                startLat = startLat ?: 31.5204, startLon = startLon ?: 74.3587, // Lahore until GPS fixes
                startZoom = if (startLat != null) startZoom else 16.0,
                groups = LiveStyle.groups(simple = false),
                describer = remember { LiveStyle.describer() },
                modifier = Modifier.fillMaxSize(),
                onStyleLoaded = { map, style ->
                    if (!listening) {       // once per screen, not again when the map picture changes
                        listening = true
                        map.addOnCameraIdleListener {
                            val t = map.cameraPosition.target
                            if (t != null && map.cameraPosition.zoom >= 9) checkCity(t.latitude, t.longitude, you = false)
                            moved++
                        }
                        controller.addOnDrawn { moved++ }
                        bbox?.let { controller.fitBounds(it[0], it[1], it[2], it[3]) }
                        if (startLat != null || bbox != null) controller.whenIdle { Voice.play(Earcon.EDGE) }
                    }
                    if (style.getSource("gmap") != null) {
                        LiveStyle.hideOpenMap(style)
                        googleLayer.show()
                    }
                    guide.route?.let { r ->
                        style.getSourceAs<GeoJsonSource>("route")
                            ?.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(r.path.map { Point.fromLngLat(it[0], it[1]) })))
                    }
                    guide.target?.let { p ->
                        style.getSourceAs<GeoJsonSource>("target")?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)))
                    }
                    me?.let { loc ->
                        style.getSourceAs<GeoJsonSource>("me")
                            ?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(loc.longitude, loc.latitude)))
                    }
                }
            )
            if (googleTiles != null) {
                Text(
                    "Google Maps  $googleCredit", color = HC.Fg, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomStart).background(HC.Bg).padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            if (full) {
                SmallButton("Exit full screen", Modifier.align(Alignment.TopEnd).padding(6.dp), color = HC.Yellow) { setFull(false) }
            }
            if (panel == Panel.PLACE && selected != null) {
                val p = selected!!
                Column(Modifier.fillMaxSize().background(HC.Bg)) {
                    SectionHeading(p.name)
                    Text(distanceText(p) + (if (p.detail.isNotBlank()) ". ${p.detail}" else ""),
                        color = HC.Fg, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 12.dp))
                    val m = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp)
                    BigButton("Walking directions", m, color = HC.Magenta, big = false) {
                        showPanel(Panel.NONE); guide.startRoute(p, me)
                        me?.let { controller.moveTo(it.latitude, it.longitude, 17.0) }
                    }
                    BigButton("Aim at it", m, color = HC.Orange, big = false) {
                        showPanel(Panel.NONE); guide.startAim(p, me)
                    }
                    BigButton("Show on map", m, color = HC.Yellow, big = false) { showOnMap(p) }
                    BigButton("Back to list", m, color = HC.Cyan, big = false) {
                        showPanel(returnPanel); Voice.speak("List")
                    }
                }
            } else if (panel == Panel.STEPS) {
                Column(Modifier.fillMaxSize().background(HC.Bg)) {
                    BigButton("Close steps, back to map", Modifier.fillMaxWidth().padding(8.dp), color = HC.Cyan, big = false) {
                        showPanel(Panel.NONE); Voice.speak("Map")
                    }
                    val r = guide.route
                    val steps = r?.steps ?: emptyList()
                    LazyColumn(Modifier.fillMaxSize()) {
                        item { SectionHeading("Route to ${guide.target?.name ?: ""}: ${Geo.formatDistance(r?.distance ?: 0.0)}") }
                        items(steps.size) { i ->
                            val st = steps[i]
                            val state = when {
                                i < guide.stepIndex -> "Done. "
                                i == guide.stepIndex -> "Next. "
                                else -> ""
                            }
                            ListRow("${i + 1}. ${st.instruction}",
                                state + if (st.type != "arrive") "Then walk ${Geo.formatDistance(st.distance)}" else "",
                                color = if (i == guide.stepIndex) HC.Magenta else HC.Fg)
                        }
                    }
                }
            } else if (panel != Panel.NONE) {
                Column(Modifier.fillMaxSize().background(HC.Bg)) {
                    BigButton("Close list, back to map", Modifier.fillMaxWidth().padding(8.dp), color = HC.Cyan, big = false) {
                        showPanel(Panel.NONE); Voice.speak("Map")
                    }
                    LazyColumn(Modifier.fillMaxSize()) {
                        val heading = when (panel) {
                            Panel.SEARCH -> "Search results$resultsFrom"
                            Panel.NEARBY -> "Places nearby"
                            Panel.AREAS -> "Areas of ${cityName ?: "this city"}"
                            else -> ""
                        }
                        item { SectionHeading("$heading (${results.size})") }
                        items(results) { p ->
                            ListRow(p.name, if (panel == Panel.SEARCH && p.detail.isNotBlank()) "${distanceText(p)}. ${p.detail}" else distanceText(p),
                                color = HC.Yellow) { openPlace(p) }
                        }
                        if (streets.isNotEmpty()) {
                            item {
                                SectionHeading(if (panel == Panel.AREAS) "Landmarks (${streets.size})" else "Streets nearby (${streets.size})")
                            }
                            items(streets) { p -> ListRow(p.name, distanceText(p), color = HC.Cyan) { openPlace(p) } }
                        }
                    }
                }
            }
        }

        if (!full && guide.mode != Guide.Mode.NONE) {
            Text(
                (if (guide.mode == Guide.Mode.AIM) "Aiming: " else "Walking: ") + guide.status,
                color = HC.Magenta, fontSize = 15.sp, maxLines = 2,
                modifier = Modifier.fillMaxWidth().background(HC.Dim).padding(horizontal = 10.dp, vertical = 3.dp)
            )
            SmallRow(
                "Repeat" to { guide.repeat() },
                *(if (guide.mode == Guide.Mode.ROUTE) arrayOf("Steps" to {
                    showPanel(Panel.STEPS); Voice.speak("Route steps")
                }) else emptyArray()),
                "Stop" to { guide.stop() },
                color = HC.Magenta,
            )
        }
        if (!full && lockedOn != null) {
            Text(
                "Locked on: $lockedOn",
                color = HC.Yellow, fontSize = 15.sp, maxLines = 1,
                modifier = Modifier.fillMaxWidth().background(HC.Dim).padding(horizontal = 10.dp, vertical = 3.dp)
            )
            SmallRow(
                "Back" to { controller.lockStep(-1)?.let { say(it) } },
                "Forward" to { controller.lockStep(1)?.let { say(it) } },
                "Unlock" to { controller.unlock(); lockedOn = null; say("Unlocked. The map moves freely again.") },
                color = HC.Yellow,
            )
        }
        if (!full) SmallRow(
            *(if (isHome) arrayOf("My place" to {
                val l = me
                if (l == null) say(if (hasPermission) "Waiting for your location" else "Location permission is off")
                else controller.moveTo(l.latitude, l.longitude, 17.0) { describeCenterAfterMove("Map centred on you") }
            }) else emptyArray()),
            "Zoom in" to { controller.zoomBy(1.0) { describeCenterAfterMove("Zoom ${controller.zoom.toInt()}, ${zoomWords(controller.zoom)}") } },
            "Zoom out" to { controller.zoomBy(-1.0) { describeCenterAfterMove("Zoom ${controller.zoom.toInt()}, ${zoomWords(controller.zoom)}") } },
            "What's here" to {
                val c = centerOrMe()
                if (c != null) {
                    // instant part from the map on the phone, then the full address from the internet
                    val near = if (controller.zoom >= 13) MapPlaces.whereText(controller, c.first, c.second)
                        else "Zoom in to hear roads and places here."
                    val who = if (me != null && Geo.distance(me!!.latitude, me!!.longitude, c.first, c.second) < 40) "You are here" else "Map centre"
                    say("$who. ${cityNow?.let { "In $it. " } ?: ""}$near")
                    scope.launch {
                        try {
                            val fromGoogle = if (!useGoogle) null else try {
                                Google.address(Settings.googleKey, c.first, c.second, Settings.urdu) + " (Google Maps)"
                            } catch (e: CancellationException) { throw e
                            } catch (e: Exception) { null }
                            val a = fromGoogle ?: Osm.reverse(c.first, c.second)
                            status = "$who. $near Address: $a"; Voice.infoQueue("Address: $a") }
                        catch (e: Exception) { Voice.infoQueue("Full address needs internet.") }
                    }
                }
            },
            color = HC.Cyan,
        )
        if (!full) SmallRow(
            *(if (bbox == null) arrayOf("Nearby" to {
                val c = centerOrMe()
                if (c != null) {
                    fun collect() {
                        val (p, st) = MapPlaces.nearby(controller, c.first, c.second)
                        results = p; streets = st; listFrom = c
                        showPanel(Panel.NEARBY)
                        say(if (p.isEmpty() && st.isEmpty()) "No named places within 500 metres."
                            else "${p.size} places and ${st.size} streets within 500 metres, nearest first.")
                    }
                    fun ready() {
                        if (googleTiles == null) collect()
                        else scope.launch {
                            try { googleLayer.load(Settings.googleKey, Settings.urdu) }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { Voice.queue("Google places did not load.") }
                            collect()
                        }
                    }
                    if (controller.zoom < 14.5) {
                        // shops are only in close-up map tiles: zoom in first, then read them
                        say("Zooming in to read nearby places")
                        controller.moveTo(c.first, c.second, 16.0)
                        controller.whenIdle { ready() }
                    } else ready()
                }
            }) else emptyArray()),
            *(if (cityName != null) arrayOf("Areas" to {
                val c = if (startLat != null && startLon != null) startLat to startLon else centerOrMe()
                if (c != null) {
                    val (a0, l0) = MapPlaces.cityAreas(controller, c.first, c.second, cityRadius.toDouble())
                    if (a0.isNotEmpty() || l0.isNotEmpty()) {
                        results = a0; streets = l0; listFrom = c
                        showPanel(Panel.AREAS)
                        say("${a0.size} areas and ${l0.size} landmarks.")
                    } else {
                        say("Loading areas and landmarks of $cityName from the internet. This can take a few seconds.")
                        scope.launch {
                            try {
                                val (a, l) = Osm.cityAreas(c.first, c.second, cityRadius)
                                results = a; streets = l; listFrom = c
                                showPanel(Panel.AREAS)
                                say("${a.size} areas and ${l.size} landmarks.")
                            } catch (e: Exception) { say("Could not load areas. Check internet connection.") }
                        }
                    }
                }
            }) else emptyArray()),
            (if (lockedOn == null) "Lock line" else "Lock other") to {
                if (controller.zoom < 12) say("Zoom in first, then touch a road, canal, river or railway line and press Lock.")
                else announceLock(controller.lockLine())
            },
            "Full screen" to { setFull(true) },
            (if (explore) "Explore on" else "Explore off") to {
                explore = !explore
                controller.setExploreEnabled(explore)
                say(if (explore) "Explore on. Slide a finger to hear the map." else "Explore off. Fingers now move and zoom the map.")
            },
            color = HC.Green,
        )
        if (!full) SmallRow(
            (if (Settings.autoSpeak) "Auto speak: on" else "Auto speak: off") to {
                val on = !Settings.autoSpeak
                Settings.updateAutoSpeak(on)
                announcer.reset()
                say(if (on) "Auto speak on. Places and streets are spoken as the map moves." else "Auto speak off")
            },
            (if (Settings.googleMaps) "Google map: on" else "Google map: off") to {
                if (Settings.googleKey.isBlank()) say("First add your Google API key in Settings.")
                else {
                    val on = !Settings.googleMaps
                    Settings.updateGoogleMaps(on)
                    say(if (on) "Starting Google Maps" else "Google Maps off. Back to the open map.")
                }
            },
            color = HC.Orange,
        )
    }
}

private fun hasLocationPermission(c: Context) =
    ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
private fun startLocation(lm: LocationManager, listener: LocationListener) {
    try {
        val providers = lm.getProviders(true)
        providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let { listener.onLocationChanged(it) }
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (p in providers) lm.requestLocationUpdates(p, 2000L, 3f, listener, Looper.getMainLooper())
        }
    } catch (_: SecurityException) {
    }
}
