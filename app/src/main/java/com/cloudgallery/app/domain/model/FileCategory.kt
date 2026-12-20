package com.cloudgallery.app.domain.model

import java.util.Locale

enum class FileCategory(val label: String) {
    IMAGE("Images"),
    VIDEO("Videos"),
    DOCUMENT("Documents"),
    APK("APKs"),
    ARCHIVE("Archives"),
    AUDIO("Audio"),
    FOLDER("Folders"),
    OTHER("Other");

    companion object {
        private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "svg", "dng", "raw")
        private val videoExts = setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts")
        private val docExts = setOf("pdf", "doc", "docx", "txt", "csv", "xls", "xlsx", "ppt", "pptx", "md", "json", "xml", "rtf", "odt", "ods", "odp")
        private val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
        private val audioExts = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus")

        const val MIME_DRIVE_FOLDER = "application/vnd.google-apps.folder"
        const val MIME_GOOGLE_DOC = "application/vnd.google-apps.document"
        const val MIME_GOOGLE_SHEET = "application/vnd.google-apps.spreadsheet"
        const val MIME_GOOGLE_SLIDES = "application/vnd.google-apps.presentation"
        const val MIME_GOOGLE_DRAWING = "application/vnd.google-apps.drawing"

        fun extractExtension(fileName: String?): String {
            if (fileName.isNullOrBlank()) return ""
            val idx = fileName.lastIndexOf('.')
            if (idx <= 0 || idx == fileName.length - 1) return ""
            return fileName.substring(idx + 1).lowercase(Locale.US)
        }

        fun classify(mimeType: String?, fileName: String?): FileCategory {
            val mime = mimeType?.lowercase(Locale.US).orEmpty()
            val ext = extractExtension(fileName)

            return when {
                mime == MIME_DRIVE_FOLDER -> FOLDER
                mime == "application/vnd.android.package-archive" || ext == "apk" -> APK
                mime.startsWith("image/") || ext in imageExts -> IMAGE
                mime.startsWith("video/") || ext in videoExts -> VIDEO
                mime.startsWith("audio/") || ext in audioExts -> AUDIO
                mime == "application/pdf" ||
                    mime.startsWith("text/") ||
                    mime == MIME_GOOGLE_DOC ||
                    mime == MIME_GOOGLE_SHEET ||
                    mime == MIME_GOOGLE_SLIDES ||
                    mime == MIME_GOOGLE_DRAWING ||
                    mime.contains("officedocument") ||
                    mime == "application/msword" ||
                    mime == "application/vnd.ms-excel" ||
                    mime == "application/vnd.ms-powerpoint" ||
                    ext in docExts -> DOCUMENT
                mime == "application/zip" ||
                    mime == "application/x-zip-compressed" ||
                    mime.contains("rar") ||
                    mime.contains("7z") ||
                    mime.contains("tar") ||
                    mime.contains("gzip") ||
                    ext in archiveExts -> ARCHIVE
                else -> OTHER
            }
        }

        fun isGoogleWorkspaceType(mimeType: String?): Boolean {
            val mime = mimeType?.lowercase(Locale.US).orEmpty()
            return mime.startsWith("application/vnd.google-apps.") && mime != MIME_DRIVE_FOLDER
        }

        fun exportMimeType(mimeType: String?): Pair<String, String>? {
            return when (mimeType?.lowercase(Locale.US)) {
                MIME_GOOGLE_DOC -> "application/pdf" to "pdf"
                MIME_GOOGLE_SHEET -> "application/pdf" to "pdf"
                MIME_GOOGLE_SLIDES -> "application/pdf" to "pdf"
                MIME_GOOGLE_DRAWING -> "image/png" to "png"
                else -> null
            }
        }
    }
}
