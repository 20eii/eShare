package com.eshare.app

import android.content.Context

/**
 * Application-owned receive infrastructure shared by every Activity instance.
 *
 * Socket callbacks may outlive a screen recreation, so persistent receive state
 * and storage writers must not be constructed or owned by MainActivity.
 */
internal class EShareIncomingTransferRuntime(context: Context) {
    private val appContext = context.applicationContext

    val pendingRecovery by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ESharePendingReceiveRecovery(appContext)
    }

    val fileWriter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareIncomingFileWriter(appContext, pendingRecovery)
    }

    val dedupe by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareTransferDedupe(appContext)
    }
}
