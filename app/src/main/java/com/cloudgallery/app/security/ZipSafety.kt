package com.cloudgallery.app.security

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

data class ZipArchiveEntrySummary(
    val name: String,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val isDirectory: Boolean
)

object ZipSafety {
    const val MAX_ENTRIES = 1000
    const val MAX_UNCOMPRESSED_BYTES = 100L * 1024L * 1024L // 100 MB safety cap

    fun validateSafeEntryPath(targetDir: File, entryName: String): File {
        val normalized = entryName.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.contains("../") || normalized == "..") {
            throw SecurityException("Blocked unsafe ZIP path traversal entry: $entryName")
        }
        val destFile = File(targetDir, normalized)
        val canonicalTarget = targetDir.canonicalPath + File.separator
        val canonicalDest = destFile.canonicalPath
        if (!canonicalDest.startsWith(canonicalTarget) && destFile.canonicalPath != targetDir.canonicalPath) {
            throw SecurityException("ZIP entry escapes target directory: $entryName")
        }
        return destFile
    }

    fun inspectZipStream(
        inputStream: InputStream,
        maxEntries: Int = MAX_ENTRIES,
        maxTotalBytes: Long = MAX_UNCOMPRESSED_BYTES
    ): List<ZipArchiveEntrySummary> {
        val entries = mutableListOf<ZipArchiveEntrySummary>()
        var totalUncompressed = 0L
        val buffer = ByteArray(8192)
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entries.size >= maxEntries) {
                    throw SecurityException("Archive exceeds safe entry limit ($maxEntries)")
                }
                val safeName = entry.name.replace('\\', '/')
                if (safeName.startsWith("/") || safeName.contains("../") || safeName == "..") {
                    throw SecurityException("Blocked unsafe ZIP path traversal entry: ${entry.name}")
                }
                var countedBytes = 0L
                if (!entry.isDirectory) {
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        countedBytes += read
                        totalUncompressed += read
                        if (totalUncompressed > maxTotalBytes) {
                            throw SecurityException("Archive exceeds safe uncompressed size limit")
                        }
                    }
                }
                entries.add(
                    ZipArchiveEntrySummary(
                        name = safeName,
                        compressedSize = entry.compressedSize.coerceAtLeast(0L),
                        uncompressedSize = if (entry.size >= 0) entry.size else countedBytes,
                        isDirectory = entry.isDirectory
                    )
                )
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return entries
    }
}
