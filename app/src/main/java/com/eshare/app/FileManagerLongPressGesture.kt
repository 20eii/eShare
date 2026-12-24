package com.eshare.app

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * Detects a stationary long press by elapsed touch duration.
 * The callback runs only on ACTION_UP, never while the finger is still down.
 */
internal object FileManagerLongPressGesture {
    fun attach(view: View, touchSlop: Int, onLongPress: () -> Unit) {
        var downX = 0f
        var downY = 0f
        var downTime = 0L
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    downTime = event.eventTime
                    moved = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                        moved = true
                    }
                    false
                }
                MotionEvent.ACTION_UP -> {
                    val shouldLongPress = !moved &&
                        event.eventTime - downTime >= ViewConfiguration.getLongPressTimeout()
                    if (shouldLongPress) {
                        onLongPress()
                        true
                    } else false
                }
                MotionEvent.ACTION_CANCEL -> {
                    moved = true
                    false
                }
                else -> false
            }
        }
    }
}
