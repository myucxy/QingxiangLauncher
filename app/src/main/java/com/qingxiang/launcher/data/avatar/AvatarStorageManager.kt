package com.qingxiang.launcher.data.avatar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.min

/**
 * Persists custom contact avatars inside app-private storage (filesDir/avatars)
 * so deleting photos from system Gallery never breaks desktop contact avatars.
 * Supports both gallery selection and camera capture via FileProvider.
 */
class AvatarStorageManager(private val context: Context) {

    private val avatarDir: File
        get() = File(context.filesDir, "avatars").apply { if (!exists()) mkdirs() }

    private val cameraCacheDir: File
        get() = File(context.cacheDir, "camera").apply { if (!exists()) mkdirs() }

    fun createCameraCaptureUri(): Pair<Uri, File> {
        val tempFile = File(cameraCacheDir, "capture_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            tempFile
        )
        return uri to tempFile
    }

    fun cleanupCameraCache() {
        runCatching {
            cameraCacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    suspend fun importAndCropSquare(sourceUri: Uri, targetSizePx: Int = 1024): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val exifMatrix = readExifTransformMatrix(sourceUri)
                val decoded = decodeSampledBitmap(sourceUri, targetSizePx)
                    ?: error("无法读取所选图片，请重新选择")
                val oriented = if (!exifMatrix.isIdentity) {
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, exifMatrix, true)
                        .also { if (it !== decoded) decoded.recycle() }
                } else {
                    decoded
                }

                val side = min(oriented.width, oriented.height)
                val xOffset = (oriented.width - side) / 2
                val yOffset = (oriented.height - side) / 2
                val cropped = Bitmap.createBitmap(oriented, xOffset, yOffset, side, side)
                if (cropped !== oriented) oriented.recycle()

                val scaled = if (side > targetSizePx) {
                    Bitmap.createScaledBitmap(cropped, targetSizePx, targetSizePx, true)
                        .also { if (it !== cropped) cropped.recycle() }
                } else {
                    cropped
                }

                val outFile = File(avatarDir, "avatar_${UUID.randomUUID()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                }
                scaled.recycle()
                outFile.absolutePath
            }
        }

    /**
     * Saves an in-memory Bitmap (e.g., imported WeChat shortcut avatar) as a lossless square PNG
     * in private storage with anti-aliased high-quality filtering and opaque white compositing
     * (prevents both transparent-corner blackening and JPEG compression blur on smaller icons).
     */
    suspend fun saveBitmapAsAvatar(source: Bitmap, targetSizePx: Int = 1024): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val side = min(source.width, source.height).coerceAtLeast(1)
                val xOffset = (source.width - side) / 2
                val yOffset = (source.height - side) / 2
                val outSize = min(side, targetSizePx)
                val outFile = File(avatarDir, "avatar_${UUID.randomUUID()}.png")
                var cropped: Bitmap? = null
                var opaque: Bitmap? = null
                try {
                    cropped = Bitmap.createBitmap(source, xOffset, yOffset, side, side)
                    opaque = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(opaque)
                    canvas.drawColor(Color.WHITE)
                    val dstRect = android.graphics.Rect(0, 0, outSize, outSize)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                    canvas.drawBitmap(cropped, null, dstRect, paint)

                    FileOutputStream(outFile).use { fos ->
                        val ok = opaque.compress(Bitmap.CompressFormat.PNG, 100, fos)
                        if (!ok) error("头像保存失败")
                    }
                    outFile.absolutePath
                } catch (ex: Throwable) {
                    runCatching { if (outFile.exists()) outFile.delete() }
                    throw ex
                } finally {
                    if (cropped != null && cropped !== source && !cropped.isRecycled) cropped.recycle()
                    if (opaque != null && !opaque.isRecycled) opaque.recycle()
                }
            }
        }

    fun deleteAvatarIfOwned(path: String?) {
        if (path.isNullOrBlank()) return
        val file = File(path)
        val canonicalDir = runCatching { avatarDir.canonicalPath }.getOrNull() ?: return
        val canonicalFile = runCatching { file.canonicalPath }.getOrNull() ?: return
        if (canonicalFile.startsWith(canonicalDir) && file.exists()) {
            file.delete()
        }
    }

    fun deleteAllOwnedAvatars() {
        runCatching {
            avatarDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun readExifTransformMatrix(uri: Uri): Matrix {
        val matrix = Matrix()
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (
                    exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                    ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                    ExifInterface.ORIENTATION_TRANSPOSE -> {
                        matrix.postRotate(90f)
                        matrix.postScale(-1f, 1f)
                    }
                    ExifInterface.ORIENTATION_TRANSVERSE -> {
                        matrix.postRotate(270f)
                        matrix.postScale(-1f, 1f)
                    }
                }
            }
        }
        return matrix
    }

    private fun decodeSampledBitmap(uri: Uri, reqSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var inSampleSize = 1
        val minDim = min(bounds.outWidth, bounds.outHeight)
        while (minDim / (inSampleSize * 2) >= reqSize) {
            inSampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOptions)
        }
    }
}
