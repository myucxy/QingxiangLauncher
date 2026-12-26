package com.qingxiang.launcher.core.wechat

import com.qingxiang.launcher.data.db.CallActionType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Compact grayscale + green-dominance frame representation for fast, zero-dependency
 * on-device WeChat UI detection. Pure Kotlin so all detection logic is JVM unit-testable.
 */
class RgbFrame(
    val width: Int,
    val height: Int,
    val luma: ByteArray,
    val greenExcess: ByteArray
) {
    init {
        require(width > 0 && height > 0) { "Invalid frame dimensions: ${width}x$height" }
        require(luma.size == width * height) { "luma size mismatch" }
        require(greenExcess.size == width * height) { "greenExcess size mismatch" }
    }

    fun lumaAt(x: Int, y: Int): Int = luma[y * width + x].toInt() and 0xFF

    fun greenExcessAt(x: Int, y: Int): Int = greenExcess[y * width + x].toInt() and 0xFF
}

/**
 * Normalized [0f, 1f] foreground ink map used for resolution/theme-invariant NCC matching.
 */
class GrayPatch(
    val width: Int,
    val height: Int,
    val values: FloatArray
) {
    init {
        require(values.size == width * height) { "GrayPatch size mismatch" }
    }
}

data class WeChatVisualTemplates(
    val videoCall: GrayPatch,
    val voiceCall: GrayPatch,
    val panelDistractors: List<GrayPatch> = emptyList(),
    val sheetDistractors: List<GrayPatch> = emptyList()
)

enum class VisualLocateStatus {
    FOUND,
    DRAFT_SEND_BUTTON_PRESENT,
    NOT_CHAT_SCREEN,
    PANEL_NOT_OPENED,
    VIDEO_ENTRY_NOT_FOUND,
    BOTTOM_SHEET_NOT_OPENED,
    OPTION_NOT_FOUND
}

data class VisualLocateResult(
    val status: VisualLocateStatus,
    val x: Float = 0f,
    val y: Float = 0f,
    val score: Float = 0f,
    val debugNote: String = ""
)

/**
 * Pure on-device visual locator for WeChat 8.0.52+ / 8.0.79+ where WeChat strips its
 * AccessibilityNodeInfo tree to an empty shell for third-party accessibility services.
 *
 * Works ONLY after a verified pinned shortcut opens the target contact's ChattingUI,
 * performing strict structural & same-device system-font template checks at every step
 * so wrong screens, unsent drafts ("发送"), group chats, or self-chats never get mis-tapped.
 */
object WeChatVisualCallLocator {

    const val PATCH_WIDTH = 64
    const val PATCH_HEIGHT = 16

    private data class Band(val top: Int, val bottom: Int) {
        val height: Int get() = bottom - top + 1
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    private data class Span(val left: Int, val right: Int) {
        val width: Int get() = right - left + 1
    }

