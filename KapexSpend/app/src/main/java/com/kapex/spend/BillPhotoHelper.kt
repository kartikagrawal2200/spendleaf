package com.kapex.spend

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Handles private, on-device storage for optional bill photos.
 *
 * - Saved ONLY in filesDir/bill_photos (never gallery, never uploaded, never in Documents/SpendLeaf).
 * - Temporary capture files live in cacheDir/bill_photos_tmp and are cleaned up on save/retake/cancel/delete-all.
 * - Images are resized to ~1600 px on the long side with EXIF rotation applied so text stays readable.
 */
object BillPhotoHelper {
    const val PHOTOS_DIR = "bill_photos"
    const val TEMP_DIR = "bill_photos_tmp"
    const val MAX_LONG_SIDE_PX = 1600
    private const val JPEG_QUALITY = 85

    fun hasCameraPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    fun photosDir(context: Context): File =
        File(context.filesDir, PHOTOS_DIR).apply { mkdirs() }

    fun tempDir(context: Context): File =
        File(context.cacheDir, TEMP_DIR).apply { mkdirs() }

    fun createTempCaptureFile(context: Context): File {
        val dir = tempDir(context)
        val name = "tmp_bill_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
        return File(dir, name)
    }

    fun getTempCaptureUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /**
     * Compresses [sourceFile] to ~1600 px on the long side, applies EXIF rotation,
     * saves it into private app storage (filesDir/bill_photos), and deletes [sourceFile].
     * Returns the saved file path, or null if saving fails.
     */
    fun saveCompressedPhoto(context: Context, sourceFile: File): String? {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            deleteTempFile(sourceFile)
            return null
        }
        var decoded: Bitmap? = null
        var rotated: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            val orientation = readExifOrientation(sourceFile)
            decoded = decodeBitmapForMaxSide(sourceFile, MAX_LONG_SIDE_PX) ?: return null
            rotated = applyExifOrientation(decoded, orientation)
            if (rotated !== decoded) {
                decoded.recycle()
                decoded = null
            }
            scaled = scaleDownIfNeeded(rotated, MAX_LONG_SIDE_PX)
            if (scaled !== rotated) {
                rotated.recycle()
                rotated = null
            }

            val destDir = photosDir(context)
            val fileName = "bill_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
            val destFile = File(destDir, fileName)
            FileOutputStream(destFile).use { out ->
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                    destFile.delete()
                    return null
                }
                out.flush()
            }
            destFile.absolutePath
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } finally {
            scaled?.recycle()
            rotated?.recycle()
            decoded?.recycle()
            deleteTempFile(sourceFile)
        }
    }

    /**
     * Resolves a stored photo path to an existing readable file inside private storage.
     * Returns null if missing, blank, deleted, or outside private bill_photos storage.
     */
    fun resolvePhotoFile(context: Context, photoPath: String?): File? {
        if (photoPath.isNullOrBlank()) return null
        return try {
            val baseDir = File(context.filesDir, PHOTOS_DIR).canonicalFile
            val candidate = File(photoPath).let { f ->
                if (f.isAbsolute) f else File(baseDir, photoPath)
            }.canonicalFile
            if (!candidate.path.startsWith(baseDir.path + File.separator)) return null
            if (candidate.exists() && candidate.isFile && candidate.canRead() && candidate.length() > 0L) {
                candidate
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Decodes a bitmap safely with subsampling so the long side is reasonably bounded.
     * Caller should recycle the bitmap when done (e.g. during PDF generation).
     */
    fun decodeBitmapForMaxSide(file: File, maxLongSide: Int): Bitmap? {
        if (!file.exists() || file.length() == 0L) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return null

            var inSampleSize = 1
            val longSide = max(width, height)
            while (longSide / inSampleSize > maxLongSide * 2) {
                inSampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    /**
     * Decodes a file with EXIF rotation applied (useful for temporary camera previews before saving).
     */
    fun decodePreviewBitmap(file: File, maxLongSide: Int = MAX_LONG_SIDE_PX): Bitmap? {
        var decoded: Bitmap? = null
        return try {
            val orientation = readExifOrientation(file)
            decoded = decodeBitmapForMaxSide(file, maxLongSide) ?: return null
            val rotated = applyExifOrientation(decoded, orientation)
            if (rotated !== decoded) {
                decoded.recycle()
                decoded = null
            }
            val scaled = scaleDownIfNeeded(rotated, maxLongSide)
            if (scaled !== rotated) {
                rotated.recycle()
            }
            scaled
        } catch (_: Exception) {
            decoded?.recycle()
            null
        } catch (_: OutOfMemoryError) {
            decoded?.recycle()
            null
        }
    }

    fun deletePhoto(context: Context, photoPath: String?) {
        val file = resolvePhotoFile(context, photoPath) ?: return
        try {
            file.delete()
        } catch (_: Exception) {
        }
    }

    fun deleteTempFile(file: File?) {
        if (file == null) return
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {
        }
    }

    /**
     * Deletes every saved bill photo and every temporary camera file.
     */
    fun deleteAllPhotos(context: Context) {
        try {
            File(context.filesDir, PHOTOS_DIR).listFiles()?.forEach { f ->
                try {
                    f.delete()
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
        try {
            File(context.cacheDir, TEMP_DIR).listFiles()?.forEach { f ->
                try {
                    f.delete()
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun readExifOrientation(file: File): Int = try {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Exception) {
            bitmap
        } catch (_: OutOfMemoryError) {
            bitmap
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxLongSide: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longSide = max(w, h)
        if (longSide <= maxLongSide) return bitmap
        val ratio = maxLongSide.toFloat() / longSide.toFloat()
        val targetW = (w * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (h * ratio).roundToInt().coerceAtLeast(1)
        return try {
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } catch (_: Exception) {
            bitmap
        } catch (_: OutOfMemoryError) {
            bitmap
        }
    }
}

/** Formats an expense's amount, or "Amount not added" when no amount has been entered yet. */
fun formatExpenseAmount(symbol: String, expense: Expense): String =
    if (expense.amount <= 0.0) "Amount not added" else money(symbol, expense.amount)
