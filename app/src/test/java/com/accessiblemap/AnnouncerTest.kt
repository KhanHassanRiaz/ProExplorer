package com.accessiblemap

import com.accessiblemap.map.Announcer
import com.accessiblemap.map.Seen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** dx, dy = screen offset from the middle of the map (right and down positive). */
class AnnouncerTest {

    @Test fun saysSideAndSkipsKindAlreadyInName() {
        val a = Announcer()
        val text = a.next(
            listOf(
                Seen("Punjab Bank", "bank", dx = -200f, dy = 10f),
                Seen("Street 5", "street", dx = 250f, dy = 0f),
                Seen("Al Fatah", "supermarket", dx = 260f, dy = 20f),
            )
        )
        assertEquals("Left: Punjab Bank. Right: Street 5; Al Fatah, supermarket.", text)
    }

    @Test fun topBottomAndMiddle() {
        val a = Announcer()
        val text = a.next(
            listOf(
                Seen("Mall Road", "main road", dx = 0f, dy = 5f),
                Seen("Lahore Zoo", "zoo", dx = 0f, dy = -300f),
                Seen("GPO", "post office", dx = 10f, dy = 300f),
            )
        )
        assertEquals("Here: Mall Road. Ahead: Lahore Zoo. Behind: GPO, post office.", text)
    }

    @Test fun onlyNewThingsAreSpokenAfterScrolling() {
        val a = Announcer()
        val bank = Seen("Punjab Bank", "bank", dx = -200f, dy = 0f)
        a.next(listOf(bank))
        assertNull(a.next(listOf(bank)))
        assertEquals("Right: Al Fatah, supermarket.", a.next(listOf(bank, Seen("Al Fatah", "supermarket", 200f, 0f))))
    }

    @Test fun somethingThatLeftTheScreenIsSpokenAgain() {
        val a = Announcer()
        val bank = Seen("Punjab Bank", "bank", dx = -200f, dy = 0f)
        a.next(listOf(bank))
        a.next(emptyList())
        assertEquals("Left: Punjab Bank.", a.next(listOf(bank)))
    }

    @Test fun longListsAreCutAndTheRestComesNextTime() {
        val a = Announcer(max = 2)
        val all = (1..3).map { Seen("Shop $it", "shop", dx = 100f * it, dy = 0f) }
        assertEquals("Right: Shop 1; Shop 2. 1 more.", a.next(all))
        assertEquals("Right: Shop 3.", a.next(all))
    }

    @Test fun whileLockedSidesFollowTheDirectionOfTravel() {
        // heading south: what is on the screen's right is on the traveller's left
        val a = Announcer()
        assertEquals("Left: Punjab Bank.", a.next(listOf(Seen("Punjab Bank", "bank", 200f, 0f)), hx = 0.0, hy = -1.0))
    }
}
