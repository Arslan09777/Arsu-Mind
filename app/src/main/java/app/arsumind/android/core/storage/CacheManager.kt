package app.arsumind.android.core.storage

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Safe cache management helper.
 * Calculates and clears ONLY temporary cache directories (`cacheDir` and `externalCacheDir`).
 * NEVER touches `databases/`, `shared_prefs/`, `filesDir/arsu_files/`, or Keystore vaults!
 */
object CacheManager {

    suspend fun cacheSizeBytes(context: Context): Long = withContext(Dispatchers.IO) {
        dirSize(context.cacheDir) + (context.externalCacheDir?.let { dirSize(it) } ?: 0L)
    }

    suspend fun clearTempCache(context: Context): Long = withContext(Dispatchers.IO) {
        val before = cacheSizeBytes(context)
        deleteChildren(context.cacheDir)
        context.externalCacheDir?.let { deleteChildren(it) }
        val after = cacheSizeBytes(context)
        (before - after).coerceAtLeast(0L)
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
        else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }

    private fun deleteChildren(dir: File?) {
        if (dir == null || !dir.exists()) return
        dir.listFiles()?.forEach { child ->
            runCatching {
                if (child.isDirectory) child.deleteRecursively() else child.delete()
            }
        }
    }
}
