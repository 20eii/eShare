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

    /**
     * Rebind only currently attached rows/tiles. A full-range payload rebinds every
     * holder and can invalidate grid measurements while the user is selecting.
     * Off-screen items pick up the latest selection state naturally when bound.
     */
    fun refreshVisibleItems(recyclerView: RecyclerView) {
        val positions = (0 until recyclerView.childCount)
            .map { recyclerView.getChildAdapterPosition(recyclerView.getChildAt(it)) }
            .filter { it != RecyclerView.NO_POSITION }
            .distinct()
        positions.forEach { notifyItemChanged(it, PAYLOAD_SELECTION) }
    }

    /** Rebind only the item whose selection state changed; never rebuild neighboring grid cells. */
    fun refreshItem(recyclerView: RecyclerView, itemView: View) {
        val holderView = itemView.parent as? View ?: return
        val position = recyclerView.getChildAdapterPosition(holderView)
        if (position != RecyclerView.NO_POSITION) {
            notifyItemChanged(position, PAYLOAD_SELECTION)
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            // The existing child view captures selection state, so rebuild only this
            // holder's content while preserving the LayoutManager's current position.
            onBindViewHolder(holder, position)
            return
        }
        onBindViewHolder(holder, position)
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

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        holder.itemView.animate().cancel()
        holder.itemView.clearAnimation()
        (holder.itemView as? ViewGroup)?.removeAllViews()
        super.onViewRecycled(holder)
    }

    companion object {
        const val TYPE_FILE_ITEM = 0
        const val TYPE_FULL_SPAN = 1
        private const val PAYLOAD_SELECTION = "selection-visual-refresh"
    }
}
