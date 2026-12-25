package com.accessiblemap.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.accessiblemap.audio.Earcon
import com.accessiblemap.audio.Voice
import com.accessiblemap.geo.Geo
import com.accessiblemap.map.AccessibleMap
import com.accessiblemap.map.Describer
import com.accessiblemap.map.Focus
import com.accessiblemap.map.LiveStyle
import com.accessiblemap.map.MapController
import com.accessiblemap.map.MapPlaces
import com.accessiblemap.map.QueryGroup
import com.accessiblemap.map.WorldStyle
import com.accessiblemap.net.Osm
import com.accessiblemap.net.Place
import com.accessiblemap.net.Wiki
import com.accessiblemap.settings.Settings
import com.accessiblemap.ui.BigButton
import com.accessiblemap.ui.HC
import com.accessiblemap.ui.ListRow
import com.accessiblemap.ui.MapScreen
import com.accessiblemap.ui.Screen
import com.accessiblemap.ui.SearchField
import com.accessiblemap.ui.SectionHeading
import com.accessiblemap.ui.SmallButton
import com.accessiblemap.ui.SmallRow
import com.accessiblemap.world.City
import com.accessiblemap.world.Flags
import com.accessiblemap.world.WorldData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.cos

/** [onMap] = clicking shows the place on the map, so the list closes first. */
class Item(val title: String, val detail: String? = null, val color: Color = HC.Fg, val onMap: Boolean = false, val onClick: (() -> Unit)? = null)
class Section(val heading: String, val items: List<Item>)

private fun regionsOf(list: List<Pair<String, String>>, kind: String) = list.filter { it.second == kind }.map { it.first }

// centred on 35° east so Africa, Europe, Asia and Australia all fit a phone screen; the Americas are at the left edge
private val WORLD_BOX = doubleArrayOf(-125.0, -58.0, 195.0, 80.0)

/** Box grown by [k] of its size on every side (more ocean around a continent). */
private fun DoubleArray.grow(k: Double) = doubleArrayOf(
    (this[0] - (this[2] - this[0]) * k).coerceAtLeast(-180.0), (this[1] - (this[3] - this[1]) * k).coerceAtLeast(-85.0),
    (this[2] + (this[2] - this[0]) * k).coerceAtMost(180.0), (this[3] + (this[3] - this[1]) * k).coerceAtMost(85.0),
)

/** How each continent is framed on a phone (west, south, east, north); some cross the date line in the data. */
private val CONTINENT_BOX = mapOf(
    "Asia" to doubleArrayOf(26.0, -11.0, 146.0, 56.0),
    "Europe" to doubleArrayOf(-25.0, 34.0, 60.0, 71.0),
    "Africa" to doubleArrayOf(-18.0, -35.0, 52.0, 37.0),
    "North America" to doubleArrayOf(-168.0, 7.0, -20.0, 75.0),
    "South America" to doubleArrayOf(-82.0, -56.0, -34.0, 13.0),
    "Oceania" to doubleArrayOf(112.0, -47.0, 180.0, -1.0),
    "Antarctica" to doubleArrayOf(-180.0, -85.0, 180.0, -55.0),
)

/** Countries whose box in the data is wrong for a phone (date line, far islands). */
private val COUNTRY_BOX = mapOf(
    "RUS" to doubleArrayOf(27.0, 41.0, 180.0, 78.0),
    "USA" to doubleArrayOf(-125.0, 24.0, -66.0, 50.0),
    "FRA" to doubleArrayOf(-5.2, 42.0, 8.3, 51.2),
    "NZL" to doubleArrayOf(166.0, -47.5, 178.8, -34.2),
    "FJI" to doubleArrayOf(177.0, -19.2, 180.0, -16.0),
    "KIR" to doubleArrayOf(172.6, -0.6, 174.0, 3.2),
    "NLD" to doubleArrayOf(3.3, 50.7, 7.3, 53.6),
    "NOR" to doubleArrayOf(4.5, 57.9, 31.2, 71.2),
)

