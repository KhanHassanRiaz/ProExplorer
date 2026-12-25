package com.accessiblemap.net

import com.accessiblemap.geo.Geo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Smart search: asks three sources at once and puts what you most likely mean first.
 *  - the map already on the phone (instant, the streets and shops around you),
 *  - Photon (forgives spelling, "sounds like" typing; leans towards where you are),
 *  - Nominatim (exact OpenStreetMap search, leaning towards the map view).
 * Ranking: how well the name matches what you typed, then near you (same city, same country),
 * then how big or famous the place is (cities, areas, stations, rivers, landmarks).
 */
object Search {
    private const val UA = "AccessibleMap/0.1 (Android; accessibility map for blind users)"

    private val BIG = setOf("city", "town", "country", "state", "province", "capital", "region")
    private val FAMOUS = setOf("village", "suburb", "quarter", "neighbourhood", "borough", "district", "hamlet",
        "locality", "county", "station", "railway station", "halt", "aerodrome", "airport", "river", "canal",
        "stream", "lake", "university", "college", "hospital", "stadium", "mall", "park", "attraction", "museum",
        "monument", "fort", "castle", "memorial", "bus station", "marketplace", "zoo", "place of worship",
        "highway", "main road", "secondary road")

    /** areas and blocks rank a little above a shop or station of the same name */
    private val AREAS = setOf("suburb", "quarter", "neighbourhood", "borough", "district", "village", "locality")

    class NoInternet : Exception()

    /** [local] = matches found in the map tiles on the phone; [cc] = country you are in, if known. */
    suspend fun find(query: String, lat: Double?, lon: Double?, cc: String?, local: List<Place>): List<Place> =
        coroutineScope {
            val ph = async { runCatching { photon(query, lat, lon) } }
            val no = async { runCatching { Osm.search(query, lat, lon) } }
            // "badshahi masjid" is "Badshahi Mosque" on the map: also ask with the English word
            val en = Sound.english(query)
            val pe = async { if (en == null) emptyList() else runCatching { photon(en, lat, lon) }.getOrDefault(emptyList()) }
            val p = ph.await(); val n = no.await()
            var all = local + p.getOrDefault(emptyList()) + n.getOrDefault(emptyList()) + pe.await()
            if (p.isFailure && n.isFailure && local.isEmpty()) throw NoInternet()
            if (all.none { Sound.match(query, it.name) > 0 }) {
                // nothing sounds right: try a simpler spelling (aa→a, ee→i, double letters…)
                val s = Sound.simpler(query)
                if (s != Sound.plain(query)) all = all + runCatching { photon(s, lat, lon) }.getOrDefault(emptyList())
            }
            rank(query, all, lat, lon, cc)
        }

    private fun score(q: String, p: Place, lat: Double?, lon: Double?, cc: String?): Double {
        var text = Sound.match(q, p.name)
        if (text == 0.0) {
            // "Main Market Gulberg": some typed words are in the area / city part
            val all = Sound.plain(p.name + " " + p.detail)
            text = if (Sound.plain(q).split(' ').all { all.contains(it) }) 1.2 else 0.6
        }
        val d = if (lat != null && lon != null) Geo.distance(lat, lon, p.lat, p.lon) else null
        val near = when {
            d == null -> 0.0
            d < 30_000 -> 8.0
            d < 80_000 -> 6.0
            cc != null && p.cc.isNotEmpty() -> if (p.cc.equals(cc, true)) 4.0 else 0.0
            d < 500_000 -> 3.0
            else -> 0.0
        }
        val k = p.kind.lowercase()
        val big = when { k in BIG -> 6.0; k in AREAS -> 4.0; k in FAMOUS -> 3.0; else -> 0.0 }
        return text * 10 + near + big
    }

    fun rank(q: String, all: List<Place>, lat: Double?, lon: Double?, cc: String?): List<Place> {
        val scored = all.map { it to score(q, it, lat, lon, cc) }.sortedByDescending { it.second }
        val kept = ArrayList<Pair<Place, Double>>()
        for ((p, s) in scored) {
            val key = Sound.keys(p.name).joinToString("")
            val same = kept.indexOfFirst { (o, _) ->
                Sound.keys(o.name).joinToString("") == key &&
                    Geo.distance(o.lat, o.lon, p.lat, p.lon) < (if (p.kind.lowercase() in BIG || o.kind.lowercase() in BIG) 8000.0 else 600.0)
            }
            if (same < 0) kept += p to s
            else if (kept[same].first.detail.isBlank() && p.detail.isNotBlank()) {
                // same place from another source: keep the better ranked one, borrow the address
                val (o, os) = kept[same]
                kept[same] = o.copy(detail = p.detail, cc = o.cc.ifEmpty { p.cc }) to os
            }
        }
        val d = { p: Place -> if (lat != null && lon != null) Geo.distance(lat, lon, p.lat, p.lon) else 0.0 }
        return kept.sortedWith(compareByDescending<Pair<Place, Double>> { it.second }.thenBy { d(it.first) })
            .map { it.first }.take(25)
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", UA)
        c.connectTimeout = 12000
        c.readTimeout = 20000
        try {
            if (c.responseCode !in 200..299) throw RuntimeException("Server error ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    /** Photon (photon.komoot.io): OpenStreetMap search that forgives typing mistakes. */
    suspend fun photon(query: String, lat: Double?, lon: Double?): List<Place> = withContext(Dispatchers.IO) {
        var url = "https://photon.komoot.io/api/?limit=15&lang=en&q=" + URLEncoder.encode(query, "UTF-8")
        if (lat != null && lon != null) url += "&lat=$lat&lon=$lon&zoom=12&location_bias_scale=0.3"
        val arr = JSONObject(get(url)).optJSONArray("features") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val f = arr.getJSONObject(i)
            val pr = f.optJSONObject("properties") ?: return@mapNotNull null
            val co = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
            val name = pr.optString("name").ifBlank {
                listOf(pr.optString("housenumber"), pr.optString("street")).filter { it.isNotBlank() }.joinToString(" ")
            }
            if (name.isBlank()) return@mapNotNull null
            val key = pr.optString("osm_key"); val v = pr.optString("osm_value")
            val kind = when {
                key == "boundary" || (key == "place" && v.isBlank()) -> pr.optString("type").ifBlank { "area" }
                key == "highway" -> Osm.roadWord(v)
                key == "railway" && v == "station" -> "railway station"
                key == "building" && v == "yes" -> "building"
                v.isNotBlank() && v != "yes" -> v.replace('_', ' ')
                else -> key.replace('_', ' ').ifBlank { "place" }
            }
            val detail = listOf("district", "locality", "city", "county", "state", "country")
                .map { pr.optString(it) }.filter { it.isNotBlank() && it != name }.distinct().joinToString(", ")
            Place(name, kind, co.getDouble(1), co.getDouble(0), detail, pr.optString("countrycode").lowercase())
        }
    }
}
