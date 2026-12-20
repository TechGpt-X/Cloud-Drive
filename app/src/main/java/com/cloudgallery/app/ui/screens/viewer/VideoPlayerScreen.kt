package com.cloudgallery.app.ui.screens.viewer

import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import java.io.File

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    accountId: String,
    driveFileId: String,
    viewModel: ViewerViewModel,
    onBack: () -> Unit
) {
    val item by viewModel.singleItem.collectAsState()
    val context = LocalContext.current
    val activity = context as? Activity

    var isLandscape by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }

    LaunchedEffect(accountId, driveFileId) {
        viewModel.loadSingleItem(accountId, driveFileId)
    }

    DisposableEffect(isLandscape) {
        if (activity != null) {
            activity.requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val currentItem = item

    val exoPlayer = remember(currentItem?.identity, retryCounter) {
        if (currentItem == null) null
        else {
            val authClient = viewModel.driveApiClient.okHttpClient.newBuilder()
                .addInterceptor(
                    Interceptor { chain ->
                        val token = runBlocking { viewModel.tokenProvider.getAccessToken(accountId) }
                        val req = chain.request().newBuilder()
                            .header("Authorization", "Bearer $token")
                            .build()
                        chain.proceed(req)
                    }
                )
                .build()

            val okHttpFactory = OkHttpDataSource.Factory(authClient)
            val dataSourceFactory = DefaultDataSource.Factory(context, okHttpFactory)

            ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
                .apply {
                    val offlineFile = currentItem.offlineLocalPath?.let { File(it) }?.takeIf { it.exists() }
                    val uri = if (offlineFile != null) {
                        Uri.fromFile(offlineFile)
                    } else {
                        Uri.parse(viewModel.driveApiClient.buildMediaStreamUrl(driveFileId))
                    }
                    setMediaItem(MediaItem.fromUri(uri))
                    addListener(object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) {
                            playbackError = error.localizedMessage ?: "Video playback failed"
                        }
                    })
                    prepare()
                    playWhenReady = true
                }
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer?.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        useController = true
                        player = exoPlayer
                    }
                },
                update = { it.player = exoPlayer },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = Color.White)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.45f))
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = currentItem?.name ?: "Loading video…",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (currentItem != null) {
                    val res = if (currentItem.widthPx != null && currentItem.heightPx != null) {
                        " • ${currentItem.widthPx}×${currentItem.heightPx}"
                    } else ""
                    val dur = if ((currentItem.durationMs ?: 0L) > 0L) {
                        " • ${FormatUtils.formatDuration(currentItem.durationMs!!)}"
                    } else ""
                    Text(
                        text = "${FormatUtils.formatBytes(currentItem.sizeBytes)}$res$dur",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
            }
            if (currentItem != null) {
                IconButton(onClick = { viewModel.download(currentItem) }) {
                    Icon(Icons.Outlined.Download, contentDescription = "Download video", tint = Color.White)
                }
            }
            IconButton(onClick = { isLandscape = !isLandscape }) {
                Icon(
                    if (isLandscape) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                    contentDescription = "Toggle fullscreen landscape",
                    tint = Color.White
                )
            }
        }

        playbackError?.let { err ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.82f))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Playback error", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text(err, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                Row {
                    Button(onClick = { playbackError = null; retryCounter++ }) {
                        Text("Retry stream")
                    }
                    if (currentItem != null) {
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { viewModel.download(currentItem) }) {
                            Text("Download")
                        }
                    }
                }
            }
        }
    }
}
