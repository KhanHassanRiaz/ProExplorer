package com.accessiblemap.map

import com.accessiblemap.audio.Earcon
import com.accessiblemap.geo.Geo
import com.accessiblemap.world.WorldData
import kotlin.math.cos

/** What the "Understand the map" view is focused on. */
sealed class Focus {
    data object World : Focus()
    data class Continent(val name: String) : Focus()
    data class Country(val id: String) : Focus()
}

/** A place where two continents meet or nearly touch. */
class Link(val name: String, val lat: Double, val lon: Double, val continents: List<String>, val text: String)

class OceanFact(val rank: Int, val color: String, val size: String, val text: String)

/**
 * "Understand the map": simple, wide, offline maps from bundled Natural Earth data.
 *  - World: only the continents, each a bright colour (Antarctica snow white), big blue oceans,
 *    the places where continents join, the Equator, the biggest deserts, ranges and rivers.
 *  - Continent: its countries with their flags, wide oceans (each its own blue), straits,
 *    plains, deserts, mountain ranges, rivers, and where it joins other continents.
 *  - Country: only its main cities as big dots spread over the country, rivers, deserts,
 *    mountain ranges, plateaus, plains and the highest mountains.
 * Every shape is touch-readable.
 */
object WorldStyle {

    val continentColors = linkedMapOf(
        "Asia" to "#FFD600", "Africa" to "#FF9100", "Europe" to "#D500F9",
        "North America" to "#00E676", "South America" to "#FF1744",
        "Oceania" to "#FF80AB", "Antarctica" to "#F4FAFF", "Islands" to "#BDBDBD",
    )

    /** Size of each continent, largest first (million km²). */
    val continentFacts = mapOf(
        "Asia" to "largest continent, 44 million square kilometres",
        "Africa" to "second largest continent, 30 million square kilometres",
        "North America" to "third largest continent, 25 million square kilometres",
        "South America" to "fourth largest continent, 18 million square kilometres",
        "Antarctica" to "fifth largest continent, 14 million square kilometres, covered in ice and snow",
        "Europe" to "second smallest continent, 10 million square kilometres",
        "Oceania" to "smallest continent, 8.5 million square kilometres",
    )

    val oceans = linkedMapOf(
        "Pacific Ocean" to OceanFact(1, "#0030C8", "165 million square kilometres",
            "largest of the five oceans, bigger than all the land on Earth put together"),
        "Atlantic Ocean" to OceanFact(2, "#0058F5", "106 million square kilometres",
            "second largest ocean, about two thirds of the Pacific"),
        "Indian Ocean" to OceanFact(3, "#007BFF", "71 million square kilometres",
            "third largest ocean, about half of the Pacific"),
        "Southern Ocean" to OceanFact(4, "#2A52E8", "22 million square kilometres",
            "fourth largest ocean, it goes all the way round Antarctica"),
        "Arctic Ocean" to OceanFact(5, "#3DA5FF", "14 million square kilometres",
            "smallest ocean, around the North Pole, mostly frozen"),
    )

