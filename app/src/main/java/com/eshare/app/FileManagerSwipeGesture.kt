package com.eshare.app

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Owns the horizontal swipe-to-select gesture for File Manager list rows.
 * Selection and rendering remain delegated to the activity.
 */
internal object FileManagerSwipeGesture {

    fun attach(
        row: View,
        accent: Int,
        rowBackground: Drawable,
        touchSlop: Int,
        swipeCommitDistance: Float,
        swipeVisualLimit: Float,
        isFileSelected: () -> Boolean,
        onSelectRange: () -> Unit,
        onSelectionChanged: () -> Unit
    ) {
        var downX = 0f
        var downY = 0f
        var swipeTracking = false
        var swipeConsumed = false

        row.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    swipeTracking = false
                    swipeConsumed = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        row.cancelLongPress()
                    }
                    if (!swipeTracking &&
                        dx > touchSlop &&
                        dx > abs(dy) * 1.25f
                    ) {
                        swipeTracking = true
                        row.parent?.requestDisallowInterceptTouchEvent(true)
                        row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    }
                    if (swipeTracking) {
                        val travel = dx.coerceIn(0f, swipeVisualLimit)
                        val progress = (travel / swipeCommitDistance).coerceIn(0f, 1f)
                        row.translationX = 0f
                        row.background = rowSwipeBackground(
                            if (progress >= 1f) Color.parseColor("#315B48")
                            else Color.parseColor("#20382D"),
                            accent
                        )
                        swipeConsumed = true
                        true
                    } else false
                }
                MotionEvent.ACTION_UP -> {
                    if (swipeTracking) {
                        val dx = event.x - downX
                        val dy = event.y - downY
                        val shouldSelect = dx >= swipeCommitDistance &&
                            dx > abs(dy) * 1.25f
                        row.parent?.requestDisallowInterceptTouchEvent(false)
                        row.background = rowBackground
                        row.isSelected = isFileSelected() || shouldSelect
                        row.refreshDrawableState()
                        if (shouldSelect) {
                            row.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                            onSelectRange()
                            onSelectionChanged()
                        }
                        swipeTracking = false
                        swipeConsumed = false
                        true
                    } else {
                        val consumed = swipeConsumed
                        swipeConsumed = false
                        consumed
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (swipeTracking || swipeConsumed) {
                        row.parent?.requestDisallowInterceptTouchEvent(false)
                        row.background = rowBackground
                        row.isSelected = isFileSelected()
                        row.refreshDrawableState()
                    }
                    swipeTracking = false
                    val consumed = swipeConsumed
                    swipeConsumed = false
                    consumed
                }
                else -> swipeTracking
            }
        }
    }

    private fun rowSwipeBackground(color: Int, accent: Int): Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = 12f
            setStroke(1, accent)
        }
}
