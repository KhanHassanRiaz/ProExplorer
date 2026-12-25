package com.accessiblemap.map

import android.graphics.PointF
import android.graphics.RectF
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Geometry
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.MultiPoint
import org.maplibre.geojson.MultiPolygon
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/** Everything with a name that is drawn on the screen right now, and where it is on the screen. */
fun MapController.onScreen(): List<Seen> {
    val m = map ?: return emptyList()
    val v = view ?: return emptyList()
    val w = v.width.toFloat()
    val h = v.height.toFloat()
    if (w == 0f || h == 0f) return emptyList()
    val screen = RectF(0f, 0f, w, h)
    val found = HashMap<String, Pair<Seen, Float>>()

    fun add(kind: (Feature) -> String, vararg layers: String, byName: Boolean = false) {
        val list = try { m.queryRenderedFeatures(screen, *layers) } catch (e: Exception) { emptyList() }
        for (f in list) {
            val n = f.name() ?: continue
            val (p, d) = closest(m, f.geometry(), screen) ?: continue
            val k = kind(f).replace('_', ' ')
            // a shop known to two sources is one shop
            val key = if (byName) n.lowercase() else "${n.lowercase()}|$k"
            val old = found[key]
            if (old == null || d < old.second) found[key] = Seen(n, k, p.x - w / 2f, p.y - h / 2f) to d
        }
    }
    add({ it.placeKind() }, "poi-dot", "ov-dot", byName = true)
    add({ LiveStyle.roadKind(it.str("class")) }, "q-roadname")
    add({ it.str("class") ?: "waterway" }, "waterway")
    add({ it.str("class") ?: "water" }, "water-label")
    add({ "park" }, "park")
    add({ it.str("class") ?: "area" }, "place-label")
    return found.values.map { it.first }
}

/** The part of a feature nearest the middle of the screen (and its squared distance), if visible. */
private fun closest(m: MapLibreMap, g: Geometry?, screen: RectF): Pair<PointF, Float>? {
    val cx = screen.centerX()
    val cy = screen.centerY()
    var best: PointF? = null
    var bestD = Float.MAX_VALUE
    fun take(x: Float, y: Float) {
        if (!screen.contains(x, y)) return
        val d = (x - cx) * (x - cx) + (y - cy) * (y - cy)
        if (d < bestD) { bestD = d; best = PointF(x, y) }
    }
    fun walk(points: List<Point>) {
        var a: PointF? = null
        for (p in points) {
            val b = m.projection.toScreenLocation(LatLng(p.latitude(), p.longitude()))
            take(b.x, b.y)
            a?.let { s ->
                val dx = b.x - s.x
                val dy = b.y - s.y
                val len = dx * dx + dy * dy
                if (len > 0f) {
                    val t = (((cx - s.x) * dx + (cy - s.y) * dy) / len).coerceIn(0f, 1f)
                    take(s.x + t * dx, s.y + t * dy)
                }
            }
            a = b
        }
    }
    when (g) {
        is Point -> walk(listOf(g))
        is MultiPoint -> g.coordinates().forEach { walk(listOf(it)) }
        is LineString -> walk(g.coordinates())
        is MultiLineString -> g.coordinates().forEach { walk(it) }
        is Polygon -> g.coordinates().forEach { walk(it) }
        is MultiPolygon -> g.coordinates().forEach { poly -> poly.forEach { walk(it) } }
        else -> {}
    }
    return best?.let { it to bestD }
}
