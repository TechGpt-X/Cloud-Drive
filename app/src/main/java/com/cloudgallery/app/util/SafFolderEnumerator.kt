package com.cloudgallery.app.util

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

data class SafFileEntry(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val relativeFolderSegments: List<String>
)

object SafFolderEnumerator {
    fun enumerateTree(
        context: Context,
        treeUri: Uri,
        maxFiles: Int = 500
    ): List<SafFileEntry> {
        val out = mutableListOf<SafFileEntry>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        walkDirectory(context, treeUri, rootDocId, emptyList(), out, maxFiles)
        return out
    }

    private fun walkDirectory(
        context: Context,
        treeUri: Uri,
        docId: String,
        pathSegments: List<String>,
        out: MutableList<SafFileEntry>,
        maxFiles: Int
    ) {
        if (out.size >= maxFiles) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext() && out.size < maxFiles) {
                    val childId = cursor.getString(idIdx)
                    val name = cursor.getString(nameIdx) ?: "file"
                    val mime = cursor.getString(mimeIdx) ?: "application/octet-stream"
                    val size = cursor.getLong(sizeIdx)

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walkDirectory(context, treeUri, childId, pathSegments + name, out, maxFiles)
                    } else {
                        val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        out.add(
                            SafFileEntry(
                                uri = fileUri,
                                displayName = name,
                                mimeType = mime,
                                sizeBytes = size,
                                relativeFolderSegments = pathSegments
                            )
                        )
                    }
                }
            }
        }
    }
}