    /**
     * Step 1: Verify the screen is WeChat's ChattingUI (not the 4-tab main screen, not a call,
     * not showing a green "发送" draft button) and locate the bottom-right "+" button center.
     */
    fun findChatPlusButton(
        frame: RgbFrame,
        appBottomPx: Int,
        density: Float
    ): VisualLocateResult {
        val w = frame.width
        val h = frame.height
        val appBottom = appBottomPx.coerceIn((80f * density).toInt().coerceAtMost(h), h)
        val d = density.coerceAtLeast(0.5f)

        // Guard 1: Reject WeChat 4-tab Home screen where the left "微信" tab icon is bright green
        val tabLeft = (w * 0.05f).toInt().coerceIn(0, w - 1)
        val tabRight = (w * 0.20f).toInt().coerceIn(tabLeft + 1, w)
        val tabTop = (appBottom - 64f * d).toInt().coerceIn(0, appBottom - 1)
        val tabBottom = (appBottom - 4f * d).toInt().coerceIn(tabTop + 1, appBottom)
        val leftTabGreenRatio = computeGreenRatio(frame, tabLeft, tabTop, tabRight, tabBottom, threshold = 32)
        if (leftTabGreenRatio > 0.035f) {
            return VisualLocateResult(
                status = VisualLocateStatus.NOT_CHAT_SCREEN,
                debugNote = "left_green_tab=$leftTabGreenRatio"
            )
        }

        // Sample footer background from clean narrow side margins near bottom of footer
        val footerBg = sampleSideMarginMedianLuma(
            frame = frame,
            top = (appBottom - 54f * d).toInt().coerceIn(0, appBottom - 1),
            bottom = (appBottom - 8f * d).toInt().coerceIn(1, appBottom),
            marginPx = max(2, (3f * d).toInt())
        )

        // Guard 2: Verify middle input box (works for both text EditText and "按住 说话" voice bar)
        val inputLeft = (w * 0.20f).toInt().coerceIn(0, w - 1)
        val inputRight = (w * 0.68f).toInt().coerceIn(inputLeft + 1, w)
        val inputTop = (appBottom - 56f * d).toInt().coerceIn(0, appBottom - 1)
        val inputBottom = (appBottom - 16f * d).toInt().coerceIn(inputTop + 1, appBottom)
        val inputUniformity = computeUniformityRatio(frame, inputLeft, inputTop, inputRight, inputBottom, tolerance = 22)
        if (inputUniformity < 0.62f) {
            return VisualLocateResult(
                status = VisualLocateStatus.NOT_CHAT_SCREEN,
                debugNote = "input_uniformity=$inputUniformity"
            )
        }

        // Plus button ROI at bottom-right of footer
        val roiLeft = (w * 0.875f).toInt().coerceIn(0, w - 1)
        val roiRight = (w * 0.992f).toInt().coerceIn(roiLeft + 1, w)
        val roiTop = (appBottom - 66f * d).toInt().coerceIn(0, appBottom - 1)
        val roiBottom = (appBottom - 6f * d).toInt().coerceIn(roiTop + 1, appBottom)

        // Guard 3: Never tap if draft text turned "+" into a green "发送" button!
        val sendGreenRatio = computeGreenRatio(frame, roiLeft, roiTop, roiRight, roiBottom, threshold = 28)
        if (sendGreenRatio > 0.10f) {
            return VisualLocateResult(
                status = VisualLocateStatus.DRAFT_SEND_BUTTON_PRESENT,
                debugNote = "send_green_ratio=$sendGreenRatio"
            )
        }

        // Locate "+" circular icon centroid (skip top 4dp to avoid footer top hairline border)
        val iconTop = (roiTop + 4f * d).toInt().coerceAtMost(roiBottom - 1)
        val roiW = roiRight - roiLeft
        val roiH = roiBottom - iconTop
        val totalPixels = (roiW * roiH).coerceAtLeast(1)

        var threshold = 28
        var bestMetrics = collectInkCentroid(frame, roiLeft, iconTop, roiRight, roiBottom, footerBg, threshold)
        if (bestMetrics.count < (totalPixels * 0.025f).toInt()) {
            threshold = 20
            bestMetrics = collectInkCentroid(frame, roiLeft, iconTop, roiRight, roiBottom, footerBg, threshold)
        }

        val inkRatio = bestMetrics.count.toFloat() / totalPixels.toFloat()
        if (bestMetrics.count == 0 || inkRatio < 0.02f || inkRatio > 0.62f) {
            return VisualLocateResult(
                status = VisualLocateStatus.NOT_CHAT_SCREEN,
                debugNote = "plus_ink_ratio=$inkRatio bg=$footerBg thr=$threshold"
            )
        }

        val boxW = (bestMetrics.maxX - bestMetrics.minX + 1).toFloat()
        val boxH = (bestMetrics.maxY - bestMetrics.minY + 1).toFloat()
        val aspect = boxW / boxH.coerceAtLeast(1f)
        val minIconPx = 12f * d
        val maxIconPx = 50f * d
        if (boxW < minIconPx || boxH < minIconPx || boxW > maxIconPx || boxH > maxIconPx || aspect !in 0.55f..1.75f) {
            return VisualLocateResult(
                status = VisualLocateStatus.NOT_CHAT_SCREEN,
                debugNote = "plus_box=${boxW.toInt()}x${boxH.toInt()} aspect=$aspect"
            )
        }

        return VisualLocateResult(
            status = VisualLocateStatus.FOUND,
            x = bestMetrics.centroidX,
            y = bestMetrics.centroidY,
            score = 1f,
            debugNote = "plus=(${bestMetrics.centroidX.toInt()},${bestMetrics.centroidY.toInt()}) box=${boxW.toInt()}x${boxH.toInt()} bg=$footerBg"
        )
    }

