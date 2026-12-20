package com.cloudgallery.app.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.cloudgallery.app.data.local.db.dao.VaultDao
import com.cloudgallery.app.data.local.db.entity.VaultItemEntity
import com.cloudgallery.app.security.CryptoProvider
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

class VaultRepository(
    private val context: Context,
    private val vaultDao: VaultDao,
    private val cryptoProvider: CryptoProvider
) {
    private val vaultDir = File(context.filesDir, "vault").apply { mkdirs() }

    fun observeVaultItems(): Flow<List<VaultItemEntity>> = vaultDao.observeAll()

    suspend fun importIntoVault(uri: Uri): Result<VaultItemEntity> = withContext(Dispatchers.IO) {
        runCatching {
            var name = "vault_item_${System.currentTimeMillis()}"
            var size = 0L
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0) name = c.getString(nIdx) ?: name
                    if (sIdx >= 0) size = c.getLong(sIdx)
                }
            }
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val sha256 = context.contentResolver.openInputStream(uri)?.use {
                FormatUtils.computeMd5AndSha256(it).second
            } ?: error("Cannot read selected file")

            val vaultId = UUID.randomUUID().toString()
            val encFile = File(vaultDir, "$vaultId.enc")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(encFile).use { output ->
                    cryptoProvider.encryptToStream(input, output)
                }
            } ?: error("Failed to open input stream")

            val entity = VaultItemEntity(
                vaultId = vaultId,
                originalName = name,
                mimeType = mime,
                sizeBytes = size,
                encryptedFilePath = encFile.absolutePath,
                createdAtMs = System.currentTimeMillis(),
                sha256 = sha256
            )
            vaultDao.insert(entity)
            entity
        }
    }

    suspend fun decryptToTempFile(item: VaultItemEntity): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val encFile = File(item.encryptedFilePath)
            require(encFile.exists()) { "Encrypted vault file missing." }
            val tempDir = File(context.cacheDir, "shared").apply { mkdirs() }
            val outFile = File(tempDir, "vault_${item.vaultId.take(8)}_${item.originalName.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
            FileInputStream(encFile).use { fis ->
                cryptoProvider.openDecryptStream(fis).use { dec ->
                    FileOutputStream(outFile).use { fos ->
                        dec.copyTo(fos)
                    }
                }
            }
            outFile
        }
    }

    suspend fun deleteVaultItem(item: VaultItemEntity) = withContext(Dispatchers.IO) {
        runCatching { File(item.encryptedFilePath).delete() }
        vaultDao.delete(item.vaultId)
    }
}