/** Box for a country map: fixed for odd ones, and never smaller than about 2 degrees (tiny countries). */
fun countryBox(id: String): DoubleArray? {
    val b = COUNTRY_BOX[id] ?: WorldData.countries[id]?.bbox ?: return null
    val minSize = 2.0
    val cx = (b[0] + b[2]) / 2; val cy = (b[1] + b[3]) / 2
    val hw = maxOf((b[2] - b[0]) / 2, minSize / 2); val hh = maxOf((b[3] - b[1]) / 2, minSize / 2)
    return doubleArrayOf(cx - hw, cy - hh, cx + hw, cy + hh)
}

fun continentBox(name: String): DoubleArray? = CONTINENT_BOX[name] ?: WorldData.continents[name]?.bbox

private fun cityBox(lat: Double, lon: Double, radiusM: Int): DoubleArray {
    val dLat = radiusM / 111320.0
    val dLon = radiusM / (111320.0 * cos(Math.toRadians(lat)))
    return doubleArrayOf(lon - dLon, lat - dLat, lon + dLon, lat + dLat)
}

private fun radiusFor(pop: Long) = when {
    pop >= 5_000_000 -> 12000
    pop >= 1_000_000 -> 9000
    pop >= 300_000 -> 6000
    pop > 0 -> 4500
    else -> 6000
}

// ---------------- Choose: Live map or Understand the map ----------------

private fun titleOf(d: Dest): String = when (d) {
    Dest.World -> "World"
    is Dest.Continent -> d.name
    is Dest.Country -> WorldData.countries[d.id]?.name ?: d.id
    is Dest.CityMap -> d.name
    else -> ""
}

@Composable
fun ChooseModeScreen(d: Dest, nav: (Dest) -> Unit) {
    val title = titleOf(d)
    val (liveText, understandText) = when (d) {
        Dest.World -> "The real world map: every country, sea and city, zoom in down to streets." to
            "Only the continents in bright colours, big blue oceans and where continents join."
        is Dest.Continent -> "The real map of $title: countries, cities, roads, zoom in to streets." to
            "Its countries with flags, wide oceans, straits, plains, deserts, mountains and rivers."
        is Dest.Country -> "The real map of $title: all cities, roads and towns, zoom in to streets." to
            "Only main cities as big dots, rivers, deserts, plateaus, plains and mountain ranges."
        else -> "Every street, shop and house of $title, read aloud by touch." to
            "Only main roads, rivers, parks, areas and famous places, drawn wide and simple."
    }
    LaunchedEffect(d) { Voice.speak("$title. Choose Live map, or Understand the map.") }
    Screen(title) {
        val m = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        BigButton("Live map", m, color = HC.Cyan, subtitle = liveText) { nav(Dest.Mode(d, live = true)) }
        BigButton("Understand the map", m, color = HC.Yellow, subtitle = understandText) { nav(Dest.Mode(d, live = false)) }
    }
}

@Composable
fun ModeScreen(m: Dest.Mode, nav: (Dest) -> Unit) {
    val t = m.target
    if (m.live) {
        when (t) {
            is Dest.CityMap -> LiveMapScreen(title = t.name, startLat = t.lat, startLon = t.lon, startZoom = 14.0,
                cityName = t.name, cityRadius = radiusFor(t.pop))
            else -> {
                val box = when (t) {
                    Dest.World -> WORLD_BOX
                    is Dest.Continent -> continentBox(t.name)
                    is Dest.Country -> countryBox(t.id)
                    else -> null
                } ?: WORLD_BOX
                LiveMapScreen(title = titleOf(t), startLat = (box[1] + box[3]) / 2, startLon = (box[0] + box[2]) / 2,
                    startZoom = 2.0, bbox = box)
            }
        }
        return
    }
    when (t) {
        Dest.World -> WorldMapScreen(nav)
        is Dest.Continent -> ContinentScreen(t.name, nav)
        is Dest.Country -> CountryScreen(t.id, nav)
        is Dest.CityMap -> CityUnderstandScreen(t)
        else -> {}
    }
}

// ---------------- Shared "Understand the map" screen ----------------

/**
 * A simple map that stays almost still (it can only zoom a little and move a little), plus
 * the same facts as a text list for screen reader users.
 */