    val links = listOf(
        Link("Isthmus of Panama", 9.08, -79.68, listOf("North America", "South America"),
            "Isthmus of Panama, a thin strip of land joining North America and South America. The Panama Canal cuts through it."),
        Link("Isthmus of Suez", 30.6, 32.3, listOf("Africa", "Asia"),
            "Isthmus of Suez, land joining Africa and Asia. The Suez Canal cuts through it, from the Mediterranean Sea to the Red Sea."),
        Link("Bab-el-Mandeb", 12.6, 43.35, listOf("Africa", "Asia"),
            "Bab-el-Mandeb strait, 30 kilometres of sea between Africa at Djibouti and Asia at Yemen."),
        Link("Bering Strait", 65.75, -168.9, listOf("Asia", "North America"),
            "Bering Strait, 82 kilometres of sea between Asia at Russia and North America at Alaska."),
        Link("Strait of Gibraltar", 35.95, -5.6, listOf("Europe", "Africa"),
            "Strait of Gibraltar, 14 kilometres of sea between Europe at Spain and Africa at Morocco. It joins the Atlantic Ocean to the Mediterranean Sea."),
        Link("Bosporus", 41.12, 29.06, listOf("Europe", "Asia"),
            "Bosporus strait in Istanbul, Turkey. The city stands on both Europe and Asia."),
        Link("Ural Mountains", 60.0, 59.5, listOf("Europe", "Asia"),
            "Ural Mountains, the land border between Europe and Asia, inside Russia."),
        Link("Caucasus", 42.7, 44.0, listOf("Europe", "Asia"),
            "Caucasus Mountains, between the Black Sea and the Caspian Sea, dividing Europe and Asia."),
        Link("Drake Passage", -58.5, -64.5, listOf("South America", "Antarctica"),
            "Drake Passage, about 800 kilometres of rough sea between South America and Antarctica."),
        Link("Timor and Indonesia", -8.6, 127.5, listOf("Asia", "Oceania"),
            "The islands of Indonesia and the Timor Sea, where Asia meets Oceania."),
        Link("Denmark Strait", 66.5, -26.0, listOf("North America", "Europe"),
            "Denmark Strait, sea between Greenland in North America and Iceland in Europe."),
    )

    private val BIG_DESERTS = listOf("Sahara", "Arabian Desert", "Rub' al Khali", "Gobi Desert", "Kalahari Desert",
        "Great Victoria Desert", "Great Sandy Desert", "Atacama Desert", "Thar Desert", "Taklamakan", "Karakum Desert",
        "Namib", "Syrian Desert", "Chihuahuan Desert", "Sonoran Desert", "Libyan Desert", "Nubian Desert")
    private val BIG_RANGES = listOf("Himalayas", "Andes", "Rocky Mountains", "Alps", "Ural Mountains", "Atlas Mountains",
        "Great Dividing Range", "Appalachian Mountains", "Tian Shan", "Hindu Kush", "Karakoram", "Caucasus Mountains",
        "Kunlun Mountains", "Zagros Mountains", "Ethiopian Highlands", "Drakensberg", "Transantarctic Mountains",
        "Scandinavian Mountains", "Sierra Madre Occidental", "Brooks Range")

    /** Countries that lie in two continents: shown on both continent maps. */
    val crossing = mapOf("Asia" to listOf("RUS", "EGY"), "Europe" to listOf("TUR", "KAZ", "AZE", "GEO"))

    private const val BG = "#0047E0"
    private const val SEA = "#2B7BFF"

    /** JSON string literal (own code so it also runs in plain unit tests). */
    private fun str(s: String) = buildString {
        append('"')
        for (ch in s) when (ch) {
            '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n")
            else -> if (ch < ' ') append(String.format("\\u%04x", ch.code)) else append(ch)
        }
        append('"')
    }
    private fun list(ids: Collection<String>) = ids.ifEmpty { listOf("-") }.joinToString(",") { str(it) }

    private fun oceanColor(): String =
        "[\"match\",[\"get\",\"name\"]," + oceans.entries.joinToString(",") { "${str(it.key)},\"${it.value.color}\"" } + ",\"$BG\"]"

    private fun continentMatch(): String =
        "[\"match\",[\"get\",\"continent\"]," +
            continentColors.entries.joinToString(",") { "${str(it.key)},\"${it.value}\"" } + ",\"#BDBDBD\"]"

    // 7 sharp colours; Natural Earth MAPCOLOR7 guarantees neighbours get different ones.
    private val mapColors = listOf("#FFD600", "#FF9100", "#00E676", "#00E5FF", "#E040FB", "#FF5252", "#B2FF59")
    private fun mapColorMatch(): String =
        "[\"match\",[\"get\",\"mc\"]," + mapColors.mapIndexed { i, c -> "${i + 1},\"$c\"" }.joinToString(",") + ",\"#BDBDBD\"]"

