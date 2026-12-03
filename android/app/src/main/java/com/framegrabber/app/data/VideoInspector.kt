package com.framegrabber.app.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns

/**
 * Reads what the app needs to know about a video before touching its frames.
 *
 * The track format gives the exact dimensions and duration; the metadata retriever gives the
 * name and a poster frame.
 */
class VideoInspector(private val context: Context) {

    fun inspect(uri: Uri): VideoInfo {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)

            var trackIndex = -1
            var format: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(index)
                val mime = candidate.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    trackIndex = index
                    format = candidate
                    break
                }
            }
            val videoFormat = format ?: throw IllegalArgumentException("That file has no video in it.")

            val durationMs = videoFormat.getLong(MediaFormat.KEY_DURATION) / 1_000
            val width = videoFormat.getInteger(MediaFormat.KEY_WIDTH)
            val height = videoFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val frameRate = if (videoFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                videoFormat.getInteger(MediaFormat.KEY_FRAME_RATE)
            } else {
                null
            }

            return VideoInfo(
                uri = uri,
                displayName = readDisplayName(uri),
                durationMs = durationMs,
                width = width,
                height = height,
                frameRate = frameRate,
                poster = readPoster(uri, width, height),
            )
        } finally {
            extractor.release()
        }
    }

    private fun readDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && cursor.moveToFirst()) {
                    return cursor.getString(column)
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
    }

    private fun readPoster(uri: Uri, width: Int, height: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val targetWidth = POSTER_WIDTH_PX.coerceAtMost(width)
            retriever.getScaledFrameAtTime(
                POSTER_TIME_US,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                targetWidth,
                targetWidth * height / width.coerceAtLeast(1),
            )
        } catch (_: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
    }

    /** Reads the rotation hint of the video, in degrees. */
    fun readRotation(uri: Uri): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            rotation?.toIntOrNull() ?: 0
        } catch (_: RuntimeException) {
            0
        } finally {
            retriever.release()
        }
    }

    private companion object {
        const val POSTER_WIDTH_PX = 960
        const val POSTER_TIME_US = 0L
    }
}
