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
    private val items: List<Triple<Long, Boolean, () -> View>>,
    private val prepareItemView: (View) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    init {
        setHasStableIds(false)
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int =
        if (items[position].second) TYPE_FULL_SPAN else TYPE_FILE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val holder = FrameLayout(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            )
        }
        return object : RecyclerView.ViewHolder(holder) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val frame = holder.itemView as FrameLayout
        val item = items[position]

        frame.animate().cancel()
        frame.clearAnimation()
        frame.removeAllViews()
        frame.tag = item.first.toString()

        val content = item.third()
        prepareItemView(content)

        val contentParams = content.layoutParams as? FrameLayout.LayoutParams
            ?: FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )

        // Grid cell width must remain owned by GridLayoutManager's span calculation.
        // Only copy the content's explicit height to the RecyclerView holder.
        val itemHeight = contentParams.height.takeIf { it > 0 }
            ?: RecyclerView.LayoutParams.WRAP_CONTENT
        val holderParams = (frame.layoutParams as? RecyclerView.LayoutParams)
            ?: RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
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
    }
}