@Composable
fun UnderstandScreen(
    title: String,
    styleJson: String,
    groups: List<QueryGroup>,
    describer: Describer,
    bbox: DoubleArray,
    intro: String,
    sections: List<Section>,
    controller: MapController = remember { MapController() },
    onStyleLoaded: (Style) -> Unit = {},
    /** Start this much closer than the whole view (bigger shapes; move with two fingers to see the rest). */
    zoomExtra: Double = 0.0,
) {
    var showList by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val view = LocalView.current
    LaunchedEffect(title) { Voice.speak(intro) }

    fun setFull(on: Boolean) {
        full = on
        (context as? Activity)?.window?.let { win ->
            val ctl = WindowCompat.getInsetsController(win, view)
            if (on) {
                ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                ctl.hide(WindowInsetsCompat.Type.systemBars())
            } else ctl.show(WindowInsetsCompat.Type.systemBars())
        }
        Voice.speak(if (on) "Full screen map. Exit full screen button is at the top." else "Full screen off")
    }
    BackHandler(enabled = full) { setFull(false) }
    DisposableEffect(Unit) {
        onDispose {
            (context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view).show(WindowInsetsCompat.Type.systemBars()) }
        }
    }

    fun whole() { controller.fitBounds(bbox[0], bbox[1], bbox[2], bbox[3]) }

    MapScreen(title, showTitle = !full) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AccessibleMap(
                controller = controller,
                styleJson = styleJson,
                startLat = (bbox[1] + bbox[3]) / 2, startLon = (bbox[0] + bbox[2]) / 2, startZoom = 1.0,
                groups = groups,
                describer = describer,
                modifier = Modifier.fillMaxSize(),
                onStyleLoaded = { map, style ->
                    whole()
                    // almost fixed: a little zoom and a little movement only, so the picture stays the same
                    val z = map.cameraPosition.zoom
                    map.setMinZoomPreference((z - 0.5).coerceAtLeast(0.0))
                    map.setMaxZoomPreference(z + 2.5 + zoomExtra)
                    // scrolling stops where the place ends: the screen edge can't go past it
                    val limit = if (bbox[2] - bbox[0] >= 300) doubleArrayOf(-180.0, -85.0, 180.0, 85.0) else bbox
                    fun keepInside() {
                        val vr = map.projection.visibleRegion.latLngBounds
                        val c = map.cameraPosition.target ?: return
                        val halfW = vr.longitudeSpan / 2
                        val up = vr.latitudeNorth - c.latitude
                        val down = c.latitude - vr.latitudeSouth
                        var w = limit[0] + halfW; var e = limit[2] - halfW
                        if (w > e) { w = (limit[0] + limit[2]) / 2 - 0.0001; e = w + 0.0002 }
                        var so = limit[1] + down; var no = limit[3] - up
                        if (so > no) { so = (limit[1] + limit[3]) / 2 - 0.0001; no = so + 0.0002 }
                        try { map.setLatLngBoundsForCameraTarget(LatLngBounds.from(no, e, so, w)) } catch (_: Exception) { }
                    }
                    if (zoomExtra > 0) map.moveCamera(org.maplibre.android.camera.CameraUpdateFactory.zoomBy(zoomExtra))
                    keepInside()
                    map.addOnCameraIdleListener { keepInside() }
                    onStyleLoaded(style)
                    controller.whenIdle { Voice.play(Earcon.EDGE) }
                }
            )
            if (full) {
                SmallButton("Exit full screen", Modifier.align(Alignment.TopEnd).padding(6.dp)) { setFull(false) }
            }
            if (showList) {
                LazyColumn(Modifier.fillMaxSize().background(HC.Bg)) {
                    for (s in sections) {
                        if (s.items.isEmpty()) continue
                        item { SectionHeading("${s.heading} (${s.items.size})") }
                        items(s.items) { row ->
                            val click = row.onClick?.let { f -> { if (row.onMap) showList = false; f() } }
                            ListRow(row.title, row.detail, if (click != null) HC.Yellow else row.color, click)
                        }
                    }
                }
            }
        }
        if (!full) {
            SmallRow(
                "Zoom in" to { controller.zoomBy(1.0) { centre(controller, "Zoomed in") } },
                "Zoom out" to { controller.zoomBy(-1.0) { centre(controller, "Zoomed out") } },
                "Whole map" to { whole(); Voice.speak("Whole map") },
                color = HC.Green,
            )
            SmallRow(
                (if (showList) "Show map" else "Details list") to {
                    showList = !showList
                    controller.setHiddenFromAccessibility(showList)
                    Voice.speak(if (showList) "Details list" else "Map. Slide a finger to explore.")
                },
                "Full screen" to { if (showList) { showList = false; controller.setHiddenFromAccessibility(false) }; setFull(true) },
                color = HC.Cyan,
            )
        }
    }
}

