package com.accessiblemap.map

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Turns one two-finger scroll into a distance along the locked line.
 *
 * The first few pixels decide which way along the line the finger is heading (any direction:
 * an east-west road is followed by scrolling left or right). After that only the finger's
 * movement along that first direction counts, so the walk keeps going round every bend.
 *
 * [hx], [hy] = the line's "forward" direction (east, north). [slop] in pixels.
 */
class LockDrag(private val hx: Double, private val hy: Double, private val slop: Double) {
    private var ux = 0.0
    private var uy = 0.0
    private var sign = 0.0
    // camera movement (east, north) waiting until the direction is clear
    private var ax = 0.0
    private var ay = 0.0

    /** Finger moved [dx], [dy] pixels; returns pixels to walk along the line (negative = back). */
    fun move(dx: Float, dy: Float): Double {
        val east = -dx.toDouble()      // dragging the map left looks further east
        val north = dy.toDouble()      // dragging it up looks further south
        if (sign != 0.0) return sign * (east * ux + north * uy)
        ax += east; ay += north
        val len = hypot(ax, ay)
        if (len < slop) return 0.0
        ux = ax / len; uy = ay / len
        val along = ux * hx + uy * hy
        sign = when {
            abs(along) >= 0.35 -> if (along > 0) 1.0 else -1.0
            // straight across the line: finger up or left means forward
            abs(uy) >= abs(ux) -> if (uy < 0) 1.0 else -1.0
            else -> if (ux > 0) 1.0 else -1.0
        }
        return sign * len
    }
}
