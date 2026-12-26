package com.example.domain.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Manages compressed local receipt attachment images inside the app's private
 * `filesDir/receipts` directory with atomic writes, EXIF orientation normalization,
 * memory-safe downsampling, and strict directory-scoped deletion.
 */
object ReceiptStorageManager {

    private const val RECEIPTS_DIR_NAME = "receipts"
    private const val FILE_PREFIX = "receipt_"
    private const val FILE_EXTENSION = ".jpg"
    private const val MAX_SAVE_DIMENSION = 1280
    private const val JPEG_QUALITY = 80

    /**
     * Returns (creating if needed) the private `receipts` directory inside `context.filesDir`.
     */
    fun getReceiptsDir(context: Context): File {
        val baseDir = (context.applicationContext ?: context).filesDir
        val dir = File(baseDir, RECEIPTS_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Decodes an image from [uri] with memory-safe `inSampleSize` downsampling so the longest side
     * is at most 1280px, corrects EXIF orientation, compresses to JPEG (80% quality), and writes
     * atomically via a `.tmp` file + `renameTo` into `filesDir/receipts/receipt_<uuid>.jpg`.
     *
     * @return Absolute file path on success, or `null` if decoding/writing fails.
     */
    fun saveReceiptFromUri(context: Context, uri: Uri): String? {
        val resolver = context.contentResolver ?: return null
        var workingBitmap: Bitmap? = null
        var tmpFile: File? = null

        return try {
            // 1. Read bounds only to compute safe inSampleSize
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            } ?: return null

            val srcWidth = boundsOptions.outWidth
            val srcHeight = boundsOptions.outHeight
            if (srcWidth <= 0 || srcHeight <= 0) return null

            // 2. Read EXIF orientation safely (non-JPEG or unsupported URIs default to NORMAL)
            val orientation = readExifOrientation(context, uri)

            // 3. Decode with power-of-two inSampleSize
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(srcWidth, srcHeight, MAX_SAVE_DIMENSION)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null
            workingBitmap = decoded

            // 4. Apply EXIF orientation if needed
            val oriented = applyExifOrientation(decoded, orientation)
            if (oriented !== decoded) {
                decoded.recycle()
                workingBitmap = oriented
            }

            // 5. Enforce exact longest side <= 1280px
            val finalBitmap = scaleDownIfNeeded(oriented, MAX_SAVE_DIMENSION)
            if (finalBitmap !== oriented) {
                oriented.recycle()
                workingBitmap = finalBitmap
            }

            // 6. Write atomically via .tmp + renameTo
            val receiptsDir = getReceiptsDir(context)
            val fileName = "$FILE_PREFIX${UUID.randomUUID()}$FILE_EXTENSION"
            val targetFile = File(receiptsDir, fileName)
            val stagingFile = File(receiptsDir, "$fileName.tmp")
            tmpFile = stagingFile

            val compressedOk = FileOutputStream(stagingFile).use { out ->
                val ok = finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
                try {
                    out.fd.sync()
                } catch (_: Exception) {
                    // Best-effort fsync
                }
                ok
            }

            if (!compressedOk) {
                stagingFile.delete()
                return null
            }

            if (!stagingFile.renameTo(targetFile)) {
                stagingFile.delete()
                return null
            }
            tmpFile = null
            targetFile.absolutePath
        } catch (_: Throwable) {
            try {
                tmpFile?.delete()
            } catch (_: Exception) {}
            null
        } finally {
            try {
                workingBitmap?.recycle()
            } catch (_: Exception) {}
        }
    }

    /**
     * Safely decodes a receipt image from [path] downsampled to fit within [maxDimension].
     * Returns `null` if the file is missing, unreadable, or invalid.
     */
    fun loadReceiptBitmap(path: String?, maxDimension: Int = 1024): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null

        val safeMax = if (maxDimension > 0) maxDimension else 1024
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
            val srcWidth = boundsOptions.outWidth
            val srcHeight = boundsOptions.outHeight
            if (srcWidth <= 0 || srcHeight <= 0) return null

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(srcWidth, srcHeight, safeMax)
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return null
            val scaled = scaleDownIfNeeded(decoded, safeMax)
            if (scaled !== decoded) {
                decoded.recycle()
            }
            scaled
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Deletes a receipt file ONLY if its canonical path resides strictly inside a `receipts` directory.
     * Prevents directory traversal or accidental deletion of arbitrary app files.
     */
    fun deleteReceipt(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return try {
            val canonical = File(path).canonicalFile
            val parent = canonical.parentFile ?: return false
            if (parent.name != RECEIPTS_DIR_NAME) return false
            if (!canonical.exists() || !canonical.isFile) return false
            canonical.delete()
        } catch (_: Throwable) {
            false
        }
    }

    private fun readExifOrientation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Throwable) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sampleSize = 1
        val longestSide = max(width, height)
        while ((longestSide / (sampleSize * 2)) >= maxDimension) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val longestSide = max(bitmap.width, bitmap.height)
        if (longestSide <= maxDimension) return bitmap
        val scale = maxDimension.toFloat() / longestSide.toFloat()
        val targetWidth = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetHeight = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }
}
