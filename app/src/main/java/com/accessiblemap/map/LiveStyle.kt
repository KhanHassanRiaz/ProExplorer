package com.accessiblemap.map

import com.accessiblemap.audio.Earcon
import com.accessiblemap.net.Overture
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.geojson.Feature

/**
 * High-contrast street map built on OpenStreetMap vector tiles from OpenFreeMap
 * (OpenMapTiles schema, rebuilt from OSM about weekly, no API key).
 *
 * Two looks:
 *  - full (Live Map): every road, house, shop. Small lanes only appear when zoomed in
 *    close, so the main roads never drown in a web of thin lines.
 *  - simple (a city from Explore the World): only main roads, railways, rivers, parks,
 *    area names and big landmarks, drawn extra thick.
 */
object LiveStyle {

    private const val NAME_EN = """["coalesce",["get","name:en"],["get","name:latin"],["get","name"]]"""
    private const val NAME_UR = """["coalesce",["get","name:ur"],["get","name"],["get","name:en"]]"""

    /** POI classes kept on the simple city map: places a visitor would orient by. */
    val LANDMARK_CLASSES = listOf(
        "attraction", "museum", "castle", "monument", "hospital", "college", "university", "stadium",
        "railway", "bus", "airport", "zoo", "theatre", "town_hall", "library", "art_gallery", "park",
    )

    private fun widths(stops: List<Pair<Double, Double>>, extra: (Double) -> Double = { 0.0 }) =
        stops.joinToString(",") { (z, w) -> "$z,${"%.1f".format(java.util.Locale.US, w + extra(z))}" }

    /**
     * Road = thick black edge strip + bright centre line.
     * [stops] = (zoom, width) pairs; [minzoom] hides small lanes when zoomed out.
     */
    private fun roadLayer(
        id: String, classes: String, color: String, stops: List<Pair<Double, Double>>,
        minzoom: Double = 0.0, dash: Boolean = false,
    ): String {
        val casing = widths(stops) { z -> if (z <= 12) 3.0 else if (z <= 15) 6.0 else 12.0 }
        val core = widths(stops)
        val filter = """["match",["get","class"],[$classes],true,false]"""
        return """
    {"id":"$id-case","type":"line","source":"omt","source-layer":"transportation","minzoom":$minzoom,"filter":$filter,
     "layout":{"line-cap":"round","line-join":"round"},
     "paint":{"line-color":"#000000","line-width":["interpolate",["exponential",1.4],["zoom"],$casing]}},
    {"id":"$id","type":"line","source":"omt","source-layer":"transportation","minzoom":$minzoom,"filter":$filter,
     "layout":{"line-cap":"round","line-join":"round"},
     "paint":{"line-color":"$color","line-width":["interpolate",["exponential",1.4],["zoom"],$core]${if (dash) ""","line-dasharray":[2,1]""" else ""}}}"""
    }

    private fun roads(simple: Boolean): String {
        // widths in screen dp at zoom 10 / 12 / 15 / 18
        val k = if (simple) 1.5 else 1.0
        fun s(vararg p: Double) = listOf(10.0 to p[0] * k, 12.0 to p[1] * k, 15.0 to p[2], 18.0 to p[3])
        val major = listOf(
            roadLayer("road-tertiary", "\"tertiary\"", "#FFFFFF", s(1.0, 3.5, 14.0, 42.0), minzoom = if (simple) 11.0 else 12.0),
            roadLayer("road-secondary", "\"secondary\"", "#FFF59D", s(1.5, 4.5, 16.0, 46.0)),
            roadLayer("road-primary", "\"primary\"", "#FFD600", s(2.0, 5.5, 18.0, 52.0)),
            roadLayer("road-motorway", "\"motorway\",\"trunk\"", "#FF6D00", s(2.5, 6.5, 20.0, 56.0)),
        )
        if (simple) return major.joinToString(",")
        val minor = listOf(
            roadLayer("road-path", "\"path\",\"track\"", "#00E5FF", listOf(16.0 to 3.0, 18.0 to 10.0), minzoom = 16.0, dash = true),
            roadLayer("road-service", "\"service\"", "#B0B0B0", listOf(15.0 to 4.0, 18.0 to 22.0), minzoom = 15.0),
            roadLayer("road-minor", "\"minor\"", "#E0E0E0", listOf(14.0 to 5.0, 15.0 to 11.0, 18.0 to 36.0), minzoom = 14.0),
        )
        return (minor + major).joinToString(",")
    }

