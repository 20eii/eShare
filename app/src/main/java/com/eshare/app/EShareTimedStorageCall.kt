package com.eshare.app

import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Runs potentially blocking receive-side storage provider calls off the transfer
 * worker's critical path, with a bounded wait and cleanup for results arriving late.
 */
internal object EShareTimedStorageCall {

    fun <T> call(
        label: String,
        timeoutMs: Long = 15_000L,
        lateResultCleanup: ((T) -> Unit)? = null,
        operation: () -> T
    ): T {
        val gate = Any()
        var abandoned = false
        var operationCompleted = false
        val task = FutureTask<T> {
            val result = operation()
            val cleanupLateResult = synchronized(gate) {
                if (abandoned) true else {
                    operationCompleted = true
                    false
                }
            }
            if (cleanupLateResult) {
                runCatching { lateResultCleanup?.invoke(result) }
                throw IOException("$label selesai setelah batas waktu dan hasilnya dibersihkan.")
            }
            result
        }
        Thread(task, "eShare-Receive-Storage").apply {
            isDaemon = true
            start()
        }
        try {
            return task.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            val completedBeforeTimeout = synchronized(gate) {
                if (operationCompleted) true else {
                    abandoned = true
                    false
                }
            }
            if (completedBeforeTimeout) {
                return try {
                    task.get()
                } catch (wrapped: Exception) {
                    throw IOException("$label gagal: ${wrapped.cause?.message ?: wrapped.message}", wrapped.cause ?: wrapped)
                }
            }
            task.cancel(true)
            throw IOException("$label terlalu lama (batas ${timeoutMs / 1000} detik).", e)
        } catch (e: InterruptedException) {
            synchronized(gate) { abandoned = true }
            task.cancel(true)
            Thread.currentThread().interrupt()
            throw IOException("$label dibatalkan.", e)
        } catch (e: ExecutionException) {
            val cause = e.cause ?: e
            if (cause is IOException) throw cause
            throw IOException("$label gagal: ${cause.message ?: cause.javaClass.simpleName}", cause)
        }
    }
}
