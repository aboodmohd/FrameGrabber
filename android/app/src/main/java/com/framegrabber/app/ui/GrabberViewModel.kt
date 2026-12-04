package com.framegrabber.app.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.framegrabber.app.core.RustBridge
import com.framegrabber.app.data.FrameExtractor
import com.framegrabber.app.data.GalleryWriter
import com.framegrabber.app.data.VideoInfo
import com.framegrabber.app.data.VideoInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The screen's observable state. */
sealed interface GrabberState {
    /** Nothing picked yet. */
    data class Empty(val pickedVideo: VideoInfo? = null) : GrabberState

    /** A video is picked, interval is set, ready to start. */
    data class Ready(
        val video: VideoInfo,
        val intervalMs: Long,
        val targetCount: Int,
        val estimatedBytes: Long,
    ) : GrabberState

    /** Extraction is running. */
    data class Capturing(
        val video: VideoInfo,
        val intervalMs: Long,
        val total: Int,
        val completed: Int,
        val currentTargetUs: Long,
        val recentThumbnails: List<Thumbnail>,
    ) : GrabberState {
        val progress: Float get() = if (total > 0) completed.toFloat() / total else 0f
    }

    /** Extraction finished successfully. */
    data class Finished(
        val video: VideoInfo,
        val count: Int,
        val albumUri: Uri,
    ) : GrabberState

    /** Something went wrong. */
    data class Failed(
        val message: String,
        val recoverable: Boolean,
    ) : GrabberState
}

/** A captured thumbnail for the rolling strip. */
data class Thumbnail(
    val index: Int,
    val ptsUs: Long,
    val uri: Uri,
)

/** One-time UI effects. */
sealed interface GrabberEffect {
    data class ShowSnackbar(val message: String, val actionLabel: String? = null, val action: (() -> Unit)? = null) : GrabberEffect
    data class OpenGallery(val albumUri: Uri) : GrabberEffect
    object PickVideo : GrabberEffect
}

private const val MIN_INTERVAL_MS = 100L
private const val MAX_INTERVAL_MS = 60_000L
private const val DEFAULT_INTERVAL_MS = 200L
private const val JPEG_QUALITY = 90

/** ViewModel for the grabber screen. */
class GrabberViewModel(
    private val context: Context,
    private val videoInspector: VideoInspector = VideoInspector(context),
    private val frameExtractor: FrameExtractor = FrameExtractor(context),
    private val galleryWriter: GalleryWriter = GalleryWriter(context),
) : ViewModel() {

    private val _state = MutableStateFlow<GrabberState>(GrabberState.Empty(null))
    val state = _state.asStateFlow()

    private val _effects = MutableSharedFlow<GrabberEffect>(extraBufferCapacity = 4)
    val effects = _effects

    /** Called when the user picks a video. */
    fun onVideoPicked(uri: Uri) {
        viewModelScope.launch {
            _state.value = GrabberState.Empty(null)
            // MediaExtractor and MediaMetadataRetriever are blocking: keep them off the UI thread.
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val info = videoInspector.inspect(uri)
                    val targets = RustBridge.nativePlanTargets(info.durationMs * 1_000, DEFAULT_INTERVAL_MS)
                    val estimated = RustBridge.nativeEstimateBytes(info.width, info.height, JPEG_QUALITY) * targets.size.toLong()
                    Triple(info, targets.size, estimated)
                }
            }
            result.onSuccess { (info, count, estimated) ->
                _state.value = GrabberState.Ready(info, DEFAULT_INTERVAL_MS, count, estimated)
            }.onFailure { error ->
                _state.value = GrabberState.Failed(
                    message = error.message ?: "That video could not be read.",
                    recoverable = true,
                )
            }
        }
    }

    /** Called when the user changes the interval slider. */
    fun onIntervalChanged(intervalMs: Long) {
        val current = _state.value
        if (current is GrabberState.Ready) {
            val clamped = intervalMs.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)
            val targets = RustBridge.nativePlanTargets(current.video.durationMs * 1_000, clamped)
            val estimated = RustBridge.nativeEstimateBytes(current.video.width, current.video.height, JPEG_QUALITY) * targets.size.toLong()
            _state.value = current.copy(intervalMs = clamped, targetCount = targets.size, estimatedBytes = estimated)
        }
    }

    /** Called when the user taps Start. */
    fun onStart() {
        val current = _state.value
        if (current !is GrabberState.Ready) return

        viewModelScope.launch {
            val video = current.video
            val intervalMs = current.intervalMs
            val targets = RustBridge.nativePlanTargets(video.durationMs * 1_000, intervalMs)
            val album = GalleryWriter.albumName(video.displayName)

            _state.value = GrabberState.Capturing(
                video = video,
                intervalMs = intervalMs,
                total = targets.size,
                completed = 0,
                currentTargetUs = 0,
                recentThumbnails = emptyList(),
            )

            // Everything below is blocking: MediaExtractor, MediaCodec, the Rust JPEG
            // encoder and MediaStore writes. Running it on Main caused an ANR.
            withContext(Dispatchers.IO) {
                val recent = mutableListOf<Thumbnail>()
                var completed = 0
                var lastUiUpdate = 0L

                try {
                    val rotation = videoInspector.readRotation(video.uri)
                    frameExtractor.extract(
                        uri = video.uri,
                        targets = targets,
                        rotationDegrees = rotation,
                        quality = JPEG_QUALITY,
                        onFrame = { targetIndex, targetUs, jpeg ->
                            val fileName = RustBridge.nativeFrameFileName(targetIndex, targetUs)
                            val uri = galleryWriter.write(album, fileName, jpeg)

                            completed++
                            recent.add(0, Thumbnail(targetIndex, targetUs, uri))
                            if (recent.size > 8) recent.removeAt(recent.size - 1)

                            // ~12 UI updates a second is smooth and avoids thousands of
                            // recompositions when the user asks for a lot of frames.
                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdate >= 80L || completed == targets.size) {
                                lastUiUpdate = now
                                _state.value = GrabberState.Capturing(
                                    video = video,
                                    intervalMs = intervalMs,
                                    total = targets.size,
                                    completed = completed,
                                    currentTargetUs = targetUs,
                                    recentThumbnails = recent.toList(),
                                )
                            }
                        },
                    )

                    val albumUri = GalleryWriter.albumUri(context, album)
                    _state.value = GrabberState.Finished(video, targets.size, albumUri!!)
                    _effects.tryEmit(GrabberEffect.ShowSnackbar(
                        message = "$targets.size photographs in Pictures/Frame Grabber/${video.displayName}",
                        actionLabel = "Open gallery",
                        action = { _effects.tryEmit(GrabberEffect.OpenGallery(albumUri!!)) },
                    ))
                } catch (error: Exception) {
                    _state.value = GrabberState.Failed(
                        message = error.message ?: "Extraction failed.",
                        recoverable = error is IllegalArgumentException || error is IllegalStateException,
                    )
                }
            }
        }
    }

    /** Called when the user wants to pick another video after finishing. */
    fun onPickAnother() {
        _effects.tryEmit(GrabberEffect.PickVideo)
        _state.value = GrabberState.Empty(null)
    }

    /** Called when the user dismisses an error. */
    fun onDismissError() {
        val current = _state.value
        if (current is GrabberState.Failed) {
            _state.value = GrabberState.Empty(null)
        }
    }
}