    /**
     * [googleTiles] = tile URL while Google Maps is on: Google's picture is drawn under the open
     * map, whose roads stay (made invisible by [hideOpenMap]) so touch and Lock keep working, and
     * the place dots come from Google ("gpoi" source).
     */
    fun json(
        urdu: Boolean, simple: Boolean = false, googleTiles: String? = null,
        /** Overture release for extra shops and banks; not used while Google's map is on. */
        overtureRelease: String? = null,
    ): String {
        val NAME = if (urdu) NAME_UR else NAME_EN
        val poiFilter = if (simple)
            """"filter":["match",["get","class"],[${LANDMARK_CLASSES.joinToString(",") { "\"$it\"" }}],true,false],"""
        else ""
        val poiMin = if (simple) 12 else 14
        val detail = if (simple) "" else """
  {"id":"landuse","type":"fill","source":"omt","source-layer":"landuse",
   "paint":{"fill-color":["match",["get","class"],
     "residential","#1C1914","commercial","#2E1038","retail","#3A1040","industrial","#2B2908",
     "hospital","#4A0A14","school","#10184A","university","#10184A","college","#10184A",
     "cemetery","#1E301E","stadium","#0E3A2A","pitch","#0E3A2A","military","#3A2A0A","#121212"]}},"""
        val buildings = if (simple) "" else """
  {"id":"building-shadow","type":"fill","source":"omt","source-layer":"building","minzoom":15,
   "paint":{"fill-color":"#000000","fill-translate":[3,3]}},
  {"id":"building","type":"fill","source":"omt","source-layer":"building","minzoom":15,
   "paint":{"fill-color":["interpolate",["linear"],["coalesce",["get","render_height"],6],0,"#7A8796",30,"#9FB3C8",100,"#C9D8E8"]}},
  {"id":"building-edge","type":"line","source":"omt","source-layer":"building","minzoom":15.5,
   "paint":{"line-color":"#FFFFFF","line-width":["interpolate",["linear"],["zoom"],15.5,0.6,18,1.6]}},"""
        val housenumbers = if (simple) "" else """
  {"id":"housenumber","type":"symbol","source":"omt","source-layer":"housenumber","minzoom":17,
   "layout":{"text-field":["get","housenumber"],"text-font":["Noto Sans Bold"],"text-size":15},
   "paint":{"text-color":"#000000","text-halo-color":"#FFFFFF","text-halo-width":2}},"""
        val roadNameClasses = if (simple) """"filter":["match",["get","class"],["motorway","trunk","primary","secondary","tertiary","rail"],true,false],""" else ""
        val googleSources = if (googleTiles == null) "" else """,
   "gmap":{"type":"raster","tiles":["$googleTiles"],"tileSize":256,"maxzoom":21,"attribution":"Google Maps"},
   "gpoi":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}"""
        val googleLayer = if (googleTiles == null) "" else """
  {"id":"gmap","type":"raster","source":"gmap"},"""
        val overture = overtureRelease?.takeIf { googleTiles == null && !simple }
        val overtureSource = if (overture == null) "" else """,
   "overture":{"type":"vector","url":"${Overture.tiles(overture)}",
          "attribution":"© Overture Maps Foundation"}"""
        val overtureFilter = """["all",[">=",["get","confidence"],${Overture.MIN_CONFIDENCE}],["!=",["coalesce",["get","operating_status"],"open"],"permanently_closed"]]"""
        val overtureLayers = if (overture == null) "" else """
  {"id":"ov-dot","type":"circle","source":"overture","source-layer":"place","minzoom":14.5,"filter":$overtureFilter,
   "paint":{
     "circle-radius":["interpolate",["linear"],["zoom"],15,7,16,11,18,17],
     "circle-stroke-color":"#FFFFFF","circle-stroke-width":2,
     "circle-color":["match",["get","basic_category"],
       ["restaurant","casual_eatery","fast_food_restaurant","cafe","coffee_shop"],"#FF9100",
       ["hotel"],"#00E5FF",
       ["bank_or_credit_union","financial_service","government_office"],"#FFD600",
       ["college_university","place_of_learning","education"],"#7C4DFF",
       ["fashion_and_apparel_store","electronics_store","shopping_mall","shopping"],"#FF40FF",
       "#BDBDBD"]}},
  {"id":"ov-label","type":"symbol","source":"overture","source-layer":"place","minzoom":17,"filter":$overtureFilter,
   "layout":{"text-field":["get","@name"],"text-font":["Noto Sans Bold"],"text-size":16,
     "text-offset":[0,1.2],"text-anchor":"top","text-max-width":8},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#000000","text-halo-width":3}},"""
        val poiSource = if (googleTiles == null) """"source":"omt","source-layer":"poi","minzoom":$poiMin,$poiFilter"""
            else """"source":"gpoi","minzoom":$poiMin,"""
        return """
{
 "version":8,
 "name":"Accessible high contrast",
 "glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
 "sources":{
   "omt":{"type":"vector","url":"https://tiles.openfreemap.org/planet",
          "attribution":"© OpenStreetMap contributors, OpenFreeMap"},
   "me":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
   "route":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
   "target":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}$googleSources$overtureSource
 },
 "layers":[
  {"id":"bg","type":"background","paint":{"background-color":"#000000"}},$googleLayer$detail
  {"id":"landcover-green","type":"fill","source":"omt","source-layer":"landcover",
   "filter":["match",["get","class"],["grass","wood","farmland","wetland","sand","ice","rock"],true,false],
   "paint":{"fill-color":["match",["get","class"],"grass","#00802F","wood","#006B26","farmland","#2D4A00",
     "wetland","#00575A","sand","#8A6A1A","ice","#D0F0FF","rock","#555555","#004020"]}},
  {"id":"park","type":"fill","source":"omt","source-layer":"park","paint":{"fill-color":"#00A040"}},
  {"id":"park-edge","type":"line","source":"omt","source-layer":"park",
   "paint":{"line-color":"#00FF66","line-width":["interpolate",["linear"],["zoom"],12,1.5,18,4]}},
  {"id":"water","type":"fill","source":"omt","source-layer":"water","paint":{"fill-color":"#0050FF"}},
  {"id":"water-edge","type":"line","source":"omt","source-layer":"water",
   "paint":{"line-color":"#7FBFFF","line-width":["interpolate",["linear"],["zoom"],12,1.5,18,4]}},
  {"id":"waterway","type":"line","source":"omt","source-layer":"waterway",
   ${if (simple) """"filter":["match",["get","class"],["river","canal"],true,false],""" else ""}
   "paint":{"line-color":"#2E8BFF","line-width":["interpolate",["linear"],["zoom"],10,3,14,7,18,14]}},
  {"id":"aeroway","type":"line","source":"omt","source-layer":"aeroway",
   "paint":{"line-color":"#BDBDBD","line-width":["interpolate",["linear"],["zoom"],10,2,16,24]}},$buildings
  ${roads(simple)},
  {"id":"rail","type":"line","source":"omt","source-layer":"transportation",
   "filter":["match",["get","class"],["rail","transit"],true,false],
   "paint":{"line-color":"#FF40FF","line-width":["interpolate",["linear"],["zoom"],10,2.5,14,4,18,7],"line-dasharray":[3,2]}},
  {"id":"q-roadname","type":"line","source":"omt","source-layer":"transportation_name",$roadNameClasses
   "paint":{"line-color":"#000000","line-opacity":0.01,"line-width":["interpolate",["exponential",1.4],["zoom"],10,12,12,16,15,26,18,60]}},
  {"id":"boundary","type":"line","source":"omt","source-layer":"boundary",
   "filter":["all",["<=",["get","admin_level"],4],["!=",["get","maritime"],1]],
   "paint":{"line-color":["case",["<=",["get","admin_level"],2],"#FFFFFF","#9E9E9E"],
     "line-width":["case",["<=",["get","admin_level"],2],3,1.2]}},
  {"id":"route-case","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},
   "paint":{"line-color":"#FFFFFF","line-width":20}},
  {"id":"route","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},
   "paint":{"line-color":"#FF40FF","line-width":12}},
$overtureLayers
  {"id":"poi-dot","type":"circle",$poiSource
   "paint":{
     "circle-radius":["interpolate",["linear"],["zoom"],12,9,14,10,16,15,18,21],
     "circle-stroke-color":"#FFFFFF","circle-stroke-width":3,
     "circle-color":["match",["get","class"],
       ["restaurant","fast_food","cafe","bar","beer","ice_cream","bakery"],"#FF9100",
       ["lodging"],"#00E5FF",
       ["shop","grocery","clothing_store","convenience","supermarket","mall","jewelry","hardware","furniture","electronics","books","gift","alcohol_shop"],"#FF40FF",
       ["hospital","pharmacy","doctors","dentist"],"#FF1744",
       ["school","college","university","kindergarten","library"],"#7C4DFF",
       ["place_of_worship"],"#FFFFFF",
       ["bus","railway","airport","fuel","parking","car","bicycle"],"#00B0FF",
       ["park","garden","playground","pitch","stadium","sports_centre","swimming","zoo"],"#00E676",
       ["bank","atm","post","town_hall","police","fire_station"],"#FFD600",
       ["attraction","museum","castle","monument","theatre","art_gallery"],"#FF6D00",
       "#BDBDBD"]}},$housenumbers
  {"id":"road-label","type":"symbol","source":"omt","source-layer":"transportation_name","minzoom":12,$roadNameClasses
   "layout":{"symbol-placement":"line","text-field":$NAME,"text-font":["Noto Sans Bold"],
     "text-size":["interpolate",["linear"],["zoom"],12,14,15,18,18,24]},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#000000","text-halo-width":3}},
  {"id":"water-label","type":"symbol","source":"omt","source-layer":"water_name",
   "layout":{"text-field":$NAME,"text-font":["Noto Sans Bold"],"text-size":17},
   "paint":{"text-color":"#9FD3FF","text-halo-color":"#000000","text-halo-width":3}},
  {"id":"poi-label","type":"symbol","source":"omt","source-layer":"poi","minzoom":${if (simple) 12 else 15},$poiFilter
   "layout":{"text-field":$NAME,"text-font":["Noto Sans Bold"],"text-size":18,
     "text-offset":[0,1.3],"text-anchor":"top","text-max-width":8},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#000000","text-halo-width":3}},
  {"id":"q-place","type":"circle","source":"omt","source-layer":"place",
   "filter":["match",["get","class"],["city","town","village","hamlet","suburb","quarter","neighbourhood","borough"],true,false],
   "paint":{"circle-radius":2,"circle-color":"#000000","circle-opacity":0.01}},
  {"id":"place-label","type":"symbol","source":"omt","source-layer":"place",
   "layout":{"text-field":$NAME,"text-font":["Noto Sans Bold"],
     "text-transform":["match",["get","class"],["suburb","neighbourhood","quarter"],"uppercase","none"],
     "text-size":["match",["get","class"],"continent",28,"country",24,"state",19,"city",26,"town",22,["suburb","quarter"],19,"village",17,16]},
   "paint":{"text-color":["match",["get","class"],["suburb","neighbourhood","quarter"],"#00E5FF",["country","continent"],"#FFD600","#FFFFFF"],
     "text-halo-color":"#000000","text-halo-width":3}},
  {"id":"target-halo","type":"circle","source":"target","paint":{"circle-radius":22,"circle-color":"#FFFFFF"}},
  {"id":"target","type":"circle","source":"target",
   "paint":{"circle-radius":16,"circle-color":"#FF1744","circle-stroke-color":"#000000","circle-stroke-width":3}},
  {"id":"me-halo","type":"circle","source":"me","paint":{"circle-radius":20,"circle-color":"#FFFFFF"}},
  {"id":"me","type":"circle","source":"me",
   "paint":{"circle-radius":14,"circle-color":"#00E5FF","circle-stroke-color":"#000000","circle-stroke-width":3}}
 ]
}
"""
    }

