package com.cloudgallery.app.domain.model

enum class SortOrder(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    NAME_ASC("Name A–Z"),
    NAME_DESC("Name Z–A"),
    LARGEST("Largest first"),
    SMALLEST("Smallest first")
}

enum class PhotosFilterTab(val label: String) {
    ALL_PHOTOS("All Photos"),
    VIDEOS("Videos"),
    FAVOURITES("Favourites")
}

enum class ThemeMode(val label: String) {
    LIGHT("White (Default)"),
    SYSTEM("Follow System"),
    DARK("Dark")
}

enum class ThumbnailQuality(val label: String, val maxWidthPx: Int) {
    DATA_SAVER("Data saver", 240),
    BALANCED("Balanced", 400),
    HIGH("High", 640)
}

enum class CacheState {
    NONE,
    THUMB_CACHED,
    PREVIEW_CACHED,
    OFFLINE_PINNED
}

enum class BackupState(val label: String) {
    LOCAL_ONLY("Local only"),
    UPLOAD_PENDING("Upload pending"),
    UPLOAD_FAILED("Upload failed"),
    BACKED_UP("Backed up"),
    BACKUP_VERIFIED("Backup verified"),
    CLOUD_ONLY("Cloud only")
}

enum class SyncState {
    SYNCED,
    PENDING_OP,
    DELETED_REMOTE
}

enum class AuthState(val label: String) {
    CONNECTED("Connected"),
    AUTH_EXPIRED("Session expired"),
    ERROR("Attention needed")
}

enum class TransferDirection {
    UPLOAD,
    DOWNLOAD
}

enum class TransferStatus(val label: String) {
    QUEUED("Queued"),
    RUNNING("In progress"),
    PAUSED("Paused"),
    VERIFYING("Verifying"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

enum class VirtualAlbumType(val title: String, val subtitle: String) {
    ALL_PHOTOS("All Photos", "All images across synced Drive folders"),
    VIDEOS("Videos", "All video files"),
    SCREENSHOTS("Screenshots", "Screen captures detected by name or folder"),
    CAMERA("Camera", "Camera roll and DCIM captures"),
    DOWNLOADS("Downloads", "Files stored in Downloads folders"),
    DOCUMENTS("Documents", "PDFs, Office files, and text documents"),
    APKS("APKs", "Android application packages"),
    FAVOURITES("Favourites", "Starred and favourited files"),
    RECENTLY_ADDED("Recently Added", "Items modified in the last 30 days"),
    LARGE_FILES("Large Files", "Files 25 MB or larger")
}
