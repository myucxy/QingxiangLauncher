package com.qingxiang.launcher.core.wechat

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class CapturedScreenFrame(
    val frame: RgbFrame,
    val subsample: Int,
    val fullWidth: Int,
    val fullHeight: Int
)

/**
 * Android 11+ bridge for [WeChatVisualCallLocator]:
 * - Captures screenshots strictly via official [AccessibilityService.takeScreenshot] API (zero disk I/O)
 * - Immediately closes HardwareBuffer and recycles Bitmaps in `finally`
 * - Renders Chinese label templates using the device's own system CJK typeface for high-precision NCC matching
 */
object WeChatVisualCallAndroidHelper {

    @Volatile
    private var cachedTemplateKey: String = ""
    @Volatile
    private var cachedTemplates: WeChatVisualTemplates? = null

    fun getOrBuildTemplates(context: Context): WeChatVisualTemplates {
        val dm = context.resources.displayMetrics
        val fontScale = context.resources.configuration.fontScale
        val key = "${dm.density}:$fontScale:${Build.FINGERPRINT}"
        val existing = cachedTemplates
        if (existing != null && cachedTemplateKey == key) return existing

        val textSizePx = (36f * (dm.density / 2.75f).coerceIn(0.75f, 1.5f)).coerceIn(24f, 54f)
        val videoPatch = renderTextTemplate("视频通话", textSizePx)
        val voicePatch = renderTextTemplate("语音通话", textSizePx)
        val panelDistractors = listOf("语音通话", "语音输入", "我的收藏", "群收款", "位置", "相册", "拍摄", "红包", "转账", "文件")
            .mapNotNull { renderTextTemplateOrNull(it, textSizePx) }
        val sheetDistractors = listOf("取消", "发送给朋友")
            .mapNotNull { renderTextTemplateOrNull(it, textSizePx) }

        val built = WeChatVisualTemplates(
            videoCall = videoPatch,
            voiceCall = voicePatch,
            panelDistractors = panelDistractors,
            sheetDistractors = sheetDistractors
        )
        cachedTemplateKey = key
        cachedTemplates = built
        return built
    }

    fun getAppWindowBottomPx(context: Context, fullScreenHeight: Int): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = context.getSystemService(WindowManager::class.java)
            if (wm != null) {
                val metrics = wm.currentWindowMetrics
                val navBottom = metrics.windowInsets
                    .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
                    .bottom
                val boundsHeight = metrics.bounds.height().takeIf { it > 0 } ?: fullScreenHeight
                return (boundsHeight - navBottom).coerceIn(fullScreenHeight / 2, fullScreenHeight)
            }
        }
        return fullScreenHeight
    }

    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun captureScreenFrame(
        service: AccessibilityService,
        timeoutMs: Long = 1_500L
    ): CapturedScreenFrame? {
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                try {
                    service.takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        Dispatchers.Default.asExecutor(),
                        object : AccessibilityService.TakeScreenshotCallback {
                            override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                                val result = runCatching {
                                    convertScreenshotToFrame(screenshot)
                                }.getOrNull()
                                if (cont.isActive) cont.resume(result)
                            }

                            override fun onFailure(errorCode: Int) {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun convertScreenshotToFrame(
        screenshot: AccessibilityService.ScreenshotResult
    ): CapturedScreenFrame? {
        val hwBuffer = screenshot.hardwareBuffer
        var hwBitmap: Bitmap? = null
        var swBitmap: Bitmap? = null
        try {
            hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace) ?: return null
            val fullW = hwBitmap.width
            val fullH = hwBitmap.height
            if (fullW <= 0 || fullH <= 0) return null

            val subsample = if (fullW >= 900) 2 else 1
            swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null

            val outW = fullW / subsample
            val outH = fullH / subsample
            val luma = ByteArray(outW * outH)
            val greenExcess = ByteArray(outW * outH)
            val rowPixels = IntArray(fullW)

            for (oy in 0 until outH) {
                swBitmap.getPixels(rowPixels, 0, fullW, 0, oy * subsample, fullW, 1)
                val dstRow = oy * outW
                for (ox in 0 until outW) {
                    val argb = rowPixels[ox * subsample]
                    val r = (argb ushr 16) and 0xFF
                    val g = (argb ushr 8) and 0xFF
                    val b = argb and 0xFF
                    luma[dstRow + ox] = ((77 * r + 150 * g + 29 * b) ushr 8).toByte()
                    val ge = max(0, min(g - r, g - b)).coerceAtMost(255)
                    greenExcess[dstRow + ox] = ge.toByte()
                }
            }
            return CapturedScreenFrame(
                frame = RgbFrame(outW, outH, luma, greenExcess),
                subsample = subsample,
                fullWidth = fullW,
                fullHeight = fullH
            )
        } finally {
            runCatching { swBitmap?.recycle() }
            runCatching { hwBitmap?.recycle() }
            runCatching { hwBuffer.close() }
        }
    }

    private fun renderTextTemplate(text: String, textSizePx: Float): GrayPatch {
        return renderTextTemplateOrNull(text, textSizePx)
            ?: GrayPatch(
                WeChatVisualCallLocator.PATCH_WIDTH,
                WeChatVisualCallLocator.PATCH_HEIGHT,
                FloatArray(WeChatVisualCallLocator.PATCH_WIDTH * WeChatVisualCallLocator.PATCH_HEIGHT)
            )
    }

    private fun renderTextTemplateOrNull(text: String, textSizePx: Float): GrayPatch? {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = textSizePx
            typeface = Typeface.DEFAULT
        }
        val fm = paint.fontMetrics
        val textW = ceil(paint.measureText(text).toDouble()).toInt().coerceAtLeast(8)
        val textH = ceil((fm.descent - fm.ascent).toDouble()).toInt().coerceAtLeast(8)
        val pad = 6
        val bmpW = textW + pad * 2
        val bmpH = textH + pad * 2

        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.BLACK)
            canvas.drawText(text, pad.toFloat(), pad - fm.ascent, paint)

            val pixels = IntArray(bmpW * bmpH)
            bmp.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
            val ink = FloatArray(bmpW * bmpH) { idx -> (pixels[idx] and 0xFF).toFloat() }
            WeChatVisualCallLocator.normalizeInkBufferToPatch(ink, bmpW, bmpH)
        } finally {
            bmp.recycle()
        }
    }
}