    /** Google mode: keep the open map's shapes for touch, but don't draw them over Google's. */
    fun hideOpenMap(style: Style) {
        for (l in style.layers) {
            when {
                l is FillLayer && l.sourceId == "omt" -> l.setProperties(PropertyFactory.fillOpacity(0.01f))
                l is LineLayer && l.sourceId == "omt" -> l.setProperties(PropertyFactory.lineOpacity(0.01f))
                l is CircleLayer && l.sourceId == "omt" -> l.setProperties(PropertyFactory.circleOpacity(0.01f))
                l is SymbolLayer && l.sourceId == "omt" -> l.setProperties(PropertyFactory.textOpacity(0.01f))
            }
        }
    }

    fun groups(simple: Boolean): List<QueryGroup> = listOfNotNull(
        QueryGroup("me", listOf("me"), 14f),
        QueryGroup("target", listOf("target"), 16f),
        QueryGroup("route", listOf("route-case"), 4f),
        QueryGroup("poi", listOf("poi-dot", "ov-dot"), 20f),
        QueryGroup("roadname", listOf("q-roadname"), 6f),
        QueryGroup("road", if (simple) listOf("road-motorway", "road-primary", "road-secondary", "road-tertiary", "rail")
            else listOf("road-motorway", "road-primary", "road-secondary", "road-tertiary",
                "road-minor", "road-service", "road-path", "rail"), 6f),
        QueryGroup("place", listOf("place-label"), 22f),
        QueryGroup("water", listOf("waterway", "water"), 3f),
        QueryGroup("nearroad", listOf("q-roadname"), 70f, namedOnly = true),
        QueryGroup("nearpoi", listOf("poi-dot", "ov-dot"), 60f, namedOnly = true),
        QueryGroup("nearwater", listOf("waterway"), 60f, namedOnly = true),
        QueryGroup("area", listOf("q-place"), 260f, namedOnly = true),
        QueryGroup("park", listOf("park", "landcover-green"), 0f),
        if (simple) null else QueryGroup("building", listOf("building"), 0f),
        if (simple) null else QueryGroup("landuse", listOf("landuse"), 0f),
    )

