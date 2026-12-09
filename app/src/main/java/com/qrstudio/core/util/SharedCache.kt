package com.qrstudio.core.util

import android.content.Context
import java.io.File

/**
 * Folder (exposed through the FileProvider) holding the QR images and contact cards
 * handed to other apps. Files are kept a day so the receiving app can still read them.
 */
object SharedCache {

    const val MAX_AGE_MILLIS = 24L * 60 * 60 * 1000

    fun directory(context: Context): File = File(context.cacheDir, "shared")

    /** Deletes the files of [directory] older than [maxAgeMillis]. Returns how many were deleted. */
    fun purgeOldFiles(
        directory: File,
        now: Long = System.currentTimeMillis(),
        maxAgeMillis: Long = MAX_AGE_MILLIS
    ): Int {
        val files = directory.listFiles() ?: return 0
        return files.count { file ->
            file.isFile && now - file.lastModified() > maxAgeMillis && file.delete()
        }
    }
}
