package com.accessiblemap.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A place from Google, with its type ("supermarket") for colours and speech. */
class GooglePlace(val id: String, val place: Place, val type: String)

/**
 * Google Maps Platform, used only when the user has added their own API key in Settings.
 * Needs these APIs switched on for the key: Map Tiles, Places (New), Geocoding (v4).
 * A free "Maps Demo Key" has Places and Geocoding but not Map Tiles (100 requests a day each).
 * Walking routes stay on OSRM: Google's terms do not allow its routes for turn-by-turn guidance.
 */
object Google {
    class Failed(message: String) : Exception(message)

    private class Session(val key: String, val lang: String, val token: String, val expiry: Long)
    @Volatile private var session: Session? = null

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun request(url: String, body: String? = null, headers: Map<String, String> = emptyMap()): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 12000
        c.readTimeout = 20000
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        try {
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            if (c.responseCode !in 200..299) {
                val text = c.errorStream?.bufferedReader()?.readText().orEmpty()
                val why = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull()
                throw Failed(why ?: "Google server error ${c.responseCode}")
            }
            return JSONObject(c.inputStream.bufferedReader().readText())
        } finally { c.disconnect() }
    }

    /** Tile address for the map picture. Also the quickest way to check that a key works. */
    suspend fun tileUrl(key: String, urdu: Boolean): String = withContext(Dispatchers.IO) {
        val lang = if (urdu) "ur" else "en-US"
        val now = System.currentTimeMillis() / 1000
        val s = session?.takeIf { it.key == key && it.lang == lang && it.expiry - now > 3600 } ?: run {
            val body = JSONObject().put("mapType", "roadmap").put("language", lang).put("region", "PK")
                .put("scale", "scaleFactor2x").put("highDpi", true)
            val o = request("https://tile.googleapis.com/v1/createSession?key=${enc(key)}", body.toString())
            Session(key, lang, o.getString("session"), o.getString("expiry").toLong()).also { session = it }
        }
        "https://tile.googleapis.com/v1/2dtiles/{z}/{x}/{y}?session=${s.token}&key=${enc(key)}"
    }

    /** Copyright line Google requires under its map for the area on screen. */
    suspend fun copyright(key: String, zoom: Int, north: Double, south: Double, east: Double, west: Double): String =
        withContext(Dispatchers.IO) {
            val s = session ?: return@withContext ""
            request("https://tile.googleapis.com/tile/v1/viewport?session=${s.token}&key=${enc(key)}" +
                "&zoom=$zoom&north=$north&south=$south&east=$east&west=$west").optString("copyright")
        }

    private const val FIELDS = "places.id,places.displayName,places.location,places.primaryType," +
        "places.primaryTypeDisplayName,places.shortFormattedAddress"

    private fun places(url: String, body: JSONObject, key: String): List<GooglePlace> {
        val o = request(url, body.toString(), mapOf("X-Goog-Api-Key" to key, "X-Goog-FieldMask" to FIELDS))
        val arr = o.optJSONArray("places") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val p = arr.getJSONObject(i)
            val name = p.optJSONObject("displayName")?.optString("text").orEmpty()
            val at = p.optJSONObject("location") ?: return@mapNotNull null
            if (name.isBlank()) return@mapNotNull null
            val type = p.optString("primaryType")
            val kind = p.optJSONObject("primaryTypeDisplayName")?.optString("text")?.lowercase()
                ?.takeIf { it.isNotBlank() } ?: type.replace('_', ' ').ifBlank { "place" }
            GooglePlace(p.optString("id"), Place(name, kind, at.getDouble("latitude"), at.getDouble("longitude"),
                p.optString("shortFormattedAddress")), type)
        }
    }

    private fun circle(lat: Double, lon: Double, radius: Double) = JSONObject().put(
        "circle", JSONObject().put("center", JSONObject().put("latitude", lat).put("longitude", lon)).put("radius", radius)
    )

    /** Up to 20 places around a point, nearest first. */
    suspend fun nearby(key: String, lat: Double, lon: Double, radius: Double, urdu: Boolean): List<GooglePlace> =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("locationRestriction", circle(lat, lon, radius))
                .put("maxResultCount", 20).put("rankPreference", "DISTANCE").put("languageCode", if (urdu) "ur" else "en")
            places("https://places.googleapis.com/v1/places:searchNearby", body, key)
        }

    suspend fun search(key: String, query: String, lat: Double?, lon: Double?, urdu: Boolean): List<Place> =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("textQuery", query).put("languageCode", if (urdu) "ur" else "en")
            if (lat != null && lon != null) body.put("locationBias", circle(lat, lon, 20000.0))
            places("https://places.googleapis.com/v1/places:searchText", body, key).map { it.place }
        }

    /** Address of a point. */
    suspend fun address(key: String, lat: Double, lon: Double, urdu: Boolean): String = withContext(Dispatchers.IO) {
        val o = request("https://geocode.googleapis.com/v4/geocode/location/$lat,$lon" +
            "?languageCode=${if (urdu) "ur" else "en"}&key=${enc(key)}")
        o.optJSONArray("results")?.optJSONObject(0)?.optString("formattedAddress")?.takeIf { it.isNotBlank() }
            ?: "Unknown place"
    }
}
