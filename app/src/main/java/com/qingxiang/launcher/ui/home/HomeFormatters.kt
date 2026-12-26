package com.qingxiang.launcher.ui.home

import com.qingxiang.launcher.data.db.FamilyContactEntity
import com.qingxiang.launcher.data.db.WhitelistAppEntity
import com.qingxiang.launcher.data.prefs.ClockFormatMode
import com.qingxiang.launcher.data.prefs.HomeSectionOrder
import java.util.Calendar
import java.util.Locale

data class FormattedClock(
    val timeText: String,
    val periodSuffix: String = ""
)

sealed interface HomePageItem {
    val pageKey: String
    val sectionTitle: String
    val pageIndexInSection: Int
    val totalPagesInSection: Int

    data class ContactsPage(
        val contacts: List<FamilyContactEntity>,
        override val pageIndexInSection: Int,
        override val totalPagesInSection: Int
    ) : HomePageItem {
        override val pageKey: String get() = "contacts_$pageIndexInSection"
        override val sectionTitle: String = "亲友通话"
    }

    data class AppsPage(
        val apps: List<WhitelistAppEntity>,
        override val pageIndexInSection: Int,
        override val totalPagesInSection: Int
    ) : HomePageItem {
        override val pageKey: String get() = "apps_$pageIndexInSection"
        override val sectionTitle: String = "常用软件"
    }
}

object HomeFormatters {

    fun formatClock(calendar: Calendar, mode: ClockFormatMode): FormattedClock {
        val hour24 = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        return when (mode) {
            ClockFormatMode.HOUR_24 -> FormattedClock(
                timeText = String.format(Locale.CHINA, "%02d:%02d", hour24, minute),
                periodSuffix = ""
            )

            ClockFormatMode.HOUR_12 -> {
                val period = if (hour24 < 12) "上午" else "下午"
                val hour12 = when {
                    hour24 == 0 -> 12
                    hour24 > 12 -> hour24 - 12
                    else -> hour24
                }
                FormattedClock(
                    timeText = String.format(Locale.CHINA, "%d:%02d", hour12, minute),
                    periodSuffix = period
                )
            }
        }
    }

    /**
     * Builds ordered pages for horizontal paging mode.
     * Automatically omits empty sections (e.g., if no family contacts are configured, no Contacts page is created).
     */
    fun buildHomePages(
        contacts: List<FamilyContactEntity>,
        pinnedApps: List<WhitelistAppEntity>,
        order: HomeSectionOrder,
        contactsPerPage: Int = 4,
        appsPerPage: Int = 6
    ): List<HomePageItem> {
        val contactPages = if (contacts.isEmpty()) {
            emptyList()
        } else {
            val chunks = contacts.chunked(contactsPerPage.coerceAtLeast(1))
            chunks.mapIndexed { idx, list ->
                HomePageItem.ContactsPage(
                    contacts = list,
                    pageIndexInSection = idx + 1,
                    totalPagesInSection = chunks.size
                )
            }
        }

        val appPages = if (pinnedApps.isEmpty()) {
            emptyList()
        } else {
            val chunks = pinnedApps.chunked(appsPerPage.coerceAtLeast(1))
            chunks.mapIndexed { idx, list ->
                HomePageItem.AppsPage(
                    apps = list,
                    pageIndexInSection = idx + 1,
                    totalPagesInSection = chunks.size
                )
            }
        }

        return when (order) {
            HomeSectionOrder.CONTACTS_FIRST -> contactPages + appPages
            HomeSectionOrder.APPS_FIRST -> appPages + contactPages
        }
    }
}
