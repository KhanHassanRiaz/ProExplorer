package com.accessiblemap.map

import android.graphics.PointF
import android.graphics.RectF
import com.accessiblemap.audio.Earcon
import com.accessiblemap.audio.Voice
import com.accessiblemap.geo.Geo
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * "Lock" on one long thing (a road, canal, river, railway line): the map centre stays on it,
 * and scrolling moves *along* it, so you can follow it and hear what it passes.
 *
 * [name] null = an unnamed line: then pieces of the same kind that touch each other are joined.
 */
class LineLock(
    private val c: MapController,
    val name: String?,
    private val layer: String,      // vector tile layer: transportation_name, transportation or waterway
    private val cls: String?,
    val kind: String,               // spoken: "road", "canal", "railway"
    seed: List<List<Point>>,
) {
    val label: String get() = name ?: "unnamed $kind"

    // segments as lat1, lon1, lat2, lon2
    private val segs = ArrayList<DoubleArray>()
    private val segKeys = HashSet<String>()
    private val lines = ArrayList<List<Point>>()

    var lat = 0.0; private set
    var lon = 0.0; private set
    /** Unit direction (east, north) that "forward" / finger-up moves to. */
    var hx = 0.0; private set
    var hy = -1.0; private set
    private var moved = 0.0          // metres since the last summary
    private val said = HashMap<String, Pair<Double, Double>>()   // name -> where it was said

    init { seed.forEach { addLine(it) } }

    private fun addLine(pts: List<Point>) {
        if (pts.size < 2) return
        var added = false
        for (i in 0 until pts.size - 1) {
            val a = pts[i]; val b = pts[i + 1]
            val k1 = "%.6f,%.6f,%.6f,%.6f".format(a.latitude(), a.longitude(), b.latitude(), b.longitude())
            val k2 = "%.6f,%.6f,%.6f,%.6f".format(b.latitude(), b.longitude(), a.latitude(), a.longitude())
            if (k1 in segKeys || k2 in segKeys) continue
            segKeys += k1
            segs += doubleArrayOf(a.latitude(), a.longitude(), b.latitude(), b.longitude())
            added = true
        }
        if (added) lines += pts
    }

    private fun linesOf(f: Feature): List<List<Point>> = when (val g = f.geometry()) {
        is LineString -> listOf(g.coordinates())
        is MultiLineString -> g.coordinates()
        else -> emptyList()
    }

    /** Pull more of the line from the map tiles loaded on the phone (they load as the map moves). */
    fun refresh() {
        if (segs.size > 30000) return
        val fs = try {
            c.style?.getSourceAs<VectorSource>("omt")?.querySourceFeatures(arrayOf(layer), null) ?: emptyList()
        } catch (e: Exception) { emptyList() }
        if (name != null) {
            for (f in fs) if (f.name() == name) linesOf(f).forEach { addLine(it) }
        } else {
            // unnamed: join pieces of the same class that touch what we already have
            val same = fs.filter { it.name() == null && it.str("class") == cls }.map { linesOf(it) }
            var grew = true
            var rounds = 0
            while (grew && rounds++ < 6) {
                grew = false
                val ends = HashSet<String>()
                for (s in segs) { ends += key(s[0], s[1]); ends += key(s[2], s[3]) }
                for (ls in same) for (pts in ls) {
                    if (pts.any { key(it.latitude(), it.longitude()) in ends }) {
                        val before = segs.size
                        addLine(pts)
                        if (segs.size > before) grew = true
                    }
                }
            }
        }
        draw()
    }

    private fun key(la: Double, lo: Double) = "%.5f,%.5f".format(la, lo)

    /** Show the locked line in bright yellow on top of the roads (below the labels). */
    fun draw() {
        val st = c.style ?: return
        val fc = FeatureCollection.fromFeature(Feature.fromGeometry(MultiLineString.fromLngLats(lines)))
        val src = st.getSourceAs<GeoJsonSource>(SRC)
        if (src != null) { src.setGeoJson(fc); return }
        st.addSource(GeoJsonSource(SRC, fc))
        val layer = LineLayer(LAYER, SRC).withProperties(
            PropertyFactory.lineColor("#FFEA00"), PropertyFactory.lineWidth(10f),
            PropertyFactory.lineOpacity(0.75f), PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
        )
        val firstLabel = st.layers.firstOrNull { it is SymbolLayer }?.id
        if (firstLabel != null) st.addLayerBelow(layer, firstLabel) else st.addLayer(layer)
    }

    fun remove() {
        val st = c.style ?: return
        try { st.removeLayer(LAYER); st.removeSource(SRC) } catch (_: Exception) {}
    }

    // ---- flat metres around a point, good enough for a few kilometres ----
    private fun mx(lo: Double, lo0: Double, la0: Double) = (lo - lo0) * 111320.0 * cos(Math.toRadians(la0))
    private fun my(la: Double, la0: Double) = (la - la0) * 110540.0

    private class Hit(val x: Double, val y: Double, val d: Double, val tx: Double, val ty: Double)

    /** Nearest point on the line to (x, y) metres around (la0, lo0); prefers pieces running along (ax, ay). */
    private fun snap(la0: Double, lo0: Double, x: Double, y: Double, ax: Double, ay: Double, maxD: Double): Hit? {
        val dLat = maxD / 110540.0 * 3
        val dLon = maxD / (111320.0 * cos(Math.toRadians(la0))) * 3
        var best: Hit? = null
        var bestScore = Double.MAX_VALUE
        for (s in segs) {
            if (minOf(s[0], s[2]) > la0 + dLat + abs(y) / 110540.0 || maxOf(s[0], s[2]) < la0 - dLat - abs(y) / 110540.0) continue
            if (minOf(s[1], s[3]) > lo0 + dLon + abs(x) / 80000.0 || maxOf(s[1], s[3]) < lo0 - dLon - abs(x) / 80000.0) continue
            val x1 = mx(s[1], lo0, la0); val y1 = my(s[0], la0)
            val x2 = mx(s[3], lo0, la0); val y2 = my(s[2], la0)
            val dx = x2 - x1; val dy = y2 - y1
            val len2 = dx * dx + dy * dy
            if (len2 < 1e-6) continue
            val t = (((x - x1) * dx + (y - y1) * dy) / len2).coerceIn(0.0, 1.0)
            val px = x1 + t * dx; val py = y1 + t * dy
            val d = sqrt((px - x) * (px - x) + (py - y) * (py - y))
            if (d > maxD) continue
            val len = sqrt(len2)
            val tx = dx / len; val ty = dy / len
            val score = d - 4.0 * abs(tx * ax + ty * ay)
            if (score < bestScore) { bestScore = score; best = Hit(px, py, d, tx, ty) }
        }
        return best
    }

    /** Put the lock on the line at the point nearest to (la, lo). False if the line is not near. */
    fun start(la: Double, lo: Double): Boolean {
        val h = snap(la, lo, 0.0, 0.0, 0.0, 0.0, 400.0) ?: return false
        lat = la + h.y / 110540.0
        lon = lo + h.x / (111320.0 * cos(Math.toRadians(la)))
        // forward = towards the bottom of the screen (south), or east for an east-west line
        var tx = h.tx; var ty = h.ty
        if (abs(ty) >= abs(tx) * 0.5) { if (ty > 0) { tx = -tx; ty = -ty } } else if (tx < 0) { tx = -tx; ty = -ty }
        hx = tx; hy = ty
        moved = 0.0
        said.clear()
        c.map?.moveCamera(CameraUpdateFactory.newLatLng(LatLng(lat, lon)))
        return true
    }

    /** Which way forward goes, as a compass word. */
    fun forwardWord(): String = Geo.compassWord((Math.toDegrees(kotlin.math.atan2(hx, hy)) + 360) % 360)

    /**
     * Walk [metres] along the line (negative = backwards). Returns false when the line ends
     * (or the rest of it is not loaded yet).
     */
    fun walk(metres: Double): Boolean {
        val sign = if (metres < 0) -1.0 else 1.0
        var dx = hx * sign; var dy = hy * sign
        var left = abs(metres)
        var ok = true
        var stuck = 0
        while (left > 0.01) {
            val step = minOf(4.0, left)
            val h = snap(lat, lon, dx * step, dy * step, dx, dy, 10.0)
            if (h == null) { ok = false; break }
            val adv = h.x * dx + h.y * dy
            if (adv < 0.3) { if (++stuck >= 3) { ok = false; break } } else stuck = 0
            var tx = h.tx; var ty = h.ty
            if (tx * dx + ty * dy < 0) { tx = -tx; ty = -ty }
            val la0 = lat
            lat += h.y / 110540.0
            lon += h.x / (111320.0 * cos(Math.toRadians(la0)))
            dx = tx; dy = ty
            left -= step
            moved += step
            checkAround()
        }
        hx = dx * sign; hy = dy * sign
        c.map?.moveCamera(CameraUpdateFactory.newLatLng(LatLng(lat, lon)))
        return ok
    }

    /** Move by a screen fraction (Forward / Back buttons): a third of the screen height. */
    fun walkScreens(fraction: Double): Boolean {
        val m = c.map ?: return false
        val v = c.view ?: return false
        val mpp = m.projection.getMetersPerPixelAtLatitude(lat)
        return walk(v.height * fraction * mpp)
    }

    /** Walk the distance of [px] screen pixels along the line, at the same speed as moving the map. */
    fun walkPixels(px: Double): Boolean {
        val m = c.map ?: return false
        return walk(px * m.projection.getMetersPerPixelAtLatitude(lat))
    }

    private var lastCheck = 0.0

    /** Say crossing roads and places right beside the line as we pass them. */
    private fun checkAround() {
        if (moved - lastCheck < 12) return
        lastCheck = moved
        val m = c.map ?: return
        val p = m.projection.toScreenLocation(LatLng(lat, lon))
        val density = c.view?.resources?.displayMetrics?.density ?: 1f
        fun q(r: Float, vararg layers: String): List<Feature> = try {
            m.queryRenderedFeatures(RectF(p.x - r * density, p.y - r * density, p.x + r * density, p.y + r * density), *layers)
        } catch (e: Exception) { emptyList() }

        for (f in q(10f, "q-roadname", "waterway", "rail")) {
            val n = f.name() ?: continue
            if (n == name || !fresh(n)) continue
            Voice.play(Earcon.WAY)
            Voice.speak("Crossing $n")
            return
        }
        for (f in q(18f, "poi-dot", "ov-dot")) {
            val n = f.name() ?: continue
            if (!fresh(n)) continue
            val g = f.geometry() as? Point ?: continue
            Voice.play(Earcon.POINT)
            Voice.speak("$n, ${side(g.latitude(), g.longitude())}")
            return
        }
    }

    /** True the first time a name comes up here (again after 300 m). */
    private fun fresh(n: String): Boolean {
        val w = said[n]
        if (w != null && Geo.distance(w.first, w.second, lat, lon) < 300) return false
        said[n] = lat to lon
        return true
    }

    /** "on the left" / "on the right" seen while moving forward. */
    private fun side(la: Double, lo: Double): String {
        val x = mx(lo, lon, lat); val y = my(la, lat)
        return if (hx * y - hy * x > 0) "on the left" else "on the right"
    }

    /** Spoken after a move: how far, which way, what is beside the line. */
    fun summary(withPlaces: Boolean = true): String {
        val parts = ArrayList<String>()
        parts += "$label, heading ${forwardWord()}"
        val m = c.map
        if (m != null && withPlaces) {
            val near = MapPlaces.nearby(c, lat, lon, 120.0).first.take(2)
            if (near.isNotEmpty()) parts += near.joinToString("; ") {
                "${it.name}, ${Geo.formatDistance(Geo.distance(lat, lon, it.lat, it.lon))} ${side(it.lat, it.lon)}"
            }
        }
        moved = 0.0; lastCheck = 0.0
        return parts.joinToString(". ")
    }

    companion object {
        private const val SRC = "locked-src"
        private const val LAYER = "locked-line"

        /**
         * The long thing to lock on, from what the finger last touched (or the map centre):
         * a named road first, then a river or canal, then an unnamed road or railway.
         */
        fun pick(c: MapController, hits: Map<String, Feature>): LineLock? {
            fun lines(f: Feature): List<List<Point>> = when (val g = f.geometry()) {
                is LineString -> listOf(g.coordinates())
                is MultiLineString -> g.coordinates()
                else -> emptyList()
            }
            hits["roadname"]?.let { f ->
                val n = f.name() ?: return@let
                val cls = f.str("class")
                val kind = if (cls == "rail" || cls == "transit") "railway line" else LiveStyle.roadKind(cls)
                return LineLock(c, n, "transportation_name", cls, kind, lines(f))
            }
            hits["water"]?.let { f ->
                if (lines(f).isEmpty()) return@let          // a lake, not a river
                val cls = f.str("class")
                return LineLock(c, f.name(), "waterway", cls, cls?.replace('_', ' ') ?: "waterway", lines(f))
            }
            hits["road"]?.let { f ->
                if (lines(f).isEmpty()) return@let
                val cls = f.str("class")
                val kind = if (cls == "rail" || cls == "transit") "railway line" else LiveStyle.roadKind(cls)
                return LineLock(c, f.name(), "transportation", cls, kind, lines(f))
            }
            return null
        }
    }
}
