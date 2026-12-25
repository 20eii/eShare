package com.eshare.app

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import java.util.WeakHashMap
import java.lang.ref.WeakReference

/**
 * Owns horizontal swipe-to-select for File Manager rows.
 * Android's native long-click detector owns long press so pressed/click
 * lifecycle is not split between ACTION_UP and View.onTouchEvent.
 */
internal object FileManagerSwipeGesture {

    // RecyclerView may detach a holder without a Window attach-state change.
    // Keep the original row drawable and gesture flags so the Adapter can
    // explicitly reset a recycled/detached row.
    private val resetters = WeakHashMap<View, () -> Unit>()

    fun resetTransientState(view: View) {
        val reset = synchronized(resetters) { resetters[view] }
        reset?.invoke()
    }

    fun attach(
        row: View,
        accent: Int,
        rowBackground: Drawable,
        touchSlop: Int,
        swipeCommitDistance: Float,
        swipeVisualLimit: Float,
        isFileSelected: () -> Boolean,
        onSelectRange: () -> Unit,
        onSelectionChanged: () -> Unit,
        onLongPress: () -> Unit
    ) {
        var downX = 0f
        var downY = 0f
        var swipeTracking = false
        var swipeConsumed = false

        val rowReference = WeakReference(row)
        val resetState = {
            rowReference.get()?.let { target ->
                target.parent?.requestDisallowInterceptTouchEvent(false)
                target.background = rowBackground
                target.translationX = 0f
                target.isPressed = false
                target.isSelected = isFileSelected()
                target.cancelLongPress()
                target.refreshDrawableState()
            }
            swipeTracking = false
            swipeConsumed = false
        }
        synchronized(resetters) { resetters[row] = resetState }

        // A holder may detach mid-gesture during a fast scroll or dataset refresh.
        // Restore the original drawable as well as pressed state; ACTION_CANCEL is
        // not guaranteed to reach a child after its parent detaches it.
        row.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) {
                resetState()
            }
        })

        // Let Android schedule/cancel long press through the normal View lifecycle.
        row.setOnLongClickListener {
            // Haptic feedback is issued once by the Activity's selection callback.
            onLongPress()
            true
        }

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
                        // Movement cancels Android's pending native long press.
                        row.cancelLongPress()
                    }
                    if (!swipeTracking &&
                        dx > touchSlop &&
                        dx > abs(dy) * 1.25f
                    ) {
                        swipeTracking = true
                        row.cancelLongPress()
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
                    if (!swipeTracking) {
                        // Let View.onTouchEvent finish click dispatch first. Then explicitly
                        // clear any stale transient pressed state left by nested RecyclerView
                        // touch cancellation, without suppressing performClick().
                        row.post {
                            if (row.isAttachedToWindow) {
                                row.isPressed = false
                                row.isSelected = isFileSelected()
                                row.refreshDrawableState()
                            }
                        }
                        false
                    } else {
                        val dx = event.x - downX
                        val dy = event.y - downY
                        val shouldSelect = dx >= swipeCommitDistance &&
                            dx > abs(dy) * 1.25f
                        row.parent?.requestDisallowInterceptTouchEvent(false)
                        row.background = rowBackground
                        if (shouldSelect) {
                            row.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                            onSelectRange()
                            onSelectionChanged()
                        }
                        row.isPressed = false
                        row.isSelected = isFileSelected()
                        row.refreshDrawableState()
                        row.cancelLongPress()
                        swipeTracking = false
                        swipeConsumed = false
                        true
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (swipeTracking || swipeConsumed) {
                        row.parent?.requestDisallowInterceptTouchEvent(false)
                        row.background = rowBackground
                    }
                    row.isPressed = false
                    row.isSelected = isFileSelected()
                    row.refreshDrawableState()
                    row.cancelLongPress()
                    swipeTracking = false
                    swipeConsumed = false
                    false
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
