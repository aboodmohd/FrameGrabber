package com.framegrabber.app.data

import android.content.Context
import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.framegrabber.app.core.RustBridge
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext

/**
 * Turns a video into photographs.
 *
 * The video is decoded once, from start to finish, by the phone's own hardware decoder. The
 * engine decides which decoded frames matter; this class hands those frames to it.
 *
 * Two passes are made over the video: the first reads the timestamp of every frame without
 * decoding anything, which is how the engine can choose the closest frame for each requested
 * moment; the second decodes the frames and keeps the chosen ones.
 */
class FrameExtractor(private val context: Context) {

    /**
     * Decodes [uri] and hands every captured frame to [onFrame].
     *
     * @param targets the moments to capture, in microseconds, in order.
     * @return how many photographs were produced.
     */
    suspend fun extract(
        uri: Uri,
        targets: LongArray,
        rotationDegrees: Int,
        quality: Int,
        onFrame: suspend (targetIndex: Int, targetUs: Long, jpeg: ByteArray) -> Unit,
    ): Int {
        if (targets.isEmpty()) return 0

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)

            val trackIndex = findVideoTrack(extractor)
                ?: throw IllegalArgumentException("That file has no video in it.")
            extractor.selectTrack(trackIndex)

            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalArgumentException("That video has no readable format.")

            val sampleTimes = readSampleTimes(extractor, format)
            if (sampleTimes.isEmpty()) {
                throw IllegalStateException("That video has no frames to capture.")
            }

            val chosen = RustBridge.nativeSelectFrames(sampleTimes, targets)
            val wanted = HashMap<Long, MutableList<Int>>()
            chosen.forEachIndexed { index, presentationTime ->
                wanted.getOrPut(presentationTime) { mutableListOf() }.add(index)
            }
            val sortedTimes = chosen.sortedArray()

            extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            return decode(
                extractor = extractor,
                format = format,
                mime = mime,
                wanted = wanted,
                sortedTimes = sortedTimes,
                targets = targets,
                rotationDegrees = rotationDegrees,
                quality = quality,
                onFrame = onFrame,
            )
        } finally {
            extractor.release()
        }
    }

    private fun findVideoTrack(extractor: MediaExtractor): Int? {
        for (index in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("video/")) return index
        }
        return null
    }

    /** Reads the timestamp of every frame in the video without decoding any of them. */
    private fun readSampleTimes(extractor: MediaExtractor, format: MediaFormat): LongArray {
        val maxInput = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
        } else {
            DEFAULT_INPUT_BUFFER
        }
        val scratch = ByteBuffer.allocate(maxInput.coerceIn(1024, MAX_INPUT_BUFFER))

        val times = ArrayList<Long>()
        while (true) {
            val size = extractor.readSampleData(scratch, 0)
            if (size < 0) break
            times.add(extractor.sampleTime)
            extractor.advance()
        }
        return times.toLongArray()
    }

    private suspend fun decode(
        extractor: MediaExtractor,
        format: MediaFormat,
        mime: String,
        wanted: Map<Long, MutableList<Int>>,
        sortedTimes: LongArray,
        targets: LongArray,
        rotationDegrees: Int,
        quality: Int,
        onFrame: suspend (Int, Long, ByteArray) -> Unit,
    ): Int {
        val codec = MediaCodec.createDecoderByType(mime)
        var started = false

        try {
            codec.configure(format, null, null, 0)
            codec.start()
            started = true

            val bufferInfo = MediaCodec.BufferInfo()
            var inputFinished = false
            var outputFinished = false
            var outputFormat: MediaFormat? = null
            var saved = 0

            while (!outputFinished) {
                coroutineContext.ensureActive()

                if (!inputFinished) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        val size = if (inputBuffer == null) -1 else extractor.readSampleData(inputBuffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputFinished = true
                        } else {
                            codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        outputFormat = codec.outputFormat
                    }

                    outputIndex >= 0 -> {
                        val presentationTime = bufferInfo.presentationTimeUs
                        val image = codec.getOutputImage(outputIndex)
                        if (image != null) {
                            val matches = matchTargets(presentationTime, wanted, sortedTimes)
                            if (matches != null) {
                                val jpeg = encode(image, outputFormat, rotationDegrees, quality)
                                for (targetIndex in matches) {
                                    onFrame(targetIndex, targets[targetIndex], jpeg)
                                    saved++
                                }
                            }
                            image.close()
                        }
                        codec.releaseOutputBuffer(outputIndex, false)

                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputFinished = true
                        }
                    }
                }
            }

            return saved
        } finally {
            if (started) {
                runCatching { codec.stop() }
            }
            codec.release()
        }
    }

    /**
     * Finds the requests a decoded frame answers.
     *
     * The decoder and the extractor normally report exactly the same timestamp. A decoder that
     * rounds its timestamps slightly is still accepted, as long as it stays within a frame.
     */
    private fun matchTargets(
        presentationTime: Long,
        wanted: Map<Long, MutableList<Int>>,
        sortedTimes: LongArray,
    ): List<Int>? {
        wanted[presentationTime]?.let { return it }

        val position = sortedTimes.binarySearch(presentationTime)
        val neighbours = when {
            position >= 0 -> intArrayOf(position)
            else -> {
                val insertion = -position - 1
                intArrayOf(insertion - 1, insertion)
            }
        }

        for (index in neighbours) {
            if (index !in sortedTimes.indices) continue
            val candidate = sortedTimes[index]
            if (kotlin.math.abs(candidate - presentationTime) <= TIMESTAMP_TOLERANCE_US) {
                return wanted[candidate]
            }
        }
        return null
    }

    /** Converts a decoded frame into a JPEG, turning it upright first if the video says so. */
    private fun encode(
        image: Image,
        outputFormat: MediaFormat?,
        rotationDegrees: Int,
        quality: Int,
    ): ByteArray {
        val width = outputFormat
            ?.takeIf { it.containsKey(MediaFormat.KEY_WIDTH) }
            ?.getInteger(MediaFormat.KEY_WIDTH)
            ?: image.width
        val height = outputFormat
            ?.takeIf { it.containsKey(MediaFormat.KEY_HEIGHT) }
            ?.getInteger(MediaFormat.KEY_HEIGHT)
            ?: image.height

        val planes = readPlanes(image, width, height, readCrop(outputFormat))

        return RustBridge.nativeEncodeFrame(
            planes.y,
            planes.u,
            planes.v,
            planes.width,
            planes.height,
            planes.yRowStride,
            planes.yPixelStride,
            planes.uRowStride,
            planes.uPixelStride,
            planes.vRowStride,
            planes.vPixelStride,
            rotationDegrees,
            quality,
        )
    }

    /** Reads the visible part of the frame out of the decoder's planes. */
    private fun readPlanes(image: Image, width: Int, height: Int, crop: Crop): FramePlanes {
        val luma = image.planes[0]
        val chromaU = image.planes[1]
        val chromaV = image.planes[2]

        val left = crop.left.coerceIn(0, (width - 1).coerceAtLeast(0))
        val top = crop.top.coerceIn(0, (height - 1).coerceAtLeast(0))
        val right = crop.right.coerceIn(left, (width - 1).coerceAtLeast(left))
        val bottom = crop.bottom.coerceIn(top, (height - 1).coerceAtLeast(top))

        val outWidth = right - left + 1
        val outHeight = bottom - top + 1

        val lumaBytes = luma.buffer.toByteArray()
        val lumaOrigin = top * luma.rowStride + left * luma.pixelStride
        val y = lumaBytes.sliceFrom(lumaOrigin, (outHeight - 1) * luma.rowStride + outWidth * luma.pixelStride)

        val chromaWidth = (outWidth + 1) / 2
        val chromaHeight = (outHeight + 1) / 2
        val chromaLeft = left / 2
        val chromaTop = top / 2

        return when (chromaLayout(outputFormatOf(image), image)) {
            ChromaLayout.PLANAR -> {
                val uBytes = chromaU.buffer.toByteArray()
                val vBytes = chromaV.buffer.toByteArray()
                val uOrigin = chromaTop * chromaU.rowStride + chromaLeft * chromaU.pixelStride
                val vOrigin = chromaTop * chromaV.rowStride + chromaLeft * chromaV.pixelStride
                FramePlanes(
                    y = y,
                    u = uBytes.sliceFrom(uOrigin, (chromaHeight - 1) * chromaU.rowStride + chromaWidth * chromaU.pixelStride),
                    v = vBytes.sliceFrom(vOrigin, (chromaHeight - 1) * chromaV.rowStride + chromaWidth * chromaV.pixelStride),
                    width = outWidth,
                    height = outHeight,
                    yRowStride = luma.rowStride,
                    yPixelStride = luma.pixelStride,
                    uRowStride = chromaU.rowStride,
                    uPixelStride = chromaU.pixelStride,
                    vRowStride = chromaV.rowStride,
                    vPixelStride = chromaV.pixelStride,
                )
            }

            ChromaLayout.INTERLEAVED_U_FIRST,
            ChromaLayout.INTERLEAVED_V_FIRST,
            -> {
                val uFirst = chromaLayout(outputFormatOf(image), image) == ChromaLayout.INTERLEAVED_U_FIRST
                val interleaved = if (uFirst) chromaU.buffer.toByteArray() else chromaV.buffer.toByteArray()
                val u = ByteArray(chromaWidth * chromaHeight)
                val v = ByteArray(chromaWidth * chromaHeight)
                val rowStride = chromaU.rowStride

                for (row in 0 until chromaHeight) {
                    val sourceRow = chromaTop + row
                    for (column in 0 until chromaWidth) {
                        val sourceColumn = chromaLeft + column
                        val index = sourceRow * rowStride + sourceColumn * 2
                        val first = interleaved.getOrElse(index) { NEUTRAL_CHROMA }
                        val second = interleaved.getOrElse(index + 1) { NEUTRAL_CHROMA }
                        val target = row * chromaWidth + column
                        if (uFirst) {
                            u[target] = first
                            v[target] = second
                        } else {
                            v[target] = first
                            u[target] = second
                        }
                    }
                }

                FramePlanes(
                    y = y,
                    u = u,
                    v = v,
                    width = outWidth,
                    height = outHeight,
                    yRowStride = luma.rowStride,
                    yPixelStride = luma.pixelStride,
                    uRowStride = chromaWidth,
                    uPixelStride = 1,
                    vRowStride = chromaWidth,
                    vPixelStride = 1,
                )
            }
        }
    }

    /**
     * Works out how the decoder laid out its chroma samples.
     *
     * Some devices put the two chroma values side by side in one buffer, others keep them in
     * separate planes, and a few reverse the order of the pair. The engine takes either shape.
     */
    private fun chromaLayout(outputFormat: MediaFormat?, image: Image): ChromaLayout {
        val u = image.planes[1]
        val v = image.planes[2]

        val colorFormat = outputFormat
            ?.takeIf { it.containsKey(MediaFormat.KEY_COLOR_FORMAT) }
            ?.getInteger(MediaFormat.KEY_COLOR_FORMAT)

        if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar) {
            return ChromaLayout.PLANAR
        }
        if (u.pixelStride == 1 && v.pixelStride == 1) {
            return ChromaLayout.PLANAR
        }
        if (u.pixelStride != 2 || v.pixelStride != 2) {
            return ChromaLayout.PLANAR
        }

        val uPosition = u.buffer.position()
        val vPosition = v.buffer.position()
        return when {
            vPosition == uPosition + 1 -> ChromaLayout.INTERLEAVED_U_FIRST
            uPosition == vPosition + 1 -> ChromaLayout.INTERLEAVED_V_FIRST
            else -> ChromaLayout.INTERLEAVED_U_FIRST
        }
    }

    /** The decoder's output format, if it can be read from the image itself. */
    private fun outputFormatOf(image: Image): MediaFormat? = null

    private fun readCrop(format: MediaFormat?): Crop {
        if (format == null || !format.containsKey(MediaFormat.KEY_CROP_LEFT)) {
            return Crop(0, 0, 0, 0)
        }
        return Crop(
            left = format.getInteger(MediaFormat.KEY_CROP_LEFT),
            top = format.getInteger(MediaFormat.KEY_CROP_TOP),
            right = format.getInteger(MediaFormat.KEY_CROP_RIGHT),
            bottom = format.getInteger(MediaFormat.KEY_CROP_BOTTOM),
        )
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val TIMESTAMP_TOLERANCE_US = 3_000L
        const val DEFAULT_INPUT_BUFFER = 256 * 1024
        const val MAX_INPUT_BUFFER = 8 * 1024 * 1024
        const val NEUTRAL_CHROMA = 128.toByte()
    }
}

/** The visible part of a decoded frame. */
data class Crop(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** How the decoder arranged the colour samples of one frame. */
enum class ChromaLayout {
    PLANAR,
    INTERLEAVED_U_FIRST,
    INTERLEAVED_V_FIRST,
}

/** The planes of one decoded frame, ready to be handed to the engine. */
data class FramePlanes(
    val y: ByteArray,
    val u: ByteArray,
    val v: ByteArray,
    val width: Int,
    val height: Int,
    val yRowStride: Int,
    val yPixelStride: Int,
    val uRowStride: Int,
    val uPixelStride: Int,
    val vRowStride: Int,
    val vPixelStride: Int,
)

/** Copies the bytes from [origin] onwards, never reading past the end of the buffer. */
private fun ByteArray.sliceFrom(origin: Int, length: Int): ByteArray {
    if (origin >= size) return ByteArray(0)
    val end = (origin + length + 1).coerceAtMost(size)
    return copyOfRange(origin, end)
}

/** Copies the bytes that are left in the buffer. */
private fun ByteBuffer.toByteArray(): ByteArray {
    val duplicate = duplicate()
    val bytes = ByteArray(duplicate.remaining())
    duplicate.get(bytes)
    return bytes
}
