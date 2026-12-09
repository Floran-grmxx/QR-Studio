package com.qrstudio.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SharedCacheTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `only files older than the limit are deleted`() {
        val now = 10_000_000_000L
        val old = File(folder.root, "old.png").apply {
            writeText("x")
            setLastModified(now - SharedCache.MAX_AGE_MILLIS - 1_000)
        }
        val recent = File(folder.root, "recent.png").apply {
            writeText("x")
            setLastModified(now - 1_000)
        }

        val deleted = SharedCache.purgeOldFiles(folder.root, now = now)

        assertEquals(1, deleted)
        assertFalse(old.exists())
        assertTrue(recent.exists())
    }

    @Test
    fun `a missing folder is not an error`() {
        assertEquals(0, SharedCache.purgeOldFiles(File(folder.root, "missing")))
    }
}
