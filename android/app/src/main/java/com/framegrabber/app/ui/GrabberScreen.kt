package com.framegrabber.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.framegrabber.app.data.VideoInfo
import com.framegrabber.app.ui.theme.AppTypography
import com.framegrabber.app.ui.theme.IntervalStyle
import com.framegrabber.app.ui.theme.MeasurementStyle
import kotlinx.coroutines.flow.collect
import kotlin.math.ln

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrabberScreen(
    viewModel: GrabberViewModel,
    onOpenGallery: (Uri) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val pickMedia = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) viewModel.onVideoPicked(uri) },
    )

    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentState = state

    LaunchedEffect(viewModel.effects) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is GrabberEffect.PickVideo ->
                    pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                is GrabberEffect.ShowSnackbar -> {
                    val result = snackbarHostState.showSnackbar(
                        message = effect.message,
                        actionLabel = effect.actionLabel,
                    )
                    if (result == SnackbarResult.ActionPerformed) effect.action?.invoke()
                }
                is GrabberEffect.OpenGallery -> onOpenGallery(effect.albumUri)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Frame Grabber", style = AppTypography.titleLarge) },
            actions = {
                if (currentState !is GrabberState.Capturing) {
                    IconButton(onClick = {
                        pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    }) {
                        Icon(Icons.Default.Movie, contentDescription = "Pick video")
                    }
                }
            },
            scrollBehavior = scrollBehavior,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
            ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            when (currentState) {
                is GrabberState.Empty -> EmptyState(
                    video = currentState.pickedVideo,
                    onPickVideo = {
                        pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    },
                )
                is GrabberState.Ready -> ReadyState(
                    video = currentState.video,
                    intervalMs = currentState.intervalMs,
                    targetCount = currentState.targetCount,
                    estimatedBytes = currentState.estimatedBytes,
                    onIntervalChanged = viewModel::onIntervalChanged,
                    onStart = viewModel::onStart,
                )
                is GrabberState.Capturing -> CapturingState(
                    video = currentState.video,
                    intervalMs = currentState.intervalMs,
                    total = currentState.total,
                    completed = currentState.completed,
                    recentThumbnails = currentState.recentThumbnails,
                )
                is GrabberState.Finished -> FinishedState(
                    video = currentState.video,
                    count = currentState.count,
                    onOpenGallery = { viewModel.effects.tryEmit(GrabberEffect.OpenGallery(currentState.albumUri)) },
                    onPickAnother = viewModel::onPickAnother,
                )
                is GrabberState.Failed -> FailedState(
                    message = currentState.message,
                    recoverable = currentState.recoverable,
                    onDismiss = viewModel::onDismissError,
                    onRetry = { viewModel.onStart() },
                )
            }
        }

        SnackbarHost(snackbarHostState)
    }
}

@Composable
private fun EmptyState(video: VideoInfo?, onPickVideo: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Default.PhotoLibrary,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (video == null) "Pick a video to start" else "Pick another video",
            style = AppTypography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        if (video != null) {
            Text(
                text = "${video.displayName} — ${formatDuration(video.durationMs)} — ${video.dimensions}",
                style = AppTypography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onPickVideo,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Text("Pick video", style = AppTypography.labelLarge)
        }
    }
}

@Composable
private fun ReadyState(
    video: VideoInfo,
    intervalMs: Long,
    targetCount: Int,
    estimatedBytes: Long,
    onIntervalChanged: (Long) -> Unit,
    onStart: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        VideoPreviewCard(video = video)
        IntervalControl(
            intervalMs = intervalMs,
            targetCount = targetCount,
            estimatedBytes = estimatedBytes,
            onIntervalChanged = onIntervalChanged,
        )
        SampleRuler(total = targetCount, completed = 0, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = onStart,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text("Start", style = AppTypography.titleMedium)
        }
    }
}

@Composable
private fun CapturingState(
    video: VideoInfo,
    intervalMs: Long,
    total: Int,
    completed: Int,
    recentThumbnails: List<Thumbnail>,
) {
    val fraction = if (total > 0) completed.toFloat() / total else 0f

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        VideoPreviewCard(video = video)
        IntervalControl(intervalMs, total, 0, {}, enabled = false)
        SampleRuler(total = total, completed = completed, modifier = Modifier.fillMaxWidth())
        if (recentThumbnails.isNotEmpty()) ThumbnailStrip(recentThumbnails)

        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Capturing", style = AppTypography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "$completed/$total  •  ${(fraction * 100).toInt()}%",
                    style = MeasurementStyle,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
        }
    }
}

