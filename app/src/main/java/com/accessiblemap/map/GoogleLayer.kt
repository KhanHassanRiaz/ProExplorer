package com.accessiblemap.map

import com.accessiblemap.geo.Geo
import com.accessiblemap.net.Google
import com.accessiblemap.net.GooglePlace
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/**
 * Google places for the part of the map you are looking at. Kept only in memory while the live
 * map is open (Google does not allow storing them). Each load is one billed request, so it only
 * asks again after the map has really moved.
 */
class GoogleLayer(private val c: MapController) {
    private val found = LinkedHashMap<String, Feature>()
    private var at: LatLng? = null
    private var radiusAt = 0.0
    private val oneAtATime = Mutex()
    private var generation = 0       // goes up on clear(), so a late answer is thrown away

    fun clear() {
        generation++
        found.clear()
        at = null
        c.googlePlaces = null
    }

    /** Draw what we already have into the (new) map style. */
    fun show() {
        c.style?.getSourceAs<GeoJsonSource>("gpoi")
            ?.setGeoJson(FeatureCollection.fromFeatures(found.values.toList()))
    }

    /** True if Google was asked. A failed request is not repeated until the map moves again. */
    suspend fun load(key: String, urdu: Boolean): Boolean = oneAtATime.withLock {
        val m = c.map ?: return false
        if (c.view == null) return false
        val centre = m.cameraPosition.target ?: return false
        if (m.cameraPosition.zoom < 14.5) return false
        val corner = m.projection.fromScreenLocation(android.graphics.PointF(0f, 0f))
        val radius = Geo.distance(centre.latitude, centre.longitude, corner.latitude, corner.longitude)
            .coerceIn(80.0, 600.0)
        val last = at
        if (last != null && radius > radiusAt * 0.6 && radius < radiusAt * 1.6 &&
            Geo.distance(last.latitude, last.longitude, centre.latitude, centre.longitude) < radiusAt * 0.4
        ) return false
        at = centre
        radiusAt = radius
        val asked = generation
        val list = Google.nearby(key, centre.latitude, centre.longitude, radius, urdu)
        if (asked == generation) add(list)
        true
    }

    private fun add(list: List<GooglePlace>) {
        for (p in list) {
            found[p.id] = Feature.fromGeometry(Point.fromLngLat(p.place.lon, p.place.lat)).apply {
                addStringProperty("name", p.place.name)
                addStringProperty("subclass", p.place.kind)
                addStringProperty("class", p.type)
            }
        }
        while (found.size > 300) found.remove(found.keys.first())
        c.googlePlaces = found.values.toList()
        show()
    }
}