private fun centre(c: MapController, prefix: String) {
    Voice.info(prefix)
    c.describeCenter()?.let { Voice.infoQueue("Centre: ${it.text}") }
}

// ---------------- World ----------------

@Composable
fun WorldMapScreen(nav: (Dest) -> Unit) {
    val context = LocalContext.current
    val style = remember { WorldStyle.build(Focus.World, WorldData.extraLabels(context)) }
    val sections = remember {
        val conts = WorldData.continentOrder.mapNotNull { WorldData.continents[it] }
        val all = conts.flatMap { it.regions }.distinct()
        listOf(
            Section("Continents, largest first", WorldStyle.continentFacts.keys.mapNotNull { WorldData.continents[it] }.map { c ->
                Item(c.name, "${WorldStyle.continentFacts[c.name]}. ${c.countries.size} countries, ${Geo.formatPopulation(c.pop)}. Colour: ${colourName(WorldStyle.continentColors[c.name])}") {
                    nav(Dest.Continent(c.name))
                }
            }),
            Section("Oceans, largest first", WorldStyle.oceans.keys.map { Item(it, WorldStyle.oceanText(it, long = true).substringAfter(", ")) }),
            Section("Where continents join", WorldStyle.links.map { Item(it.name, it.text, HC.Yellow) }),
            Section("Deserts", regionsOf(all, "desert").sorted().map { Item(it) }),
            Section("Mountain ranges", regionsOf(all, "mountain range").sorted().map { Item(it) }),
            Section("Major rivers", conts.flatMap { it.rivers }.distinct().sorted().map { Item(it) }),
            Section("All countries", WorldData.countries.values.sortedBy { it.name }.map { c ->
                Item(c.name, "${c.continent}${c.subregion?.let { ", $it" } ?: ""}") { nav(Dest.Country(c.id)) }
            }),
        )
    }
    UnderstandScreen(
        "World", style, WorldStyle.groups(Focus.World), remember { WorldStyle.describer(Focus.World) }, WORLD_BOX,
        "World, understand the map. Only continents, each in its own bright colour; Antarctica is snow white. " +
            "Blue is ocean, each ocean a different blue. Yellow dots are where continents join. The dashed line is the Equator. " +
            "The map starts close up; move it with two fingers, or use Whole map.",
        sections,
        zoomExtra = 0.6,
    )
}

private fun colourName(hex: String?) = when (hex) {
    "#FFD600" -> "yellow"; "#FF9100" -> "orange"; "#D500F9" -> "purple"; "#00E676" -> "green"
    "#FF1744" -> "red"; "#FF80AB" -> "pink"; "#F4FAFF" -> "snow white"; else -> "grey"
}

// ---------------- Continents ----------------

@Composable
fun ContinentListScreen(nav: (Dest) -> Unit) {
    LaunchedEffect(Unit) { Voice.speak("Continents. Choose one.") }
    Screen("Continents") {
        LazyColumn(Modifier.fillMaxSize()) {
            items(WorldData.continentOrder.mapNotNull { WorldData.continents[it] }) { c ->
                ListRow(c.name, "${c.countries.size} countries. Largest: ${c.largest.take(3).joinToString(", ")}",
                    color = HC.Yellow) { nav(Dest.Continent(c.name)) }
            }
        }
    }
}

