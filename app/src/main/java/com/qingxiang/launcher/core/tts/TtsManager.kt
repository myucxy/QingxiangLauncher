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
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

enum class TtsEngineStatus(val label: String) {
    INITIALIZING("语音引擎初始化中"),
    READY("中文语音引擎正常"),
    CHINESE_MISSING("缺少中文语音包，请在系统设置中安装"),
    UNAVAILABLE("系统未安装语音朗读引擎")
}

class TtsManager(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stateMutex = Mutex()
    private val utteranceWaiters = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    private val _engineStatus = MutableStateFlow(TtsEngineStatus.INITIALIZING)
    val engineStatus: StateFlow<TtsEngineStatus> = _engineStatus.asStateFlow()

    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var readySignal: CompletableDeferred<Boolean> = CompletableDeferred()
    @Volatile
    private var repeatJob: Job? = null
    @Volatile
    private var focusRequest: AudioFocusRequest? = null

    init {
        initializeEngine()
    }

    fun getDefaultEnginePackage(): String {
        return runCatching { tts?.defaultEngine.orEmpty().trim() }.getOrDefault("")
    }

    @Synchronized
    fun reinitializeEngine(): CompletableDeferred<Boolean> {
        stopAll()
        val oldSignal = readySignal
        if (!oldSignal.isCompleted) {
            oldSignal.complete(false)
        }
        val oldTts = tts
        tts = null
        runCatching { oldTts?.shutdown() }
        return initializeEngine()
    }

    suspend fun reinitializeAndAwaitReady(timeoutMs: Long = 4_500L): Boolean {
        val signal = reinitializeEngine()
        return withTimeoutOrNull(timeoutMs) { signal.await() } == true
    }

    @Synchronized
    fun initializeEngine(): CompletableDeferred<Boolean> {
        if (tts != null) return readySignal
        val localSignal = CompletableDeferred<Boolean>()
        readySignal = localSignal
        _engineStatus.value = TtsEngineStatus.INITIALIZING

        val createdRef = AtomicReference<TextToSpeech?>(null)
        val created = TextToSpeech(context.applicationContext) { status ->
            val engine = createdRef.get()
            synchronized(this@TtsManager) {
                // Ignore stale callbacks from an older shutdown engine instance
                if (engine == null || tts !== engine) {
                    localSignal.complete(false)
                    return@TextToSpeech
                }
                if (status == TextToSpeech.SUCCESS) {
                    val langResult = engine.setLanguage(Locale.SIMPLIFIED_CHINESE)
                    val ok = if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                        langResult == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        val fallback = engine.setLanguage(Locale.CHINA)
                        fallback != TextToSpeech.LANG_MISSING_DATA &&
                            fallback != TextToSpeech.LANG_NOT_SUPPORTED
                    } else {
                        true
                    }

                    if (ok) {
                        configureListener(engine)
                        _engineStatus.value = TtsEngineStatus.READY
                        localSignal.complete(true)
                    } else {
                        _engineStatus.value = TtsEngineStatus.CHINESE_MISSING
                        localSignal.complete(false)
                    }
                } else {
                    // Reset tts = null so subsequent calls can retry initialization
                    runCatching { engine.shutdown() }
                    tts = null
                    _engineStatus.value = TtsEngineStatus.UNAVAILABLE
                    localSignal.complete(false)
                }
            }
        }
        createdRef.set(created)
        tts = created
        return localSignal
    }

    private fun configureListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                utteranceId?.let { utteranceWaiters.remove(it)?.complete(Unit) }
                if (repeatJob?.isActive != true) {
                    abandonAudioFocus()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                utteranceId?.let { utteranceWaiters.remove(it)?.complete(Unit) }
                if (repeatJob?.isActive != true) {
                    abandonAudioFocus()
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                utteranceId?.let { utteranceWaiters.remove(it)?.complete(Unit) }
                if (repeatJob?.isActive != true) {
                    abandonAudioFocus()
                }
            }
        })
    }

    private suspend fun awaitEngineReady(timeoutMs: Long = 2_500L): Boolean {
        if (_engineStatus.value == TtsEngineStatus.READY && tts != null) return true
        if (tts == null) initializeEngine()
        return withTimeoutOrNull(timeoutMs) { readySignal.await() } == true
    }

    fun speakImmediate(
        text: String,
        speechRate: Float = 0.9f,
        isIncomingCall: Boolean = false
    ) {
        val normalized = normalizeForSpeech(text)
        if (normalized.isEmpty()) return
        scope.launch {
            if (isIncomingCall && audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT) {
                return@launch
            }
            if (!awaitEngineReady()) return@launch
            stateMutex.withLock {
                stopRepeatOnlyLocked()
                val engine = tts ?: return@withLock
                val attrs = buildAudioAttributes(isIncomingCall)
                requestAudioFocusLocked(attrs)
                engine.setAudioAttributes(attrs)
                engine.setSpeechRate(speechRate.coerceIn(0.6f, 1.5f))
                val params = Bundle().apply {
                    putInt(
                        TextToSpeech.Engine.KEY_PARAM_STREAM,
                        if (isIncomingCall) AudioManager.STREAM_RING else AudioManager.STREAM_MUSIC
                    )
                }
                engine.speak(normalized, TextToSpeech.QUEUE_FLUSH, params, "qx_${UUID.randomUUID()}")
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
        scope.launch {
            if (audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT) {
                return@launch
            }
            if (!awaitEngineReady(timeoutMs = 3_000L)) return@launch

            stateMutex.withLock {
                stopAllLocked()
                val attrs = buildAudioAttributes(isIncomingCall = true)
                requestAudioFocusLocked(attrs)

                repeatJob = scope.launch {
                    try {
                        val engine = tts ?: return@launch
                        engine.setAudioAttributes(attrs)
                        engine.setSpeechRate(speechRate.coerceIn(0.6f, 1.5f))
                        val params = Bundle().apply {
                            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_RING)
                        }
                        repeat(maxRepeats) { index ->
                            if (!isActive) return@launch
                            val uttId = "qx_call_${UUID.randomUUID()}_$index"
                            val done = CompletableDeferred<Unit>()
                            utteranceWaiters[uttId] = done
                            val rc = engine.speak(normalized, TextToSpeech.QUEUE_FLUSH, params, uttId)
                            if (rc == TextToSpeech.SUCCESS) {
                                withTimeoutOrNull(9_000L) { done.await() }
                            }
                            utteranceWaiters.remove(uttId)
                            if (!isActive) return@launch
                            delay(pauseAfterUtteranceMs)
                        }
                    } finally {
                        abandonAudioFocus()
                    }
                }
            }
        }
    }

    fun stopAll() {
        // Immediate synchronous stop for zero latency when elder answers a call
        repeatJob?.cancel()
        repeatJob = null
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

    @Synchronized
    private fun abandonAudioFocus() {
        focusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }

    fun shutdown() {
        stopAll()
        synchronized(this) {
            runCatching { tts?.shutdown() }
            tts = null
        }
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
