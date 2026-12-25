package com.qingxiang.launcher.core.rom

import org.junit.Assert.assertEquals
import org.junit.Test

class RomDetectorTest {

    @Test
    fun `detects LunarisAOSP and AOSP custom ROMs even on Xiaomi or OnePlus hardware`() {
        val byProp = RomHelper.detectBrandFromProps(
            manufacturer = "Xiaomi",
            brand = "Redmi",
            display = "BP2A.250605.031",
            fingerprint = "google/husky/husky:16/BP2A/release-keys",
            propReader = { key -> if (key == "ro.lunaris.version") "3.2" else "" }
        )
        assertEquals(RomBrand.LUNARIS_AOSP, byProp)

        val byDisplay = RomHelper.detectBrandFromProps(
            manufacturer = "OnePlus",
            brand = "OnePlus",
            display = "LunarisAOSP_16.2_unofficial",
            fingerprint = "OnePlus/OP5913L1:16/release-keys"
        )
        assertEquals(RomBrand.LUNARIS_AOSP, byDisplay)
    }

    @Test
    fun `detects stock Chinese OEM brands accurately when no custom ROM markers exist`() {
        assertEquals(
            RomBrand.XIAOMI,
            RomHelper.detectBrandFromProps("Xiaomi", "Redmi", "OS2.0.1.0", "Redmi/vermeer:15")
        )
        assertEquals(
            RomBrand.OPPO_FAMILY,
            RomHelper.detectBrandFromProps("OnePlus", "OnePlus", "CPH2581", "OnePlus/OP:15")
        )
        assertEquals(
            RomBrand.VIVO_FAMILY,
            RomHelper.detectBrandFromProps("vivo", "iQOO", "PD2309", "vivo/PD2309:15")
        )
        assertEquals(
            RomBrand.OTHER,
            RomHelper.detectBrandFromProps("Google", "google", "AP4A.250205", "google/pixel:15")
        )
    }
}
