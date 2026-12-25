package com.eshare.app

import android.net.Uri

data class EShareReceivedFile(var name: String, val size: Long, val mime: String, var uri: Uri?, val source: String, val outgoing: Boolean, val id: Long = System.nanoTime(), var status: String = "Selesai", var progress: Int = 100, var speed: Double = 0.0, val timestamp: Long = System.currentTimeMillis(), val senderName: String = source, val recipientName: String = "", var receivedBytes: Long = 0L)

data class EShareFileInfo(val name: String, val size: Long, val mime: String)
