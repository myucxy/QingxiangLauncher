package com.qingxiang.launcher.core.tts

import android.content.Context
import android.icu.util.ChineseCalendar
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

enum class TtsEngineStatus(val label: String) {
    INITIALIZING("语音引擎初始化中"),
    READY("中文语音引擎正常"),
    CHINESE_MISSING("缺少中文语音包，请在系统设置中安装"),
    UNAVAILABLE("系统未安装语音朗读引擎")
}

/**
 * Low-overhead, fail-safe TTS engine wrapper:
 * - Executes ALL Binder IPCs (`speak`, `stop`, `requestAudioFocus`, `setSpeechRate`) on a dedicated
 *   serialized background dispatcher (`Dispatchers.IO.limitedParallelism(1)`) so the Main UI thread is NEVER blocked.
 * - Supersedes rapid tap bursts via an atomic generation counter so neural TTS (Sherpa-ONNX) never piles up CPU load.
 * - Auto-recovers once if Android's LMK kills the external TTS engine process (`TextToSpeech.ERROR`).
 * - Guards AudioFocus against utterance races and leaks via `activeUtteranceId` + 15s watchdog.
 * - Never blasts non-user TTS during an active voice/video call (`MODE_IN_CALL` / `MODE_IN_COMMUNICATION`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TtsManager(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val ttsDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + ttsDispatcher)
    private val stateMutex = Mutex()
    private val utteranceWaiters = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val speakGeneration = AtomicLong(0L)

    private val _engineStatus = MutableStateFlow(TtsEngineStatus.INITIALIZING)
    val engineStatus: StateFlow<TtsEngineStatus> = _engineStatus.asStateFlow()

    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var readySignal: CompletableDeferred<Boolean> = CompletableDeferred()
    @Volatile
    private var speakJob: Job? = null
    @Volatile
    private var repeatJob: Job? = null
    @Volatile
    private var focusWatchdogJob: Job? = null
    @Volatile
    private var focusRequest: AudioFocusRequest? = null
    @Volatile
    private var activeUtteranceId: String? = null
    @Volatile
    private var lastAppliedSpeechRate: Float = Float.NaN
    @Volatile
    private var lastAppliedIncomingMode: Boolean? = null

    /** Guards ONLY the `tts` reference swap; never held while the platform OnInitListener runs. */
    private val initLock = Any()
    private val focusLock = Any()
    private val engineGen = AtomicLong(0L)
    @Volatile
    private var lastInitFailedElapsedMs: Long = 0L

    fun initializeAsync() {
        scope.launch {
            initializeEngine()
        }
    }

    fun getDefaultEnginePackage(): String {
        return runCatching { tts?.defaultEngine.orEmpty().trim() }.getOrDefault("")
    }

    /** Public explicit reinit (guardian action): stops speech, then rebuilds the engine. */
    fun reinitializeEngine(): CompletableDeferred<Boolean> {
        stopAllInternalLocked()
        return recreateEngineOnly()
    }

    /**
     * Rebuilds ONLY the TextToSpeech binding. Does NOT cancel repeatJob, clear utterance waiters or
     * abandon AudioFocus, so LMK recovery can happen in the middle of an incoming-call announcement.
     */
    private fun recreateEngineOnly(): CompletableDeferred<Boolean> {
        val oldTts: TextToSpeech?
        val oldSignal: CompletableDeferred<Boolean>
        synchronized(initLock) {
            engineGen.incrementAndGet()
            oldTts = tts
            oldSignal = readySignal
            tts = null
            lastAppliedSpeechRate = Float.NaN
            lastAppliedIncomingMode = null
        }
        if (!oldSignal.isCompleted) oldSignal.complete(false)
        // Binder calls strictly OUTSIDE any lock (avoids AB-BA with TextToSpeech.mStartLock)
        runCatching { oldTts?.stop() }
        runCatching { oldTts?.shutdown() }
        return initializeEngine()
    }

    private suspend fun recreateEngineAndAwait(timeoutMs: Long): Boolean {
        val signal = recreateEngineOnly()
        return withTimeoutOrNull(timeoutMs) { signal.await() } == true
    }

    suspend fun reinitializeAndAwaitReady(timeoutMs: Long = 5_000L): Boolean {
        return withContext(ttsDispatcher) {
            stopAllInternalLocked()
            recreateEngineAndAwait(timeoutMs)
        }
    }

    fun initializeEngine(): CompletableDeferred<Boolean> {
        synchronized(initLock) {
            if (tts != null) return readySignal
            val localSignal = CompletableDeferred<Boolean>()
            readySignal = localSignal
            _engineStatus.value = TtsEngineStatus.INITIALIZING
            val gen = engineGen.incrementAndGet()

            // The platform listener only hops to our serial dispatcher: it never takes our locks,
            // so a synchronous onInit(ERROR) inside the constructor or a fast binder callback is safe.
            val created = TextToSpeech(context.applicationContext) { status ->
                scope.launch { onEngineInit(gen, status, localSignal) }
            }
            tts = created
            return localSignal
        }
    }

    private fun onEngineInit(gen: Long, status: Int, signal: CompletableDeferred<Boolean>) {
        val engine = synchronized(initLock) {
            if (engineGen.get() != gen) null else tts
        }
        if (engine == null) {
            signal.complete(false)
            return
        }
        if (status == TextToSpeech.SUCCESS) {
            val langResult = runCatching { engine.setLanguage(Locale.SIMPLIFIED_CHINESE) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            val ok = if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                langResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                val fallback = runCatching { engine.setLanguage(Locale.CHINA) }
                    .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                fallback != TextToSpeech.LANG_MISSING_DATA &&
                    fallback != TextToSpeech.LANG_NOT_SUPPORTED
            } else {
                true
            }
            if (ok) {
                configureListener(engine)
                lastAppliedSpeechRate = Float.NaN
                lastAppliedIncomingMode = null
                _engineStatus.value = TtsEngineStatus.READY
                signal.complete(true)
            } else {
                _engineStatus.value = TtsEngineStatus.CHINESE_MISSING
                signal.complete(false)
            }
        } else {
            synchronized(initLock) {
                if (engineGen.get() == gen && tts === engine) tts = null
            }
            runCatching { engine.shutdown() }
            lastInitFailedElapsedMs = android.os.SystemClock.elapsedRealtime()
            _engineStatus.value = TtsEngineStatus.UNAVAILABLE
            signal.complete(false)
        }
    }

    private fun configureListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                handleUtteranceFinished(utteranceId)
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                handleUtteranceFinished(utteranceId)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handleUtteranceFinished(utteranceId)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                handleUtteranceFinished(utteranceId)
            }
        })
    }

    private fun handleUtteranceFinished(utteranceId: String?) {
        utteranceId?.let { utteranceWaiters.remove(it)?.complete(Unit) }
        // Only abandon AudioFocus if this callback belongs to the CURRENT active utterance
        if (utteranceId == null || utteranceId == activeUtteranceId) {
            if (repeatJob?.isActive != true) {
                abandonAudioFocus()
            }
        }
    }

    private suspend fun awaitEngineReady(timeoutMs: Long = 3_500L): Boolean {
        if (_engineStatus.value == TtsEngineStatus.READY && tts != null) return true
        // No TTS engine installed: do not re-bind on every speak attempt (30s cool-down)
        if (_engineStatus.value == TtsEngineStatus.UNAVAILABLE && tts == null &&
            android.os.SystemClock.elapsedRealtime() - lastInitFailedElapsedMs < 30_000L
        ) {
            return false
        }
        val sig = initializeEngine()
        return withTimeoutOrNull(timeoutMs) { sig.await() } == true
    }

    private fun isInActiveVoiceOrVideoCall(): Boolean {
        val mode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }

    fun speakImmediate(
        text: String,
        speechRate: Float = 0.9f,
        isIncomingCall: Boolean = false,
        suppressDuringCall: Boolean = false
    ) {
        val normalized = normalizeForSpeech(text)
        if (normalized.isEmpty()) return
        val gen = speakGeneration.incrementAndGet()
        speakJob?.cancel()
        speakJob = scope.launch {
            if (isIncomingCall && audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT) {
                return@launch
            }
            if (suppressDuringCall && isInActiveVoiceOrVideoCall()) {
                return@launch
            }
            if (!awaitEngineReady(timeoutMs = 3_500L)) return@launch
            if (speakGeneration.get() != gen) return@launch

            stateMutex.withLock {
                if (speakGeneration.get() != gen) return@withLock
                stopRepeatOnlyLocked()
                val uttId = "qx_${UUID.randomUUID()}"
                val spoken = speakWithLmkRetryLocked(
                    normalized = normalized,
                    speechRate = speechRate,
                    isIncomingCall = isIncomingCall,
                    utteranceId = uttId
                )
                if (spoken) {
                    scheduleFocusSafetyWatchdog(uttId, timeoutMs = 15_000L)
                }
            }
        }
    }

    /**
     * Repeats incoming-call announcement by awaiting each utterance completion + short pause,
     * so slower elderly speech rates (0.6x-0.8x) are never truncated mid-sentence.
     */
    fun startRepeatingAnnouncement(
        text: String,
        speechRate: Float = 0.9f,
        pauseAfterUtteranceMs: Long = 1_400L,
        maxRepeats: Int = 8
    ) {
        val normalized = normalizeForSpeech(text)
        if (normalized.isEmpty()) return
        val gen = speakGeneration.incrementAndGet()
        speakJob?.cancel()
        scope.launch {
            if (audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT) {
                return@launch
            }
            if (isInActiveVoiceOrVideoCall()) {
                return@launch
            }
            // Generous 7s cold-start timeout for neural Sherpa-ONNX recovery after LMK kill
            if (!awaitEngineReady(timeoutMs = 7_000L)) return@launch
            if (speakGeneration.get() != gen) return@launch

            stateMutex.withLock {
                if (speakGeneration.get() != gen) return@withLock
                stopAllLocked()
                val attrs = buildAudioAttributes(isIncomingCall = true)
                requestAudioFocusLocked(attrs)

                repeatJob = scope.launch {
                    try {
                        repeat(maxRepeats) { index ->
                            if (!isActive || speakGeneration.get() != gen) return@launch
                            if (isInActiveVoiceOrVideoCall()) return@launch
                            val uttId = "qx_call_${UUID.randomUUID()}_$index"
                            val done = CompletableDeferred<Unit>()
                            utteranceWaiters[uttId] = done
                            activeUtteranceId = uttId

                            val spoken = speakWithLmkRetryLocked(
                                normalized = normalized,
                                speechRate = speechRate,
                                isIncomingCall = true,
                                utteranceId = uttId,
                                requestFocus = false
                            )
                            if (spoken) {
                                withTimeoutOrNull(9_000L) { done.await() }
                            } else {
                                utteranceWaiters.remove(uttId)
                                return@launch
                            }
                            utteranceWaiters.remove(uttId)
                            if (!isActive || speakGeneration.get() != gen) return@launch
                            delay(pauseAfterUtteranceMs)
                        }
                    } finally {
                        // Never steal AudioFocus from a newer utterance/generation
                        if (speakGeneration.get() == gen) abandonAudioFocus()
                    }
                }
            }
        }
    }

    private suspend fun speakWithLmkRetryLocked(
        normalized: String,
        speechRate: Float,
        isIncomingCall: Boolean,
        utteranceId: String,
        requestFocus: Boolean = true
    ): Boolean {
        val clampedRate = speechRate.coerceIn(0.6f, 1.5f)
        val attrs = buildAudioAttributes(isIncomingCall)
        if (requestFocus) {
            requestAudioFocusLocked(attrs)
        }
        val params = Bundle().apply {
            putInt(
                TextToSpeech.Engine.KEY_PARAM_STREAM,
                if (isIncomingCall) AudioManager.STREAM_RING else AudioManager.STREAM_MUSIC
            )
        }

        fun trySpeak(engine: TextToSpeech): Int {
            if (lastAppliedIncomingMode != isIncomingCall) {
                engine.setAudioAttributes(attrs)
                lastAppliedIncomingMode = isIncomingCall
            }
            if (lastAppliedSpeechRate != clampedRate) {
                engine.setSpeechRate(clampedRate)
                lastAppliedSpeechRate = clampedRate
            }
            activeUtteranceId = utteranceId
            return runCatching {
                engine.speak(normalized, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            }.getOrDefault(TextToSpeech.ERROR)
        }

        val engine = tts
        if (engine != null && trySpeak(engine) == TextToSpeech.SUCCESS) {
            return true
        }

        // External TTS service (e.g., Sherpa-ONNX) may have been killed by Android LMK: auto-recover once
        val recovered = recreateEngineAndAwait(timeoutMs = 6_000L)
        val freshEngine = tts
        if (recovered && freshEngine != null && trySpeak(freshEngine) == TextToSpeech.SUCCESS) {
            return true
        }

        if (requestFocus) {
            abandonAudioFocus()
        }
        return false
    }

    private fun scheduleFocusSafetyWatchdog(utteranceId: String, timeoutMs: Long) {
        focusWatchdogJob?.cancel()
        focusWatchdogJob = scope.launch {
            delay(timeoutMs)
            if (activeUtteranceId == utteranceId && repeatJob?.isActive != true) {
                abandonAudioFocus()
            }
        }
    }

    fun stopAll() {
        val stopGen = speakGeneration.incrementAndGet()
        speakJob?.cancel()
        speakJob = null
        repeatJob?.cancel()
        repeatJob = null
        focusWatchdogJob?.cancel()
        focusWatchdogJob = null
        utteranceWaiters.values.forEach { it.complete(Unit) }
        utteranceWaiters.clear()
        // Dispatch Binder stop() off Main thread so call-answer UI never stalls
        scope.launch {
            // A newer announcement started after this stop request: do not kill it
            if (speakGeneration.get() != stopGen) return@launch
            stopAllInternalLocked()
        }
    }

    private fun stopAllInternalLocked() {
        repeatJob?.cancel()
        repeatJob = null
        focusWatchdogJob?.cancel()
        focusWatchdogJob = null
        activeUtteranceId = null
        utteranceWaiters.values.forEach { it.complete(Unit) }
        utteranceWaiters.clear()
        runCatching { tts?.stop() }
        abandonAudioFocus()
    }

    private fun stopRepeatOnlyLocked() {
        repeatJob?.cancel()
        repeatJob = null
        utteranceWaiters.values.forEach { it.complete(Unit) }
        utteranceWaiters.clear()
    }

    private fun stopAllLocked() {
        stopRepeatOnlyLocked()
        focusWatchdogJob?.cancel()
        focusWatchdogJob = null
        activeUtteranceId = null
        runCatching { tts?.stop() }
        abandonAudioFocus()
    }

    private fun buildAudioAttributes(isIncomingCall: Boolean): AudioAttributes {
        return AudioAttributes.Builder()
            .setUsage(
                if (isIncomingCall) AudioAttributes.USAGE_NOTIFICATION_RINGTONE
                else AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY
            )
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }

    private fun requestAudioFocusLocked(attrs: AudioAttributes) {
        abandonAudioFocus()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .build()
        focusRequest = req
        runCatching { audioManager.requestAudioFocus(req) }
    }

    private fun abandonAudioFocus() {
        val req = synchronized(focusLock) {
            focusRequest.also { focusRequest = null }
        } ?: return
        runCatching { audioManager.abandonAudioFocusRequest(req) }
    }

    fun shutdown() {
        stopAll()
        val old: TextToSpeech?
        synchronized(initLock) {
            engineGen.incrementAndGet()
            old = tts
            tts = null
        }
        runCatching { old?.shutdown() }
    }

    companion object {
        private val ENDING_PUNCTUATION = setOf('。', '！', '？', '.', '!', '?', '；', ';')

        /**
         * Normalizes spoken text for neural TTS engines (e.g., Sherpa-ONNX Matcha/VITS):
         * trims stray whitespace and guarantees terminal punctuation so short Chinese phrases
         * have a clean prosodic end boundary and do not repeat/stutter syllables.
         */
        fun normalizeForSpeech(raw: String): String {
            val cleaned = raw.trim().replace(Regex("\\s+"), " ")
            if (cleaned.isEmpty()) return ""
            return if (cleaned.last() in ENDING_PUNCTUATION) cleaned else "$cleaned。"
        }

        private val LUNAR_MONTHS = arrayOf(
            "正月", "二月", "三月", "四月", "五月", "六月",
            "七月", "八月", "九月", "十月", "冬月", "腊月"
        )
        private val LUNAR_DAYS = arrayOf(
            "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
            "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
            "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"
        )

        /** Offline Chinese Lunar date using Android ICU ChineseCalendar (API 24+). */
        fun formatLunarDate(epochMillis: Long = System.currentTimeMillis()): String {
            return runCatching {
                val cal = ChineseCalendar()
                cal.timeInMillis = epochMillis
                val isLeap = cal.get(ChineseCalendar.IS_LEAP_MONTH) == 1
                val monthIdx = cal.get(ChineseCalendar.MONTH).coerceIn(0, 11)
                val dayIdx = (cal.get(ChineseCalendar.DAY_OF_MONTH) - 1).coerceIn(0, 29)
                val prefix = if (isLeap) "闰" else ""
                "农历${prefix}${LUNAR_MONTHS[monthIdx]}${LUNAR_DAYS[dayIdx]}"
            }.getOrDefault("")
        }

        fun formatCurrentTimeAnnouncement(
            calendar: Calendar = Calendar.getInstance(),
            lunarDateText: String? = null
        ): String {
            val month = calendar.get(Calendar.MONTH) + 1
            val day = calendar.get(Calendar.DAY_OF_MONTH)
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            val minute = calendar.get(Calendar.MINUTE)
            val period = when (hour) {
                in 0..5 -> "凌晨"
                in 6..11 -> "上午"
                12 -> "中午"
                in 13..17 -> "下午"
                else -> "晚上"
            }
            val hour12 = when {
                hour == 0 -> 12
                hour > 12 -> hour - 12
                else -> hour
            }
            val weekday = when (calendar.get(Calendar.DAY_OF_WEEK)) {
                Calendar.SUNDAY -> "星期日"
                Calendar.MONDAY -> "星期一"
                Calendar.TUESDAY -> "星期二"
                Calendar.WEDNESDAY -> "星期三"
                Calendar.THURSDAY -> "星期四"
                Calendar.FRIDAY -> "星期五"
                Calendar.SATURDAY -> "星期六"
                else -> ""
            }
            val minuteText = if (minute == 0) "整" else "${minute}分"
            val lunarSuffix = lunarDateText?.takeIf { it.isNotBlank() }?.let { "，$it" }.orEmpty()
            return "现在是${period}${hour12}点${minuteText}，今天是${month}月${day}日，${weekday}${lunarSuffix}"
        }
    }
}
