package com.accessiblemap.net

import com.accessiblemap.geo.Geo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.cos

/** A famous place of a city: has its own Wikipedia article. */
data class Landmark(
    val name: String,
    val what: String,
    val group: String,   // history, nature, travel, learning, other
    val lat: Double,
    val lon: Double,
    val rank: Int,       // lower = more important kind of place
    val size: Int = 0,   // length of its Wikipedia article: famous places have long articles
)

/**
 * Famous places from Wikipedia's map search (about 1-2 seconds). Something with its own
 * Wikipedia article is usually a place people know the city by: forts, mosques, tombs,
 * parks, museums, stadiums, the airport, big universities.
 */
object Wiki {
    private const val UA = "AccessibleMap/0.1 (Android; accessibility map for blind users)"

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", UA)
        c.connectTimeout = 15000
        c.readTimeout = 20000
        try {
            if (c.responseCode !in 200..299) throw RuntimeException("Server error ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    // keyword -> (group, rank); first match wins, so the order matters
    private val KINDS = listOf(
        "fort" to ("history" to 1), "mosque" to ("history" to 1), "masjid" to ("history" to 1),
        "tomb" to ("history" to 1), "mausoleum" to ("history" to 1), "shrine" to ("history" to 1),
        "palace" to ("history" to 1), "monument" to ("history" to 1), "minar" to ("history" to 1),
        "memorial" to ("history" to 2), "museum" to ("history" to 1), "cathedral" to ("history" to 2),
        "temple" to ("history" to 2), "mandir" to ("history" to 2), "gurdwara" to ("history" to 2),
        "church" to ("history" to 3), "gate" to ("history" to 2), "haveli" to ("history" to 2),
        "historic" to ("history" to 2), "heritage" to ("history" to 2), "castle" to ("history" to 1),
        "stadium" to ("other" to 2), "sports venue" to ("other" to 2), "zoo" to ("nature" to 2), "park" to ("nature" to 2), "garden" to ("nature" to 2), "bagh" to ("nature" to 2),
        "lake" to ("nature" to 2), "river" to ("nature" to 2), "canal" to ("nature" to 3), "beach" to ("nature" to 2),
        "forest" to ("nature" to 3), "airport" to ("travel" to 1), "railway station" to ("travel" to 4),
        "bus station" to ("travel" to 4), "seaport" to ("travel" to 3), "harbour" to ("travel" to 3), "bridge" to ("travel" to 3),
        "stadium" to ("other" to 2), "cricket ground" to ("other" to 2), "university" to ("learning" to 3),
        "library" to ("learning" to 3), "market" to ("other" to 3), "bazaar" to ("other" to 3),
        "mall" to ("other" to 4), "square" to ("other" to 3), "tower" to ("other" to 3),
        "hospital" to ("other" to 4), "parliament" to ("history" to 2), "assembly" to ("history" to 3),
        "high court" to ("other" to 3),
    )
    private val SKIP = listOf(
        "school", "attack", "bombing", "explosion", "hijack", "incident", "massacre", "riot", "list of",
        "neighbourhood", "neighborhood", "residential", "colony", "union council", "constituency", "company",
        "club", "archdiocese", "diocese", "office", "academy", "organisation", "organization", "former",
        "defunct", "television", "newspaper", "radio", "hotel chain", "bank", "constituency", "suburb",
        "town in", "village", "tehsil", "district", "metro station", "bus rapid", "road", "street", "flyover",
        "underpass", "interchange", "junction", "highway", "motorway", "cemetery", "graveyard", "housing", "locality",
        "estate", "gated community", "sector", "area of", "township", "scheme",
    )

    private fun classify(title: String, desc: String?): Triple<String, Int, String>? {
        val d = (desc ?: "").lowercase()
        val t = title.lowercase()
        if (SKIP.any { d.contains(it) }) return null
        for ((k, v) in KINDS) {
            if (d.contains(k) || t.contains(k)) {
                // speak the short description: "Mosque in Lahore, Pakistan" -> "Mosque"
                val what = (desc ?: k).let { if (it.contains(" in ")) it.substringBefore(" in ") else it }
                    .trim().ifBlank { k }
                return Triple(v.first, v.second, what)
            }
        }
        return null
    }

    private fun search(lat: Double, lon: Double, radius: Int): List<Pair<Landmark, Double>> {
        val url = "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2" +
            "&generator=geosearch&ggscoord=$lat%7C$lon&ggsradius=$radius&ggslimit=100" +
            "&prop=coordinates%7Cdescription%7Cinfo&colimit=100"
        val pages = JSONObject(get(url)).optJSONObject("query")?.optJSONArray("pages") ?: return emptyList()
        val out = ArrayList<Pair<Landmark, Double>>()
        for (i in 0 until pages.length()) {
            val p = pages.getJSONObject(i)
            val title = p.optString("title")
            val co = p.optJSONArray("coordinates")?.optJSONObject(0) ?: continue
            val desc = if (p.has("description")) p.optString("description") else null
            val (group, rank, what) = classify(title, desc) ?: continue
            val la = co.getDouble("lat"); val lo = co.getDouble("lon")
            out += Landmark(title.substringBefore(" (").substringBefore(", "), what, group, la, lo, rank, p.optInt("length")) to
                Geo.distance(lat, lon, la, lo)
        }
        return out
    }

    /**
     * Famous places within [radiusM] of the city centre, the most important first and
     * spread out so they don't pile up on each other (at most [max]).
     */
    suspend fun landmarks(lat: Double, lon: Double, radiusM: Int, max: Int = 24): List<Landmark> = coroutineScope {
        val points = if (radiusM <= 10000) listOf(lat to lon) else {
            val step = radiusM * 0.55
            val dLat = step / 111320.0
            val dLon = step / (111320.0 * cos(Math.toRadians(lat)))
            (-1..1).flatMap { a -> (-1..1).map { b -> (lat + a * dLat) to (lon + b * dLon) } }
        }
        val r = radiusM.coerceAtMost(10000)
        val all = points.map { (a, b) ->
            async(Dispatchers.IO) { try { search(a, b, r) } catch (e: Exception) { emptyList() } }
        }.awaitAll().flatten()
            .map { (l, _) -> l to Geo.distance(lat, lon, l.lat, l.lon) }
            .filter { it.second <= radiusM }
            .distinctBy { it.first.name }
            // the best known first: long article, and history/nature/travel before the rest
            .sortedByDescending { it.first.size * (if (it.first.rank <= 2) 2 else 1) }
        // keep them apart so every mark is easy to find by touch
        val minGap = (radiusM / 10.0).coerceIn(400.0, 2500.0)
        val kept = ArrayList<Landmark>()
        for ((l, _) in all) {
            if (kept.size >= max) break
            if (kept.none { Geo.distance(it.lat, it.lon, l.lat, l.lon) < minGap }) kept += l
        }
        kept
    }
}
