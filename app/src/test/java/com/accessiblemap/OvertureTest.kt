package com.accessiblemap

import com.accessiblemap.map.LiveStyle
import com.accessiblemap.net.Overture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OvertureTest {
    @Test fun categoriesAreSpokenShortly() {
        assertEquals("bank", Overture.kindWord("bank_or_credit_union"))
        assertEquals("clothing shop", Overture.kindWord("fashion_and_apparel_store"))
        assertEquals("shopping mall", Overture.kindWord("shopping_mall"))
        assertEquals("place", Overture.kindWord(null))
    }

    @Test fun openMapGetsOverturePlacesButGoogleMapDoesNot() {
        val open = LiveStyle.json(false, overtureRelease = "2026-12-16.0")
        assertTrue(open.contains("pmtiles://https://tiles.overturemaps.org/2026-12-16.0/places.pmtiles"))
        assertTrue(open.contains("\"ov-dot\""))
        assertFalse(LiveStyle.json(false, googleTiles = "x", overtureRelease = "2026-12-16.0").contains("ov-dot"))
        assertFalse(LiveStyle.json(false).contains("ov-dot"))
    }
}