    /**
     * Step 2: Verify WeChat AppPanel opened after tapping "+", then find the "视频通话" label
     * using same-device system-font NCC template matching and return the icon tile center above it.
     */
    fun findAppPanelVideoCall(
        before: RgbFrame,
        after: RgbFrame,
        templates: WeChatVisualTemplates,
        appBottomPx: Int,
        density: Float
    ): VisualLocateResult {
        if (before.width != after.width || before.height != after.height) {
            return VisualLocateResult(VisualLocateStatus.PANEL_NOT_OPENED, debugNote = "size_mismatch")
        }
        val w = after.width
        val h = after.height
        val d = density.coerceAtLeast(0.5f)
        val appBottom = appBottomPx.coerceIn((160f * d).toInt().coerceAtMost(h), h)

        val changeTop = (appBottom - 260f * d).toInt().coerceIn(0, appBottom - 1)
        val changeBottom = (appBottom - 10f * d).toInt().coerceIn(changeTop + 1, appBottom)
        val changedRatio = computeChangedPixelRatio(before, after, 0, changeTop, w, changeBottom, diffThreshold = 10)
        if (changedRatio < 0.10f) {
            return VisualLocateResult(
                status = VisualLocateStatus.PANEL_NOT_OPENED,
                debugNote = "panel_change_ratio=$changedRatio"
            )
        }

        val panelTop = (appBottom - 390f * d).toInt().coerceIn(h / 3, appBottom - 1)
        val panelBottom = (appBottom - 8f * d).toInt().coerceIn(panelTop + 1, appBottom)
        val panelBg = sampleSideMarginMedianLuma(
            frame = after,
            top = (appBottom - 220f * d).toInt().coerceIn(panelTop, panelBottom - 1),
            bottom = (appBottom - 24f * d).toInt().coerceIn(panelTop + 1, panelBottom),
            marginPx = max(3, (5f * d).toInt())
        )

        val scanLeft = (w * 0.03f).toInt().coerceIn(0, w - 1)
        val scanRight = (w * 0.97f).toInt().coerceIn(scanLeft + 1, w)
        val minRowInk = max(4, (w * 0.010f).toInt())
        val bands = findHorizontalInkBands(
            frame = after,
            left = scanLeft,
            right = scanRight,
            top = panelTop,
            bottom = panelBottom,
            bgLuma = panelBg,
            inkThreshold = 26,
            minRowInkCount = minRowInk,
            maxVerticalGap = max(1, (2f * d).toInt())
        )

        val minLabelH = max(5, (6.5f * d).toInt())
        val maxLabelH = (28f * d).toInt()
        val maxCharGap = max(2, (7.5f * d).toInt())

        var bestScore = Float.NEGATIVE_INFINITY
        var bestMargin = Float.NEGATIVE_INFINITY
        var bestTapX = 0f
        var bestTapY = 0f
        var bestDebug = "bands=${bands.size} bg=$panelBg"

        for (band in bands) {
            if (band.height !in minLabelH..maxLabelH) continue
            val spans = findHorizontalSpans(
                frame = after,
                left = scanLeft,
                right = scanRight,
                top = band.top,
                bottom = band.bottom,
                bgLuma = panelBg,
                inkThreshold = 26,
                maxGap = maxCharGap
            )
            for (span in spans) {
                val tight = tightenInkBox(after, span.left, band.top, span.right, band.bottom, panelBg, 24)
                    ?: continue
                val cw = tight[2] - tight[0] + 1
                val ch = tight[3] - tight[1] + 1
                if (ch < minLabelH || ch > maxLabelH) continue
                val aspect = cw.toFloat() / ch.toFloat()
                // "视频通话" is 4 CJK characters -> aspect ratio typically 3.4..4.6 (allow generous 2.3..6.2)
                if (aspect !in 2.3f..6.2f) continue

                val patch = extractNormalizedPatch(
                    frame = after,
                    left = tight[0],
                    top = tight[1],
                    right = tight[2],
                    bottom = tight[3],
                    bgLuma = panelBg
                ) ?: continue

                val score = computeNcc(patch, templates.videoCall)
                val distractorMax = templates.panelDistractors.maxOfOrNull { computeNcc(patch, it) } ?: 0f
                val margin = score - distractorMax
                if (score > bestScore) {
                    bestScore = score
                    bestMargin = margin
                    bestTapX = (tight[0] + tight[2]) * 0.5f
                    bestTapY = (tight[1] - 24f * d).coerceAtLeast(panelTop.toFloat() + 14f * d)
                    bestDebug = "score=${"%.3f".format(score)} distr=${"%.3f".format(distractorMax)} box=${cw}x$ch@(${tight[0]},${tight[1]}) bg=$panelBg"
                }
            }
        }

        if (bestScore >= 0.44f && bestMargin >= 0.05f) {
            return VisualLocateResult(
                status = VisualLocateStatus.FOUND,
                x = bestTapX,
                y = bestTapY,
                score = bestScore,
                debugNote = bestDebug
            )
        }

        return VisualLocateResult(
            status = VisualLocateStatus.VIDEO_ENTRY_NOT_FOUND,
            score = bestScore.coerceAtLeast(0f),
            debugNote = bestDebug
        )
    }

