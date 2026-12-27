package com.qingxiang.launcher.core.call

import com.qingxiang.launcher.core.accessibility.QingxiangAccessibilityService
import com.qingxiang.launcher.core.tts.NightDndPolicy
import com.qingxiang.launcher.core.tts.TtsManager
import com.qingxiang.launcher.data.db.FamilyContactDao
import com.qingxiang.launcher.data.prefs.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.atomic.AtomicLong

/**
 * Serializes and deduplicates incoming phone and WeChat call announcements across
 * BroadcastReceiver, NotificationListenerService, and AccessibilityService fallback.
 * Guarantees immediate TTS cancellation when a call is answered or hung up, with zero async race.
 */
class IncomingCallCoordinator(
    private val settingsRepository: SettingsRepository,
    private val familyContactDao: FamilyContactDao,
    private val phoneDialer: PhoneDialer,
    private val ttsManager: TtsManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val phoneSessionGen = AtomicLong(0L)
    @Volatile
    private var phoneLookupJob: Job? = null

    private val weChatSessionGen = AtomicLong(0L)
    @Volatile
    private var weChatLookupJob: Job? = null
    @Volatile
    private var activeWeChatNotificationKey: String? = null
    @Volatile
    private var activeWeChatNotificationSetAtMs: Long = 0L
    @Volatile
    private var lastWeChatAnnounceEpochMs: Long = 0L
    @Volatile
    private var weChatFallbackActive: Boolean = false

    fun onPhoneRinging(incomingNumber: String?) {
        scope.launch {
            onPhoneRingingSuspend(incomingNumber, initialDelayMs = 0L)
        }
    }

    /**
     * Suspends until caller name lookup & TTS dispatch complete (bounded inside IncomingCallReceiver's goAsync).
     * Immediately cancels any in-flight WeChat call automation so synthetic taps can NEVER hit InCallUI.
     */
    suspend fun onPhoneRingingSuspend(incomingNumber: String?, initialDelayMs: Long = 0L) {
        // Safety first: abort any outgoing WeChat tap automation immediately when a real call rings
        QingxiangAccessibilityService.instance?.cancelActiveWeChatCall()
        QingxiangAccessibilityService.dismissWeChatCallFeedback()

        val gen = phoneSessionGen.incrementAndGet()
        phoneLookupJob?.cancel()
        val job = scope.launch {
            if (initialDelayMs > 0L) {
                delay(initialDelayMs)
                if (phoneSessionGen.get() != gen) return@launch
            }
            val settings = settingsRepository.getCurrent()
            val ttsPrefs = settings.tts
            if (!ttsPrefs.masterEnabled || !ttsPrefs.speakPhoneIncoming) return@launch
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (NightDndPolicy.isInNightDnd(hour, ttsPrefs)) return@launch

            val contacts = familyContactDao.getAll()
            val resolved = CallerNameResolver.resolvePhoneCaller(
                incomingNumber = incomingNumber,
                familyContacts = contacts,
                systemContactLookup = { num -> phoneDialer.lookupSystemContactName(num) }
            )
            // Verify call was not answered or hung up while awaiting DB/DataStore
            if (phoneSessionGen.get() != gen) return@launch

            val spoken = CallerNameResolver.buildPhoneCallAnnouncement(
                caller = resolved,
                warnUnknownCaller = ttsPrefs.speakUnknownCallerWarning
            )
            ttsManager.startRepeatingAnnouncement(
                text = spoken,
                speechRate = ttsPrefs.speechRate
            )
        }
        phoneLookupJob = job
        job.join()
    }

    fun onPhoneAnsweredOrIdle() {
        phoneSessionGen.incrementAndGet()
        phoneLookupJob?.cancel()
        phoneLookupJob = null
        ttsManager.stopAll()
    }

    fun onWeChatNotificationPosted(notificationKey: String, title: String?, text: String?) {
        // If WeChat updated the active call notification (e.g., to "正在视频通话中"), immediately stop TTS
        if (activeWeChatNotificationKey == notificationKey &&
            CallerNameResolver.isWeChatOngoingOrEndedCall(title, text)
        ) {
            stopWeChatAnnouncement()
            return
        }

        val quickCheck = CallerNameResolver.parseWeChatIncomingCall(title, text, emptyList())
        if (quickCheck == null) {
            // If the tracked incoming call notification changed into a non-invite state, stop speaking
            if (activeWeChatNotificationKey == notificationKey) {
                stopWeChatAnnouncement()
            }
            return
        }

        activeWeChatNotificationKey = notificationKey
        activeWeChatNotificationSetAtMs = System.currentTimeMillis()
        triggerWeChatAnnouncement(title, text, fromNotificationListener = true)
    }

    fun onWeChatNotificationRemoved(notificationKey: String) {
        if (activeWeChatNotificationKey != null && activeWeChatNotificationKey == notificationKey) {
            stopWeChatAnnouncement()
        }
    }

    fun onWeChatIncomingScreenDetected(candidateTitle: String?, combinedText: String) {
        val now = System.currentTimeMillis()
        // Auto-expire stale notification key after 90s in case listener missed removal
        if (activeWeChatNotificationKey != null && (now - activeWeChatNotificationSetAtMs) > 90_000L) {
            activeWeChatNotificationKey = null
        }
        // Dedup: if NotificationListener already announced within the last 12 seconds, do not interrupt it
        if (activeWeChatNotificationKey != null || (now - lastWeChatAnnounceEpochMs) < 12_000L) {
            return
        }
        // One announcement session per visible incoming screen: never restart mid-sentence while ringing
        if (weChatFallbackActive) return
        weChatFallbackActive = true
        triggerWeChatAnnouncement(candidateTitle, combinedText, fromNotificationListener = false)
    }

    fun onWeChatIncomingScreenDismissed() {
        weChatFallbackActive = false
        if (activeWeChatNotificationKey == null) {
            stopWeChatAnnouncement()
        }
    }

    fun stopWeChatAnnouncement() {
        weChatFallbackActive = false
        weChatSessionGen.incrementAndGet()
        weChatLookupJob?.cancel()
        weChatLookupJob = null
        activeWeChatNotificationKey = null
        activeWeChatNotificationSetAtMs = 0L
        ttsManager.stopAll()
    }

    private fun triggerWeChatAnnouncement(
        title: String?,
        text: String?,
        fromNotificationListener: Boolean
    ) {
        val gen = weChatSessionGen.incrementAndGet()
        weChatLookupJob?.cancel()
        weChatLookupJob = scope.launch {
            val settings = settingsRepository.getCurrent()
            val ttsPrefs = settings.tts
            if (!ttsPrefs.masterEnabled || !ttsPrefs.speakWeChatIncoming) return@launch
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (NightDndPolicy.isInNightDnd(hour, ttsPrefs)) return@launch

            val contacts = familyContactDao.getAll()
            val info = CallerNameResolver.parseWeChatIncomingCall(title, text, contacts)
                ?: return@launch

            // Ensure call was not dismissed while awaiting DB lookup
            if (weChatSessionGen.get() != gen) return@launch

            lastWeChatAnnounceEpochMs = System.currentTimeMillis()
            if (!fromNotificationListener && activeWeChatNotificationKey != null) {
                // NotificationListener took over in the meantime
                return@launch
            }

            ttsManager.startRepeatingAnnouncement(
                text = CallerNameResolver.buildWeChatCallAnnouncement(info),
                speechRate = ttsPrefs.speechRate
            )
        }
    }
}