@Composable
fun ContinentScreen(name: String, nav: (Dest) -> Unit) {
    val c = WorldData.continents[name] ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = Focus.Continent(name)
    val style = remember(name) { WorldStyle.build(focus, WorldData.extraLabels(context)) }
    val sections = remember(name) {
        val members = c.countries.mapNotNull { WorldData.countries[it] }
        val oceans = c.oceans.distinct().sortedBy { WorldStyle.oceans[it]?.rank ?: 9 }
        listOf(
            Section("Overview", listOf(
                Item("${members.size} countries", Geo.formatPopulation(c.pop)),
                Item("Size", WorldStyle.continentFacts[name] ?: ""),
                Item("Largest countries", c.largest.joinToString(", ")),
            )),
            Section("Oceans around it", oceans.map { Item(it, WorldStyle.oceanText(it, name).substringAfter(", ")) }),
            Section("Where it joins other continents", WorldStyle.links.filter { name in it.continents }.map { Item(it.name, it.text, HC.Yellow) } +
                c.connections.map { Item(it) } + c.crossBorders.map { Item(it, "land border") }),
            Section("Countries", members.map { m ->
                val nb = m.neighbours.mapNotNull { WorldData.countries[it]?.name }
                Item(m.name, (m.capital?.let { "Capital $it. " } ?: "") +
                    (if (nb.isEmpty()) "No land borders" else "Borders: " + nb.joinToString(", ")) +
                    (m.seas.takeIf { it.isNotEmpty() }?.let { ". Coast on: " + it.joinToString(", ") } ?: ". Landlocked")) {
                    nav(Dest.Country(m.id))
                }
            }),
            Section("Mountain ranges", regionsOf(c.regions, "mountain range").map { Item(it) }),
            Section("Deserts", regionsOf(c.regions, "desert").map { Item(it) }),
            Section("Plains and basins", c.regions.filter { it.second in setOf("plain", "basin", "lowland", "delta", "valley") }.map { Item(it.first, it.second) }),
            Section("Plateaus", regionsOf(c.regions, "plateau").map { Item(it) }),
            Section("Rivers", c.rivers.map { Item(it) }),
            Section("Seas, straits, gulfs and bays", c.seas.map { Item(it) }),
            Section("Other regions", c.regions.filter { it.second !in setOf("mountain range", "desert", "plateau", "plain", "basin", "lowland", "delta", "valley") }
                .map { Item(it.first, it.second) }),
        )
    }
    UnderstandScreen(
        name, style, WorldStyle.groups(focus), remember(name) { WorldStyle.describer(focus) }, (continentBox(name) ?: c.bbox).grow(0.15),
        "$name, understand the map. ${c.countries.size} countries, each in its own colour with its flag. " +
            "Oceans around it are wide and blue; light blue strips are straits; light green is plains. " +
            "Yellow dots are where it joins other continents. The map starts close up; move it with two fingers, or use Whole map.",
        sections,
        zoomExtra = 0.8,
        onStyleLoaded = { st ->
            scope.launch {
                val flags = Flags.load(context, c.countries)
                try { for ((n, bmp) in flags) st.addImage("flag-$n", bmp) } catch (_: Exception) { }
            }
        },
    )
}

// ---------------- Countries ----------------

@Composable
fun CountryListScreen(nav: (Dest) -> Unit) {
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { Voice.speak("Countries, alphabetical. Search or choose one.") }
    val all = remember { WorldData.countries.values.sortedBy { it.name } }
    val shown = all.filter { q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) }
    Screen("Countries") {
        SearchField(q, { q = it }, "Search country", onSearch = { Voice.speak("${shown.size} countries found") })
        LazyColumn(Modifier.fillMaxSize()) {
            var letter = ' '
            for (c in shown) {
                val l = c.name.first().uppercaseChar()
                if (l != letter) { letter = l; item(key = "h$l") { SectionHeading(l.toString()) } }
                item(key = c.id) {
                    ListRow(c.name, "${c.continent}${c.capital?.let { ". Capital $it" } ?: ""}", HC.Yellow) { nav(Dest.Country(c.id)) }
                }
            }
        }
    }
}

