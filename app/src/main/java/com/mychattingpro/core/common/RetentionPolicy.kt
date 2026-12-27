package com.mychattingpro.core.common

import android.content.Context
import java.io.File

/**
 * Automatic 20-day deletion has been removed.
 * Chats, media, videos, and call history stay until the user explicitly deletes them.
 */
object RetentionPolicy {
    const val AUTO_DELETE_ENABLED = false
    const val AUTO_DELETE_DAYS = 0L
    const val AUTO_DELETE_MS = 0L

    fun cutoffMs(nowMs: Long = System.currentTimeMillis()): Long = nowMs

    fun isExpired(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean = false

    fun purgeExpiredLocalMediaCaches(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): Int = 0

    internal fun purgeExpiredFilesInDirectory(dir: File, cutoffMs: Long): Int = 0
}