    private fun words(s: String?) = s?.replace('_', ' ')

    fun roadKind(cls: String?): String = when (cls) {
        "motorway" -> "motorway"
        "trunk" -> "highway"
        "primary" -> "main road"
        "secondary" -> "secondary road"
        "tertiary" -> "road"
        "minor" -> "street"
        "service" -> "service lane"
        "path" -> "footpath"
        "track" -> "track"
        "rail" -> "railway line"
        "transit" -> "metro or tram line"
        null -> "road"
        else -> words(cls) ?: "road"
    }

    /**
     * What to say under the finger. Unnamed roads and canals are explained by the nearest named
     * road ("unnamed street, off Ferozepur Road"); moving into another neighbourhood, town or city
     * is announced first ("Now in Gulberg.").
     */
    fun describer(): Describer {
        var lastArea: String? = null
        return describe@{ hits ->
            val base = baseText(hits) ?: return@describe null
            val area = hits["area"]?.let { a -> a.name()?.let { n -> "$n${words(a.str("class"))?.let { ", $it" } ?: ""}" } }
            if (area != null && area != lastArea) {
                val first = lastArea == null
                lastArea = area
                if (!first) return@describe Spoken("${base.key}|$area", "Now in $area. ${base.text}", base.earcon)
            }
            base
        }
    }

