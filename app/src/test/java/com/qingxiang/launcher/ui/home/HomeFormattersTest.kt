package com.qingxiang.launcher.ui.home

import com.qingxiang.launcher.data.db.FamilyContactEntity
import com.qingxiang.launcher.data.db.WhitelistAppEntity
import com.qingxiang.launcher.data.prefs.ClockFormatMode
import com.qingxiang.launcher.data.prefs.HomeSectionOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class HomeFormattersTest {

    @Test
    fun `formats 12-hour clock with 上午 and 下午 and 24-hour clock accurately`() {
        fun cal(h: Int, m: Int) = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 25, h, m, 0) }

        assertEquals(FormattedClock("12:00", "上午"), HomeFormatters.formatClock(cal(0, 0), ClockFormatMode.HOUR_12))
        assertEquals(FormattedClock("9:05", "上午"), HomeFormatters.formatClock(cal(9, 5), ClockFormatMode.HOUR_12))
        assertEquals(FormattedClock("12:30", "下午"), HomeFormatters.formatClock(cal(12, 30), ClockFormatMode.HOUR_12))
        assertEquals(FormattedClock("9:59", "下午"), HomeFormatters.formatClock(cal(21, 59), ClockFormatMode.HOUR_12))

        assertEquals(FormattedClock("00:00", ""), HomeFormatters.formatClock(cal(0, 0), ClockFormatMode.HOUR_24))
        assertEquals(FormattedClock("21:59", ""), HomeFormatters.formatClock(cal(21, 59), ClockFormatMode.HOUR_24))
    }

    @Test
    fun `omits empty contacts section and respects configurable section ordering`() {
        val apps = listOf(
            WhitelistAppEntity("com.tencent.mm", "微信", 0),
            WhitelistAppEntity("com.smile.gifmaker", "快手", 1)
        )
        val contacts = (1..5).map {
            FamilyContactEntity(id = it.toLong(), displayName = "亲友$it")
        }

        // No contacts -> ZERO contacts pages created
        val appsOnlyPages = HomeFormatters.buildHomePages(emptyList(), apps, HomeSectionOrder.CONTACTS_FIRST)
        assertEquals(1, appsOnlyPages.size)
        assertTrue(appsOnlyPages.first() is HomePageItem.AppsPage)

        // Contacts first with 5 contacts (4 + 1 across 2 pages) then 1 apps page
        val contactsFirst = HomeFormatters.buildHomePages(contacts, apps, HomeSectionOrder.CONTACTS_FIRST)
        assertEquals(3, contactsFirst.size)
        assertTrue(contactsFirst[0] is HomePageItem.ContactsPage)
        assertEquals(1, contactsFirst[0].pageIndexInSection)
        assertEquals(2, contactsFirst[0].totalPagesInSection)
        assertTrue(contactsFirst[1] is HomePageItem.ContactsPage)
        assertEquals(2, contactsFirst[1].pageIndexInSection)
        assertTrue(contactsFirst[2] is HomePageItem.AppsPage)

        // Apps first -> Apps page comes at index 0, contacts follow
        val appsFirst = HomeFormatters.buildHomePages(contacts, apps, HomeSectionOrder.APPS_FIRST)
        assertEquals(3, appsFirst.size)
        assertTrue(appsFirst[0] is HomePageItem.AppsPage)
        assertTrue(appsFirst[1] is HomePageItem.ContactsPage)
        assertTrue(appsFirst[2] is HomePageItem.ContactsPage)
    }
}