    private fun linksJson(focus: Focus): String {
        val shown = when (focus) {
            Focus.World -> links
            is Focus.Continent -> links.filter { focus.name in it.continents }
            is Focus.Country -> emptyList()
        }
        return """{"type":"FeatureCollection","features":[""" + shown.joinToString(",") {
            """{"type":"Feature","properties":{"name":${str(it.name)},"text":${str(it.text)}},"geometry":{"type":"Point","coordinates":[${it.lon},${it.lat}]}}"""
        } + "]}"
    }

    /** The country's main cities, spread out like a grid so each one is a big, easy target. */
    fun spreadCities(id: String, max: Int = 30): List<com.accessiblemap.world.City> {
        val c = WorldData.countries[id] ?: return emptyList()
        val b = com.accessiblemap.screens.countryBox(id) ?: c.bbox
        val midLat = (b[1] + b[3]) / 2
        val k = cos(Math.toRadians(midLat))
        val size = maxOf((b[2] - b[0]).coerceAtMost(60.0) * k, b[3] - b[1])
        val gap = size / 11.0
        val all = WorldData.cities.filter { it.country == id }.sortedWith(compareBy({ !it.capital }, { -it.pop }))
        val kept = ArrayList<com.accessiblemap.world.City>()
        for (city in all) {
            if (kept.size >= max) break
            val far = kept.none { o ->
                val dx = (o.lon - city.lon) * k; val dy = o.lat - city.lat
                dx * dx + dy * dy < gap * gap
            }
            if (far) kept += city
        }
        return kept
    }

    private fun citiesJson(focus: Focus): String {
        val list = if (focus is Focus.Country) spreadCities(focus.id) else emptyList()
        return """{"type":"FeatureCollection","features":[""" + list.joinToString(",") {
            """{"type":"Feature","properties":{"name":${str(it.name)},"pop":${it.pop},"capital":${if (it.capital) 1 else 0},"country":${str(it.country)},"admin1":${str(it.admin1 ?: "")}},"geometry":{"type":"Point","coordinates":[${it.lon},${it.lat}]}}"""
        } + "]}"
    }

    private const val EQUATOR = """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"name":"Equator"},"geometry":{"type":"LineString","coordinates":[[-180,0],[-90,0],[0,0],[90,0],[180,0]]}}]}"""