    private fun near(hits: Map<String, Feature>, own: String?): String? =
        hits["nearroad"]?.let { r -> r.name()?.takeIf { it != own } }

    private fun baseText(hits: Map<String, Feature>): Spoken? {
        val poi = hits["poi"]
        val roadName = hits["roadname"]
        val road = hits["road"]
        return when {
            hits.containsKey("me") -> Spoken("me", "You are here", Earcon.POINT)
            hits.containsKey("target") -> Spoken("target", "Your destination", Earcon.POINT)
            hits["mark"] != null -> {
                val m = hits["mark"]!!
                val n = m.str("name") ?: ""
                Spoken("mark:$n", "$n, ${m.str("what") ?: "landmark"}", Earcon.POINT)
            }
            poi != null -> {
                val n = poi.name()
                val kind = poi.placeKind()
                val on = if (n == null) near(hits, null)?.let { ", near $it" } ?: "" else ""
                Spoken("poi:${n}:$kind", if (n != null) "$n, $kind" else "$kind$on", Earcon.POINT)
            }
            roadName != null -> {
                val n = roadName.name() ?: roadName.str("ref") ?: "unnamed"
                val kind = roadKind(roadName.str("class"))
                val onRoute = if (hits.containsKey("route")) ", on your route" else ""
                Spoken("road:$n$onRoute", "$n, $kind$onRoute", Earcon.WAY)
            }
            hits.containsKey("route") -> Spoken("route", "Your route", Earcon.WAY)
            road != null -> {
                val kind = roadKind(road.str("class"))
                val off = near(hits, null)
                // most lanes here have no name anywhere: a shop beside it says which one this is
                val beside = hits["nearpoi"]?.name()
                val text = "$kind without a name" + (off?.let { ", off $it" } ?: "") + (beside?.let { ", near $it" } ?: "")
                Spoken("road-unnamed:$kind:$off", text, Earcon.WAY)
            }
            hits["place"] != null -> {
                val p = hits["place"]!!
                val n = p.name() ?: ""
                Spoken("place:$n", "$n, ${words(p.str("class")) ?: "area"}", Earcon.AREA)
            }
            hits["water"] != null -> {
                val w = hits["water"]!!
                val n = w.name()
                val kind = words(w.str("class")) ?: "water"
                if (n != null) Spoken("water:$n:$kind", "$n, $kind", Earcon.AREA)
                else {
                    // unnamed bit of a river or canal: its named part is usually right next to it
                    val sameNear = hits["nearwater"]?.takeIf { it.str("class") == w.str("class") }?.name()
                    val road = near(hits, null)
                    val text = when {
                        sameNear != null -> "$kind, probably $sameNear"
                        road != null -> "$kind, near $road"
                        else -> kind
                    }
                    Spoken("water::$kind:$text", text, Earcon.AREA)
                }
            }
            hits["park"] != null -> {
                val p = hits["park"]!!
                val n = p.name()
                val kind = words(p.str("class"))?.let { if (it == "grass") "grass" else it } ?: "park"
                Spoken("park:$n:$kind", if (n != null) "$n, $kind" else kind, Earcon.AREA)
            }
            hits["building"] != null -> {
                val off = near(hits, null)
                Spoken("building:$off", if (off != null) "building, near $off" else "building", Earcon.NONE)
            }
            hits["landuse"] != null -> {
                val k = words(hits["landuse"]!!.str("class")) ?: "land"
                Spoken("landuse:$k", "$k area", Earcon.NONE)
            }
            else -> null
        }
    }

