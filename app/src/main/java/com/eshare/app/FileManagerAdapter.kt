package com.eshare.app

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView

/**
 * RecyclerView adapter dedicated to File Manager item rendering.
 *
 * The activity owns file operations and creates row/tile views. This adapter
 * owns only holder lifecycle and preserves GridLayoutManager's measured width.
 */
internal fun interface FileManagerSelectionBinder {
    fun bindSelection()
}

internal class FileManagerAdapter(
    private val prepareItemView: (View) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    // Adapter reads an immutable snapshot; the Activity may rebuild its working list
    // without exposing a half-cleared dataset to RecyclerView during a fling.
    private var items: List<FileManagerRenderItem> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submitItems(newItems: List<FileManagerRenderItem>) {
        items = newItems.toList()
        notifyDataSetChanged()
    }

    /** Find the binder anywhere inside a holder; List rows are nested in rowContainer. */
    private fun bindSelectionIn(view: View): Boolean {
        val binder = view.tag as? FileManagerSelectionBinder
        if (binder != null) {
            binder.bindSelection()
            return true
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                if (bindSelectionIn(view.getChildAt(index))) return true
            }
        }
        return false
    }

    /** Update selection visuals in-place; never rebuild a touched row or grid tile. */
    fun refreshVisibleItems(recyclerView: RecyclerView) {
        for (index in 0 until recyclerView.childCount) {
            bindSelectionIn(recyclerView.getChildAt(index))
        }
    }

    /** Update one row/tile without triggering RecyclerView rebind or layout churn. */
    fun refreshItem(recyclerView: RecyclerView, itemView: View) {
        if (bindSelectionIn(itemView)) return
        val holder = itemView.parent as? ViewGroup ?: return
        bindSelectionIn(holder)
    }

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = items[position].key

    override fun getItemViewType(position: Int): Int =
        if (items[position].fullSpan) TYPE_FULL_SPAN else TYPE_FILE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val holder = FrameLayout(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        return object : RecyclerView.ViewHolder(holder) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val frame = holder.itemView as FrameLayout
        val item = items[position]

        frame.animate().cancel()
        frame.clearAnimation()
        frame.isPressed = false
        frame.isSelected = false
        frame.isActivated = false
        frame.isClickable = false
        frame.isFocusable = false
        frame.translationX = 0f
        frame.translationY = 0f
        frame.alpha = 1f
        frame.removeAllViews()
        frame.tag = item.key.toString()

        val content = item.createView()
        prepareItemView(content)

        val contentParams = content.layoutParams as? FrameLayout.LayoutParams
            ?: FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )

        // Grid cell width must remain owned by GridLayoutManager's span calculation.
        // Only copy the content's explicit height to the RecyclerView holder.
        val itemHeight = contentParams.height.takeIf { it > 0 }
            ?: ViewGroup.LayoutParams.WRAP_CONTENT
        val holderParams = (frame.layoutParams as? RecyclerView.LayoutParams)
            ?: RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                itemHeight
            )
        holderParams.height = itemHeight
        frame.layoutParams = holderParams
        frame.addView(content, contentParams)
        prepareItemView(frame)
    }

    /**
     * RecyclerView can detach a still-live holder without recycling it. Clear
     * transient touch state on the whole subtree so a cancelled pointer cannot
     * leave a pressed child painted when that holder is attached again.
     * Keep isSelected intact: it represents the Activity's persistent selection.
     */
    private fun clearTransientTouchState(view: View) {
        FileManagerSwipeGesture.resetTransientState(view)
        view.cancelLongPress()
        view.isPressed = false
        view.animate().cancel()
        view.clearAnimation()
        view.translationX = 0f
        view.translationY = 0f
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                clearTransientTouchState(view.getChildAt(index))
            }
        }
        view.refreshDrawableState()
    }

    override fun onViewDetachedFromWindow(holder: RecyclerView.ViewHolder) {
        clearTransientTouchState(holder.itemView)
        super.onViewDetachedFromWindow(holder)
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        clearTransientTouchState(holder.itemView)
        (holder.itemView as? ViewGroup)?.removeAllViews()
        super.onViewRecycled(holder)
    }

    companion object {
        const val TYPE_FILE_ITEM = 0
        const val TYPE_FULL_SPAN = 1
    }
}
