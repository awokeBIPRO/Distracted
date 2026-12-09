package com.distracted.app.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Copies a user/partner-picked photo into app-private storage (compressed & scaled safely)
 * so deleting the photo from the phone gallery never breaks the custom lock screen.
 */
class BlockPhotoStorage(private val context: Context) {

    fun importPhotoFromUri(uri: Uri): String? {
        return runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 1280 || bounds.outHeight / sampleSize > 1280) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val targetFile = File(context.filesDir, "block_screen_photo_${System.currentTimeMillis()}.jpg")
            FileOutputStream(targetFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            bitmap.recycle()
            targetFile.absolutePath
        }.getOrNull()
    }
}