    // ---------------- "Understand the map" of a city ----------------

    /**
     * A city drawn for understanding, not for walking: only motorways, main roads, rivers,
     * canals, lakes, parks, railway, area names and famous landmarks ("marks" source,
     * filled from Wikipedia), all extra wide so directions are easy to feel.
     */
    fun understandCity(urdu: Boolean): String {
        val NAME = if (urdu) NAME_UR else NAME_EN
        val major = """["match",["get","class"],["motorway","trunk","primary","secondary"],true,false]"""
        val roads = listOf(
            roadLayer("road-secondary", "\"secondary\"", "#FFF59D", listOf(10.0 to 3.0, 12.0 to 7.0, 14.0 to 14.0, 16.0 to 24.0), minzoom = 11.0),
            roadLayer("road-primary", "\"primary\"", "#FFD600", listOf(10.0 to 5.0, 12.0 to 11.0, 14.0 to 20.0, 16.0 to 32.0)),
            roadLayer("road-motorway", "\"motorway\",\"trunk\"", "#FF6D00", listOf(10.0 to 7.0, 12.0 to 14.0, 14.0 to 24.0, 16.0 to 38.0)),
        ).joinToString(",")
        return """
{
 "version":8,
 "name":"Understand city",
 "glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
 "sources":{
   "omt":{"type":"vector","url":"https://tiles.openfreemap.org/planet",
          "attribution":"© OpenStreetMap contributors, OpenFreeMap, Wikipedia"},
   "marks":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}
 },
 "layers":[
  {"id":"bg","type":"background","paint":{"background-color":"#000000"}},
  {"id":"park","type":"fill","source":"omt","source-layer":"park","paint":{"fill-color":"#00873A"}},
  {"id":"park-edge","type":"line","source":"omt","source-layer":"park",
   "paint":{"line-color":"#00FF66","line-width":2}},
  {"id":"water","type":"fill","source":"omt","source-layer":"water","paint":{"fill-color":"#0066FF"}},
  {"id":"water-edge","type":"line","source":"omt","source-layer":"water",
   "paint":{"line-color":"#9FD3FF","line-width":2.5}},
  {"id":"waterway","type":"line","source":"omt","source-layer":"waterway",
   "filter":["match",["get","class"],["river","canal"],true,false],
   "layout":{"line-cap":"round","line-join":"round"},
   "paint":{"line-color":"#2E8BFF","line-width":["interpolate",["linear"],["zoom"],10,4,12,8,14,14,16,20]}},
  $roads,
  {"id":"rail","type":"line","source":"omt","source-layer":"transportation",
   "filter":["match",["get","class"],["rail"],true,false],
   "paint":{"line-color":"#FF40FF","line-width":["interpolate",["linear"],["zoom"],10,3,14,6],"line-dasharray":[3,2]}},
  {"id":"q-roadname","type":"line","source":"omt","source-layer":"transportation_name","filter":$major,
   "paint":{"line-color":"#000000","line-opacity":0.01,"line-width":["interpolate",["linear"],["zoom"],10,16,12,22,14,30,16,44]}},
  {"id":"marks","type":"circle","source":"marks",
   "paint":{"circle-radius":["interpolate",["linear"],["zoom"],10,11,12,14,15,18],
     "circle-color":["match",["get","group"],"history","#FF6D00","nature","#00E676","travel","#00B0FF","learning","#B388FF","#FFFFFF"],
     "circle-stroke-color":"#FFFFFF","circle-stroke-width":3}},
  {"id":"road-label","type":"symbol","source":"omt","source-layer":"transportation_name","minzoom":9,"filter":$major,
   "layout":{"symbol-placement":"line","text-field":$NAME,"text-font":["Noto Sans Bold"],
     "text-size":["interpolate",["linear"],["zoom"],11,15,14,19]},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#000000","text-halo-width":3}},
  {"id":"water-label","type":"symbol","source":"omt","source-layer":"water_name",
   "layout":{"text-field":$NAME,"text-font":["Noto Sans Bold"],"text-size":18},
   "paint":{"text-color":"#9FD3FF","text-halo-color":"#000000","text-halo-width":3}},
  {"id":"q-place","type":"circle","source":"omt","source-layer":"place",
   "filter":["match",["get","class"],["city","town","village","hamlet","suburb","quarter","neighbourhood","borough"],true,false],
   "paint":{"circle-radius":2,"circle-color":"#000000","circle-opacity":0.01}},
  {"id":"place-label","type":"symbol","source":"omt","source-layer":"place",
   "filter":["match",["get","class"],["city","town","suburb","quarter","neighbourhood","borough"],true,false],
   "layout":{"text-field":$NAME,"text-font":["Noto Sans Bold"],
     "text-transform":["match",["get","class"],["city","town"],"none","uppercase"],
     "text-size":["match",["get","class"],"city",26,"town",21,17]},
   "paint":{"text-color":["match",["get","class"],["city","town"],"#FFFFFF","#00E5FF"],
     "text-halo-color":"#000000","text-halo-width":3}},
  {"id":"marks-label","type":"symbol","source":"marks",
   "layout":{"text-field":["get","name"],"text-font":["Noto Sans Bold"],"text-size":16,
     "text-offset":[0,1.2],"text-anchor":"top","text-max-width":8,"symbol-sort-key":["get","rank"]},
   "paint":{"text-color":"#FFFFFF","text-halo-color":"#000000","text-halo-width":3}}
 ]
}
"""
    }

    val understandGroups = listOf(
        QueryGroup("mark", listOf("marks"), 22f),
        QueryGroup("roadname", listOf("q-roadname"), 6f),
        QueryGroup("road", listOf("road-motorway", "road-primary", "road-secondary", "rail"), 8f),
        QueryGroup("place", listOf("place-label"), 24f),
        QueryGroup("water", listOf("waterway", "water"), 4f),
        QueryGroup("park", listOf("park"), 0f),
        QueryGroup("nearroad", listOf("q-roadname"), 70f, namedOnly = true),
        QueryGroup("nearwater", listOf("waterway"), 60f, namedOnly = true),
        QueryGroup("area", listOf("q-place"), 260f, namedOnly = true),
    )

    fun understandDescriber(): Describer = describer()
}
