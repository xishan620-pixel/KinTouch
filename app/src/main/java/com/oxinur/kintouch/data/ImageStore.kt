package com.oxinur.kintouch.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Copies a picked photo into the app's private storage, downscaling it so any
 * picture size is handled safely (no out-of-memory on cheaper/smaller phones).
 *
 * Why copy: the photo-picker only grants temporary access to the original Uri,
 * so we keep our own resized JPEG and store its file path on the Person.
 */
object ImageStore {

    private const val MAX_DIMENSION = 1024   // longest edge after downscaling

    /** Returns the absolute path of the saved JPEG, or null if it failed. */
    fun savePhoto(context: Context, uri: Uri): String? {
        val dir = File(context.filesDir, "photos").apply { mkdirs() }
        val outFile = File(dir, "${UUID.randomUUID()}.jpg")
        return try {
            // Read the URI once into memory — some content URIs (e.g. from the crop
            // library's FileProvider) only allow a single read grant.
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return null

            // 1) Read dimensions to pick a downscale factor.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > MAX_DIMENSION || bounds.outHeight / sample > MAX_DIMENSION) {
                sample *= 2
            }

            // 2) Decode at that reduced size.
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null

            // 3) Fix orientation (photos are often stored rotated via EXIF).
            val orientation = bytes.inputStream().use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )
            }
            bmp = applyOrientation(bmp, orientation)

            // 4) Save as JPEG.
            FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bmp.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            outFile.delete()
            null
        }
    }

    /** Deletes a stored photo file if present. */
    fun delete(path: String?) {
        if (!path.isNullOrBlank()) runCatching { File(path).delete() }
    }

    private fun applyOrientation(bmp: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            else -> return bmp
        }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (rotated != bmp) bmp.recycle()
        return rotated
    }
}
