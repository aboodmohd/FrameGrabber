package com.framegrabber.app.data

import android.graphics.Bitmap
import android.net.Uri

/** What the app knows about the video the user picked. */
data class VideoInfo(
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val frameRate: Int?,
    val poster: Bitmap?,
) {
    /** True when the video is taller than it is wide. */
    val isPortrait: Boolean get() = height > width

    /** The shape of the frame, written the way a camera would describe it. */
    val dimensions: String get() = "$width × $height"
}
