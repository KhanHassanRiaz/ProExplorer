package com.accessiblemap.map

import com.accessiblemap.geo.Geo
import com.accessiblemap.net.Overture
import com.accessiblemap.net.Place
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Geometry
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.MultiPoint
import org.maplibre.geojson.MultiPolygon
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/**
 * Lists of places read straight from the map tiles already loaded on the phone:
 * instant, no extra internet request (unlike Overpass, which took ~30 s).
 */
object MapPlaces {

    private fun features(c: MapController, layer: String): List<Feature> {
        if (layer == "poi") c.googlePlaces?.let { return it }
        val own = query(c, "omt", layer, null)
        return if (layer != "poi") own
        else own + query(c, "overture", "place",
            Expression.gte(Expression.get("confidence"), Expression.literal(Overture.MIN_CONFIDENCE)))
                .filter { it.str("operating_status") != "permanently_closed" }
    }

    private fun query(c: MapController, source: String, layer: String, filter: Expression?): List<Feature> = try {
        c.style?.getSourceAs<VectorSource>(source)?.querySourceFeatures(arrayOf(layer), filter) ?: emptyList()
    } catch (e: Exception) { emptyList() }

    private fun points(g: Geometry?): List<Point> = when (g) {
        is Point -> listOf(g)
        is MultiPoint -> g.coordinates()
        is LineString -> g.coordinates()
        is MultiLineString -> g.coordinates().flatten()
        is Polygon -> g.coordinates().flatten()
        is MultiPolygon -> g.coordinates().flatten().flatten()
        else -> emptyList()
    }

    /** Nearest point of a feature to (lat, lon) and its distance in metres. */
    private fun nearest(f: Feature, lat: Double, lon: Double): Pair<Point, Double>? =
        points(f.geometry()).map { it to Geo.distance(lat, lon, it.latitude(), it.longitude()) }.minByOrNull { it.second }

    private fun words(s: String?) = s?.replace('_', ' ')

    /** Named places and streets within [radius] metres, nearest first. */
    fun nearby(c: MapController, lat: Double, lon: Double, radius: Double = 500.0): Pair<List<Place>, List<Place>> {
        val places = features(c, "poi").mapNotNull { f ->
            val n = f.name() ?: return@mapNotNull null
            val (p, d) = nearest(f, lat, lon) ?: return@mapNotNull null
            if (d > radius) return@mapNotNull null
            // the same shop can be in both OpenStreetMap and Overture: one entry per name
            Triple(Place(n, f.placeKind(), p.latitude(), p.longitude()), d, n.lowercase())
        }.groupBy { it.third }.map { (_, v) -> v.minBy { it.second } }.sortedBy { it.second }.map { it.first }

        val streets = features(c, "transportation_name").mapNotNull { f ->
            val n = f.name() ?: return@mapNotNull null
            val (p, d) = nearest(f, lat, lon) ?: return@mapNotNull null
            if (d > radius) return@mapNotNull null
            Triple(Place(n, LiveStyle.roadKind(f.str("class")), p.latitude(), p.longitude()), d, n)
        }.groupBy { it.third }.map { (_, v) -> v.minBy { it.second } }.sortedBy { it.second }.map { it.first }
        return places to streets
    }

    /** Area names (suburbs, neighbourhoods) and landmarks of a city, from loaded tiles. */
    fun cityAreas(c: MapController, lat: Double, lon: Double, radius: Double): Pair<List<Place>, List<Place>> {
        val areaClasses = setOf("suburb", "quarter", "neighbourhood", "borough", "town", "village")
        val areas = features(c, "place").mapNotNull { f ->
            val cls = f.str("class") ?: return@mapNotNull null
            if (cls !in areaClasses) return@mapNotNull null
            val n = f.name() ?: return@mapNotNull null
            val (p, d) = nearest(f, lat, lon) ?: return@mapNotNull null
            if (d > radius) return@mapNotNull null
            Place(n, words(cls) ?: "area", p.latitude(), p.longitude())
        }.distinctBy { it.name }.sortedBy { it.name }

        val marks = features(c, "poi").mapNotNull { f ->
            if (f.str("class") !in LiveStyle.LANDMARK_CLASSES) return@mapNotNull null
            val n = f.name() ?: return@mapNotNull null
            val (p, d) = nearest(f, lat, lon) ?: return@mapNotNull null
            if (d > radius) return@mapNotNull null
            Pair(Place(n, words(f.str("subclass")) ?: words(f.str("class")) ?: "landmark", p.latitude(), p.longitude()), d)
        }.distinctBy { it.first.name }.sortedBy { it.second }.map { it.first }.take(150)
        return areas to marks
    }

