package com.accessiblemap.net

import com.accessiblemap.geo.Geo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Place(
    val name: String,
    val kind: String,
    val lat: Double,
    val lon: Double,
    val detail: String = "",
    /** two-letter country code ("pk"), when the source gives it */
    val cc: String = "",
)

/** Live OpenStreetMap services: Nominatim (search) and Overpass (what is around). */
object Osm {
    private const val UA = "AccessibleMap/0.1 (Android; accessibility map for blind users)"
    private val overpassServers = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    )

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "en")
        c.connectTimeout = 15000
        c.readTimeout = 30000
        try {
            if (c.responseCode !in 200..299) throw RuntimeException("Server error ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    private fun post(url: String, body: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.connectTimeout = 15000
        c.readTimeout = 60000
        try {
            c.outputStream.use { it.write(("data=" + URLEncoder.encode(body, "UTF-8")).toByteArray()) }
            if (c.responseCode !in 200..299) throw RuntimeException("Server error ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    private fun overpass(q: String): JSONArray {
        var last: Exception? = null
        for (s in overpassServers) {
            try { return JSONObject(post(s, q)).getJSONArray("elements") } catch (e: Exception) { last = e }
        }
        throw last ?: RuntimeException("Overpass failed")
    }

    /** Search any place in the world by name. */
    suspend fun search(query: String, nearLat: Double? = null, nearLon: Double? = null): List<Place> =
        withContext(Dispatchers.IO) {
            var url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=15&addressdetails=1&q=" +
                URLEncoder.encode(query, "UTF-8")
            if (nearLat != null && nearLon != null) {
                // prefer results around the current map view, but don't restrict to it
                val d = 0.5
                url += "&viewbox=${nearLon - d},${nearLat + d},${nearLon + d},${nearLat - d}"
            }
            val arr = JSONArray(get(url))
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                val display = o.optString("display_name")
                val name = o.optString("name").ifBlank { display.substringBefore(",") }
                val a = o.optJSONObject("address")
                val type = o.optString("type")
                val cat = o.optString("category")
                val kind = when {
                    type == "administrative" || cat == "boundary" -> o.optString("addresstype").ifBlank { "area" }
                    cat == "highway" -> roadWord(type)
                    cat == "railway" && type == "station" -> "railway station"
                    else -> type.ifBlank { cat }
                }.replace('_', ' ')
                // short address: area, city, province, country (the full one is too long to listen to)
                val short = a?.let { ad ->
                    listOf(ad.optString("neighbourhood").ifBlank { ad.optString("suburb") },
                        ad.optString("city").ifBlank { ad.optString("town").ifBlank { ad.optString("village") } },
                        ad.optString("state"), ad.optString("country"))
                        .filter { it.isNotBlank() && it != name }.distinct().joinToString(", ")
                }
                Place(
                    name = name,
                    kind = kind,
                    lat = o.getDouble("lat"),
                    lon = o.getDouble("lon"),
                    detail = short?.ifBlank { null } ?: display,
                    cc = a?.optString("country_code")?.lowercase() ?: "",
                )
            }
        }

    /** Address of a point ("Where am I"). */
    suspend fun reverse(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        val o = JSONObject(get("https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&lat=$lat&lon=$lon"))
        val a = o.optJSONObject("address")
        if (a == null) o.optString("display_name", "Unknown place")
        else {
            val parts = listOfNotNull(
                o.optString("name").takeIf { it.isNotBlank() },
                listOfNotNull(a.optString("house_number").takeIf { it.isNotBlank() }, a.optString("road").takeIf { it.isNotBlank() })
                    .joinToString(" ").takeIf { it.isNotBlank() },
                (a.optString("neighbourhood").ifBlank { a.optString("suburb") }).takeIf { it.isNotBlank() },
                (a.optString("city").ifBlank { a.optString("town").ifBlank { a.optString("village") } }).takeIf { it.isNotBlank() },
                a.optString("country").takeIf { it.isNotBlank() },
            ).distinct()
            parts.joinToString(", ")
        }
    }

    /** The city, town or village at a point (Nominatim at town level), e.g. "Lahore". Null if none. */
    suspend fun cityAt(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        val a = JSONObject(get("https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=10&lat=$lat&lon=$lon"))
            .optJSONObject("address") ?: return@withContext null
        a.optString("country_code").takeIf { it.isNotBlank() }?.let { country = Triple(it.lowercase(), lat, lon) }
        listOf("city", "town", "village", "municipality", "county", "state_district")
            .map { a.optString(it) }.firstOrNull { it.isNotBlank() }
    }

    /** Country code last seen by [cityAt], and where. */
    @Volatile private var country: Triple<String, Double, Double>? = null

    /** The country code at a point, if [cityAt] was asked about a place within 300 km of it. */
    fun countryNear(lat: Double, lon: Double): String? =
        country?.takeIf { Geo.distance(it.second, it.third, lat, lon) < 300_000 }?.first

    private fun kindOf(t: JSONObject): String {
        for (k in listOf("amenity", "shop", "tourism", "leisure", "healthcare", "office", "historic",
            "railway", "public_transport", "craft", "man_made", "building", "place", "highway")) {
            val v = t.optString(k)
            if (v.isNotBlank() && v != "yes") {
                val word = v.replace('_', ' ')
                return when (k) {
                    "shop" -> if (word.endsWith("shop")) word else "$word shop"
                    "highway" -> roadWord(v)
                    else -> word
                }
            }
            if (v == "yes") return k
        }
        return "place"
    }

    fun roadWord(v: String) = when (v) {
        "motorway", "trunk" -> "highway"
        "primary" -> "main road"
        "secondary" -> "secondary road"
        "tertiary" -> "road"
        "residential", "living_street", "unclassified" -> "street"
        "service" -> "service lane"
        "footway", "path", "pedestrian" -> "footpath"
        else -> v.replace('_', ' ')
    }

    private fun parse(arr: JSONArray): List<Place> = (0 until arr.length()).mapNotNull {
        val e = arr.getJSONObject(it)
        val t = e.optJSONObject("tags") ?: return@mapNotNull null
        val name = t.optString("name:en").ifBlank { t.optString("name") }
        if (name.isBlank()) return@mapNotNull null
        val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.getDouble("lat") ?: return@mapNotNull null
        val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.getDouble("lon") ?: return@mapNotNull null
        Place(name, kindOf(t), lat, lon)
    }

    /** Every named place and street around a point, nearest first. */
    suspend fun nearby(lat: Double, lon: Double, radius: Int = 400): Pair<List<Place>, List<Place>> =
        withContext(Dispatchers.IO) {
            val q = """
                [out:json][timeout:40];
                (
                  nwr(around:$radius,$lat,$lon)[name][~"^(amenity|shop|tourism|leisure|healthcare|office|historic|craft|public_transport)$"~"."];
                  nwr(around:$radius,$lat,$lon)[name][railway=station];
                  nwr(around:$radius,$lat,$lon)[name][building][!highway];
                  way(around:$radius,$lat,$lon)[highway][name];
                );
                out center tags;
            """.trimIndent()
            val all = parse(overpass(q))
            val streetKinds = setOf("highway", "main road", "secondary road", "road", "street",
                "service lane", "footpath", "track", "cycleway", "steps")
            fun dist(p: Place) = Geo.distance(lat, lon, p.lat, p.lon)
            val streets = all.filter { it.kind in streetKinds }.groupBy { it.name }
                .map { (_, v) -> v.minBy { dist(it) } }.sortedBy { dist(it) }
            val places = all.filter { it.kind !in streetKinds }
                .distinctBy { it.name + it.kind }.sortedBy { dist(it) }
            places to streets
        }

    /** Major areas (suburbs, neighbourhoods) and landmarks of a city. */
    suspend fun cityAreas(lat: Double, lon: Double, radius: Int): Pair<List<Place>, List<Place>> =
        withContext(Dispatchers.IO) {
            val q = """
                [out:json][timeout:60];
                (
                  node(around:$radius,$lat,$lon)[place~"^(suburb|quarter|neighbourhood|borough|town)$"][name];
                  nwr(around:$radius,$lat,$lon)[name][~"^(tourism)$"~"^(attraction|museum|zoo|theme_park|viewpoint)$"];
                  nwr(around:$radius,$lat,$lon)[name][historic~"^(monument|castle|fort|memorial|archaeological_site)$"];
                  nwr(around:$radius,$lat,$lon)[name][amenity~"^(university|hospital|bus_station|marketplace)$"];
                  nwr(around:$radius,$lat,$lon)[name][railway=station];
                  nwr(around:$radius,$lat,$lon)[name][aeroway=aerodrome];
                  nwr(around:$radius,$lat,$lon)[name][leisure~"^(park|stadium)$"];
                  nwr(around:$radius,$lat,$lon)[name][shop=mall];
                );
                out center tags;
            """.trimIndent()
            val all = parse(overpass(q))
            val areaKinds = setOf("suburb", "quarter", "neighbourhood", "borough", "town")
            val areas = all.filter { it.kind in areaKinds }.distinctBy { it.name }.sortedBy { it.name }
            val marks = all.filter { it.kind !in areaKinds }.distinctBy { it.name }
                .sortedBy { Geo.distance(lat, lon, it.lat, it.lon) }.take(150)
            areas to marks
        }
}
