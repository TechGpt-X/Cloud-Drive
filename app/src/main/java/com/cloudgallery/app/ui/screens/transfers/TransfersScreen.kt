package com.cloudgallery.app.ui.screens.transfers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.db.entity.TransferJobEntity
import com.cloudgallery.app.data.repository.TransferRepository
import com.cloudgallery.app.domain.model.TransferDirection
import com.cloudgallery.app.domain.model.TransferStatus
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TransfersViewModel(
    private val transferRepository: TransferRepository
) : ViewModel() {
    val jobs: StateFlow<List<TransferJobEntity>> = transferRepository.observeAllTransfers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun pause(jobId: String) = viewModelScope.launch { transferRepository.pauseTransfer(jobId) }
    fun cancel(jobId: String) = viewModelScope.launch { transferRepository.cancelTransfer(jobId) }
    fun retryOrResume(jobId: String) = viewModelScope.launch { transferRepository.retryOrResumeTransfer(jobId) }
    fun clearFinished() = viewModelScope.launch { transferRepository.clearFinishedHistory() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransfersScreen(
    viewModel: TransfersViewModel,
    onBack: () -> Unit
) {
    val jobs by viewModel.jobs.collectAsState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Transfers & History", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (jobs.isNotEmpty()) {
                        IconButton(onClick = { viewModel.clearFinished() }) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear finished")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (jobs.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.SwapVert,
                title = "No active or recent transfers",
                description = "Background uploads and downloads continue with progress notifications via WorkManager.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                items(jobs, key = { it.jobId }) { job ->
                    val status = runCatching { TransferStatus.valueOf(job.status) }.getOrDefault(TransferStatus.QUEUED)
                    val isUpload = job.direction == TransferDirection.UPLOAD.name
                    val progress = if (job.totalBytes > 0L) {
                        (job.transferredBytes.toFloat() / job.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (isUpload) Icons.Outlined.Upload else Icons.Outlined.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 10.dp)
                                ) {
                                    Text(
                                        text = job.fileName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val percent = (progress * 100).toInt()
                                    Text(
                                        text = "${status.label} • $percent% (${FormatUtils.formatBytes(job.transferredBytes)} / ${FormatUtils.formatBytes(job.totalBytes)})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                when (status) {
                                    TransferStatus.RUNNING, TransferStatus.QUEUED -> {
                                        IconButton(onClick = { viewModel.pause(job.jobId) }) {
                                            Icon(Icons.Outlined.Pause, contentDescription = "Pause")
                                        }
                                        IconButton(onClick = { viewModel.cancel(job.jobId) }) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Cancel")
                                        }
                                    }
                                    TransferStatus.PAUSED -> {
                                        IconButton(onClick = { viewModel.retryOrResume(job.jobId) }) {
                                            Icon(Icons.Outlined.PlayArrow, contentDescription = "Resume")
                                        }
                                        IconButton(onClick = { viewModel.cancel(job.jobId) }) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Cancel")
                                        }
                                    }
                                    TransferStatus.FAILED, TransferStatus.CANCELLED -> {
                                        IconButton(onClick = { viewModel.retryOrResume(job.jobId) }) {
                                            Icon(Icons.Outlined.Refresh, contentDescription = "Retry")
                                        }
                                    }
                                    else -> Unit
                                }
                            }

                            if (status == TransferStatus.RUNNING || status == TransferStatus.VERIFYING || status == TransferStatus.QUEUED) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                )
                            }

                            job.errorMessage?.let { err ->
                                Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}