@Composable
private fun FinishedState(
    video: VideoInfo,
    count: Int,
    onOpenGallery: () -> Unit,
    onPickAnother: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        VideoPreviewCard(video = video)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Done", style = AppTypography.headlineSmall, color = MaterialTheme.colorScheme.tertiary, textAlign = TextAlign.Center)
            Text("$count photographs saved", style = AppTypography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Text(
                "Pictures/Frame Grabber/${video.displayName.substringBeforeLast('.', video.displayName)}",
                style = MeasurementStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onOpenGallery,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                ),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open gallery", style = AppTypography.titleMedium)
                }
            }
            Button(
                onClick = onPickAnother,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("Pick another", style = AppTypography.titleMedium)
            }
        }
    }
}

@Composable
private fun FailedState(message: String, recoverable: Boolean, onDismiss: () -> Unit, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Text("Extraction failed", style = AppTypography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, style = AppTypography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(24.dp))
        if (recoverable) {
            Button(
                onClick = onRetry,
                modifier = Modifier.width(200.dp).height(56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                shape = RoundedCornerShape(16.dp),
            ) { Text("Try again", style = AppTypography.titleMedium) }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onDismiss,
            modifier = Modifier.width(200.dp).height(56.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            shape = RoundedCornerShape(16.dp),
        ) { Text("Dismiss", style = AppTypography.titleMedium) }
    }
}

@Composable
private fun VideoPreviewCard(video: VideoInfo) {
    Surface(
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        val poster = video.poster
        if (poster != null) {
            Image(
                bitmap = poster.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Default.Movie, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                    Text(video.displayName, style = AppTypography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            video.displayName,
            style = AppTypography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            "${formatDuration(video.durationMs)}  •  ${video.dimensions}",
            style = MeasurementStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun IntervalControl(
    intervalMs: Long,
    targetCount: Int,
    estimatedBytes: Long,
    onIntervalChanged: (Long) -> Unit,
    enabled: Boolean = true,
) {
    val min = 100.0
    val max = 60_000.0
    val logMin = ln(min)
    val logMax = ln(max)
    val sliderPosition = ((ln(intervalMs.coerceIn(100, 60000).toDouble()) - logMin) / (logMax - logMin)).toFloat()

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Interval", style = AppTypography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatInterval(intervalMs), style = IntervalStyle, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = sliderPosition,
            onValueChange = { pos ->
                val value = kotlin.math.exp(logMin + pos.toDouble() * (logMax - logMin)).toLong()
                onIntervalChanged(value.coerceIn(100, 60_000))
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$targetCount frames", style = MeasurementStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (estimatedBytes > 0) {
                Text(formatBytes(estimatedBytes), style = MeasurementStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The signature move: a ruler of perforation marks that lights amber per frame. */
@Composable
fun SampleRuler(total: Int, completed: Int, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant

    Canvas(modifier = modifier.height(32.dp).fillMaxWidth()) {
        val width = size.width
        val centerY = size.height / 2
        val markRadius = 2.dp.toPx()
        val markGap = 12.dp.toPx()
        val pairGap = 4.dp.toPx()
        val pairWidth = 2 * markRadius * 2 + pairGap
        val maxPairs = (width / (pairWidth + markGap)).toInt().coerceAtLeast(1)

        for (pair in 0 until maxPairs) {
            val pairCenterX = pair * (pairWidth + markGap) + pairWidth / 2f
            val leftCenter = pairCenterX - pairGap / 2f - markRadius
            val rightCenter = pairCenterX + pairGap / 2f + markRadius
            drawCircle(
                color = if ((pair * 2).toFloat() < completed) primary else outlineVariant,
                center = Offset(leftCenter, centerY),
                radius = markRadius,
            )
            drawCircle(
                color = if ((pair * 2 + 1).toFloat() < completed) primary else outlineVariant,
                center = Offset(rightCenter, centerY),
                radius = markRadius,
            )
        }
        drawLine(
            color = outlineVariant,
            start = Offset(0f, centerY + markRadius + 2.dp.toPx()),
            end = Offset(width, centerY + markRadius + 2.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
        )
    }
}

@Composable
fun ThumbnailStrip(thumbnails: List<Thumbnail>) {
    val scrollState = rememberScrollState()
    Box(Modifier.fillMaxWidth().height(96.dp).padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            thumbnails.forEach { thumb ->
                Surface(
                    modifier = Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "${thumb.index + 1}",
                            style = MeasurementStyle,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        )
                    }
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (minutes > 0) "${minutes}m ${seconds}s" else "${seconds}s"
}

private fun formatInterval(ms: Long): String =
    if (ms >= 1000) "${ms / 1000}.${(ms % 1000 / 100)} s" else "${ms} ms"

private fun formatBytes(bytes: Long): String {
    val kb = bytes / 1024
    val mb = kb / 1024
    return if (mb > 0) "~${mb} MB" else "~${kb} KB"
}