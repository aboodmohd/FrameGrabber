package com.framegrabber.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException

/**
 * Writes the captured frames into the phone's picture gallery.
 *
 * Every video gets its own album so a batch of photos stays together and can be found again.
 */
class GalleryWriter(private val context: Context) {

    /**
     * Writes one photo and returns where it landed.
     *
     * @throws IOException when the gallery refuses the write.
     */
    fun write(album: String, fileName: String, bytes: ByteArray): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/Frame Grabber/$album",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("The gallery would not accept a new photo.")

        try {
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(bytes)
                stream.flush()
            } ?: throw IOException("The photo could not be opened for writing.")

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }

        return uri
    }

    companion object {
        /** Turns a video's file name into something that can be used as a folder name. */
        fun albumName(displayName: String): String {
            val withoutExtension = displayName.substringBeforeLast('.', displayName)
            val cleaned = withoutExtension
                .replace(Regex("[^A-Za-z0-9\\-_ ]"), "")
                .trim()
                .take(60)
            return cleaned.ifEmpty { "Video" }
        }

        /** Returns the MediaStore URI for the album, or null if it doesn't exist yet. */
        fun albumUri(context: Context, album: String): Uri? {
            val resolver = context.contentResolver
            val projection = arrayOf(MediaStore.Images.Media.DISPLAY_NAME)
            val selection = "${MediaStore.Images.Media.RELATIVE_PATH} = ?"
            val selectionArgs = arrayOf("${Environment.DIRECTORY_PICTURES}/Frame Grabber/$album/")
            return resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        .buildUpon()
                        .appendPath(cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)))
                        .build()
                } else {
                    null
                }
            }
        }
    }
}
