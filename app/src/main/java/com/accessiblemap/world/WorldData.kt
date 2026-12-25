package com.accessiblemap.world

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class CountryInfo(
    val id: String,
    val name: String,
    val longName: String?,
    val continent: String,
    val subregion: String?,
    val pop: Long,
    val capital: String?,
    val bbox: DoubleArray,
    val neighbours: List<String>,
    val seas: List<String>,
    val rivers: List<String>,
    val regions: List<Pair<String, String>>,
    val peaks: List<Pair<String, Int>>,
    val cities: List<Triple<String, Long, String?>>,
)

class ContinentInfo(
    val name: String,
    val bbox: DoubleArray,
    val countries: List<String>,
    val largest: List<String>,
    val pop: Long,
    val oceans: List<String>,
    val seas: List<String>,
    val regions: List<Pair<String, String>>,
    val rivers: List<String>,
    val connections: List<String>,
    val crossBorders: List<String>,
)

class City(
    val name: String,
    val country: String,
    val pop: Long,
    val capital: Boolean,
    val admin1: String?,
    val lat: Double,
    val lon: Double,
)

/** Offline Natural Earth data bundled in assets/world (built by tools/build_world_data.py). */
object WorldData {
    lateinit var countries: Map<String, CountryInfo> private set
    lateinit var continents: Map<String, ContinentInfo> private set
    lateinit var cities: List<City> private set
    private var loaded = false

    val continentOrder = listOf("Asia", "Africa", "North America", "South America", "Antarctica", "Europe", "Oceania")

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        val a = context.assets
        val idx = JSONObject(a.open("world/index.json").bufferedReader().readText())

        val cs = idx.getJSONObject("countries")
        val cmap = LinkedHashMap<String, CountryInfo>()
        for (id in cs.keys()) {
            val o = cs.getJSONObject(id)
            cmap[id] = CountryInfo(
                id = id,
                name = o.getString("name"),
                longName = o.optString("long").takeIf { it.isNotBlank() && it != "null" },
                continent = o.getString("continent"),
                subregion = o.optString("subregion").takeIf { it.isNotBlank() && it != "null" },
                pop = o.optLong("pop"),
                capital = o.optString("capital").takeIf { it.isNotBlank() && it != "null" },
                bbox = o.getJSONArray("bbox").doubles(),
                neighbours = o.getJSONArray("neighbours").strings(),
                seas = o.getJSONArray("seas").strings(),
                rivers = o.getJSONArray("rivers").strings(),
                regions = o.getJSONArray("regions").pairs(),
                peaks = o.getJSONArray("peaks").let { arr ->
                    (0 until arr.length()).map { arr.getJSONArray(it).let { p -> p.getString(0) to p.getInt(1) } }
                },
                cities = o.getJSONArray("cities").let { arr ->
                    (0 until arr.length()).map {
                        arr.getJSONArray(it).let { p -> Triple(p.getString(0), p.getLong(1), p.optString(2).takeIf { s -> s.isNotBlank() && s != "null" }) }
                    }
                },
            )
        }
        countries = cmap

        val ct = idx.getJSONObject("continents")
        val cont = LinkedHashMap<String, ContinentInfo>()
        for (name in ct.keys()) {
            val o = ct.getJSONObject(name)
            cont[name] = ContinentInfo(
                name = name,
                bbox = o.getJSONArray("bbox").doubles(),
                countries = o.getJSONArray("countries").strings(),
                largest = o.getJSONArray("largest").strings(),
                pop = o.optLong("pop"),
                oceans = o.getJSONArray("oceans").strings(),
                seas = o.getJSONArray("seas").strings(),
                regions = o.getJSONArray("regions").pairs(),
                rivers = o.getJSONArray("rivers").strings(),
                connections = o.getJSONArray("connections").strings(),
                crossBorders = o.getJSONArray("crossBorders").strings(),
            )
        }
        continents = cont

