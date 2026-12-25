package com.accessiblemap.map

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityManager

/**
 * Transparent surface laid over the map. One finger sliding over it = "explore":
 * we report the finger position and the map speaks what is under it.
 *
 * With a screen reader (TalkBack, TalkMan/Commentary...) touch exploration is on:
 *  - one finger arrives as HOVER events -> we explore and speak;
 *  - two-finger drags are passed through by the screen reader as ordinary touches ->
 *    we let them fall through to the map underneath, so two fingers move the map.
 * Without a screen reader, one finger explores (turn Explore off to pan by finger).
 */
@SuppressLint("ViewConstructor")
class ExploreOverlay(context: Context) : View(context) {

    var onExplore: ((Float, Float) -> Unit)? = null
    var onExploreEnd: (() -> Unit)? = null
    var exploreOn = true
    /** Set while a line is locked: phase 0 = start, 1 = moved by (dx, dy) pixels, 2 = end. */
    var lockDrag: ((Int, Float, Float) -> Unit)? = null
    private var dragging = false
    private var spent = false        // a finger lifted mid-scroll: ignore the rest of that touch
    /** Finger held still for 3 seconds at (x, y). */
    var onHold: ((Float, Float) -> Unit)? = null
    private var holdX = 0f
    private var holdY = 0f
    private val holdRun = Runnable { onHold?.invoke(holdX, holdY) }

    private fun holdTrack(x: Float, y: Float) {
        if (onHold == null) return
        val dx = x - holdX; val dy = y - holdY
        val slop = 24 * resources.displayMetrics.density
        if (dx * dx + dy * dy > slop * slop || !waiting) {
            removeCallbacks(holdRun)
            holdX = x; holdY = y
            postDelayed(holdRun, 3000)
            waiting = true
        }
    }
    private var waiting = false
    private fun holdCancel() { removeCallbacks(holdRun); waiting = false }
    private var lastX = 0f
    private var lastY = 0f
    private val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager

    init {
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = "Map. Slide one finger to hear streets and places. Two fingers move the map."
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                onExplore?.invoke(event.x, event.y); holdTrack(event.x, event.y)
            }
            MotionEvent.ACTION_HOVER_EXIT -> { onExploreEnd?.invoke(); holdCancel() }
        }
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val lock = lockDrag
        if (lock != null) {
            // locked on a line: scrolling (two fingers with a screen reader) moves along it
            val tb = am.isTouchExplorationEnabled
            fun begin() {
                dragging = true; lastX = event.getX(0); lastY = event.getY(0); lock(0, 0f, 0f)
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { spent = false; if (tb || !exploreOn) { begin(); return true } }
                MotionEvent.ACTION_POINTER_DOWN -> if (!dragging && !spent) {
                    holdCancel(); onExploreEnd?.invoke(); begin(); return true
                }
                MotionEvent.ACTION_MOVE -> if (dragging) {
                    val x = event.getX(0); val y = event.getY(0)
                    lock(1, x - lastX, y - lastY); lastX = x; lastY = y
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> if (dragging) { dragging = false; spent = true; lock(2, 0f, 0f) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) { dragging = false; lock(2, 0f, 0f); return true }
                    if (spent) { spent = false; return true }
                }
            }
            if (dragging || spent) return true
        }
        // Screen reader on: real touches are pass-through gestures -> give them to the map.
        if (am.isTouchExplorationEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                onExplore?.invoke(event.x, event.y)
                if (event.pointerCount == 1) holdTrack(event.x, event.y) else holdCancel()
            }
            MotionEvent.ACTION_POINTER_DOWN -> holdCancel()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { onExploreEnd?.invoke(); holdCancel() }
        }
        return true
    }
}