    /** [extraLabels] = WorldData.extraLabels(context): points for plains, straits and so on. */
    fun build(focus: Focus, extraLabels: String): String {
        val isWorld = focus == Focus.World
        val cont = (focus as? Focus.Continent)?.name
        val cid = (focus as? Focus.Country)?.id
        val members = cont?.let { (WorldData.continents[it]?.countries ?: emptyList()) + (crossing[it] ?: emptyList()) } ?: emptyList()
        val neighbours = cid?.let { WorldData.countries[it]?.neighbours } ?: emptyList()
        // on a country map only that country's own deserts, ranges and plains
        val ownRegions = cid?.let { WorldData.countries[it]?.regions?.map { r -> r.first } }
        fun mine(f: String) = if (ownRegions == null) f else """["all",$f,["match",["get","name"],[${list(ownRegions)}],true,false]]"""
        val countryPeaks = cid?.let { WorldData.countries[it]?.peaks?.take(3)?.map { p -> p.first } } ?: emptyList()

        val land = when (focus) {
            Focus.World -> """
  {"id":"islands","type":"fill","source":"countries","filter":["==",["get","continent"],"Islands"],
   "paint":{"fill-color":"#BDBDBD"}},
  {"id":"continents","type":"fill","source":"continents",
   "paint":{"fill-color":["match",["get","name"],${continentColors.entries.joinToString(",") { "${str(it.key)},\"${it.value}\"" }},"#BDBDBD"]}},
  {"id":"continent-line","type":"line","source":"continents",
   "paint":{"line-color":["match",["get","name"],"Antarctica","#80D8FF","#000000"],"line-width":2}},"""
            is Focus.Continent -> """
  {"id":"countries","type":"fill","source":"countries",
   "paint":{"fill-color":["case",["any",["==",["get","continent"],${str(focus.name)}],["match",["get","id"],[${list(crossing[focus.name] ?: emptyList())}],true,false]],${mapColorMatch()},"#3A3A3A"]}},
  {"id":"country-line","type":"line","source":"countries","paint":{"line-color":"#000000","line-width":1.6}},
  {"id":"continent-line","type":"line","source":"continents","filter":["==",["get","name"],${str(focus.name)}],
   "paint":{"line-color":"#FFFFFF","line-width":3}},"""
            is Focus.Country -> """
  {"id":"countries","type":"fill","source":"countries",
   "paint":{"fill-color":["case",["==",["get","id"],${str(focus.id)}],"#FFD600",
     ["match",["get","id"],[${list(neighbours)}],true,false],"#6E6E6E","#2E2E2E"]}},
  {"id":"country-line","type":"line","source":"countries","paint":{"line-color":"#000000","line-width":1.5}},
  {"id":"focus-line","type":"line","source":"countries","filter":["==",["get","id"],${str(focus.id)}],
   "paint":{"line-color":"#FFFFFF","line-width":5}},"""
        }

        // on the world map only the famous deserts and ranges; elsewhere all of them
        val deserts0 = if (isWorld) """["all",["==",["get","kind"],"desert"],["match",["get","name"],[${list(BIG_DESERTS)}],true,false]]""" else """["==",["get","kind"],"desert"]"""
        val ranges0 = if (isWorld) """["all",["==",["get","kind"],"mountain range"],["match",["get","name"],[${list(BIG_RANGES)}],true,false]]""" else """["==",["get","kind"],"mountain range"]"""
        // Natural Earth wrongly marks the farmland of "Punjab" as a desert
        val deserts = mine("""["all",$deserts0,["!=",["get","name"],"Punjab"]]""")
        val ranges = mine(ranges0)
        val plainF = mine("""["match",["get","kind"],["plain","basin","lowland","delta","valley"],true,false]""")
        val plateauF = mine("""["==",["get","kind"],"plateau"]""")
        val riverFilter = when {
            isWorld -> """["<=",["get","rank"],3]"""
            cont != null -> """["<=",["get","rank"],4]"""
            else -> """["match",["get","name"],[${list(WorldData.countries[cid]?.rivers ?: emptyList())}],true,false]"""
        }
        val riverW = if (cid != null) "0,4,4,7,7,11" else "0,3,3,5,6,8"
        val regionsExtra = if (isWorld) "" else """
  {"id":"plateaus","type":"fill","source":"regions","filter":$plateauF,
   "paint":{"fill-color":"#BCAAA4","fill-opacity":${if (cont != null) 0.3 else 0.6}}},
  {"id":"plains","type":"fill","source":"regions","filter":$plainF,
   "paint":{"fill-color":"#76FF03","fill-opacity":${if (cont != null) 0.3 else 0.45}}},
  {"id":"plains-edge","type":"line","source":"regions","filter":$plainF,
   "paint":{"line-color":"#33691E","line-width":1.2,"line-dasharray":[2,2]}},"""

        val cityLayers = if (cid == null) "" else """
  {"id":"cities","type":"circle","source":"ucities",
   "paint":{"circle-radius":["interpolate",["linear"],["zoom"],2,["case",["==",["get","capital"],1],16,13],6,["case",["==",["get","capital"],1],23,19],9,["case",["==",["get","capital"],1],30,25]],
     "circle-color":["case",["==",["get","capital"],1],"#FF1744","#000000"],
     "circle-stroke-color":"#FFFFFF","circle-stroke-width":4}},
  {"id":"peaks","type":"circle","source":"peaks","filter":["match",["get","name"],[${list(countryPeaks)}],true,false],
   "paint":{"circle-radius":12,"circle-color":"#FFFFFF","circle-stroke-color":"#4E342E","circle-stroke-width":4}},"""

        val links = if (cid != null) "" else """
  {"id":"links-halo","type":"circle","source":"links","paint":{"circle-radius":21,"circle-color":"#000000","circle-opacity":0.6}},
  {"id":"links","type":"circle","source":"links",
   "paint":{"circle-radius":15,"circle-color":"#FFEA00","circle-stroke-color":"#000000","circle-stroke-width":4}},"""

        val equator = if (!isWorld) "" else """
  {"id":"equator","type":"line","source":"equator",
   "paint":{"line-color":"#FFFFFF","line-width":2,"line-dasharray":[4,3],"line-opacity":0.8}},"""

        val flagLayer = if (cont == null) "" else """
  {"id":"label-country","type":"symbol","source":"labels",
   "filter":["all",["==",["get","kind"],"country"],["match",["get","name"],[${list(members.mapNotNull { WorldData.countries[it]?.name })}],true,false]],
   "layout":{"icon-image":["concat","flag-",["get","name"]],
     "icon-size":["interpolate",["linear"],["zoom"],1,0.8,3,1.1,5,1.4],
     "text-field":["get","name"],"text-font":["Noto Sans Bold"],
     "text-size":["interpolate",["linear"],["zoom"],1,13,3,16,5,19],"text-max-width":7,
     "text-anchor":"top","text-offset":[0,1.1],"symbol-sort-key":["get","rank"]},
   "paint":{"text-color":"#000000","text-halo-color":"#FFFFFF","text-halo-width":2.5}},"""

        val countryLabels = if (cid == null) "" else """
  {"id":"label-country","type":"symbol","source":"labels",
   "filter":["all",["==",["get","kind"],"country"],["match",["get","name"],[${list(neighbours.mapNotNull { WorldData.countries[it]?.name })}],true,false]],
   "layout":{"icon-image":["concat","flag-",["get","name"]],
     "icon-size":["interpolate",["linear"],["zoom"],2,0.8,5,1.1,8,1.4],
     "text-field":["get","name"],"text-font":["Noto Sans Bold"],"text-size":17,"text-max-width":7,
     "text-anchor":"top","text-offset":[0,1.3]},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#000000","text-halo-width":3}},
  {"id":"label-peak","type":"symbol","source":"peaks","filter":["match",["get","name"],[${list(countryPeaks)}],true,false],
   "layout":{"text-field":["get","name"],"text-font":["Noto Sans Italic"],"text-size":15,
     "text-anchor":"top","text-offset":[0,1.1],"text-optional":true},
   "paint":{"text-color":"#000000","text-halo-color":"#FFFFFF","text-halo-width":2.5}},
  {"id":"label-city","type":"symbol","source":"ucities",
   "layout":{"text-field":["get","name"],"text-font":["Noto Sans Bold"],"text-size":["interpolate",["linear"],["zoom"],3,17,7,23],
     "text-variable-anchor":["top","bottom","right","left"],"text-radial-offset":1.5,"text-justify":"auto",
     "symbol-sort-key":["case",["==",["get","capital"],1],-1000000000,["-",0,["get","pop"]]]},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#000000","text-halo-width":3}},"""

        return """
{
 "version":8,
 "name":"Understand the world",
 "glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
 "sources":{
   "countries":{"type":"geojson","data":"asset://world/countries.geojson"},
   "continents":{"type":"geojson","data":"asset://world/continents.geojson"},
   "marine":{"type":"geojson","data":"asset://world/marine.geojson"},
   "regions":{"type":"geojson","data":"asset://world/regions.geojson"},
   "rivers":{"type":"geojson","data":"asset://world/rivers.geojson"},
   "lakes":{"type":"geojson","data":"asset://world/lakes.geojson"},
   "peaks":{"type":"geojson","data":"asset://world/peaks.geojson"},
   "labels":{"type":"geojson","data":"asset://world/labels.geojson"},
   "extra":{"type":"geojson","data":$extraLabels},
   "links":{"type":"geojson","data":${linksJson(focus)}},
   "ucities":{"type":"geojson","data":${citiesJson(focus)}},
   "equator":{"type":"geojson","data":$EQUATOR}
 },
 "layers":[
  {"id":"bg","type":"background","paint":{"background-color":"$BG"}},
  {"id":"marine","type":"fill","source":"marine",
   "paint":{"fill-color":["case",["==",["get","kind"],"ocean"],${oceanColor()},"$SEA"]}},
  {"id":"ocean-line","type":"line","source":"marine","filter":["==",["get","kind"],"ocean"],
   "paint":{"line-color":"#FFFFFF","line-width":1.5,"line-opacity":0.7,"line-dasharray":[3,3]}},
  {"id":"straits","type":"fill","source":"marine","filter":["match",["get","kind"],["strait","channel"],true,false],
   "paint":{"fill-color":"#00E5FF","fill-opacity":${if (isWorld) 0 else 0.9}}},$equator
  $land
  {"id":"deserts","type":"fill","source":"regions","filter":$deserts,
   "paint":{"fill-color":"#E6B85C","fill-opacity":${if (cont != null) 0.55 else 0.95}}},
  {"id":"deserts-edge","type":"line","source":"regions","filter":$deserts,
   "paint":{"line-color":"#5D4037","line-width":1.2}},
  {"id":"ranges","type":"fill","source":"regions","filter":$ranges,
   "paint":{"fill-color":"#6D4C41","fill-opacity":${if (cont != null) 0.6 else 0.9}}},
  {"id":"ranges-edge","type":"line","source":"regions","filter":$ranges,
   "paint":{"line-color":"#FFFFFF","line-width":1.2}},$regionsExtra
  {"id":"lakes","type":"fill","source":"lakes","paint":{"fill-color":"#40C4FF"}},
  {"id":"rivers-case","type":"line","source":"rivers","filter":$riverFilter,
   "layout":{"line-cap":"round","line-join":"round"},
   "paint":{"line-color":"#000000","line-width":["interpolate",["linear"],["zoom"],${riverW.split(",").chunked(2).joinToString(",") { "${it[0]},${it[1].toDouble() + 3}" }}]}},
  {"id":"rivers","type":"line","source":"rivers","filter":$riverFilter,
   "layout":{"line-cap":"round","line-join":"round"},
   "paint":{"line-color":"#40C4FF","line-width":["interpolate",["linear"],["zoom"],$riverW]}},
  $links
  {"id":"label-sea","type":"symbol","source":"labels","minzoom":${if (isWorld) 2.5 else 1.5},"filter":["==",["get","kind"],"sea"],
   "layout":{"text-field":["get","name"],"text-font":["Noto Sans Italic"],"text-size":15,"text-max-width":7},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#002080","text-halo-width":2}},
  {"id":"label-strait","type":"symbol","source":"extra","minzoom":${if (isWorld) 30 else 1.5},
   "filter":["match",["get","kind"],["strait","channel"],true,false],
   "layout":{"text-field":["get","name"],"text-font":["Noto Sans Bold"],"text-size":15,"text-max-width":7},
   "paint":{"text-color":"#000000","text-halo-color":"#00E5FF","text-halo-width":2.5}},
  {"id":"label-region","type":"symbol","source":"labels","filter":["all",${if (ownRegions != null) "[\"match\",[\"get\",\"name\"],[${list(ownRegions)}],true,false]," else ""}["match",["get","kind"],["desert","mountain range"${if (isWorld) "" else ",\"plateau\""}],true,false]${if (isWorld) ",[\"match\",[\"get\",\"name\"],[${list(BIG_DESERTS + BIG_RANGES)}],true,false]" else ""}],
   "layout":{"text-field":["get","name"],"text-font":["Noto Sans Italic"],"text-size":${if (cid != null) 17 else 15},"text-max-width":7},
   "paint":{"text-color":"#000000","text-halo-color":"#FFFFFF","text-halo-width":2}},
  {"id":"label-plain","type":"symbol","source":"extra","minzoom":${if (isWorld) 30 else 1.5},
   "filter":$plainF,
   "layout":{"text-field":["get","name"],"text-font":["Noto Sans Italic"],"text-size":${if (cid != null) 17 else 15},"text-max-width":7},
   "paint":{"text-color":"#1B5E20","text-halo-color":"#FFFFFF","text-halo-width":2}},
  {"id":"label-equator","type":"symbol","source":"equator","layout":{"visibility":"${if (isWorld) "visible" else "none"}",
     "symbol-placement":"line","text-field":"EQUATOR","text-font":["Noto Sans Bold"],"text-size":15,"symbol-spacing":250,"text-letter-spacing":0.3},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#000000","text-halo-width":2}},
  $cityLayers
  $flagLayer
  $countryLabels
  {"id":"label-link","type":"symbol","source":"links","minzoom":${if (isWorld) 1.2 else 0},
   "layout":{"text-field":["get","name"],"text-font":["Noto Sans Bold"],"text-size":15,
     "text-anchor":"top","text-offset":[0,1.5],"text-max-width":8,"text-optional":true},
   "paint":{"text-color":"#FFEA00","text-halo-color":"#000000","text-halo-width":2.5}},
  {"id":"label-continent","type":"symbol","source":"labels",
   "filter":["all",["==",["get","kind"],"continent"]${if (cont != null) ",[\"!=\",[\"get\",\"name\"],${str(cont.uppercase())}]" else ""}],
   "layout":{"text-field":["get","name"],"text-font":["Noto Sans Bold"],"text-size":${if (isWorld) 25 else 18},"text-letter-spacing":0.15,
     "visibility":"${if (cid == null) "visible" else "none"}"},
   "paint":{"text-color":"${if (isWorld) "#000000" else "#BDBDBD"}","text-halo-color":"${if (isWorld) "#FFFFFF" else "#000000"}","text-halo-width":3}},
  {"id":"label-ocean","type":"symbol","source":"labels","filter":["==",["get","kind"],"ocean"],
   "layout":{"text-field":["upcase",["get","name"]],"text-font":["Noto Sans Bold"],
     "text-size":["interpolate",["linear"],["zoom"],0,19,2,25,4,30],"text-letter-spacing":0.12,"text-allow-overlap":true,"text-max-width":6},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#001A66","text-halo-width":3}}
 ]
}
"""
    }

