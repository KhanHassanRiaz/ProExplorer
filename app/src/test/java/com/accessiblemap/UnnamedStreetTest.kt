package com.accessiblemap

import com.accessiblemap.map.LiveStyle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point

class UnnamedStreetTest {
    private fun feature(vararg props: Pair<String, String>) =
        Feature.fromGeometry(Point.fromLngLat(74.0, 31.0)).apply { props.forEach { addStringProperty(it.first, it.second) } }

    private val street = "road" to feature("class" to "minor")

    @Test fun unnamedStreetSaysTheNamedRoadAndAPlaceBesideIt() {
        val said = LiveStyle.describer()(
            mapOf(street, "nearroad" to feature("name" to "Ferozepur Road"), "nearpoi" to feature("@name" to "Al Fatah"))
        )
        assertEquals("street without a name, off Ferozepur Road, near Al Fatah", said?.text)
    }

    @Test fun placeAloneStillHelps() {
        val said = LiveStyle.describer()(mapOf(street, "nearpoi" to feature("name" to "Al Fatah")))
        assertEquals("street without a name, near Al Fatah", said?.text)
    }

    @Test fun movingPastAnotherShopDoesNotRepeatTheStreet() {
        val d = LiveStyle.describer()
        val first = d(mapOf(street, "nearpoi" to feature("name" to "Al Fatah")))
        val second = d(mapOf(street, "nearpoi" to feature("name" to "Punjab Bank")))
        assertEquals(first?.key, second?.key)
    }
}
