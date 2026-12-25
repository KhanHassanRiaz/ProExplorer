package com.accessiblemap

import com.accessiblemap.map.Focus
import com.accessiblemap.map.LiveStyle
import com.accessiblemap.map.WorldStyle
import org.junit.Test
import java.io.File

/** Writes the generated map styles to build/styles so they can be validated with gl-style-validate. */
class StyleDumpTest {
    @Test
    fun dumpStyles() {
        val dir = File("build/styles").apply { mkdirs() }
        File(dir, "live.json").writeText(LiveStyle.json(false))
        File(dir, "live-overture.json").writeText(LiveStyle.json(false, overtureRelease = "2026-12-16.0"))
        File(dir, "live-google.json").writeText(LiveStyle.json(false, googleTiles = "https://example.invalid/{z}/{x}/{y}"))
        File(dir, "city.json").writeText(LiveStyle.understandCity(false))
        File(dir, "world.json").writeText(WorldStyle.build(Focus.World, """{"type":"FeatureCollection","features":[]}"""))
    }
}
