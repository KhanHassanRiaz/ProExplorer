package com.accessiblemap

import com.accessiblemap.map.LockDrag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Two-finger scroll while locked on a line. dx/dy are finger pixels (right and down positive). */
class LockDragTest {

    @Test fun fingerUpGoesForwardOnSouthboundRoad() {
        val d = LockDrag(hx = 0.0, hy = -1.0, slop = 10.0)
        assertEquals(30.0, d.move(0f, -30f), 1e-6)
    }

    @Test fun sidewaysScrollMovesAlongEastWestRoad() {
        val d = LockDrag(hx = 1.0, hy = 0.0, slop = 10.0)
        // finger moves left = map is looked at further east = forward
        assertEquals(30.0, d.move(-30f, 0f), 1e-6)
    }

    @Test fun fingerTheOtherWayGoesBack() {
        val d = LockDrag(hx = 1.0, hy = 0.0, slop = 10.0)
        assertEquals(-30.0, d.move(30f, 0f), 1e-6)
    }

    @Test fun reversingInsideOneGestureWalksBack() {
        val d = LockDrag(hx = 0.0, hy = -1.0, slop = 10.0)
        d.move(0f, -30f)
        assertEquals(-20.0, d.move(0f, 20f), 1e-6)
    }

    @Test fun smallMovementsAddUpAndNothingIsLost() {
        val d = LockDrag(hx = 0.0, hy = -1.0, slop = 10.0)
        assertEquals(0.0, d.move(0f, -4f), 1e-6)
        assertEquals(0.0, d.move(0f, -4f), 1e-6)
        assertEquals(12.0, d.move(0f, -4f), 1e-6)
    }

    @Test fun scrollAcrossTheRoadStillMovesAlongIt() {
        // road runs east-west, finger goes straight up: forward
        val d = LockDrag(hx = 1.0, hy = 0.0, slop = 10.0)
        assertTrue(d.move(0f, -30f) > 0)
    }
}
