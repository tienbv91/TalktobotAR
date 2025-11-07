// RealtimeSocket.kt
package com.ai.talktobotar.core.realtime

import android.content.Context
import android.util.Base64
import android.util.Log
import com.ai.talktobotar.core.data.config.Config
import com.ai.talktobotar.core.data.di.RealtimeScope
import com.ai.talktobotar.core.data.di.WsClient
import com.ai.talktobotar.core.lang.LangDetector
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

interface RealtimeListener {
    fun onTextDelta(delta: String) {}
    fun onResponseStart() {}
    fun onResponseDone() {}
    fun onSpeaking(levelRmsDb: Float) {}
    fun onUserTranscriptPartial(text: String) {}
    fun onUserTranscriptFinal(text: String) {}
    fun onUserClipReady(localFilePath: String, durationMs: Long) {}
    fun onUserVoiceClip(wavBytes: ByteArray, transcript: String?, durationMs: Int) {}
    fun onError(message: String) {}
}

@Singleton
class RealtimeSocket @Inject constructor(
    @WsClient private val wsClient: OkHttpClient,
    @RealtimeScope private val scope: CoroutineScope,
    private val langDetector: LangDetector
) : WebSocketListener() {

    /* ============================ State ============================ */

    private var ws: WebSocket? = null
    @Volatile private var connected = false
    private val connecting = AtomicBoolean(false)
    private var connectWaiter: CompletableDeferred<Boolean>? = null

    // Audio I/O
    private val sampleRate = 16000
    private val audioIn  = AudioIn(preferredSampleRate = sampleRate, chunkMs = 80)
    private val audioOut = AudioOut(sampleRate = sampleRate)
    private var playbackStarted = false

    // Modes
    @Volatile private var handsFree = true
    private val minCommitMs = 180
    private var bufferedMsSinceStartPTT = 0

    // Half-duplex & barge-in
    @Volatile private var assistantTalking = false
    @Volatile private var forwardMicToServer = false
    private var lastTtsPcmAtMs: Long = 0L
    private var currentResponseId: String? = null
    @Volatile private var hasActiveResponse = false
    private val canceling = AtomicBoolean(false)

    // Playback-aware VAD
    private var lastPlaybackDb = -60f
    private var lastMicDb = -60f
    private var bargeInAccumMs = 0L
    private var bargeInTriggered = false
    private var lastOnLevelAtMs = 0L
    private val BARGE_IN_MIN_DB_DIFF = 12f
    private val BARGE_IN_HOLD_MS    = 240L
    private val OPEN_MIC_AFTER_DUCK_MS = 220L

    // Language control (GLOBAL – BCP-47)
    @Volatile private var preferredLanguage: String? = null
    @Volatile private var currentUserLang: String = "auto"
    private var transcriptBuf = StringBuilder()
    @Volatile private var lastLangLockedAt = 0L
    private val LANG_HOLD_MS = 20_000L

    // Client-side VAD
    private val startSpeakDb = -30f
    private val stopSpeakDb  = -38f
    private var speakingNow = false
    private var framesAbove = 0
    private var framesBelow = 0
    private val speakFramesToStart = 2
    private val speakFramesToStop  = 6

    // Watchdog / reconnect / keepalive
    @Volatile private var lastEventAtMs = 0L
    private var watchdogJob: Job? = null
    private var reconnectJob: Job? = null
    private var softKeepaliveJob: Job? = null
    private val idleKickMs = 45_000L
    private val pollMs = 5_000L

    private var appCtxForHandsFree: Context? = null
    private var lastMicContext: Context? = null

    var listener: RealtimeListener? = null

    /* ===== Text–Audio sync ===== */
    private val textSyncBuffer = StringBuilder()
    private var revealedChars = 0
    private var revealBudgetChars = 0.0
    private var audioSeenThisTurn = false
    private var syncTickerJob: Job? = null
    private var tailTickerJob: Job? = null

    private val CHARS_PER_MS = 0.018
    private val FALLBACK_CHARS_PER_MS = 0.016
    private val REVEAL_TICK_MS = 50L

    // Fallback emit final in hands-free if server final is late
    @Volatile private var waitServerFinal = false

    /* ====== PCM collector để lưu WAV đúng bytes đã gửi lên ====== */
    private var pcmCollector = ByteArrayOutputStream()
    private var collectingPcm = false
    private val channels = 1
    private val bytesPerSample = 2

    /* ====== Preroll (đệm 240ms để không hụt đầu câu) ====== */
    private val PREROLL_MS = 240
    private val preroll = PreRollBuffer(
        maxBytes = (sampleRate * channels * bytesPerSample * PREROLL_MS) / 1000
    )
    private var pendingPrerollFlush = false
    private var prerollFlushed = false

    /* ====== Dedup/turn guards ====== */
    private var uttering = false
    private var utterCommitSent = false
    private var responseRequestedThisTurn = false
    private var finalEmittedThisUtterance = false

    // Turn IDs để chặn duplicate response từ server
    private var turnCounter = 0L
    private var currentTurnId = 0L
    private var responseCreateSentForTurn: Long = -1L

    // Nguồn feed text được chọn cho turn này
    private enum class TextFeed { NONE, OUTPUT_TEXT, GENERIC, OUTPUT_ITEM, AUDIO_TRANSCRIPT }
    private var textFeed: TextFeed = TextFeed.NONE

    // NEW: Khoá mic tuyệt đối khi assistant đang nói (no barge-in)
    @Volatile private var micLockedByTts = false

    // NEW: chống spam response.create
    private var lastResponseCreateAt = 0L

    // NEW: nhớ các assistant item đã thấy để tránh render/tracking trùng
    private val seenAssistantItemIds = LinkedHashSet<String>(32)

    /* ============================ Model pick ============================ */

    private suspend fun pickRealtimeModel(apiKey: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://api.openai.com/v1/models/gpt-4o-mini-realtime-preview")
            .addHeader("Authorization", "Bearer $apiKey")
            .build()
        try {
            wsClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    if (LOG_TRAFFIC) Log.i(TAG, "Model check: gpt-4o-mini-realtime-preview AVAILABLE")
                    return@withContext "gpt-4o-mini-realtime-preview"
                } else {
                    if (LOG_ERRORS) Log.w(TAG, "Model check failed (${resp.code}) -> fallback gpt-4o-realtime-preview")
                }
            }
        } catch (_: Throwable) {}
        return@withContext "gpt-4o-realtime-preview"
    }

    private fun buildWsUrl(model: String) = "wss://api.openai.com/v1/realtime?model=$model"

    /* ============================ Public API ============================ */

    suspend fun connect(apiKey: String = Config.OPENAI_API_KEY): Boolean {
        if (connected) return true
        if (!connecting.compareAndSet(false, true)) return connectWaiter?.await() ?: false

        val waiter = CompletableDeferred<Boolean>()
        connectWaiter = waiter

        val model = runCatching { pickRealtimeModel(apiKey) }.getOrElse { "gpt-4o-realtime-preview" }
        val req = Request.Builder()
            .url(buildWsUrl(model))
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Sec-WebSocket-Protocol", "openai-realtime-v1")
            .addHeader("OpenAI-Beta", "realtime=v1")
            .build()

        ws = wsClient.newWebSocket(req, this)

        val ok = withTimeoutOrNull(10_000L) { waiter.await() } ?: false
        if (!ok) ws?.cancel()
        connecting.set(false)
        return ok
    }

    fun disconnect() {
        stopVoice()
        connected = false
        stopWatchdog()
        stopSoftKeepalive()
        connectWaiter?.complete(false); connectWaiter = null
        ws?.close(1000, "bye")
        ws = null
    }

    fun isConnected(): Boolean = connected

    /** Pin language (e.g. "vi") – null to auto detect. */
    fun setPreferredLanguage(lang: String?) {
        preferredLanguage = lang?.lowercase()
        currentUserLang = preferredLanguage ?: currentUserLang
        if (connected) {
            sendSafe(json {
                put("type", "session.update")
                put("session", json { put("instructions", buildLangAwareInstructions()) })
            })
        }
    }

    /** Toggle hands-free (server VAD OFF; use client VAD). */
    fun setHandsFree(context: Context, enabled: Boolean) {
        handsFree = enabled
        appCtxForHandsFree = context.applicationContext
        forwardMicToServer = enabled && !assistantTalking
        if (!connected) return

        sendSafe(json {
            put("type", "session.update")
            put("session", json {
                put("turn_detection", JSONObject.NULL)
                put("instructions", buildLangAwareInstructions())
            })
        })

        if (enabled) appCtxForHandsFree?.let { startMicStream(it) } else stopVoice()
    }

    /** ASK by TEXT — conversation.item.create + response.create */
    fun askText(prompt: String) {
        if (!connected) { emitError("not_connected"); return }

        cancelActiveResponseIfAny(openMicAfter = false)
        preflightNewTurnCleanup()

        val fast = detectLangFast(prompt)
        val effForThisReq = preferredLanguage ?: fast
        maybeUpdateSessionLangAsync(prompt)

        if (handsFree) forwardMicToServer = false
        ensurePlayback()

        // turn mới cho câu text (socket-level; ViewModel/Repo sẽ gán clientTurnId vào DB)
        currentTurnId = ++turnCounter
        responseCreateSentForTurn = -1L
        responseRequestedThisTurn = false
        utterCommitSent = false
        finalEmittedThisUtterance = false
        uttering = false
        textFeed = TextFeed.NONE

        val userItem = json {
            put("type", "conversation.item.create")
            put("item", json {
                put("type", "message")
                put("role", "user")
                put("content", JSONArray().apply {
                    put(json {
                        put("type", "input_text")
                        put("text", prompt)
                    })
                })
            })
        }
        sendSafe(userItem)

        // chỉ gửi response.create 1 lần / turn
        requestResponseIfNeeded()
    }

    /** PTT start — cancels current response if talking. */
    fun startVoice(context: Context) {
        if (!connected) { emitError("not_connected"); return }
        if (!audioIn.hasPermission(context)) { emitError("mic_permission_missing"); return }
        if (handsFree) setHandsFree(context, false)

        cancelActiveResponseIfAny(openMicAfter = true)
        preflightNewTurnCleanup()

        resetUtteranceFlagsForNewTurn()
        // turn mới cho voice (socket-level)
        currentTurnId = ++turnCounter
        responseCreateSentForTurn = -1L
        textFeed = TextFeed.NONE

        bufferedMsSinceStartPTT = 0
        forwardMicToServer = true
        transcriptBuf = StringBuilder()

        try { listener?.onUserTranscriptPartial("") } catch (_: Throwable) {}

        startMicStream(context.applicationContext)
    }

    /** PTT end */
    fun commitAndRequest() {
        if (!connected) { emitError("not_connected"); return }
        if (handsFree) return
        if (utterCommitSent) return  // dedup

        // Yêu cầu đủ thời gian và đủ byte thực tế đã gửi lên server
        if (bufferedMsSinceStartPTT < minCommitMs || !hasEnoughAudioForServer()) {
            emitError("too_short_press"); stopVoice(); return
        }

        sendSafe(json { put("type", "input_audio_buffer.commit") })
        utterCommitSent = true

        requestResponseIfNeeded()

        if (!finalEmittedThisUtterance && transcriptBuf.toString().trim().isEmpty()) {
            try { listener?.onUserTranscriptFinal("") } catch (_: Throwable) {}
            finalEmittedThisUtterance = true
        }

        commitUtteranceAndSaveWav()
        stopVoice()
    }

    /** Manual interrupt. */
    fun interruptNow() {
        cancelActiveResponseIfAny(openMicAfter = handsFree)
    }

    /** Stop audio in/out. */
    fun stopVoice() {
        audioIn.stop()
        audioOut.stop()
        playbackStarted = false
        bufferedMsSinceStartPTT = 0
        forwardMicToServer = false
        speakingNow = false
        framesAbove = 0
        framesBelow = 0
        bargeInTriggered = false
        bargeInAccumMs = 0L

        collectingPcm = false
        pcmCollector.reset()
        serverBytesThisUtterance = 0            // reset byte counter
        preroll.clear()
        pendingPrerollFlush = false
        prerollFlushed = false
        uttering = false
        utterCommitSent = false

        // clear buffer để không dính byte cũ
        sendSafe(json { put("type", "input_audio_buffer.clear") })
    }

    /* ============================ Internals ============================ */

    private fun resetUtteranceFlagsForNewTurn() {
        uttering = false
        utterCommitSent = false
        responseRequestedThisTurn = false
        finalEmittedThisUtterance = false
        prerollFlushed = false
        pendingPrerollFlush = false
    }

    /** Dọn dẹp trước turn mới */
    private fun preflightNewTurnCleanup() {
        sendSafe(json { put("type", "response.cancel") })
        hasActiveResponse = false
        currentResponseId = null
        micLockedByTts = false

        sendSafe(json { put("type", "input_audio_buffer.clear") })

        resetSyncBuffers()
        responseRequestedThisTurn = false
        utterCommitSent = false
        finalEmittedThisUtterance = false

        // reset bộ nhớ dedup item
        seenAssistantItemIds.clear()
    }

    /** Gửi response.create đúng 1 lần / turn, và ghi nhận turnId */
    private fun requestResponseIfNeeded() {
        if (responseRequestedThisTurn || hasActiveResponse) return
        if (responseCreateSentForTurn == currentTurnId) return

        val now = System.currentTimeMillis()
        if (now - lastResponseCreateAt < 150) return
        lastResponseCreateAt = now

        sendSafe(json { put("type", "response.cancel") })

        val lang = (preferredLanguage ?: currentUserLang).lowercase()
        sendSafe(buildResponseCreate(lang))
        responseRequestedThisTurn = true
        responseCreateSentForTurn = currentTurnId
    }

    private fun cancelActiveResponseIfAny(openMicAfter: Boolean) {
        if (!assistantTalking || !hasActiveResponse) {
            resetSyncBuffers()
            forwardMicToServer = if (handsFree) openMicAfter else false
            return
        }
        if (!canceling.compareAndSet(false, true)) return

        try { audioOut.stop() } catch (_: Throwable) {}
        playbackStarted = false

        sendSafe(json {
            put("type", "response.cancel")
            currentResponseId?.let { put("response_id", it) }
        })

        assistantTalking = false
        hasActiveResponse = false
        currentResponseId = null
        lastTtsPcmAtMs = 0L
        bargeInTriggered = true
        forwardMicToServer = if (handsFree) openMicAfter else false
        resetSyncBuffers()

        scope.launch {
            delay(OPEN_MIC_AFTER_DUCK_MS)
            forwardMicToServer = true
            canceling.set(false)
        }
    }

    private fun resetSyncBuffers() {
        cancelSyncTicker()
        cancelTailTicker()
        textSyncBuffer.setLength(0)
        revealedChars = 0
        revealBudgetChars = 0.0
        audioSeenThisTurn = false
    }

    private fun startMicStream(context: Context) {
        ensurePlayback()
        if (audioIn.isRunning()) return

        lastMicContext = context.applicationContext

        audioIn.start(
            scope = scope,
            context = context,
            onChunk = { pcm ->
                preroll.write(pcm)
                val ms = ((pcm.size / 2.0) / sampleRate.toDouble() * 1000.0).roundToInt()

                val gate = when {
                    micLockedByTts -> false
                    assistantTalking && handsFree && !bargeInTriggered -> false
                    handsFree -> speakingNow
                    else -> forwardMicToServer
                }

                if (gate) {
                    if (pendingPrerollFlush && !prerollFlushed) {
                        flushPrerollToServerAndCollector()
                        prerollFlushed = true
                        pendingPrerollFlush = false
                    }

                    bufferedMsSinceStartPTT += max(ms, 0)
                    appendAndCollect(pcm)
                }
            },
            onLevel = { db ->
                lastMicDb = db
                listener?.onSpeaking(db)

                if (micLockedByTts) {
                    forwardMicToServer = false
                    return@start
                }

                if (handsFree) {
                    if (!speakingNow) {
                        if (db >= startSpeakDb) {
                            framesAbove++
                            if (framesAbove >= speakFramesToStart) {
                                speakingNow = true
                                framesBelow = 0
                                bufferedMsSinceStartPTT = 0
                                startUtteranceCapture()
                            }
                        } else framesAbove = 0
                    } else {
                        if (db <= stopSpeakDb) {
                            framesBelow++
                            if (framesBelow >= speakFramesToStop) {
                                speakingNow = false
                                framesAbove = 0
                                if (bufferedMsSinceStartPTT >= minCommitMs && !utterCommitSent && hasEnoughAudioForServer()) {
                                    sendSafe(json { put("type", "input_audio_buffer.commit") })
                                    utterCommitSent = true
                                    requestResponseIfNeeded()

                                    val snapshot = transcriptBuf.toString().trim()
                                    if (!finalEmittedThisUtterance) {
                                        if (snapshot.isNotEmpty()) {
                                            waitServerFinal = true
                                            scope.launch {
                                                delay(400L)
                                                if (waitServerFinal && !finalEmittedThisUtterance) {
                                                    try { listener?.onUserTranscriptFinal(snapshot) } catch (_: Throwable) {}
                                                    transcriptBuf.setLength(0)
                                                    finalEmittedThisUtterance = true
                                                }
                                            }
                                        } else {
                                            try { listener?.onUserTranscriptFinal("") } catch (_: Throwable) {}
                                            finalEmittedThisUtterance = true
                                        }
                                    }
                                    commitUtteranceAndSaveWav()
                                } else {
                                    // Không đủ dữ liệu: không commit, reset sạch
                                    try { if (!finalEmittedThisUtterance) listener?.onUserTranscriptFinal("") } catch (_: Throwable) {}
                                    finalEmittedThisUtterance = true
                                }
                                bufferedMsSinceStartPTT = 0
                            }
                        } else framesBelow = 0
                    }
                    forwardMicToServer = false
                    return@start
                }

                if (!speakingNow) {
                    if (db >= startSpeakDb) {
                        framesAbove++
                        if (framesAbove >= speakFramesToStart) {
                            speakingNow = true
                            framesBelow = 0
                            forwardMicToServer = true
                            startUtteranceCapture()
                        }
                    } else framesAbove = 0
                } else {
                    if (db <= stopSpeakDb) {
                        framesBelow++
                        if (framesBelow >= speakFramesToStop) {
                            speakingNow = false
                            framesAbove = 0
                            if (!handsFree) forwardMicToServer = false
                        }
                    } else framesBelow = 0
                }
            },
            onError = { msg -> emitError("mic:$msg") }
        )
    }

    /* ===== PCM capture helpers ===== */

    // ====== COUNTER: byte đã gửi lên server cho utterance hiện tại ======
    private var serverBytesThisUtterance = 0
    private val MIN_SERVER_MS = 120  // phải >=100ms (yêu cầu của server)
    private val MIN_SERVER_BYTES: Int
        get() = (sampleRate * channels * bytesPerSample * MIN_SERVER_MS) / 1000
    private fun hasEnoughAudioForServer(): Boolean = serverBytesThisUtterance >= MIN_SERVER_BYTES

    private fun startUtteranceCapture() {
        sendSafe(json { put("type", "input_audio_buffer.clear") })

        uttering = true
        utterCommitSent = false
        responseRequestedThisTurn = false
        finalEmittedThisUtterance = false
        collectingPcm = true
        pcmCollector.reset()
        pendingPrerollFlush = true
        prerollFlushed = false

        serverBytesThisUtterance = 0   // reset bộ đếm byte

        try { listener?.onUserTranscriptPartial("") } catch (_: Throwable) {}
    }

    private fun flushPrerollToServerAndCollector() {
        val pre = preroll.dumpAndClear()
        if (pre.isEmpty()) return
        val b64 = Base64.encodeToString(pre, Base64.NO_WRAP)
        sendSafe(json {
            put("type", "input_audio_buffer.append")
            put("audio", b64)
        })
        serverBytesThisUtterance += pre.size
        if (collectingPcm) {
            pcmCollector.write(pre)
        }
    }

    private fun appendAndCollect(pcm: ByteArray) {
        if (!uttering) return
        val b64 = Base64.encodeToString(pcm, Base64.NO_WRAP)
        sendSafe(json {
            put("type", "input_audio_buffer.append")
            put("audio", b64)
        })
        serverBytesThisUtterance += pcm.size
        if (collectingPcm) {
            pcmCollector.write(pcm)
        }
    }

    private fun commitUtteranceAndSaveWav() {
        if (!collectingPcm) return
        collectingPcm = false
        pendingPrerollFlush = false
        preroll.clear()
        prerollFlushed = false
        uttering = false

        val pcm = pcmCollector.toByteArray()
        pcmCollector.reset()

        val durationMs = ((pcm.size / (channels * bytesPerSample).toFloat()) / sampleRate * 1000).toLong()
        val ctx = lastMicContext ?: appCtxForHandsFree
        val wavFile = writePcm16ToWav(pcm, sampleRate, channels, ctx)

        try { listener?.onUserClipReady(wavFile.absolutePath, durationMs) } catch (_: Throwable) {}
    }

    private fun writePcm16ToWav(pcm: ByteArray, sampleRate: Int, channels: Int, ctx: Context?): File {
        val base = ctx?.cacheDir ?: File(".")
        val dir = File(base, "voice_clips").apply { if (!exists()) mkdirs() }
        val f = File(dir, "clip_${System.currentTimeMillis()}.wav")

        val byteRate = sampleRate * channels * 2
        DataOutputStream(FileOutputStream(f)).use { out ->
            fun writeIntLE(v: Int)   { out.write(byteArrayOf((v).toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())) }
            fun writeShortLE(v: Int) { out.write(byteArrayOf((v).toByte(), (v shr 8).toByte())) }
            out.writeBytes("RIFF"); writeIntLE(pcm.size + 36)
            out.writeBytes("WAVE")
            out.writeBytes("fmt "); writeIntLE(16); writeShortLE(1)
            writeShortLE(channels); writeIntLE(sampleRate); writeIntLE(byteRate)
            writeShortLE(channels * 2); writeShortLE(16)
            out.writeBytes("data"); writeIntLE(pcm.size); out.write(pcm)
        }
        return f
    }

    private fun ensurePlayback() {
        if (!playbackStarted) {
            audioOut.start()
            playbackStarted = true
            audioOut.volume = 0.75f
        }
    }

    /* ========== GLOBAL BCP-47 language pinning ========== */

    private fun displayNameFor(tag: String): String {
        if (tag.isBlank() || tag.equals("auto", true)) return "the user's input language"
        val loc = Locale.forLanguageTag(tag)
        val self = loc.getDisplayName(loc).ifBlank { loc.getDisplayName() }
        return self.ifBlank { tag.lowercase() }
    }

    private fun buildLangAwareInstructions(): String {
        val tag = preferredLanguage ?: currentUserLang
        return if (tag.equals("auto", true) || tag.isBlank()) {
            "Mirror the user's input language exactly. Keep responses concise unless asked. Do not switch languages unless the user asks."
        } else {
            val dn = displayNameFor(tag)
            "You must respond strictly in $dn (language code: $tag). Keep responses concise unless asked. Do not switch languages unless the user asks."
        }
    }

    private fun buildResponseCreate(@Suppress("UNUSED_PARAMETER") lang: String): JSONObject {
        return json {
            put("type", "response.create")
            put("response", json {
                put("modalities", JSONArray().put("text").put("audio"))
                put("instructions", buildLangAwareInstructions())
            })
        }
    }

    private fun maybeUpdateSessionLangAsync(text: String) {
        if (preferredLanguage != null) return
        val now = System.currentTimeMillis()
        if (now - lastLangLockedAt < LANG_HOLD_MS) return

        val snippet = text.take(200)
        scope.launch {
            val detected = langDetector.detect(snippet)
            val raw = detected?.substringBefore(';')?.trim().orEmpty()
            val tag = raw.lowercase()
            val valid = tag.isNotBlank() && tag != "und"

            if (valid && tag != currentUserLang && !assistantTalking) {
                currentUserLang = tag
                lastLangLockedAt = System.currentTimeMillis()
                sendSafe(json {
                    put("type", "session.update")
                    put("session", json { put("instructions", buildLangAwareInstructions()) })
                })
            }
        }
    }

    /* ============================ Watchdog / Keepalive ============================ */

    private fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (connected) {
                val idle = System.currentTimeMillis() - lastEventAtMs
                if (idle > idleKickMs) ws?.cancel()
                delay(pollMs)
            }
        }
    }

    private fun stopWatchdog() {
        watchdogJob?.cancel(); watchdogJob = null
    }

    private fun startSoftKeepalive() {
        softKeepaliveJob?.cancel()
        softKeepaliveJob = scope.launch {
            while (connected) {
                delay(25_000L)
                sendSafe(json { put("type", "session.update"); put("session", JSONObject()) })
            }
        }
    }

    private fun stopSoftKeepalive() {
        softKeepaliveJob?.cancel(); softKeepaliveJob = null
    }

    private fun scheduleReconnect() {
        if (reconnectJob?.isActive == true || connected) return
        reconnectJob = scope.launch {
            var backoff = 1000L
            repeat(8) {
                if (connected) return@launch
                val jitter = Random.nextLong(0, 400)
                delay(backoff + jitter)
                val ok = runCatching { connect() }.getOrDefault(false)
                if (ok) return@launch
                backoff = (backoff * 2).coerceAtMost(30_000L)
            }
        }
    }

    /* =============================== WebSocket =============================== */

    override fun onOpen(webSocket: WebSocket, response: Response) {
        connected = true
        lastEventAtMs = System.currentTimeMillis()
        connectWaiter?.complete(true); connectWaiter = null

        sendSafe(json {
            put("type", "session.update")
            put("session", json {
                put("voice", "verse")
                put("modalities", JSONArray().put("audio").put("text"))
                put("input_audio_format", "pcm16")
                put("output_audio_format", "pcm16")
                put("instructions", buildLangAwareInstructions())
                put("turn_detection", JSONObject.NULL)
                put("input_audio_transcription", json { put("model", "gpt-4o-mini-transcribe") })
            })
        })

        preflightNewTurnCleanup()
        forwardMicToServer = handsFree && !assistantTalking

        startWatchdog()
        startSoftKeepalive()

        if (handsFree && appCtxForHandsFree != null && !audioIn.isRunning()) {
            startMicStream(appCtxForHandsFree!!)
        }
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
        connected = false
        connectWaiter?.complete(false); connectWaiter = null
        stopVoice()
        stopWatchdog()
        stopSoftKeepalive()
        forwardMicToServer = false
        assistantTalking = false
        hasActiveResponse = false
        micLockedByTts = false
        resetSyncBuffers()
        scheduleReconnect()
        if (LOG_ERRORS) Log.w(TAG, "WS closed code=$code reason=${pp(reason)}")
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        connected = false
        connectWaiter?.complete(false); connectWaiter = null
        stopVoice()
        stopWatchdog()
        stopSoftKeepalive()
        forwardMicToServer = false
        assistantTalking = false
        hasActiveResponse = false
        micLockedByTts = false
        resetSyncBuffers()
        scheduleReconnect()
        if (LOG_ERRORS) {
            val body = runCatching { response?.body?.string() }.getOrNull()
            Log.e(TAG, "WS failure code=${response?.code} msg=${t.message} body=${pp(body)}")
        }
        emitError("WS fail ${response?.code}: ${t.message}")
    }

    /* ---------- response_id helpers & filters ---------- */

    private fun evResponseId(ev: JSONObject): String? =
        ev.optString("response_id", null)
            ?: ev.optJSONObject("response")?.optString("id", null)

    private fun isStreamDeltaType(type: String): Boolean {
        return type.startsWith("response.") && (
                type.endsWith(".delta") ||
                        type.endsWith(".done")  ||
                        type == "response.delta" ||
                        type == "response.output_text.delta" ||
                        type == "response.audio.delta" ||
                        type == "response.audio_transcript.delta"
                )
    }

    private fun shouldAccept(ev: JSONObject): Boolean {
        val rid = evResponseId(ev)
        if (currentResponseId == null) return true
        if (rid == null) return true
        return rid == currentResponseId
    }

    private fun acceptFirstDeltaIfNeeded(ev: JSONObject) {
        if (currentResponseId != null) return
        val rid = evResponseId(ev) ?: return
        currentResponseId = rid
        ensurePlayback()
        assistantTalking = true
        hasActiveResponse = true
        micLockedByTts = true
        speakingNow = false
        framesAbove = 0
        framesBelow = 0
        forwardMicToServer = false
        bargeInTriggered = false
        bargeInAccumMs = 0L
        textFeed = TextFeed.NONE
        listener?.onResponseStart()
        resetSyncBuffers()
        startSyncTicker()
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        lastEventAtMs = System.currentTimeMillis()
        if (LOG_TRAFFIC) Log.i(TAG, "← RES: ${pp(text)}")

        try {
            val ev = JSONObject(text)
            val type = ev.optString("type", "")

            // Dedup theo response_id
            if (isStreamDeltaType(type) && !shouldAccept(ev)) {
                if (LOG_TRAFFIC) Log.i(TAG, "Skip delta from stale responseId=${evResponseId(ev)} keep=$currentResponseId")
                return
            }

            when {
                // ====== Conversational mirror events từ server – bỏ qua nếu trùng item đã thấy
                type == "conversation.item.created" || type == "conversation.item.updated" -> {
                    val item = ev.optJSONObject("item")
                    val role = item?.optString("role")
                    val id = item?.optString("id")
                    if (role == "assistant" && !id.isNullOrEmpty()) {
                        if (seenAssistantItemIds.contains(id)) {
                            // đã render từ stream; bỏ qua để tránh “1 item nữa”
                            return
                        } else {
                            // đánh dấu để nếu UI của bạn đồng bộ sổ hội thoại ở nơi khác, vẫn không nhân đôi
                            seenAssistantItemIds.add(id)
                        }
                    }
                    return
                }

                // ===== response.created
                type == "response.created" -> {
                    val rid = ev.optJSONObject("response")?.optString("id", null)

                    if (currentResponseId == null && !hasActiveResponse) {
                        ensurePlayback()
                        assistantTalking = true
                        hasActiveResponse = true
                        micLockedByTts = true
                        speakingNow = false
                        framesAbove = 0
                        framesBelow = 0
                        forwardMicToServer = false
                        bargeInTriggered = false
                        bargeInAccumMs = 0L
                        currentResponseId = rid
                        textFeed = TextFeed.NONE
                        listener?.onResponseStart()

                        resetSyncBuffers()
                        startSyncTicker()
                    } else if (rid != null && rid != currentResponseId) {
                        if (LOG_ERRORS) Log.w(TAG, "Late response.created -> cancel rid=$rid keep=$currentResponseId")
                        sendSafe(json {
                            put("type", "response.cancel")
                            put("response_id", rid)
                        })
                    }
                }

                // ===== Primary: output_text delta
                type == "response.output_text.delta" -> {
                    acceptFirstDeltaIfNeeded(ev)
                    val d = ev.optString("delta")
                    if (!d.isNullOrEmpty()) {
                        textFeed = TextFeed.OUTPUT_TEXT
                        textSyncBuffer.append(d); revealFromBudget()
                    }
                }

                // ===== Fallback: generic text delta
                type == "response.delta" || type == "response.content.delta" -> {
                    acceptFirstDeltaIfNeeded(ev)
                    if (textFeed != TextFeed.OUTPUT_TEXT) {
                        val d = ev.optJSONObject("delta")?.optString("text")
                        if (!d.isNullOrEmpty()) {
                            textFeed = TextFeed.GENERIC
                            textSyncBuffer.append(d); revealFromBudget()
                        }
                    }
                }

                // ===== Assistant TTS transcript
                type == "response.audio_transcript.delta" -> {
                    acceptFirstDeltaIfNeeded(ev)
                    ev.optString("delta")?.takeIf { it.isNotEmpty() }?.let { d ->
                        if (textFeed == TextFeed.NONE) textFeed = TextFeed.AUDIO_TRANSCRIPT
                        textSyncBuffer.append(d); revealFromBudget()
                    }
                }
                type == "response.audio_transcript.done" -> {
                    ev.optString("transcript")?.takeIf { it.isNotEmpty() }?.let { final ->
                        if (final.length > textSyncBuffer.length) {
                            textSyncBuffer.append(final.substring(textSyncBuffer.length))
                            revealFromBudget()
                        }
                    }
                }

                // ===== Assistant PCM audio
                type == "response.audio.delta" || type.endsWith(".audio.delta") -> {
                    acceptFirstDeltaIfNeeded(ev)
                    val b64 = ev.optString("audio", ev.optString("delta", ""))
                    if (b64.isNotEmpty()) {
                        val pcm = Base64.decode(b64, Base64.DEFAULT)
                        ensurePlayback()
                        lastTtsPcmAtMs = System.currentTimeMillis()
                        audioOut.offerPcm(pcm)

                        lastPlaybackDb = computePcmDb(pcm)

                        audioSeenThisTurn = true
                        val samples = pcm.size / 2.0
                        val ms = (samples / sampleRate) * 1000.0
                        revealBudgetChars += ms * CHARS_PER_MS
                        revealFromBudget()
                    }
                }

                // ===== User STT (partial)
                type == "input_audio_transcription.delta" || type.endsWith(".input_audio_transcription.delta") -> {
                    ev.optString("delta")?.let { d ->
                        try { listener?.onUserTranscriptPartial(d) } catch (_: Throwable) {}
                        transcriptBuf.append(d)
                        if (preferredLanguage == null && transcriptBuf.length >= 12 && !assistantTalking) {
                            maybeUpdateSessionLangAsync(transcriptBuf.toString())
                        }
                    }
                }

                // ===== User STT (final)
                type == "input_audio_transcription.completed" || type.endsWith(".input_audio_transcription.completed") -> {
                    ev.optString("transcript")?.let { t ->
                        if (!finalEmittedThisUtterance) {
                            try { listener?.onUserTranscriptFinal(t) } catch (_: Throwable) {}
                            finalEmittedThisUtterance = true
                        }
                        waitServerFinal = false
                        transcriptBuf.setLength(0)
                    }
                }

                // ===== done
                type == "response.completed" || type == "response.done" || type.endsWith(".done") -> {
                    if (!shouldAccept(ev)) return

                    val resp = ev.optJSONObject("response")
                    val status = resp?.optString("status")

                    if (status == "failed") {
                        val err = resp.optJSONObject("status_details")?.optJSONObject("error")
                        val msg  = err?.optString("message") ?: "response_failed"
                        if (LOG_ERRORS) Log.e(TAG, "response.failed: ${pp(msg)} raw=${pp(text)}")
                        emitError(msg)
                        hasActiveResponse = false
                        currentResponseId = null
                        startTailTickerAndFinishWhenDone() // vẫn kết thúc turn
                    } else {
                        // Ghi nhớ các item id đã output để tránh render lại nếu server mirror conversation
                        val out = resp?.optJSONArray("output")
                        if (out != null) {
                            for (i in 0 until out.length()) {
                                val item = out.optJSONObject(i) ?: continue
                                val role = item.optString("role", "")
                                val id   = item.optString("id", "")
                                if (role == "assistant" && id.isNotEmpty()) {
                                    seenAssistantItemIds.add(id)
                                }
                            }
                        }
                        // Chỉ fallback lấy text nếu CHƯA có delta nào, tránh tạo “item mới”
                        val noTextShownYet = (textSyncBuffer.isEmpty())
                        if (noTextShownYet) {
                            extractFinalTextFromResponse(ev)?.let { finalText ->
                                if (finalText.isNotEmpty()) {
                                    textSyncBuffer.append(finalText)
                                    revealFromBudget(forceAll = true)
                                }
                            }
                        }
                        hasActiveResponse = false
                        currentResponseId = null
                        startTailTickerAndFinishWhenDone()
                    }
                }

                // ===== error
                type == "error" -> {
                    val err = ev.optJSONObject("error")
                    val code = err?.optString("code")
                    val msg  = err?.optString("message")
                    if (code == "response_cancel_not_active") {
                        if (LOG_ERRORS) Log.w(TAG, "cancel ignored: no active response")
                        hasActiveResponse = false
                        assistantTalking = false
                        micLockedByTts = false
                        currentResponseId = null
                        return
                    }
                    if (LOG_ERRORS) Log.e(TAG, "server.error code=$code msg=${pp(msg)} raw=${pp(text)}")
                    emitError(msg ?: "server_error")
                }
            }
        } catch (t: Throwable) {
            if (LOG_ERRORS) Log.e(TAG, "Parse error: ${t.message} raw=${pp(text)}")
        }
    }

    /* ============= Text–Audio reveal helpers ============= */

    private fun startSyncTicker() {
        cancelSyncTicker()
        syncTickerJob = scope.launch {
            while (isActive && assistantTalking) {
                delay(REVEAL_TICK_MS)
                val nothingLeft = (textSyncBuffer.length <= revealedChars)
                if (!nothingLeft) {
                    val noRecentPcm = (System.currentTimeMillis() - lastTtsPcmAtMs) > 120
                    if (!audioSeenThisTurn) {
                        revealBudgetChars += REVEAL_TICK_MS * FALLBACK_CHARS_PER_MS
                    } else if (noRecentPcm) {
                        revealBudgetChars += REVEAL_TICK_MS * FALLBACK_CHARS_PER_MS
                    }
                }
                revealFromBudget()
            }
        }
    }

    private fun cancelSyncTicker() {
        syncTickerJob?.cancel()
        syncTickerJob = null
    }

    private fun startTailTickerAndFinishWhenDone() {
        cancelTailTicker()
        tailTickerJob = scope.launch {
            val start = System.currentTimeMillis()
            while (isActive) {
                val allRevealed = revealedChars >= textSyncBuffer.length
                if (allRevealed) break
                revealBudgetChars += REVEAL_TICK_MS * FALLBACK_CHARS_PER_MS
                revealFromBudget()
                delay(REVEAL_TICK_MS)
                if (System.currentTimeMillis() - start > 4000) break
            }
            if (revealedChars < textSyncBuffer.length) {
                val tail = textSyncBuffer.substring(revealedChars)
                if (tail.isNotEmpty()) listener?.onTextDelta(tail)
                revealedChars = textSyncBuffer.length
            }
            finishTurnNow()
        }
    }

    private fun cancelTailTicker() {
        tailTickerJob?.cancel()
        tailTickerJob = null
    }

    private fun finishTurnNow() {
        cancelSyncTicker()
        cancelTailTicker()
        assistantTalking = false
        bargeInTriggered = false
        bargeInAccumMs = 0L
        listener?.onResponseDone()

        val tail = if (lastTtsPcmAtMs > 0L)
            (lastTtsPcmAtMs + 300L - System.currentTimeMillis()).coerceAtLeast(0L)
        else 0L
        val wait = tail + 120L
        scope.launch {
            delay(wait)
            micLockedByTts = false
            if (handsFree) {
                forwardMicToServer = true
            }
        }

        responseRequestedThisTurn = false
    }

    private fun revealFromBudget(forceAll: Boolean = false) {
        if (forceAll) {
            val tail = textSyncBuffer.substring(revealedChars)
            if (tail.isNotEmpty()) listener?.onTextDelta(tail)
            revealedChars = textSyncBuffer.length
            return
        }
        val shouldHave = kotlin.math.floor(revealBudgetChars).toInt()
        val remaining = textSyncBuffer.length - revealedChars
        val want = (shouldHave - revealedChars).coerceAtMost(remaining)
        if (want > 0) {
            val chunk = textSyncBuffer.substring(revealedChars, revealedChars + want)
            listener?.onTextDelta(chunk)
            revealedChars += want
        }
    }

    /* ================================ Utils ================================ */

    private fun computePcmDb(pcm: ByteArray): Float {
        val n = pcm.size / 2
        if (n <= 0) return -60f
        var sum = 0.0
        var i = 0
        while (i < pcm.size) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt() shl 8
            val s = (hi or lo).toShort().toInt()
            sum += (s * s).toDouble()
            i += 2
        }
        val rms = sqrt(sum / n)
        val norm = (rms / 32767.0).coerceAtLeast(1e-6)
        return (20.0 * log10(norm)).toFloat()
    }

    private fun parseItemForText(item: JSONObject): String? =
        when (item.optString("type", "")) {
            "text", "output_text" -> item.optString("text", "")
            "message" -> {
                val content = item.optJSONArray("content") ?: return null
                val sb = StringBuilder()
                for (i in 0 until content.length()) {
                    val c = content.optJSONObject(i) ?: continue
                    when (c.optString("type", "")) {
                        "text", "output_text" -> {
                            val t = c.optString("text", "")
                            if (t.isNotEmpty()) { if (sb.isNotEmpty()) sb.append('\n'); sb.append(t) }
                        }
                        "audio" -> {
                            val tr = c.optString("transcript", "")
                            if (tr.isNotEmpty()) { if (sb.isNotEmpty()) sb.append('\n'); sb.append(tr) }
                        }
                    }
                }
                if (sb.isNotEmpty()) sb.toString() else null
            }
            "audio" -> item.optString("transcript", "")
            else -> null
        }

    private fun extractFinalTextFromResponse(ev: JSONObject): String? {
        val resp = ev.optJSONObject("response") ?: return null
        val out = resp.optJSONArray("output") ?: return null
        val sb = StringBuilder()
        for (i in 0 until out.length()) {
            val item = out.optJSONObject(i) ?: continue
            val t = parseItemForText(item)
            if (!t.isNullOrEmpty()) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(t)
            }
        }
        return if (sb.isNotEmpty()) sb.toString() else null
    }

    private fun sendSafe(obj: JSONObject) {
        val s = ws
        val payload = obj.toString()
        if (LOG_TRAFFIC) Log.i(TAG, "→ REQ: ${pp(payload)}")
        if (s == null) {
            if (LOG_ERRORS) Log.e(TAG, "send failed (socket=null), type=${obj.optString("type")}")
            return
        }
        val ok = runCatching { s.send(payload) }.getOrDefault(false)
        if (!ok && LOG_ERRORS) {
            Log.e(TAG, "send failed, type=${obj.optString("type")} bytes=${payload.length}")
        }
    }

    private inline fun json(block: JSONObject.() -> Unit): JSONObject = JSONObject().apply(block)

    private fun emitError(msg: String) { listener?.onError(msg) }

    // Ước lượng nhanh khi askText()
    private fun detectLangFast(s: String): String {
        val str = s.trim()
        if (str.isEmpty()) return "auto"

        val viRegex = Regex("[ăâđêôơưÀÁÂÃÈÉÊÌÍÒÓÔÕÙÚĂÂÊÔƠƯàáâãèéêìíóôõùúăâêôơưằắẳẵặầấẩẫậèéẻẽẹềếểễệòóỏõọồốổỗộờớởỡùúủũụừứửữựìíỉĩịỳýỷỹỵ]")
        if (viRegex.containsMatchIn(str)) return "vi"

        val ascii = Normalizer.normalize(str, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
            .lowercase()

        val viTokens = setOf(
            "toi","ban","anh","em","chi","co","chu","cau","khong","duoc","rat","cam","on",
            "chao","xin","gia","gi","la","cua","voi","thay","nhu","nao","nhieu","it","mot",
            "ngay","nay","mai","sao","the","dang","lam","gi","o","dau","khach","hang",
            "tu","viet","nam","tieng","viet"
        )
        val words = ascii.split(Regex("\\W+")).filter { it.length >= 2 }
        val viHits = words.count { it in viTokens }
        if (viHits >= 2) return "vi"

        if (str.any { it.code in 0x3040..0x30FF || it.code in 0x4E00..0x9FFF }) return "ja"
        if (str.any { it.code in 0xAC00..0xD7AF }) return "ko"
        if (str.any { it.code in 0x4E00..0x9FFF }) return "zh"
        if (str.any { it.code in 0x0E00..0x0E7F }) return "th"
        if (str.any { it.code in 0x0600..0x06FF }) return "ar"
        if (str.any { it.code in 0x0400..0x04FF }) return "ru"
        if (Regex("[ñáéíóúÑÁÉÍÓÚ]").containsMatchIn(str)) return "es"

        return "en"
    }

    private fun pp(s: String?, max: Int = MAX_LOG_CHARS): String {
        if (s == null) return "null"
        val clean = s.replace("\n", "\\n")
        return if (clean.length <= max) clean else clean.substring(0, max) + "…(${clean.length})"
    }

    companion object {
        private const val TAG = "RealtimeSocket"
        private const val LOG_TRAFFIC = true
        private const val LOG_ERRORS  = true
        private const val MAX_LOG_CHARS = 2000
    }
}

/* ======= Preroll buffer đơn giản (vòng lặp) ======= */
private class PreRollBuffer(private val maxBytes: Int) {
    private val baos = ByteArrayOutputStream(maxBytes + 1024)

    @Synchronized
    fun write(bytes: ByteArray) {
        baos.write(bytes)
        trimIfNeeded()
    }

    @Synchronized
    fun dumpAndClear(): ByteArray {
        val data = baos.toByteArray()
        baos.reset()
        return data
    }

    @Synchronized
    fun clear() {
        baos.reset()
    }

    @Synchronized
    private fun trimIfNeeded() {
        val data = baos.toByteArray()
        if (data.size <= maxBytes) return
        val drop = data.size - maxBytes
        baos.reset()
        baos.write(data, drop, data.size - drop)
    }
}