    fun groups(focus: Focus): List<QueryGroup> = when (focus) {
        Focus.World -> listOf(
            QueryGroup("link", listOf("links"), 28f),
            QueryGroup("river", listOf("rivers"), 10f),
            QueryGroup("region", listOf("deserts", "ranges"), 0f),
            QueryGroup("continent", listOf("continents"), 0f),
            QueryGroup("country", listOf("islands"), 0f),
            QueryGroup("equator", listOf("equator"), 6f),
            QueryGroup("marine", listOf("marine"), 0f),
        )
        else -> listOf(
            QueryGroup("link", listOf("links"), 28f),
            QueryGroup("city", listOf("cities"), 28f),
            QueryGroup("peak", listOf("peaks"), 18f),
            QueryGroup("river", listOf("rivers"), 10f),
            QueryGroup("lake", listOf("lakes"), 0f),
            QueryGroup("region", listOf("deserts", "ranges", "plateaus", "plains"), 0f),
            QueryGroup("country", listOf("countries"), 0f),
            QueryGroup("marine", listOf("marine"), 0f),
        )
    }

    /** Spoken text for an ocean: size, rank, and (on a continent map) which of its countries touch it. */
    fun oceanText(name: String, continent: String? = null, long: Boolean = false): String {
        val f = oceans[name] ?: return "$name, ocean"
        val base = "$name, ${f.text}"
        if (continent == null && !long) return base
        val touching = WorldData.countries.values
            .filter { name in it.seas && (continent == null || it.continent == continent) }
            .map { it.name }.sorted()
        return if (touching.isEmpty()) base
        else if (continent != null) "$base. Coast of ${touching.take(8).joinToString(", ")}${if (touching.size > 8) " and ${touching.size - 8} more" else ""}"
        else "$base, ${f.size}"
    }