    /**
     * Step 3: Verify WeChat Bottom Action Sheet popped up ("视频通话" / "语音通话" / "取消")
     * and locate the exact row for the requested [actionType].
     */
    fun findBottomSheetCallOption(
        before: RgbFrame,
        after: RgbFrame,
        actionType: CallActionType,
        templates: WeChatVisualTemplates,
        appBottomPx: Int,
        density: Float
    ): VisualLocateResult {
        if (before.width != after.width || before.height != after.height) {
            return VisualLocateResult(VisualLocateStatus.BOTTOM_SHEET_NOT_OPENED, debugNote = "size_mismatch")
        }
        val w = after.width
        val h = after.height
        val d = density.coerceAtLeast(0.5f)
        val appBottom = appBottomPx.coerceIn((160f * d).toInt().coerceAtMost(h), h)

        val topY0 = (h * 0.12f).toInt().coerceIn(0, h - 1)
        val topY1 = (h * 0.42f).toInt().coerceIn(topY0 + 1, h)
        val beforeTopMean = computeMeanLuma(before, 0, topY0, w, topY1)
        val afterTopMean = computeMeanLuma(after, 0, topY0, w, topY1)
        val topDarkened = (beforeTopMean - afterTopMean) >= 14f

        val sheetCheckTop = (appBottom - 200f * d).toInt().coerceIn(0, appBottom - 1)
        val sheetCheckBottom = (appBottom - 8f * d).toInt().coerceIn(sheetCheckTop + 1, appBottom)
        val bottomChanged = computeChangedPixelRatio(
            before, after, 0, sheetCheckTop, w, sheetCheckBottom, diffThreshold = 10
        ) >= 0.10f

        if (!topDarkened && !bottomChanged) {
            return VisualLocateResult(
                status = VisualLocateStatus.BOTTOM_SHEET_NOT_OPENED,
                debugNote = "topDelta=${beforeTopMean - afterTopMean}"
            )
        }

        val scanTop = (appBottom - 300f * d).toInt().coerceIn(h / 2, appBottom - 1)
        val scanBottom = (appBottom - 6f * d).toInt().coerceIn(scanTop + 1, appBottom)

        // Sample sheet background from inside the sheet's left/right safe margins
        val marginStart = (14f * d).toInt().coerceIn(2, w / 6)
        val marginWidth = max(4, (14f * d).toInt())
        val sheetBg = sampleInsetMarginMedianLuma(
            frame = after,
            top = (appBottom - 165f * d).toInt().coerceIn(scanTop, scanBottom - 1),
            bottom = (appBottom - 20f * d).toInt().coerceIn(scanTop + 1, scanBottom),
            insetLeft = marginStart,
            bandWidth = marginWidth
        )

        val centerLeft = (w * 0.18f).toInt().coerceIn(0, w - 1)
        val centerRight = (w * 0.82f).toInt().coerceIn(centerLeft + 1, w)
        val bands = findHorizontalInkBands(
            frame = after,
            left = centerLeft,
            right = centerRight,
            top = scanTop,
            bottom = scanBottom,
            bgLuma = sheetBg,
            inkThreshold = 26,
            minRowInkCount = max(4, (w * 0.008f).toInt()),
            maxVerticalGap = max(1, (2.5f * d).toInt())
        )

        val minRowH = max(6, (8f * d).toInt())
        val maxRowH = (38f * d).toInt()
        val fineGap = max(1, (3.2f * d).toInt())
        val textMergeGap = max(3, (8.5f * d).toInt())

        data class ScoredRow(
            val band: Band,
            val videoScore: Float,
            val voiceScore: Float,
            val distractorScore: Float
        )

        val scoredRows = mutableListOf<ScoredRow>()
        for (band in bands) {
            if (band.height !in minRowH..maxRowH) continue
            val candidateSpans = buildSheetTextCandidateSpans(
                frame = after,
                left = centerLeft,
                right = centerRight,
                top = band.top,
                bottom = band.bottom,
                bgLuma = sheetBg,
                fineGap = fineGap,
                textMergeGap = textMergeGap
            )

            var rowBestVideo = Float.NEGATIVE_INFINITY
            var rowBestVoice = Float.NEGATIVE_INFINITY
            var rowBestDistractor = 0f

            for (span in candidateSpans) {
                val tight = tightenInkBox(after, span.left, band.top, span.right, band.bottom, sheetBg, 24)
                    ?: continue
                val cw = tight[2] - tight[0] + 1
                val ch = tight[3] - tight[1] + 1
                if (ch < minRowH || ch > maxRowH) continue
                val aspect = cw.toFloat() / ch.toFloat()
                if (aspect !in 2.0f..6.5f) continue

                val patch = extractNormalizedPatch(
                    frame = after,
                    left = tight[0],
                    top = tight[1],
                    right = tight[2],
                    bottom = tight[3],
                    bgLuma = sheetBg
                ) ?: continue

                val vScore = computeNcc(patch, templates.videoCall)
                val aScore = computeNcc(patch, templates.voiceCall)
                val dScore = templates.sheetDistractors.maxOfOrNull { computeNcc(patch, it) } ?: 0f
                if (vScore > rowBestVideo) rowBestVideo = vScore
                if (aScore > rowBestVoice) rowBestVoice = aScore
                if (dScore > rowBestDistractor) rowBestDistractor = dScore
            }

            if (rowBestVideo > Float.NEGATIVE_INFINITY || rowBestVoice > Float.NEGATIVE_INFINITY) {
                scoredRows.add(
                    ScoredRow(
                        band = band,
                        videoScore = rowBestVideo.coerceAtLeast(0f),
                        voiceScore = rowBestVoice.coerceAtLeast(0f),
                        distractorScore = rowBestDistractor
                    )
                )
            }
        }

        val bestVideoRow = scoredRows.maxByOrNull { it.videoScore }
        val bestVoiceRow = scoredRows.maxByOrNull { it.voiceScore }

        val targetRow = if (actionType == CallActionType.WECHAT_VIDEO) bestVideoRow else bestVoiceRow
        if (targetRow == null) {
            return VisualLocateResult(
                status = VisualLocateStatus.OPTION_NOT_FOUND,
                debugNote = "rows=0 bands=${bands.size} bg=$sheetBg"
            )
        }

        val targetScore = if (actionType == CallActionType.WECHAT_VIDEO) targetRow.videoScore else targetRow.voiceScore
        val opposingScore = if (actionType == CallActionType.WECHAT_VIDEO) targetRow.voiceScore else targetRow.videoScore
        val otherBestRow = if (actionType == CallActionType.WECHAT_VIDEO) bestVoiceRow else bestVideoRow

        // Structural sanity check: when both rows are distinctly visible, "视频通话" is ALWAYS above "语音通话"
        val orderValid = if (
            otherBestRow != null &&
            otherBestRow.band != targetRow.band &&
            (if (actionType == CallActionType.WECHAT_VIDEO) otherBestRow.voiceScore else otherBestRow.videoScore) >= 0.42f
        ) {
            if (actionType == CallActionType.WECHAT_VIDEO) {
                targetRow.band.centerY < otherBestRow.band.centerY
            } else {
                targetRow.band.centerY > otherBestRow.band.centerY
            }
        } else {
            true
        }

        if (targetScore >= 0.42f &&
            targetScore >= opposingScore + 0.025f &&
            targetScore >= targetRow.distractorScore + 0.05f &&
            orderValid
        ) {
            return VisualLocateResult(
                status = VisualLocateStatus.FOUND,
                x = w * 0.5f,
                y = targetRow.band.centerY,
                score = targetScore,
                debugNote = "action=${actionType.name} score=${"%.3f".format(targetScore)} opp=${"%.3f".format(opposingScore)} y=${targetRow.band.centerY.toInt()} bg=$sheetBg"
            )
        }

        return VisualLocateResult(
            status = VisualLocateStatus.OPTION_NOT_FOUND,
            score = targetScore,
            debugNote = "action=${actionType.name} score=${"%.3f".format(targetScore)} opp=${"%.3f".format(opposingScore)} order=$orderValid bg=$sheetBg"
        )
    }