    /** Named lines of one tile layer (main roads, rivers) near a point, nearest first. */
    fun named(c: MapController, layer: String, classes: Set<String>?, lat: Double, lon: Double, radius: Double,
              kind: (String?) -> String): List<Place> =
        features(c, layer).mapNotNull { f ->
            val cls = f.str("class")
            if (classes != null && cls !in classes) return@mapNotNull null
            val n = f.name() ?: return@mapNotNull null
            val (p, d) = nearest(f, lat, lon) ?: return@mapNotNull null
            if (d > radius) return@mapNotNull null
            Triple(Place(n, kind(cls), p.latitude(), p.longitude()), d, n)
        }.groupBy { it.third }.map { (_, v) -> v.minBy { it.second } }.sortedBy { it.second }.map { it.first }

    /**
     * Search names in the map tiles already on the phone (instant, works without internet):
     * shops, areas, streets, rivers, canals, stations. Matches "sounds like" spellings too.
     * [where] = name of the city you are in, used as the place's address.
     */
    fun search(c: MapController, query: String, lat: Double, lon: Double, where: String?): List<Place> {
        val out = ArrayList<Pair<Place, Double>>()
        fun add(layer: String, kind: (Feature) -> String) {
            for (f in features(c, layer)) {
                val n = f.name() ?: continue
                if (com.accessiblemap.net.Sound.match(query, n) < 1.5) continue
                val (p, d) = nearest(f, lat, lon) ?: continue
                out += Place(n, kind(f), p.latitude(), p.longitude(), where ?: "") to d
            }
        }
        add("poi") { it.placeKind() }
        add("place") { words(it.str("class")) ?: "area" }
        add("transportation_name") { LiveStyle.roadKind(it.str("class")) }
        add("waterway") { words(it.str("class")) ?: "waterway" }
        add("water_name") { words(it.str("class")) ?: "water" }
        add("aerodrome_label") { "airport" }
        return out.groupBy { it.first.name + "|" + it.first.kind }
            .map { (_, v) -> v.minBy { it.second } }.sortedBy { it.second }.map { it.first }.take(15)
    }

    private fun away(lat: Double, lon: Double, p: Place): String {
        val d = Geo.distance(lat, lon, p.lat, p.lon)
        return "${Geo.formatDistance(d)} ${Geo.compassWord(Geo.bearing(lat, lon, p.lat, p.lon))}"
    }

    /**
     * "Where is this?" from the map already on the phone (instant): the road it is on or the
     * nearest named road, the neighbourhood, the closest named places and the nearest landmark.
     */
    fun whereText(c: MapController, lat: Double, lon: Double): String {
        val parts = ArrayList<String>()
        val roads = named(c, "transportation_name", null, lat, lon, 400.0) { LiveStyle.roadKind(it) }
        roads.firstOrNull()?.let { r ->
            val d = Geo.distance(lat, lon, r.lat, r.lon)
            parts += if (d < 30) "On ${r.name}, ${r.kind}" else "Nearest named road: ${r.name}, ${away(lat, lon, r)}"
            roads.getOrNull(1)?.let { r2 -> parts += "Also near ${r2.name}, ${away(lat, lon, r2)}" }
        } ?: run { parts += "No named road within 400 metres" }

        val areaClasses = setOf("neighbourhood", "quarter", "suburb", "village", "hamlet", "town", "city", "borough")
        val areas = features(c, "place").mapNotNull { f ->
            val cls = f.str("class") ?: return@mapNotNull null
            if (cls !in areaClasses) return@mapNotNull null
            val n = f.name() ?: return@mapNotNull null
            val (p, d) = nearest(f, lat, lon) ?: return@mapNotNull null
            Triple(n, cls, d) to p
        }.sortedBy { it.first.third }
        areas.firstOrNull { it.first.third < 5000 }?.let { (a, _) -> parts += "Area: ${a.first}, ${words(a.second)}" }

        val (pois, _) = nearby(c, lat, lon, 300.0)
        if (pois.isNotEmpty()) parts += "Close by: " + pois.take(3).joinToString("; ") { "${it.name}, ${it.kind}, ${away(lat, lon, it)}" }
        val (_, marks) = cityAreas(c, lat, lon, 4000.0)
        marks.firstOrNull { m -> pois.none { it.name == m.name } }?.let { m ->
            parts += "Nearest landmark: ${m.name}, ${m.kind}, ${away(lat, lon, m)}"
        }
        return parts.joinToString(". ") + "."
    }
}
