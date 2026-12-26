package com.qingxiang.launcher.core.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class BundledTtsPolicyTest {

    @Test
    fun `resolves ALL_READY when offline engine is installed, default, and system TTS is ready`() {
        val action = BundledTtsPolicy.resolveRecommendedAction(
            hasBundledAsset = true,
            isEngineInstalled = true,
            isDefaultSystemEngine = true,
            isExtractedAndValid = false,
            systemTtsReady = true
        )
        assertEquals(BundledTtsAction.ALL_READY, action)
    }

    @Test
    fun `resolves NEED_SET_DEFAULT when engine is installed but not default or not ready`() {
        assertEquals(
            BundledTtsAction.NEED_SET_DEFAULT,
            BundledTtsPolicy.resolveRecommendedAction(
                hasBundledAsset = true,
                isEngineInstalled = true,
                isDefaultSystemEngine = false,
                isExtractedAndValid = true,
                systemTtsReady = true
            )
        )
        assertEquals(
            BundledTtsAction.NEED_SET_DEFAULT,
            BundledTtsPolicy.resolveRecommendedAction(
                hasBundledAsset = false,
                isEngineInstalled = true,
                isDefaultSystemEngine = true,
                isExtractedAndValid = false,
                systemTtsReady = false
            )
        )
    }

    @Test
    fun `resolves READY_TO_INSTALL_EXTRACTED when bundled asset is already extracted and verified`() {
        val action = BundledTtsPolicy.resolveRecommendedAction(
            hasBundledAsset = true,
            isEngineInstalled = false,
            isDefaultSystemEngine = false,
            isExtractedAndValid = true,
            systemTtsReady = false
        )
        assertEquals(BundledTtsAction.READY_TO_INSTALL_EXTRACTED, action)
    }

    @Test
    fun `resolves NEED_EXTRACT_AND_INSTALL when bundled asset exists but not yet extracted`() {
        val action = BundledTtsPolicy.resolveRecommendedAction(
            hasBundledAsset = true,
            isEngineInstalled = false,
            isDefaultSystemEngine = false,
            isExtractedAndValid = false,
            systemTtsReady = false
        )
        assertEquals(BundledTtsAction.NEED_EXTRACT_AND_INSTALL, action)
    }

    @Test
    fun `resolves standard edition actions when no bundled asset is packaged`() {
        assertEquals(
            BundledTtsAction.STANDARD_EDITION_SYSTEM_OK,
            BundledTtsPolicy.resolveRecommendedAction(
                hasBundledAsset = false,
                isEngineInstalled = false,
                isDefaultSystemEngine = false,
                isExtractedAndValid = false,
                systemTtsReady = true
            )
        )
        assertEquals(
            BundledTtsAction.STANDARD_EDITION_MISSING_TTS,
            BundledTtsPolicy.resolveRecommendedAction(
                hasBundledAsset = false,
                isEngineInstalled = false,
                isDefaultSystemEngine = false,
                isExtractedAndValid = false,
                systemTtsReady = false
            )
        )
    }

    @Test
    fun `formats megabytes cleanly for zero and 145MB sizes`() {
        assertEquals("0 MB", BundledTtsPolicy.formatMegabytes(0L))
        assertEquals("0 MB", BundledTtsPolicy.formatMegabytes(-100L))
        assertEquals("145.0 MB", BundledTtsPolicy.formatMegabytes(152_033_849L))
    }
}
