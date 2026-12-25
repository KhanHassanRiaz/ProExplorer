package com.accessiblemap.net

import com.accessiblemap.geo.Geo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class RouteStep(
    val instruction: String,
    val lat: Double,
    val lon: Double,
    /** metres from this manoeuvre to the next one */
    val distance: Double,
    val type: String,
    val bearingAfter: Double,
)

class Route(
    val steps: List<RouteStep>,
    /** [lon, lat] points of the whole path */
    val path: List<DoubleArray>,
    val distance: Double,
    val seconds: Double,
)

/** Walking routes from the FOSSGIS OSRM server (OpenStreetMap data, foot profile). */
object Routing {
    private const val UA = "AccessibleMap/0.1 (Android; accessibility map for blind users)"

    suspend fun walk(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): Route = withContext(Dispatchers.IO) {
        val url = "https://routing.openstreetmap.de/routed-foot/route/v1/foot/" +
            "$fromLon,$fromLat;$toLon,$toLat?overview=full&geometries=geojson&steps=true"
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", UA)
        c.connectTimeout = 15000
        c.readTimeout = 30000
        val text = try {
            if (c.responseCode !in 200..299) throw RuntimeException("Route server error ${c.responseCode}")
            c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
        val o = JSONObject(text)
        if (o.optString("code") != "Ok") throw RuntimeException(o.optString("message", "No route"))
        val r = o.getJSONArray("routes").getJSONObject(0)
        val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
        val path = (0 until coords.length()).map { coords.getJSONArray(it).let { p -> doubleArrayOf(p.getDouble(0), p.getDouble(1)) } }
        val steps = ArrayList<RouteStep>()
        val legs = r.getJSONArray("legs")
        for (li in 0 until legs.length()) {
            val ss = legs.getJSONObject(li).getJSONArray("steps")
            for (si in 0 until ss.length()) {
                val s = ss.getJSONObject(si)
                val m = s.getJSONObject("maneuver")
                val loc = m.getJSONArray("location")
                val type = m.optString("type")
                steps += RouteStep(
                    instruction = instruction(type, m.optString("modifier"), s.optString("name"), m.optInt("exit", 0),
                        m.optDouble("bearing_after", 0.0)),
                    lat = loc.getDouble(1), lon = loc.getDouble(0),
                    distance = s.optDouble("distance", 0.0),
                    type = type,
                    bearingAfter = m.optDouble("bearing_after", 0.0),
                )
            }
        }
        Route(steps, path, r.optDouble("distance"), r.optDouble("duration"))
    }

    private fun turn(mod: String) = when (mod) {
        "uturn" -> "make a U-turn"
        "sharp right" -> "turn sharp right"
        "right" -> "turn right"
        "slight right" -> "bear right"
        "straight" -> "go straight"
        "slight left" -> "bear left"
        "left" -> "turn left"
        "sharp left" -> "turn sharp left"
        else -> "continue"
    }

    fun instruction(type: String, mod: String, name: String, exit: Int, bearingAfter: Double): String {
        val onto = if (name.isNotBlank()) " onto $name" else ""
        val on = if (name.isNotBlank()) " on $name" else ""
        return when (type) {
            "depart" -> "Head ${Geo.compassWord(bearingAfter)}$on"
            "arrive" -> when (mod) {
                "left" -> "Arrive. The destination is on your left"
                "right" -> "Arrive. The destination is on your right"
                else -> "Arrive at the destination"
            }
            "roundabout", "rotary" -> "At the roundabout, take exit ${if (exit > 0) exit else 1}$onto"
            "exit roundabout", "exit rotary" -> "Leave the roundabout$onto"
            "new name", "continue" -> if (mod == "straight" || mod.isBlank()) "Continue straight$onto" else turn(mod).replaceFirstChar { it.uppercase() } + onto
            "end of road" -> "At the end of the road, ${turn(mod)}$onto"
            "fork" -> "At the fork, ${if (mod.contains("left")) "keep left" else if (mod.contains("right")) "keep right" else "go straight"}$onto"
            else -> turn(mod).replaceFirstChar { it.uppercase() } + onto
        }
    }

    /** Shortest distance (m) from a point to the route path. */
    fun distanceToPath(lat: Double, lon: Double, path: List<DoubleArray>): Double {
        if (path.isEmpty()) return Double.MAX_VALUE
        if (path.size == 1) return Geo.distance(lat, lon, path[0][1], path[0][0])
        val kx = Math.cos(Math.toRadians(lat)) * 111_320.0
        val ky = 110_540.0
        var best = Double.MAX_VALUE
        for (i in 0 until path.size - 1) {
            val ax = (path[i][0] - lon) * kx; val ay = (path[i][1] - lat) * ky
            val bx = (path[i + 1][0] - lon) * kx; val by = (path[i + 1][1] - lat) * ky
            val dx = bx - ax; val dy = by - ay
            val len = dx * dx + dy * dy
            val t = if (len == 0.0) 0.0 else (-(ax * dx + ay * dy) / len).coerceIn(0.0, 1.0)
            val px = ax + t * dx; val py = ay + t * dy
            val d = Math.sqrt(px * px + py * py)
            if (d < best) best = d
        }
        return best
    }
}
