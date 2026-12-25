package com.eshare.app

import android.view.View

/**
 * One rendered entry in the File Manager RecyclerView.
 *
 * The key is stable across refreshes; fullSpan marks section/header rows.
 */
internal data class FileManagerRenderItem(
    val key: Long,
    val fullSpan: Boolean,
    val createView: () -> View
)
