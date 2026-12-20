package com.cloudgallery.app.ui.screens.viewer

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.remote.AccountTokenProvider
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.data.repository.CacheRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.data.repository.TransferRepository
import com.cloudgallery.app.domain.model.ApkPackageDetails
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.PhotosFilterTab
import com.cloudgallery.app.security.ZipArchiveEntrySummary
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

sealed class ViewerEvent {
    data class ShowMessage(val message: String) : ViewerEvent()
    data class ShareFile(val uri: Uri, val mimeType: String) : ViewerEvent()
    data class OpenExternal(val uri: Uri, val mimeType: String) : ViewerEvent()
    data object CloseViewer : ViewerEvent()
}

sealed class DocumentContentState {
    data object Loading : DocumentContentState()
    data class PdfReady(val localFile: File) : DocumentContentState()
    data class TextReady(val content: String, val truncated: Boolean, val localFile: File) : DocumentContentState()
    data class ApkReady(val details: ApkPackageDetails, val icon: Bitmap?) : DocumentContentState()
    data class ZipReady(val entries: List<ZipArchiveEntrySummary>, val localFile: File) : DocumentContentState()
    data class Unsupported(val item: FileItem) : DocumentContentState()
    data class Error(val message: String) : DocumentContentState()
}

class ViewerViewModel(
    private val fileRepository: FileRepository,
    private val transferRepository: TransferRepository,
    private val cacheRepository: CacheRepository,
    private val prefsRepo: UserPreferencesRepository,
    val driveApiClient: DriveApiClient,
    val tokenProvider: AccountTokenProvider
) : ViewModel() {

    private val _photoItems = MutableStateFlow<List<FileItem>>(emptyList())
    val photoItems: StateFlow<List<FileItem>> = _photoItems.asStateFlow()

    private val _singleItem = MutableStateFlow<FileItem?>(null)
    val singleItem: StateFlow<FileItem?> = _singleItem.asStateFlow()

    private val _accountFolders = MutableStateFlow<List<FileItem>>(emptyList())
    val accountFolders: StateFlow<List<FileItem>> = _accountFolders.asStateFlow()

    private val _docState = MutableStateFlow<DocumentContentState>(DocumentContentState.Loading)
    val docState: StateFlow<DocumentContentState> = _docState.asStateFlow()

    private val _events = MutableSharedFlow<ViewerEvent>()
    val events = _events.asSharedFlow()

    fun loadPhotoContext(accountId: String, driveFileId: String) {
        viewModelScope.launch {
            fileRepository.markOpened(accountId, driveFileId)
            val target = fileRepository.getFile(accountId, driveFileId)
            _singleItem.value = target
            val prefs = prefsRepo.preferences.first()
            val scopeAccount = if (prefs.unifiedGalleryEnabled && prefs.selectedAccountId == null) null else accountId
            val list = fileRepository.observeGalleryMedia(scopeAccount, PhotosFilterTab.ALL_PHOTOS, prefs.sortOrder).first()
                .ifEmpty { listOfNotNull(target) }
            _photoItems.value = if (target != null && list.none { it.identity == target.identity }) {
                listOf(target) + list
            } else list
            _accountFolders.value = fileRepository.observeAccountFolders(accountId).first()
        }
    }

    fun loadSingleItem(accountId: String, driveFileId: String) {
        viewModelScope.launch {
            fileRepository.markOpened(accountId, driveFileId)
            val item = fileRepository.getFile(accountId, driveFileId)
            _singleItem.value = item
            if (item != null) {
                _accountFolders.value = fileRepository.observeAccountFolders(accountId).first()
            }
        }
    }

    fun loadDocument(accountId: String, driveFileId: String) {
        viewModelScope.launch {
            _docState.value = DocumentContentState.Loading
            fileRepository.markOpened(accountId, driveFileId)
            val item = fileRepository.getFile(accountId, driveFileId)
            _singleItem.value = item
            if (item == null) {
                _docState.value = DocumentContentState.Error("File metadata not found.")
                return@launch
            }

            when {
                item.isPdf || item.isGoogleWorkspaceDoc -> {
                    val fileRes = fileRepository.prepareLocalPreviewFile(item)
                    _docState.value = fileRes.fold(
                        onSuccess = { file ->
                            if (item.mimeType == FileCategory.MIME_GOOGLE_DRAWING) {
                                DocumentContentState.Unsupported(item)
                            } else {
                                DocumentContentState.PdfReady(file)
                            }
                        },
                        onFailure = { DocumentContentState.Error(it.message ?: "Failed to load PDF preview.") }
                    )
                }

                item.isApk -> {
                    val res = fileRepository.inspectApk(item)
                    _docState.value = res.fold(
                        onSuccess = { (details, icon) -> DocumentContentState.ApkReady(details, icon) },
                        onFailure = { DocumentContentState.Error(it.message ?: "Failed to inspect APK.") }
                    )
                }

                item.extension == "zip" || item.mimeType.equals("application/zip", true) -> {
                    val previewRes = fileRepository.prepareLocalPreviewFile(item)
                    val zipRes = fileRepository.inspectZip(item)
                    _docState.value = if (previewRes.isSuccess && zipRes.isSuccess) {
                        DocumentContentState.ZipReady(zipRes.getOrThrow(), previewRes.getOrThrow())
                    } else {
                        DocumentContentState.Error(
                            (zipRes.exceptionOrNull() ?: previewRes.exceptionOrNull())?.message
                                ?: "Failed to inspect archive."
                        )
                    }
                }

                item.extension in setOf("txt", "csv", "json", "xml", "md", "log", "kt", "java", "py", "html") ||
                    item.mimeType.startsWith("text/") -> {
                    val fileRes = fileRepository.prepareLocalPreviewFile(item)
                    _docState.value = fileRes.fold(
                        onSuccess = { file ->
                            val maxRead = 512 * 1024
                            val bytes = file.inputStream().use { stream ->
                                val out = java.io.ByteArrayOutputStream()
                                val buf = ByteArray(8192)
                                var remaining = maxRead
                                while (remaining > 0) {
                                    val n = stream.read(buf, 0, minOf(buf.size, remaining))
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                    remaining -= n
                                }
                                out.toByteArray()
                            }
                            DocumentContentState.TextReady(
                                content = bytes.toString(Charsets.UTF_8),
                                truncated = file.length() > maxRead,
                                localFile = file
                            )
                        },
                        onFailure = { DocumentContentState.Error(it.message ?: "Failed to read text document.") }
                    )
                }

                else -> {
                    _docState.value = DocumentContentState.Unsupported(item)
                }
            }
        }
    }

    fun download(item: FileItem) {
        viewModelScope.launch {
            transferRepository.enqueueDownload(item, saveToPublicMediaStore = true)
            _events.emit(ViewerEvent.ShowMessage("Queued download for ${item.name}"))
        }
    }

    fun share(item: FileItem) {
        viewModelScope.launch {
            fileRepository.stageShareUri(item)
                .onSuccess { (uri, mime) -> _events.emit(ViewerEvent.ShareFile(uri, mime)) }
                .onFailure { _events.emit(ViewerEvent.ShowMessage("Share failed: ${it.message}")) }
        }
    }

    fun openExternal(item: FileItem) {
        viewModelScope.launch {
            fileRepository.stageShareUri(item)
                .onSuccess { (uri, mime) -> _events.emit(ViewerEvent.OpenExternal(uri, mime)) }
                .onFailure { _events.emit(ViewerEvent.ShowMessage("Open failed: ${it.message}")) }
        }
    }

    fun toggleFavourite(item: FileItem) {
        viewModelScope.launch {
            fileRepository.toggleFavourite(item).onSuccess { newFav ->
                _photoItems.value = _photoItems.value.map {
                    if (it.identity == item.identity) it.copy(isFavourite = newFav) else it
                }
                if (_singleItem.value?.identity == item.identity) {
                    _singleItem.value = _singleItem.value?.copy(isFavourite = newFav)
                }
            }
        }
    }

    fun moveItem(item: FileItem, targetFolderId: String?) {
        viewModelScope.launch {
            val res = fileRepository.moveFiles(listOf(item), targetFolderId)
            _events.emit(
                ViewerEvent.ShowMessage(
                    res.fold(onSuccess = { "Moved ${item.name}" }, onFailure = { "Move failed: ${it.message}" })
                )
            )
        }
    }

    fun copyItem(item: FileItem, targetFolderId: String?) {
        viewModelScope.launch {
            val res = fileRepository.copyFiles(listOf(item), targetFolderId)
            _events.emit(
                ViewerEvent.ShowMessage(
                    res.fold(onSuccess = { "Copied ${item.name}" }, onFailure = { "Copy failed: ${it.message}" })
                )
            )
        }
    }

    fun trashItem(item: FileItem) {
        viewModelScope.launch {
            val res = fileRepository.trashFiles(listOf(item))
            if (res.isSuccess) {
                _photoItems.value = _photoItems.value.filterNot { it.identity == item.identity }
                _events.emit(ViewerEvent.ShowMessage("Moved ${item.name} to Trash"))
                if (_photoItems.value.isEmpty()) {
                    _events.emit(ViewerEvent.CloseViewer)
                }
            } else {
                _events.emit(ViewerEvent.ShowMessage("Delete failed: ${res.exceptionOrNull()?.message}"))
            }
        }
    }
}