    /**
     * Converts a raw ink intensity buffer (0..255, higher = stronger stroke) into a tight-cropped
     * normalized [PATCH_WIDTH]x[PATCH_HEIGHT] [GrayPatch]. Shared by both runtime screenshot
     * crops and Android Paint template generation so both undergo identical normalization.
     */
    fun normalizeInkBufferToPatch(
        buffer: FloatArray,
        srcWidth: Int,
        srcHeight: Int
    ): GrayPatch? {
        if (srcWidth <= 0 || srcHeight <= 0 || buffer.size != srcWidth * srcHeight) return null
        var maxInk = 0f
        for (v in buffer) {
            if (v > maxInk) maxInk = v
        }
        if (maxInk < 16f) return null

        val cutoff = max(12f, maxInk * 0.18f)
        var minX = srcWidth
        var minY = srcHeight
        var maxX = -1
        var maxY = -1
        for (y in 0 until srcHeight) {
            val rowOff = y * srcWidth
            for (x in 0 until srcWidth) {
                if (buffer[rowOff + x] >= cutoff) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX <= minX || maxY <= minY) return null

        val cropW = maxX - minX + 1
        val cropH = maxY - minY + 1
        val out = FloatArray(PATCH_WIDTH * PATCH_HEIGHT)
        val invMax = 1f / maxInk

        for (dy in 0 until PATCH_HEIGHT) {
            val sy = minY + (dy + 0.5f) * cropH / PATCH_HEIGHT - 0.5f
            val y0 = sy.toInt().coerceIn(minY, maxY)
            val y1 = (y0 + 1).coerceAtMost(maxY)
            val fy = (sy - y0).coerceIn(0f, 1f)
            val row0 = y0 * srcWidth
            val row1 = y1 * srcWidth
            val dstRow = dy * PATCH_WIDTH
            for (dx in 0 until PATCH_WIDTH) {
                val sx = minX + (dx + 0.5f) * cropW / PATCH_WIDTH - 0.5f
                val x0 = sx.toInt().coerceIn(minX, maxX)
                val x1 = (x0 + 1).coerceAtMost(maxX)
                val fx = (sx - x0).coerceIn(0f, 1f)

                val v00 = buffer[row0 + x0]
                val v10 = buffer[row0 + x1]
                val v01 = buffer[row1 + x0]
                val v11 = buffer[row1 + x1]
                val topVal = v00 + (v10 - v00) * fx
                val botVal = v01 + (v11 - v01) * fx
                out[dstRow + dx] = ((topVal + (botVal - topVal) * fy) * invMax).coerceIn(0f, 1f)
            }
        }
        return GrayPatch(PATCH_WIDTH, PATCH_HEIGHT, out)
    }

    fun computeNcc(a: GrayPatch, b: GrayPatch): Float {
        val av = a.values
        val bv = b.values
        val n = min(av.size, bv.size)
        if (n == 0) return 0f

        var meanA = 0.0
        var meanB = 0.0
        for (i in 0 until n) {
            meanA += av[i]
            meanB += bv[i]
        }
        meanA /= n
        meanB /= n

        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        for (i in 0 until n) {
            val da = av[i] - meanA
            val db = bv[i] - meanB
            num += da * db
            denA += da * da
            denB += db * db
        }
        val denom = sqrt(denA * denB)
        if (denom < 1e-6) return 0f
        return (num / denom).toFloat()
    }

    /**
     * Handles both plain text rows ("视频通话") and icon-prefixed rows ("[camera] 视频通话")
     * by evaluating both the merged span and the text span after stripping any leading square icon.
     */
    private fun buildSheetTextCandidateSpans(
        frame: RgbFrame,
        left: Int,
        right: Int,
        top: Int,
        bottom: Int,
        bgLuma: Int,
        fineGap: Int,
        textMergeGap: Int
    ): List<Span> {
        val results = mutableListOf<Span>()
        val merged = findHorizontalSpans(frame, left, right, top, bottom, bgLuma, 26, textMergeGap)
        results.addAll(merged)

        val fine = findHorizontalSpans(frame, left, right, top, bottom, bgLuma, 26, fineGap)
        if (fine.size >= 2) {
            val bandH = (bottom - top + 1).coerceAtLeast(1).toFloat()
            val first = fine.first()
            // If first segment looks like a leading camera/phone icon (roughly square),
            // add the combined span of everything to the right of that icon.
            if (first.width.toFloat() / bandH <= 1.65f) {
                val withoutIcon = Span(fine[1].left, fine.last().right)
                if (results.none { it.left == withoutIcon.left && it.right == withoutIcon.right }) {
                    results.add(withoutIcon)
                }
            }
            for (seg in fine) {
                if (results.none { it.left == seg.left && it.right == seg.right }) {
                    results.add(seg)
                }
            }
        }
        return results
    }

    private fun extractNormalizedPatch(
        frame: RgbFrame,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        bgLuma: Int
    ): GrayPatch? {
        val cw = right - left + 1
        val ch = bottom - top + 1
        if (cw <= 1 || ch <= 1) return null
        val buf = FloatArray(cw * ch)
        for (y in 0 until ch) {
            val srcRow = (top + y) * frame.width + left
            val dstRow = y * cw
            for (x in 0 until cw) {
                val luma = frame.luma[srcRow + x].toInt() and 0xFF
                buf[dstRow + x] = abs(luma - bgLuma).toFloat()
            }
        }
        return normalizeInkBufferToPatch(buf, cw, ch)
    }

    private fun tightenInkBox(
        frame: RgbFrame,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        bgLuma: Int,
        threshold: Int
    ): IntArray? {
        var minX = right + 1
        var minY = bottom + 1
        var maxX = left - 1
        var maxY = top - 1
        for (y in top..bottom) {
            val rowOff = y * frame.width
            for (x in left..right) {
                val v = frame.luma[rowOff + x].toInt() and 0xFF
                if (abs(v - bgLuma) >= threshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (maxX > minX && maxY > minY) intArrayOf(minX, minY, maxX, maxY) else null
    }

    private fun findHorizontalInkBands(
        frame: RgbFrame,
        left: Int,
        right: Int,
        top: Int,
        bottom: Int,
        bgLuma: Int,
        inkThreshold: Int,
        minRowInkCount: Int,
        maxVerticalGap: Int
    ): List<Band> {
        val bands = mutableListOf<Band>()
        var bandStart = -1
        var lastActiveY = -1

        for (y in top until bottom) {
            val rowOff = y * frame.width
            var count = 0
            for (x in left until right) {
                val v = frame.luma[rowOff + x].toInt() and 0xFF
                if (abs(v - bgLuma) >= inkThreshold) {
                    count++
                }
            }
            if (count >= minRowInkCount) {
                if (bandStart < 0) bandStart = y
                lastActiveY = y
            } else if (bandStart >= 0 && y - lastActiveY > maxVerticalGap) {
                bands.add(Band(bandStart, lastActiveY))
                bandStart = -1
            }
        }
        if (bandStart >= 0 && lastActiveY >= bandStart) {
            bands.add(Band(bandStart, lastActiveY))
        }
        return bands
    }

    private fun findHorizontalSpans(
        frame: RgbFrame,
        left: Int,
        right: Int,
        top: Int,
        bottom: Int,
        bgLuma: Int,
        inkThreshold: Int,
        maxGap: Int
    ): List<Span> {
        val spans = mutableListOf<Span>()
        var spanStart = -1
        var lastActiveX = -1

        for (x in left until right) {
            var hasInk = false
            for (y in top..bottom) {
                val v = frame.luma[y * frame.width + x].toInt() and 0xFF
                if (abs(v - bgLuma) >= inkThreshold) {
                    hasInk = true
                    break
                }
            }
            if (hasInk) {
                if (spanStart < 0) spanStart = x
                lastActiveX = x
            } else if (spanStart >= 0 && x - lastActiveX > maxGap) {
                spans.add(Span(spanStart, lastActiveX))
                spanStart = -1
            }
        }
        if (spanStart >= 0 && lastActiveX >= spanStart) {
            spans.add(Span(spanStart, lastActiveX))
        }
        return spans
    }

    private data class InkCentroid(
        val count: Int,
        val centroidX: Float,
        val centroidY: Float,
        val minX: Int,
        val minY: Int,
        val maxX: Int,
        val maxY: Int
    )

    private fun collectInkCentroid(
        frame: RgbFrame,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        bgLuma: Int,
        threshold: Int
    ): InkCentroid {
        var count = 0
        var sumX = 0.0
        var sumY = 0.0
        var minX = right
        var minY = bottom
        var maxX = left
        var maxY = top
        for (y in top until bottom) {
            val rowOff = y * frame.width
            for (x in left until right) {
                val v = frame.luma[rowOff + x].toInt() and 0xFF
                if (abs(v - bgLuma) >= threshold) {
                    count++
                    sumX += x
                    sumY += y
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (count == 0) {
            InkCentroid(0, 0f, 0f, 0, 0, 0, 0)
        } else {
            InkCentroid(count, (sumX / count).toFloat(), (sumY / count).toFloat(), minX, minY, maxX, maxY)
        }
    }

    private fun computeGreenRatio(
        frame: RgbFrame,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        threshold: Int
    ): Float {
        var green = 0
        var total = 0
        for (y in top until bottom) {
            val rowOff = y * frame.width
            for (x in left until right) {
                total++
                if ((frame.greenExcess[rowOff + x].toInt() and 0xFF) >= threshold) {
                    green++
                }
            }
        }
        return if (total == 0) 0f else green.toFloat() / total.toFloat()
    }

    private fun computeUniformityRatio(
        frame: RgbFrame,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        tolerance: Int
    ): Float {
        val hist = IntArray(256)
        var total = 0
        for (y in top until bottom step 2) {
            val rowOff = y * frame.width
            for (x in left until right step 2) {
                val v = frame.luma[rowOff + x].toInt() and 0xFF
                hist[v]++
                total++
            }
        }
        if (total == 0) return 0f
        val median = histogramMedian(hist, total)
        var within = 0
        val lo = (median - tolerance).coerceAtLeast(0)
        val hi = (median + tolerance).coerceAtMost(255)
        for (v in lo..hi) within += hist[v]
        return within.toFloat() / total.toFloat()
    }

    private fun computeChangedPixelRatio(
        a: RgbFrame,
        b: RgbFrame,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        diffThreshold: Int
    ): Float {
        var changed = 0
        var total = 0
        for (y in top until bottom step 2) {
            val rowOff = y * a.width
            for (x in left until right step 2) {
                total++
                val va = a.luma[rowOff + x].toInt() and 0xFF
                val vb = b.luma[rowOff + x].toInt() and 0xFF
                if (abs(va - vb) >= diffThreshold) changed++
            }
        }
        return if (total == 0) 0f else changed.toFloat() / total.toFloat()
    }

    private fun computeMeanLuma(frame: RgbFrame, left: Int, top: Int, right: Int, bottom: Int): Float {
        var sum = 0L
        var total = 0
        for (y in top until bottom step 3) {
            val rowOff = y * frame.width
            for (x in left until right step 3) {
                sum += frame.luma[rowOff + x].toInt() and 0xFF
                total++
            }
        }
        return if (total == 0) 0f else sum.toFloat() / total.toFloat()
    }

    private fun sampleSideMarginMedianLuma(
        frame: RgbFrame,
        top: Int,
        bottom: Int,
        marginPx: Int
    ): Int {
        val hist = IntArray(256)
        var total = 0
        val leftEnd = marginPx.coerceAtMost(frame.width / 8)
        val rightStart = (frame.width - leftEnd).coerceAtLeast(frame.width / 2)
        for (y in top until bottom step 2) {
            val rowOff = y * frame.width
            for (x in 1 until leftEnd) {
                hist[frame.luma[rowOff + x].toInt() and 0xFF]++
                total++
            }
            for (x in rightStart until frame.width - 1) {
                hist[frame.luma[rowOff + x].toInt() and 0xFF]++
                total++
            }
        }
        return if (total == 0) 245 else histogramMedian(hist, total)
    }

    private fun sampleInsetMarginMedianLuma(
        frame: RgbFrame,
        top: Int,
        bottom: Int,
        insetLeft: Int,
        bandWidth: Int
    ): Int {
        val hist = IntArray(256)
        var total = 0
        val l0 = insetLeft.coerceIn(0, frame.width - 1)
        val l1 = (l0 + bandWidth).coerceAtMost(frame.width / 4)
        val r1 = (frame.width - insetLeft).coerceIn(1, frame.width)
        val r0 = (r1 - bandWidth).coerceAtLeast(frame.width * 3 / 4)
        for (y in top until bottom step 2) {
            val rowOff = y * frame.width
            for (x in l0 until l1) {
                hist[frame.luma[rowOff + x].toInt() and 0xFF]++
                total++
            }
            for (x in r0 until r1) {
                hist[frame.luma[rowOff + x].toInt() and 0xFF]++
                total++
            }
        }
        return if (total == 0) 255 else histogramMedian(hist, total)
    }

    private fun histogramMedian(hist: IntArray, total: Int): Int {
        val target = total / 2
        var acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= target) return v
        }
        return 128
    }
}