        val fc = JSONObject(a.open("world/cities.geojson").bufferedReader().readText()).getJSONArray("features")
        cities = (0 until fc.length()).map {
            val f = fc.getJSONObject(it)
            val p = f.getJSONObject("properties")
            val c = f.getJSONObject("geometry").getJSONArray("coordinates")
            City(
                name = p.getString("name"),
                country = p.optString("country"),
                pop = p.optLong("pop"),
                capital = p.optInt("capital") == 1,
                admin1 = p.optString("admin1").takeIf { s -> s.isNotBlank() && s != "null" },
                lat = c.getDouble(1),
                lon = c.getDouble(0),
            )
        }.sortedBy { it.name.lowercase() }
        loaded = true
    }

    fun countryName(id: String?) = id?.let { countries[it]?.name } ?: ""

    /**
     * Label points (GeoJSON text) for plains, basins, deltas, straits and channels, which the
     * bundled labels file does not have. Worked out once from the shapes themselves.
     */
    @Volatile private var extra: String? = null
    fun extraLabels(context: Context): String {
        extra?.let { return it }
        val out = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        fun add(file: String, kinds: Set<String>) {
            val fc = JSONObject(context.assets.open(file).bufferedReader().readText()).getJSONArray("features")
            for (i in 0 until fc.length()) {
                val f = fc.getJSONObject(i)
                val p = f.getJSONObject("properties")
                val kind = p.optString("kind")
                if (kind !in kinds) continue
                val pt = interiorPoint(f.getJSONObject("geometry")) ?: continue
                if (!first) out.append(',')
                first = false
                out.append("""{"type":"Feature","properties":{"kind":${JSONObject.quote(kind)},"name":${JSONObject.quote(p.optString("name"))}},""")
                out.append(""""geometry":{"type":"Point","coordinates":[${pt.first},${pt.second}]}}""")
            }
        }
        add("world/regions.geojson", setOf("plain", "basin", "delta", "valley", "lowland", "peninsula"))
        add("world/marine.geojson", setOf("strait", "channel"))
        out.append("]}")
        return out.toString().also { extra = it }
    }

    /** A point inside the biggest part of a (multi)polygon: its centroid, or a vertex average if that falls outside. */
    private fun interiorPoint(g: JSONObject): Pair<Double, Double>? {
        val polys: List<JSONArray> = when (g.optString("type")) {
            "Polygon" -> listOf(g.getJSONArray("coordinates"))
            "MultiPolygon" -> g.getJSONArray("coordinates").let { a -> (0 until a.length()).map { a.getJSONArray(it) } }
            else -> return null
        }
        val rings = polys.map { it.getJSONArray(0) }
        fun area(r: JSONArray): Double {
            var s = 0.0
            for (i in 0 until r.length() - 1) {
                val a = r.getJSONArray(i); val b = r.getJSONArray(i + 1)
                s += a.getDouble(0) * b.getDouble(1) - b.getDouble(0) * a.getDouble(1)
            }
            return s / 2
        }
        val ring = rings.maxByOrNull { kotlin.math.abs(area(it)) } ?: return null
        val a = area(ring)
        var cx = 0.0; var cy = 0.0
        for (i in 0 until ring.length() - 1) {
            val p = ring.getJSONArray(i); val q = ring.getJSONArray(i + 1)
            val k = p.getDouble(0) * q.getDouble(1) - q.getDouble(0) * p.getDouble(1)
            cx += (p.getDouble(0) + q.getDouble(0)) * k
            cy += (p.getDouble(1) + q.getDouble(1)) * k
        }
        if (a != 0.0) { cx /= 6 * a; cy /= 6 * a }
        fun inside(x: Double, y: Double): Boolean {
            var c = false
            var j = ring.length() - 1
            for (i in 0 until ring.length()) {
                val pi = ring.getJSONArray(i); val pj = ring.getJSONArray(j)
                val xi = pi.getDouble(0); val yi = pi.getDouble(1); val xj = pj.getDouble(0); val yj = pj.getDouble(1)
                if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
                j = i
            }
            return c
        }
        if (a != 0.0 && inside(cx, cy)) return round(cx) to round(cy)
        // fall back to the middle of the ring's points, else simply one of its points
        var mx = 0.0; var my = 0.0
        for (i in 0 until ring.length()) { mx += ring.getJSONArray(i).getDouble(0); my += ring.getJSONArray(i).getDouble(1) }
        mx /= ring.length(); my /= ring.length()
        if (inside(mx, my)) return round(mx) to round(my)
        val v = ring.getJSONArray(ring.length() / 2)
        return round(v.getDouble(0)) to round(v.getDouble(1))
    }

    private fun round(d: Double) = Math.round(d * 1000) / 1000.0

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
    private fun JSONArray.doubles() = DoubleArray(length()) { getDouble(it) }
    private fun JSONArray.pairs() = (0 until length()).map { getJSONArray(it).let { p -> p.getString(0) to p.getString(1) } }
}
