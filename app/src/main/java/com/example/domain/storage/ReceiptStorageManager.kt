package com.example.domain.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Manages compressed local receipt attachment images inside the app's private
 * `filesDir/receipts` directory with single-stream staging, combined EXIF + scaling,
 * bounded LruCache decoding (RGB_565), atomic writes, orphan pruning, and strict
 * canonical directory-scoped deletion.
 */
object ReceiptStorageManager {

    private const val RECEIPTS_DIR_NAME = "receipts"
    private const val FILE_PREFIX = "receipt_"
    private const val FILE_EXTENSION = ".jpg"
    private const val MAX_SAVE_DIMENSION = 1280
    private const val JPEG_QUALITY = 80
    private const val BITMAP_CACHE_MAX_BYTES = 8 * 1024 * 1024 // 8 MB bounded cache

    private val bitmapCache = object : LruCache<String, Bitmap>(BITMAP_CACHE_MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return try {
                value.allocationByteCount.coerceAtLeast(1)
            } catch (_: Throwable) {
                (value.rowBytes * value.height).coerceAtLeast(1)
            }
        }
    }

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
     * Copies [uri] ONCE into a temporary staging file (avoiding repeated ContentResolver opens
     * that fail on cloud/document URIs), decodes with tight `inSampleSize` downsampling so the
     * longest side is at most 1280px, applies EXIF orientation + scaling in a single pass,
     * compresses to JPEG (80% quality), and writes atomically via `.tmp` + `renameTo`.
     *
     * @return Absolute file path on success, or `null` if decoding/writing fails.
     */
    fun saveReceiptFromUri(context: Context, uri: Uri): String? {
        val resolver = context.contentResolver ?: return null
        val receiptsDir = getReceiptsDir(context)
        var inputStagingFile: File? = null
        var outputStagingFile: File? = null
        var workingBitmap: Bitmap? = null

        return try {
            // 1. Copy URI once into a local temp staging file
            val rawStaging = File(receiptsDir, "${FILE_PREFIX}in_${UUID.randomUUID()}.tmp")
            inputStagingFile = rawStaging
            val copied = resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(rawStaging).use { output ->
                    input.copyTo(output)
                }
                true
            } ?: false
            if (!copied || !rawStaging.exists() || rawStaging.length() <= 0L) {
                return null
            }

            // 2. Read bounds from local staging file
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(rawStaging.absolutePath, boundsOptions)
            val srcWidth = boundsOptions.outWidth
            val srcHeight = boundsOptions.outHeight
            if (srcWidth <= 0 || srcHeight <= 0) return null

            // 3. Read EXIF orientation from local staging file
            val orientation = readExifOrientationFromFile(rawStaging)

            // 4. Decode with tightened power-of-two inSampleSize
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(srcWidth, srcHeight, MAX_SAVE_DIMENSION)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = BitmapFactory.decodeFile(rawStaging.absolutePath, decodeOptions) ?: return null
            workingBitmap = decoded

            // 5. Combine EXIF rotation/flip + scaling into a single Matrix pass (avoids peak double allocation)
            val finalBitmap = applyOrientationAndScale(decoded, orientation, MAX_SAVE_DIMENSION)
            if (finalBitmap !== decoded) {
                decoded.recycle()
                workingBitmap = finalBitmap
            }

            // 6. Write atomically via .tmp + renameTo
            val fileName = "$FILE_PREFIX${UUID.randomUUID()}$FILE_EXTENSION"
            val targetFile = File(receiptsDir, fileName)
            val stagingFile = File(receiptsDir, "$fileName.tmp")
            outputStagingFile = stagingFile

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
            outputStagingFile = null
            targetFile.absolutePath
        } catch (_: Throwable) {
            try {
                outputStagingFile?.delete()
            } catch (_: Exception) {}
            null
        } finally {
            try {
                inputStagingFile?.delete()
            } catch (_: Exception) {}
            try {
                workingBitmap?.recycle()
            } catch (_: Exception) {}
        }
    }

    /**
     * Safely decodes a receipt image from [path] downsampled to fit within [maxDimension],
     * backed by a bounded 8 MB LruCache and `RGB_565` config for opaque JPEG receipts.
     * Returns `null` if the file is missing, unreadable, or invalid.
     */
    fun loadReceiptBitmap(path: String?, maxDimension: Int = 1024): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) {
            evictCacheForPath(path)
            return null
        }

        val safeMax = if (maxDimension > 0) maxDimension else 1024
        val cacheKey = "${file.absolutePath}@${safeMax}@${file.lastModified()}"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return cached
            bitmapCache.remove(cacheKey)
        }

        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
            val srcWidth = boundsOptions.outWidth
            val srcHeight = boundsOptions.outHeight
            if (srcWidth <= 0 || srcHeight <= 0) return null

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(srcWidth, srcHeight, safeMax)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return null
            val scaled = scaleDownIfNeeded(decoded, safeMax)
            if (scaled !== decoded) {
                decoded.recycle()
            }
            bitmapCache.put(cacheKey, scaled)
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
            evictCacheForPath(canonical.absolutePath)
            evictCacheForPath(path)
            canonical.delete()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Context-scoped deletion that verifies [path]'s canonical file resides strictly inside
     * `getReceiptsDir(context).canonicalFile` before deleting.
     */
    fun deleteReceipt(context: Context, path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return try {
            val receiptsDirCanonical = getReceiptsDir(context).canonicalFile
            val canonical = File(path).canonicalFile
            if (canonical.parentFile != receiptsDirCanonical) return false
            if (!canonical.exists() || !canonical.isFile) return false
            evictCacheForPath(canonical.absolutePath)
            evictCacheForPath(path)
            canonical.delete()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Deletes orphaned receipt files in `filesDir/receipts` not referenced by [activePaths],
     * as well as any leftover `*.tmp` staging files.
     *
     * @return Number of deleted files.
     */
    fun pruneOrphanedReceipts(context: Context, activePaths: Set<String>): Int {
        return try {
            val receiptsDirCanonical = getReceiptsDir(context).canonicalFile
            val activeCanonical = activePaths.mapNotNull { raw ->
                try {
                    if (raw.isBlank()) null else File(raw).canonicalPath
                } catch (_: Throwable) {
                    null
                }
            }.toHashSet()

            var deletedCount = 0
            val files = receiptsDirCanonical.listFiles() ?: return 0
            for (file in files) {
                if (!file.isFile) continue
                val canonical = try {
                    file.canonicalFile
                } catch (_: Throwable) {
                    continue
                }
                if (canonical.parentFile != receiptsDirCanonical) continue

                val isTempFile = canonical.name.endsWith(".tmp", ignoreCase = true)
                val isOrphan = canonical.canonicalPath !in activeCanonical
                if (isTempFile || isOrphan) {
                    evictCacheForPath(canonical.absolutePath)
                    if (canonical.delete()) {
                        deletedCount++
                    }
                }
            }
            deletedCount
        } catch (_: Throwable) {
            0
        }
    }

    private fun evictCacheForPath(path: String) {
        try {
            val prefix = "$path@"
            val keysToRemove = bitmapCache.snapshot().keys.filter { it.startsWith(prefix) }
            keysToRemove.forEach { bitmapCache.remove(it) }
        } catch (_: Throwable) {}
    }

    private fun readExifOrientationFromFile(file: File): Int {
        return try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Throwable) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyOrientationAndScale(bitmap: Bitmap, orientation: Int, maxDimension: Int): Bitmap {
        val matrix = Matrix()
        var needsTransform = false
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
                matrix.setScale(-1f, 1f)
                needsTransform = true
            }
            ExifInterface.ORIENTATION_ROTATE_180 -> {
                matrix.setRotate(180f)
                needsTransform = true
            }
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
                needsTransform = true
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
                needsTransform = true
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> {
                matrix.setRotate(90f)
                needsTransform = true
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
                needsTransform = true
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> {
                matrix.setRotate(-90f)
                needsTransform = true
            }
            else -> {}
        }

        val longestSide = max(bitmap.width, bitmap.height)
        if (longestSide > maxDimension) {
            val scale = maxDimension.toFloat() / longestSide.toFloat()
            matrix.postScale(scale, scale)
            needsTransform = true
        }

        if (!needsTransform) return bitmap

        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Throwable) {
            scaleDownIfNeeded(bitmap, maxDimension)
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sampleSize = 1
        val longestSide = max(width, height)
        while (longestSide / sampleSize > maxDimension) {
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