    fun describer(focus: Focus): Describer = { hits ->
        val country = hits["country"]
        val cid = country?.str("id")
        val cname = country?.str("name")
        val inCountry = if (cname != null && focus !is Focus.World) ", in $cname" else ""
        val contName = (focus as? Focus.Continent)?.name

        fun countryText(): String {
            val cont = country?.str("continent") ?: ""
            val info = WorldData.countries[cid]
            return when (focus) {
                is Focus.Continent ->
                    if (cont == focus.name) "$cname${info?.capital?.let { ", capital $it" } ?: ""}"
                    else if (cid in (crossing[focus.name] ?: emptyList())) "$cname, partly in ${focus.name} and partly in $cont"
                    else "$cname, outside ${focus.name}, in $cont"
                is Focus.Country -> when {
                    cid == focus.id -> "$cname"
                    WorldData.countries[focus.id]?.neighbours?.contains(cid) == true -> "$cname, neighbour country"
                    else -> "$cname, $cont"
                }
                Focus.World -> "$cname, island"
            }
        }

        val link = hits["link"]
        val city = hits["city"]
        val peak = hits["peak"]
        val river = hits["river"]
        val lake = hits["lake"]
        val region = hits["region"]
        val marine = hits["marine"]
        val continent = hits["continent"]
        when {
            link != null -> Spoken("link:${link.str("name")}", link.str("text") ?: "", Earcon.POINT)
            city != null -> {
                val n = city.str("name")
                val pop = city.num("pop")?.toLong() ?: 0
                val cap = city.num("capital")?.toInt() == 1
                val adm = city.str("admin1")?.takeIf { it.isNotBlank() && it != n }
                val what = if (cap) "capital city" else "city"
                Spoken("city:$n", "$n, $what${adm?.let { ", $it" } ?: ""}, ${Geo.formatPopulation(pop)}", Earcon.POINT)
            }
            peak != null -> {
                val n = peak.str("name")
                val e = peak.num("elev")?.toInt() ?: 0
                Spoken("peak:$n", "$n, mountain peak, $e metres high", Earcon.POINT)
            }
            river != null -> {
                val n = river.str("name")
                val k = river.str("kind")?.takeIf { it.isNotBlank() && it != "river" && !it.contains("centerline") } ?: "river"
                Spoken("river:$n:$cname", "$n, $k$inCountry", Earcon.WAY)
            }
            lake != null -> Spoken("lake:${lake.str("name")}", "${lake.str("name")}, lake$inCountry", Earcon.AREA)
            region != null -> {
                val n = region.str("name")
                Spoken("region:$n:$cname", "$n, ${region.str("kind")}$inCountry", Earcon.AREA)
            }
            hits["equator"] != null && marine != null ->
                Spoken("equator", "Equator, the middle line round the Earth", Earcon.WAY)
            continent != null -> {
                val n = continent.str("name") ?: ""
                Spoken("continent:$n", "$n, ${continentFacts[n] ?: "continent"}", Earcon.AREA)
            }
            country != null -> Spoken("country:$cid", countryText(), Earcon.AREA)
            hits["equator"] != null -> Spoken("equator", "Equator, the middle line round the Earth", Earcon.WAY)
            marine != null -> {
                val n = marine.str("name") ?: ""
                val kind = marine.str("kind") ?: "sea"
                if (kind == "ocean") Spoken("marine:$n", oceanText(n, contName), Earcon.AREA)
                else Spoken("marine:$n", "$n, $kind", Earcon.AREA)
            }
            else -> Spoken("ocean", "Open ocean", Earcon.NONE)
        }
    }
}