@Composable
fun CountryScreen(id: String, nav: (Dest) -> Unit) {
    val c = WorldData.countries[id] ?: return
    val context = LocalContext.current
    val focus = Focus.Country(id)
    val style = remember(id) { WorldStyle.build(focus, WorldData.extraLabels(context)) }
    val sections = remember(id) {
        val ranges = regionsOf(c.regions, "mountain range")
        val cityObjs = WorldData.cities.filter { it.country == id }.associateBy { it.name }
        val shown = WorldStyle.spreadCities(id)
        listOf(
            Section("Overview", listOfNotNull(
                Item(c.longName ?: c.name, "${c.subregion ?: c.continent}, ${c.continent}"),
                c.capital?.let { Item("Capital: $it") },
                Item("Population", Geo.formatPopulation(c.pop)),
                Item(if (c.seas.isEmpty()) "Landlocked, no coast" else "Coast on: " + c.seas.joinToString(", ")),
            )),
            Section("Cities on this map", shown.map { o ->
                Item(o.name, listOfNotNull(if (o.capital) "capital" else null, o.admin1, Geo.formatPopulation(o.pop)).joinToString(", ")) {
                    nav(Dest.CityMap(o.name, o.lat, o.lon, o.pop))
                }
            }),
            Section("Neighbouring countries", c.neighbours.mapNotNull { WorldData.countries[it] }.map { n ->
                Item(n.name, n.continent) { nav(Dest.Country(n.id)) }
            }),
            Section("Mountains (highest first)", c.peaks.map { Item(it.first, "${it.second} metres") }),
            Section("Mountain ranges", ranges.map { Item(it) }),
            Section("Deserts", regionsOf(c.regions, "desert").map { Item(it) }),
            Section("Rivers", c.rivers.map { Item(it) }),
            Section("Plateaus, plains and other regions", c.regions.filter { it.second !in setOf("mountain range", "desert") }
                .map { Item(it.first, it.second) }),
            Section("All major cities", c.cities.map { (n, pop, adm) ->
                val obj = cityObjs[n]
                Item(n, listOfNotNull(adm, Geo.formatPopulation(pop)).joinToString(", "),
                    onClick = obj?.let { o -> { nav(Dest.CityMap(o.name, o.lat, o.lon, o.pop)) } })
            }),
        )
    }
    val scope = rememberCoroutineScope()
    UnderstandScreen(
        c.name, style, WorldStyle.groups(focus), remember(id) { WorldStyle.describer(focus) }, (countryBox(id) ?: c.bbox).grow(0.08),
        "${c.name}, understand the map. The country is yellow with a white border; neighbours are grey. " +
            "Big red dot is the capital, big black dots are the main cities. Blue lines are rivers, brown is mountains, " +
            "sand colour is desert, light green is plains. Neighbour countries show their flags. " +
            "The map starts close up; use Whole map to see all of it.",
        sections,
        zoomExtra = 0.8,
        onStyleLoaded = { st ->
            scope.launch {
                val flags = Flags.load(context, c.neighbours)
                try { for ((n, bmp) in flags) st.addImage("flag-$n", bmp) } catch (_: Exception) { }
            }
        },
    )
}

// ---------------- Cities ----------------

@Composable
fun CityListScreen(nav: (Dest) -> Unit) {
    var q by remember { mutableStateOf("") }
    var online by remember { mutableStateOf<List<Place>>(emptyList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Voice.speak("Cities, alphabetical. Search a city or choose one.") }
    val shown: List<City> = WorldData.cities.filter { q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) }
    Screen("Cities") {
        SearchField(q, { q = it; online = emptyList() }, "Search city", onSearch = {
            if (shown.isNotEmpty()) Voice.speak("${shown.size} cities found")
            else if (q.isNotBlank()) {
                Voice.speak("Not in the list. Searching online.")
                scope.launch {
                    try {
                        online = Osm.search(q)
                        Voice.speak("${online.size} results online")
                    } catch (e: Exception) { Voice.speak("Online search failed") }
                }
            }
        })
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (online.isNotEmpty()) {
                    item { SectionHeading("Online results") }
                    items(online) { p ->
                        ListRow(p.name, "${p.kind}. ${p.detail}", HC.Cyan) { nav(Dest.CityMap(p.name, p.lat, p.lon, 0)) }
                    }
                }
                var letter = ' '
                for ((i, c) in shown.withIndex()) {
                    val l = c.name.first().uppercaseChar()
                    if (l != letter) { letter = l; item(key = "h$l$i") { SectionHeading(l.toString()) } }
                    item(key = "c$i") {
                        ListRow(
                            c.name,
                            listOfNotNull(WorldData.countryName(c.country), c.admin1, if (c.capital) "capital" else null,
                                Geo.formatPopulation(c.pop)).joinToString(", "),
                            HC.Yellow
                        ) { nav(Dest.CityMap(c.name, c.lat, c.lon, c.pop)) }
                    }
                }
            }
        }
    }
}

