package com.qingxiang.launcher.core.wechat

import com.qingxiang.launcher.data.db.CallActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WeChatVisualCallLocatorTest {

    private val width = 540
    private val height = 1200
    private val appBottom = 1134
    private val density = 1.375f // Equivalent to 1080x2400 @ 440dpi with 2x subsampling

    @Test
    fun `locates plus button in light mode chat footer accurately`() {
        val frame = createChatFooterFrame(darkMode = false, withDraftSendButton = false, isHomeTabs = false)
        val res = WeChatVisualCallLocator.findChatPlusButton(frame, appBottom, density)
        assertEquals(VisualLocateStatus.FOUND, res.status)
        assertTrue("Expected x near 508, got ${res.x}", abs(res.x - 508f) < 12f)
        assertTrue("Expected y near 1081, got ${res.y}", abs(res.y - 1081f) < 12f)
    }

    @Test
    fun `locates plus button in dark mode chat footer accurately`() {
        val frame = createChatFooterFrame(darkMode = true, withDraftSendButton = false, isHomeTabs = false)
        val res = WeChatVisualCallLocator.findChatPlusButton(frame, appBottom, density)
        assertEquals(VisualLocateStatus.FOUND, res.status)
        assertTrue("Expected x near 508, got ${res.x}", abs(res.x - 508f) < 12f)
        assertTrue("Expected y near 1081, got ${res.y}", abs(res.y - 1081f) < 12f)
    }

    @Test
    fun `aborts safely when draft text replaces plus with green Send button`() {
        val frame = createChatFooterFrame(darkMode = false, withDraftSendButton = true, isHomeTabs = false)
        val res = WeChatVisualCallLocator.findChatPlusButton(frame, appBottom, density)
        assertEquals(VisualLocateStatus.DRAFT_SEND_BUTTON_PRESENT, res.status)
    }

    @Test
    fun `rejects WeChat 4-tab home screen so it never taps bottom-right Me tab`() {
        val frame = createChatFooterFrame(darkMode = false, withDraftSendButton = false, isHomeTabs = true)
        val res = WeChatVisualCallLocator.findChatPlusButton(frame, appBottom, density)
        assertEquals(VisualLocateStatus.NOT_CHAT_SCREEN, res.status)
    }

    @Test
    fun `locates video call tile in AppPanel and rejects self-chat panel without video call`() {
        val before = createChatFooterFrame(darkMode = false, withDraftSendButton = false, isHomeTabs = false)
        val templates = buildSyntheticTemplates()

        // 1-on-1 friend panel WITH "视频通话" in Row 1 Col 3
        val friendPanel = createAppPanelFrame(darkMode = false, includeVideoCallTile = true)
        val found = WeChatVisualCallLocator.findAppPanelVideoCall(before, friendPanel, templates, appBottom, density)
        assertEquals("Expected FOUND, got ${found.status}: ${found.debugNote}", VisualLocateStatus.FOUND, found.status)
        assertTrue("Expected x in col 3 (~337), got ${found.x}", found.x in 290f..385f)
        assertTrue("Expected y above Row 1 label (~875..925), got ${found.y}", found.y in 850f..935f)

        // Self-chat / group panel WITHOUT "视频通话" (only "位置"/"语音输入"/"我的收藏") -> MUST NOT mis-tap!
        val selfPanel = createAppPanelFrame(darkMode = false, includeVideoCallTile = false)
        val notFound = WeChatVisualCallLocator.findAppPanelVideoCall(before, selfPanel, templates, appBottom, density)
        assertEquals(VisualLocateStatus.VIDEO_ENTRY_NOT_FOUND, notFound.status)
    }

    @Test
    fun `distinguishes video call vs voice call in icon-prefixed Bottom Action Sheet`() {
        val before = createAppPanelFrame(darkMode = false, includeVideoCallTile = true)
        val sheet = createBottomSheetFrame(darkMode = false, includeLeadingIcons = true)
        val templates = buildSyntheticTemplates()

        val videoRes = WeChatVisualCallLocator.findBottomSheetCallOption(
            before, sheet, CallActionType.WECHAT_VIDEO, templates, appBottom, density
        )
        assertEquals("Video failed: ${videoRes.debugNote}", VisualLocateStatus.FOUND, videoRes.status)
        assertTrue("Expected video row y ~940, got ${videoRes.y}", videoRes.y in 915f..965f)

        val voiceRes = WeChatVisualCallLocator.findBottomSheetCallOption(
            before, sheet, CallActionType.WECHAT_VOICE, templates, appBottom, density
        )
        assertEquals("Voice failed: ${voiceRes.debugNote}", VisualLocateStatus.FOUND, voiceRes.status)
        assertTrue("Expected voice row y ~1010, got ${voiceRes.y}", voiceRes.y in 985f..1035f)
        assertTrue("Video row must be above voice row", videoRes.y < voiceRes.y)
    }

    // ---- Synthetic UI frame builders matching real WeChat 8.0.79 geometry ----

    private fun createChatFooterFrame(
        darkMode: Boolean,
        withDraftSendButton: Boolean,
        isHomeTabs: Boolean
    ): RgbFrame {
        val chatBg = if (darkMode) 17 else 237
        val footerBg = if (darkMode) 30 else 247
        val cardBg = if (darkMode) 44 else 255
        val ink = if (darkMode) 220 else 28

        val luma = ByteArray(width * height) { chatBg.toByte() }
        val green = ByteArray(width * height)

        // Bottom footer band (y = 1028..1134)
        fillRect(luma, 0, 1028, width, appBottom, footerBg)

        if (isHomeTabs) {
            // Left active "微信" tab green icon
            fillRect(luma, 52, 1055, 86, 1090, 140)
            fillRect(green, 52, 1055, 86, 1090, 95)
            // Bottom-right "我" icon
            drawPlusCircle(luma, 480, 1072, 14, ink)
        } else {
            // Middle input box (x = 65..422, y = 1042..1120)
            fillRect(luma, 65, 1042, 422, 1120, cardBg)
            if (withDraftSendButton) {
                fillRect(luma, 474, 1058, 532, 1106, 145)
                fillRect(green, 474, 1058, 532, 1106, 95)
            } else {
                // "+" circular button at (508, 1081), radius 20
                drawPlusCircle(luma, 508, 1081, 20, ink)
            }
        }
        return RgbFrame(width, height, luma, green)
    }

    private fun createAppPanelFrame(darkMode: Boolean, includeVideoCallTile: Boolean): RgbFrame {
        val chatBg = if (darkMode) 17 else 237
        val panelBg = if (darkMode) 25 else 247
        val cardBg = if (darkMode) 44 else 255
        val ink = if (darkMode) 160 else 100

        val luma = ByteArray(width * height) { chatBg.toByte() }
        val green = ByteArray(width * height)

        // Expanded AppPanel at bottom (y = 820..1134)
        fillRect(luma, 0, 820, width, appBottom, panelBg)

        // Draw 2 rows x 4 cols of icon tiles (white cards subtle on light gray)
        val colCenters = intArrayOf(68, 202, 337, 472)
        for (cx in colCenters) {
            fillRect(luma, cx - 36, 852, cx + 36, 924, cardBg)
            fillRect(luma, cx - 36, 982, cx + 36, 1054, cardBg)
        }

        // Row 1 labels (y = 934..954, height = 20, width = 80 for 4-char labels)
        drawGlyphPattern(luma, colCenters[0] - 20, 934, 40, 20, PATTERN_ALBUM, ink)
        drawGlyphPattern(luma, colCenters[1] - 20, 934, 40, 20, PATTERN_CAMERA, ink)
        if (includeVideoCallTile) {
            drawGlyphPattern(luma, colCenters[2] - 40, 934, 80, 20, PATTERN_VIDEO_CALL, ink)
        } else {
            drawGlyphPattern(luma, colCenters[2] - 40, 934, 80, 20, PATTERN_VOICE_INPUT, ink)
        }
        drawGlyphPattern(luma, colCenters[3] - 20, 934, 40, 20, PATTERN_LOCATION, ink)

        // Row 2 labels (y = 1064..1084)
        drawGlyphPattern(luma, colCenters[2] - 40, 1064, 80, 20, PATTERN_VOICE_INPUT, ink)
        drawGlyphPattern(luma, colCenters[3] - 40, 1064, 80, 20, PATTERN_FAVORITES, ink)

        return RgbFrame(width, height, luma, green)
    }

    private fun createBottomSheetFrame(darkMode: Boolean, includeLeadingIcons: Boolean): RgbFrame {
        val scrimBg = if (darkMode) 8 else 115 // Dimmed top half
        val sheetBg = if (darkMode) 44 else 255
        val ink = if (darkMode) 225 else 25

        val luma = ByteArray(width * height) { scrimBg.toByte() }
        val green = ByteArray(width * height)

        // Bottom sheet card (y = 900..1134)
        fillRect(luma, 0, 900, width, appBottom, sheetBg)

        // Row 1 (y = 930..954): optional leading camera icon + "视频通话"
        if (includeLeadingIcons) {
            fillRect(luma, 195, 933, 215, 951, ink)
        }
        drawGlyphPattern(luma, 228, 930, 96, 24, PATTERN_VIDEO_CALL, ink)

        // Row 2 (y = 1000..1024): optional leading phone icon + "语音通话"
        if (includeLeadingIcons) {
            fillRect(luma, 195, 1003, 215, 1021, ink)
        }
        drawGlyphPattern(luma, 228, 1000, 96, 24, PATTERN_VOICE_CALL, ink)

        // Row 3 (y = 1082..1106): "取消"
        drawGlyphPattern(luma, 246, 1082, 48, 24, PATTERN_CANCEL, ink)

        return RgbFrame(width, height, luma, green)
    }

    private fun buildSyntheticTemplates(): WeChatVisualTemplates {
        return WeChatVisualTemplates(
            videoCall = patternToPatch(PATTERN_VIDEO_CALL),
            voiceCall = patternToPatch(PATTERN_VOICE_CALL),
            panelDistractors = listOf(
                patternToPatch(PATTERN_VOICE_INPUT),
                patternToPatch(PATTERN_FAVORITES),
                patternToPatch(PATTERN_VOICE_CALL)
            ),
            sheetDistractors = listOf(patternToPatch(PATTERN_CANCEL))
        )
    }

    private fun patternToPatch(pattern: Array<String>): GrayPatch {
        val ph = pattern.size
        val pw = pattern[0].length
        val buf = FloatArray(pw * ph)
        for (y in 0 until ph) {
            for (x in 0 until pw) {
                buf[y * pw + x] = if (pattern[y][x] == '#') 255f else 0f
            }
        }
        return WeChatVisualCallLocator.normalizeInkBufferToPatch(buf, pw, ph)!!
    }

    private fun drawGlyphPattern(
        luma: ByteArray,
        left: Int,
        top: Int,
        dstW: Int,
        dstH: Int,
        pattern: Array<String>,
        inkLuma: Int
    ) {
        val ph = pattern.size
        val pw = pattern[0].length
        for (dy in 0 until dstH) {
            val py = (dy * ph / dstH).coerceIn(0, ph - 1)
            for (dx in 0 until dstW) {
                val px = (dx * pw / dstW).coerceIn(0, pw - 1)
                if (pattern[py][px] == '#') {
                    luma[(top + dy) * width + (left + dx)] = inkLuma.toByte()
                }
            }
        }
    }

    private fun drawPlusCircle(luma: ByteArray, cx: Int, cy: Int, radius: Int, ink: Int) {
        for (y in (cy - radius)..(cy + radius)) {
            for (x in (cx - radius)..(cx + radius)) {
                val dx = x - cx
                val dy = y - cy
                val d2 = dx * dx + dy * dy
                val onCircle = d2 in ((radius - 2) * (radius - 2))..(radius * radius)
                val onPlus = (abs(dx) <= 1 && abs(dy) <= radius / 2) || (abs(dy) <= 1 && abs(dx) <= radius / 2)
                if (onCircle || onPlus) {
                    luma[y * width + x] = ink.toByte()
                }
            }
        }
    }

    private fun fillRect(buf: ByteArray, x0: Int, y0: Int, x1: Int, y1: Int, value: Int) {
        val b = value.toByte()
        for (y in y0 until y1) {
            val off = y * width
            for (x in x0 until x1) buf[off + x] = b
        }
    }

    companion object {
        // Distinct 16x4 synthetic glyph bitmaps representing 4-char labels ("视频通话" vs "语音通话" share suffix "通话")
        private val PATTERN_VIDEO_CALL = arrayOf(
            "##..#.#.##..#.#.",
            "#.#.###.#.#.#.#.",
            "##..#.#.##..###.",
            "#.#.#.#.#.#.#.#."
        )
        private val PATTERN_VOICE_CALL = arrayOf(
            ".###..#.##..#.#.",
            "#...###.#.#.#.#.",
            ".###..#.##..###.",
            "....#.#.#.#.#.#."
        )
        private val PATTERN_VOICE_INPUT = arrayOf(
            ".###..#.####.###",
            "#...###.#..#.#..",
            ".###..#.####.###",
            "....#.#.#..#...#"
        )
        private val PATTERN_FAVORITES = arrayOf(
            "###.###.###.###.",
            ".#..#...#...#.#.",
            ".#..###.###.###.",
            "###.#...#...#.#."
        )
        private val PATTERN_ALBUM = arrayOf(
            "####.###",
            "#..#.#.#",
            "####.###",
            "#..#.#.."
        )
        private val PATTERN_CAMERA = arrayOf(
            ".##..##.",
            "########",
            "#..##..#",
            "########"
        )
        private val PATTERN_LOCATION = arrayOf(
            "..####..",
            ".#....#.",
            "..#..#..",
            "...##..."
        )
        private val PATTERN_CANCEL = arrayOf(
            "#..#.##.",
            ".##.#..#",
            ".##.#..#",
            "#..#.##."
        )
    }
}
