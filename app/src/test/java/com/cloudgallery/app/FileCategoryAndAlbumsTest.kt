package com.cloudgallery.app

import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.domain.model.BackupState
import com.cloudgallery.app.domain.model.CacheState
import com.cloudgallery.app.domain.model.DuplicateMatchType
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.VirtualAlbumType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileCategoryAndAlbumsTest {

    @Test
    fun classify_detects_all_supported_categories() {
        assertEquals(FileCategory.IMAGE, FileCategory.classify("image/jpeg", "photo.jpg"))
        assertEquals(FileCategory.IMAGE, FileCategory.classify("application/octet-stream", "sample.heic"))
        assertEquals(FileCategory.VIDEO, FileCategory.classify("video/mp4", "clip.mp4"))
        assertEquals(FileCategory.VIDEO, FileCategory.classify(null, "movie.mkv"))
        assertEquals(FileCategory.DOCUMENT, FileCategory.classify("application/pdf", "invoice.pdf"))
        assertEquals(FileCategory.DOCUMENT, FileCategory.classify(FileCategory.MIME_GOOGLE_DOC, "Notes"))
        assertEquals(FileCategory.APK, FileCategory.classify("application/vnd.android.package-archive", "app.apk"))
        assertEquals(FileCategory.APK, FileCategory.classify("application/octet-stream", "build.APK"))
        assertEquals(FileCategory.ARCHIVE, FileCategory.classify("application/zip", "backup.zip"))
        assertEquals(FileCategory.AUDIO, FileCategory.classify("audio/mpeg", "song.mp3"))
        assertEquals(FileCategory.FOLDER, FileCategory.classify(FileCategory.MIME_DRIVE_FOLDER, "Photos"))
        assertEquals(FileCategory.OTHER, FileCategory.classify("application/octet-stream", "blob.bin"))
    }

    @Test
    fun virtualAlbums_match_expected_items() {
        val now = 1_700_000_000_000L
        val thirtyDaysAgo = now - 30L * 24 * 60 * 60 * 1000
        val screenshot = sampleItem("f1", "Screenshot_20261219.png", "image/png", FileCategory.IMAGE, 2_000_000L, now - 1000L, parent = "Pictures")
        val cameraVid = sampleItem("f2", "VID_20261218.mp4", "video/mp4", FileCategory.VIDEO, 40_000_000L, now - 5_000_000L, parent = "Camera")
        val apk = sampleItem("f3", "release.apk", "application/vnd.android.package-archive", FileCategory.APK, 15_000_000L, now - 60L * 24 * 60 * 60 * 1000, parent = "Downloads")

        assertTrue(FileRepository.matchesVirtualAlbum(screenshot, VirtualAlbumType.SCREENSHOTS, thirtyDaysAgo))
        assertTrue(FileRepository.matchesVirtualAlbum(cameraVid, VirtualAlbumType.CAMERA, thirtyDaysAgo))
        assertTrue(FileRepository.matchesVirtualAlbum(cameraVid, VirtualAlbumType.LARGE_FILES, thirtyDaysAgo))
        assertTrue(FileRepository.matchesVirtualAlbum(apk, VirtualAlbumType.APKS, thirtyDaysAgo))
        assertTrue(FileRepository.matchesVirtualAlbum(apk, VirtualAlbumType.DOWNLOADS, thirtyDaysAgo))
        assertFalse(FileRepository.matchesVirtualAlbum(apk, VirtualAlbumType.RECENTLY_ADDED, thirtyDaysAgo))
    }

    @Test
    fun duplicateFinder_distinguishes_exact_hash_from_same_filename() {
        val a1 = sampleItem("id1", "IMG_001.jpg", "image/jpeg", FileCategory.IMAGE, 1024L, 100L, md5 = "abc123")
        val a2 = sampleItem("id2", "Copy_IMG_001.jpg", "image/jpeg", FileCategory.IMAGE, 1024L, 200L, md5 = "abc123")
        // Same filename & size, DIFFERENT md5 hash -> must NOT be grouped as EXACT_HASH!
        val b1 = sampleItem("id3", "report.pdf", "application/pdf", FileCategory.DOCUMENT, 2048L, 300L, md5 = "hash_one")
        val b2 = sampleItem("id4", "report.pdf", "application/pdf", FileCategory.DOCUMENT, 2048L, 400L, md5 = "hash_two")

        val groups = FileRepository.findDuplicateGroups(listOf(a1, a2, b1, b2))
        val exact = groups.filter { it.matchType == DuplicateMatchType.EXACT_HASH }
        val nameOnly = groups.filter { it.matchType == DuplicateMatchType.NAME_AND_SIZE }

        assertEquals(1, exact.size)
        assertEquals(setOf("id1", "id2"), exact.first().files.map { it.driveFileId }.toSet())
        assertEquals(1, nameOnly.size)
        assertEquals(setOf("id3", "id4"), nameOnly.first().files.map { it.driveFileId }.toSet())
    }

    private fun sampleItem(
        id: String,
        name: String,
        mime: String,
        cat: FileCategory,
        size: Long,
        modMs: Long,
        md5: String? = null,
        parent: String? = "My Drive"
    ) = FileItem(
        accountId = "google:test@gmail.com",
        driveFileId = id,
        accountEmail = "test@gmail.com",
        accountDisplayName = "Test",
        name = name,
        extension = FileCategory.extractExtension(name),
        mimeType = mime,
        category = cat,
        sizeBytes = size,
        parentFolderId = "p1",
        parentFolderName = parent,
        createdTimeMs = modMs,
        modifiedTimeMs = modMs,
        thumbnailLink = null,
        hasThumbnail = false,
        md5Checksum = md5,
        sha256Checksum = null,
        isFolder = false,
        isTrashed = false,
        isFavourite = false,
        widthPx = null,
        heightPx = null,
        durationMs = null,
        cacheState = CacheState.NONE,
        offlineLocalPath = null,
        offlineSizeBytes = 0L,
        backupState = BackupState.CLOUD_ONLY,
        lastOpenedMs = null,
        webViewLink = null,
        isGoogleWorkspaceDoc = false
    )
}
