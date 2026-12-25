package com.accessiblemap.map

import kotlin.math.abs
import kotlin.math.hypot

/** Something visible on the map: [dx], [dy] = pixels from the middle of the screen (right, down). */
data class Seen(val name: String, val kind: String, val dx: Float, val dy: Float)

/**
 * Words for "auto speak": short, grouped by side, and only what has newly come on screen.
 * "Left: Punjab Bank. Right: Street 5; Al Fatah, supermarket."
 */
class Announcer(private val max: Int = 8, private val middle: Float = 80f) {
    private var said = HashSet<String>()

    fun reset() { said.clear() }

    /**
     * [all] = everything on screen now. [hx], [hy] = direction of travel (east, north) when
     * following a locked line, so left and right are the traveller's; north (up) otherwise.
     * Returns null when nothing new has appeared.
     */
    fun next(all: List<Seen>, hx: Double = 0.0, hy: Double = 1.0): String? {
        val here = all.distinctBy { key(it) }
        // forget what has left the screen, so it is said again when it comes back
        said.retainAll(here.map { key(it) }.toSet())
        val fresh = here.filter { key(it) !in said }.sortedBy { hypot(it.dx, it.dy) }
        if (fresh.isEmpty()) return null
        val now = fresh.take(max)
        now.forEach { said += key(it) }
        val groups = now.groupBy { side(it, hx, hy) }
        val text = SIDES.mapNotNull { s -> groups[s]?.let { l -> "$s: ${l.joinToString("; ") { words(it) }}." } }
            .joinToString(" ")
        val rest = fresh.size - now.size
        return if (rest > 0) "$text $rest more." else text
    }

    private fun key(s: Seen) = "${s.name.lowercase()}|${s.kind}"

    private fun words(s: Seen) =
        if (s.kind.isBlank() || s.name.contains(s.kind.substringAfterLast(' '), ignoreCase = true)) s.name
        else "${s.name}, ${s.kind}"

    private fun side(s: Seen, hx: Double, hy: Double): String {
        if (hypot(s.dx, s.dy) < middle) return "Here"
        val east = s.dx.toDouble(); val north = -s.dy.toDouble()
        val ahead = east * hx + north * hy
        val right = east * hy - north * hx
        return if (abs(right) >= abs(ahead)) { if (right > 0) "Right" else "Left" }
        else { if (ahead > 0) "Ahead" else "Behind" }
    }

    private companion object {
        val SIDES = listOf("Here", "Left", "Right", "Ahead", "Behind")
    }
}
