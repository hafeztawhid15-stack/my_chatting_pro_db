package com.mychattingpro

import com.mychattingpro.core.common.RetentionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RetentionPolicyUnitTest {

    @Test
    fun autoDeleteIsDisabledAndDoesNotExpireOldRecords() {
        val nowMs = 1_800_000_000_000L
        assertFalse(RetentionPolicy.AUTO_DELETE_ENABLED)
        assertEquals(0L, RetentionPolicy.AUTO_DELETE_DAYS)
        assertEquals(0L, RetentionPolicy.AUTO_DELETE_MS)
        assertEquals(nowMs, RetentionPolicy.cutoffMs(nowMs))

        assertFalse(RetentionPolicy.isExpired(nowMs - 1_728_000_000L - 1L, nowMs))
        assertFalse(RetentionPolicy.isExpired(nowMs - 365L * 86_400_000L, nowMs))
        assertFalse(RetentionPolicy.isExpired(0L, nowMs))
    }

    @Test
    fun purgeExpiredFilesInDirectoryIsNonDestructive() {
        val tempRoot = Files.createTempDirectory("retention_cache_test").toFile()
        try {
            val nowMs = 1_800_000_000_000L
            val veryOldPhoto = File(tempRoot, "old_img.jpg").apply {
                writeText("keep-me")
                setLastModified(nowMs - 60L * 86_400_000L)
            }
            val nestedDir = File(tempRoot, "nested").apply { mkdirs() }
            val veryOldVideo = File(nestedDir, "old_vid.mp4").apply {
                writeText("keep-vid")
                setLastModified(nowMs - 90L * 86_400_000L)
            }

            val deletedCount = RetentionPolicy.purgeExpiredFilesInDirectory(tempRoot, nowMs)

            assertEquals(0, deletedCount)
            assertTrue(veryOldPhoto.exists())
            assertTrue(veryOldVideo.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