/** A city as a simple, wide picture: main roads, rivers, parks, areas and famous places only. */
@Composable
fun CityUnderstandScreen(d: Dest.CityMap) {
    val radius = radiusFor(d.pop)
    val box = remember(d) { cityBox(d.lat, d.lon, radius) }
    val controller = remember { MapController() }
    val scope = rememberCoroutineScope()
    var famous by remember { mutableStateOf<List<Item>>(emptyList()) }
    var areas by remember { mutableStateOf<List<Item>>(emptyList()) }
    var roads by remember { mutableStateOf<List<Item>>(emptyList()) }
    var waters by remember { mutableStateOf<List<Item>>(emptyList()) }

    fun where(lat: Double, lon: Double): String {
        val dist = Geo.distance(d.lat, d.lon, lat, lon)
        return if (dist < 300) "at the centre"
        else "${Geo.formatDistance(dist)} ${Geo.compassWord(Geo.bearing(d.lat, d.lon, lat, lon))} of the centre"
    }

    fun show(name: String, lat: Double, lon: Double): () -> Unit = {
        controller.setHiddenFromAccessibility(false)
        controller.moveTo(lat, lon)
        Voice.info("$name. Map moved there; it is in the middle of the map now.")
    }

    fun readTiles() {
        val r = radius.toDouble()
        val (a, _) = MapPlaces.cityAreas(controller, d.lat, d.lon, r)
        areas = a.map { Item(it.name, "${it.kind}, ${where(it.lat, it.lon)}", onMap = true, onClick = show(it.name, it.lat, it.lon)) }
        roads = MapPlaces.named(controller, "transportation_name", setOf("motorway", "trunk", "primary"), d.lat, d.lon, r) {
            LiveStyle.roadKind(it)
        }.map { Item(it.name, "${it.kind}, nearest point ${where(it.lat, it.lon)}") }
        waters = MapPlaces.named(controller, "waterway", setOf("river", "canal"), d.lat, d.lon, r) { it ?: "river" }
            .map { Item(it.name, "${it.kind}, nearest point ${where(it.lat, it.lon)}") }
    }

    val sections = listOf(
        Section("Famous places", famous),
        Section("Areas", areas),
        Section("Main roads", roads),
        Section("Rivers and canals", waters),
    )
    UnderstandScreen(
        d.name, remember { LiveStyle.understandCity(Settings.urdu) }, LiveStyle.understandGroups, remember { LiveStyle.understandDescriber() }, box,
        "${d.name}, understand the map. Only main roads, rivers, parks, area names and famous places. " +
            "Orange roads are motorways, yellow are main roads. Blue is water, green is parks. " +
            "Big dots are famous places: orange for history, green for nature, blue for travel.",
        sections,
        controller = controller,
        onStyleLoaded = { st ->
            controller.whenIdle { readTiles() }
            scope.launch {
                val marks = try { Wiki.landmarks(d.lat, d.lon, radius) } catch (e: Exception) { emptyList() }
                val fc = FeatureCollection.fromFeatures(marks.map { l ->
                    Feature.fromGeometry(Point.fromLngLat(l.lon, l.lat)).apply {
                        addStringProperty("name", l.name); addStringProperty("what", l.what)
                        addStringProperty("group", l.group); addNumberProperty("rank", l.rank)
                    }
                })
                try { st.getSourceAs<GeoJsonSource>("marks")?.setGeoJson(fc) } catch (_: Exception) { }
                famous = marks.map { l -> Item(l.name, "${l.what}, ${where(l.lat, l.lon)}", onMap = true, onClick = show(l.name, l.lat, l.lon)) }
                if (marks.isEmpty()) Voice.queue("Could not load famous places. Check internet connection.")
                // the map has drawn more tiles by now: read areas and roads again
                readTiles()
            }
        },
    )
}
