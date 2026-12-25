package com.accessiblemap.geo

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val R = 6_371_000.0

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * R * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Bearing in degrees, 0 = north, clockwise. */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    private val compass = listOf(
        "north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"
    )

    fun compassWord(bearing: Double): String = compass[((bearing + 22.5) / 45).toInt() % 8]

    /** Clock position relative to a heading (e.g. phone direction). 12 = straight ahead. */
    fun clock(bearing: Double, heading: Double): String {
        var rel = (bearing - heading + 360) % 360
        var h = (rel / 30).roundToInt()
        if (h == 0) h = 12
        return "$h o'clock"
    }

    fun formatDistance(m: Double): String = when {
        m < 15 -> "here"
        m < 1000 -> "${(m / 5).roundToInt() * 5} metres"
        m < 10_000 -> "%.1f kilometres".format(m / 1000)
        else -> "${(m / 1000).roundToInt()} kilometres"
    }

    fun formatPopulation(p: Long): String = when {
        p >= 1_000_000_000 -> "%.2f billion people".format(p / 1e9)
        p >= 1_000_000 -> "%.1f million people".format(p / 1e6)
        p >= 1000 -> "${(p / 1000)} thousand people"
        p > 0 -> "$p people"
        else -> ""
    }
}
