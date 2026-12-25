package com.qingxiang.launcher.core.rom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RomDetectorTest {

    @Test
    fun `detects genuine LunarisAOSP across props, build signature, and system package`() {
        val byVersionProp = RomHelper.detectBrandFromProps(
            manufacturer = "Xiaomi",
            brand = "Redmi",
            display = "BP2A.250605.031",
            fingerprint = "google/husky/husky:16/BP2A/release-keys",
            propReader = { key -> if (key == "ro.lunaris.version") "3.2" else "" }
        )
        assertEquals(RomBrand.LUNARIS_AOSP, byVersionProp)

        val byMaintainerProp = RomHelper.detectBrandFromProps(
            manufacturer = "OnePlus",
            brand = "OnePlus",
            display = "BP4A.260105.001",
            fingerprint = "OnePlus/OP5913L1:16/release-keys",
            propReader = { key -> if (key == "ro.lunaris.maintainer") "Official" else "" }
        )
        assertEquals(RomBrand.LUNARIS_AOSP, byMaintainerProp)

        val byDisplay = RomHelper.detectBrandFromProps(
            manufacturer = "OnePlus",
            brand = "OnePlus",
            display = "LunarisAOSP_16.2_unofficial",
            fingerprint = "OnePlus/OP5913L1:16/release-keys"
        )
        assertEquals(RomBrand.LUNARIS_AOSP, byDisplay)

        val bySignaturePkg = RomHelper.detectBrandFromProps(
            manufacturer = "Google",
            brand = "google",
            display = "AP4A.250205",
            fingerprint = "google/pixel:16",
            hasLunarisSystemPackage = true
        )
        assertEquals(RomBrand.LUNARIS_AOSP, bySignaturePkg)
    }

    @Test
    fun `does NOT falsely classify plain LineageOS, crDroid, EvolutionX, or OEM ROMs as LunarisAOSP`() {
        val plainLineage = RomHelper.detectBrandFromProps(
            manufacturer = "Xiaomi",
            brand = "Redmi",
            display = "lineage_vermeer-userdebug 16",
            fingerprint = "Redmi/vermeer:16/lineage",
            propReader = { key -> if (key == "ro.lineage.version") "22.2" else "" }
        )
        assertNotEquals(RomBrand.LUNARIS_AOSP, plainLineage)
        assertEquals(RomBrand.XIAOMI, plainLineage)

        val plainCrDroid = RomHelper.detectBrandFromProps(
            manufacturer = "OnePlus",
            brand = "OnePlus",
            display = "crDroidAndroid-16.0",
            fingerprint = "OnePlus/crdroid:16",
            propReader = { key -> if (key == "ro.crdroid.version") "11.2" else "" }
        )
        assertNotEquals(RomBrand.LUNARIS_AOSP, plainCrDroid)
        assertEquals(RomBrand.OPPO_FAMILY, plainCrDroid)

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
