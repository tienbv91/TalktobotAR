package com.ai.talktobotar.feature.chat.presentation

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.map
import com.ai.talktobotar.core.data.db.dao.MessageDao
import com.ai.talktobotar.core.data.db.dto.MessageLite
import com.ai.talktobotar.core.data.repository.AssistantRepository
import com.ai.talktobotar.core.data.repository.ChatRepository
import com.ai.talktobotar.core.realtime.RealtimeListener
import com.ai.talktobotar.core.realtime.RealtimeSocket
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Hàng UI có id ổn định (dùng làm key trong LazyColumn) */
data class UiRow(val id: Long, val msg: UiMessage)

/**
 * Có baseKey để “cặp” với sortKey-base của DB.
 * Khi Paging đã chứa assistant (final) cùng baseKey, bubble live sẽ bị gỡ.
 */
data class UiMessage(
    val role: String,
    val text: String,
    val inputMode: String? = null,   // "voice" | "image" | "text" | null
    val asrProcessMs: Long = 0,
    val clipPath: String? = null,
    val clipDurationMs: Long? = null,
    val baseKey: Long? = null
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val repo: AssistantRepository,
    private val realtime: RealtimeSocket,
    private val chatDbRepo: ChatRepository,
    private val messageDao: MessageDao
) : ViewModel() {

    /* ------------ High-level UI states ------------ */
    private val _connected   = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _speaking    = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private val _audioLevel  = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _streaming   = MutableStateFlow(false)
    val streaming: StateFlow<Boolean> = _streaming.asStateFlow()

    private val _userPartial = MutableStateFlow<String?>(null)
    val userPartial: StateFlow<String?> = _userPartial.asStateFlow()

    private val _handsFree   = MutableStateFlow(false)
    val handsFree: StateFlow<Boolean> = _handsFree.asStateFlow()

    private val threadId = MutableStateFlow<Long?>(null)
    val currentThreadId: Long? get() = threadId.value

    /* ------------ In-memory live timeline (để hiển thị ngay khi stream) ------------ */
    private val _liveMessages = MutableStateFlow<List<UiMessage>>(emptyList())
    val liveMessages: StateFlow<List<UiMessage>> = _liveMessages.asStateFlow()

    /* ------------ Turn state (ổn định sortKey) ------------ */
    private var currentBaseSortKey: Long? = null
    private var currentUserDraftId: Long? = null
    private var currentAssistantDraftId: Long? = null
    private var lastUserVoiceIndex: Int? = null

    // Turn/Utterance identifiers (để neo vào DB)
    private var currentClientTurnId: Long? = null
    private fun newClientTurnId(): Long =
        (System.currentTimeMillis() shl 20) or (Random.nextInt(1 shl 20).toLong())

    private fun newUtteranceLocalId(): String =
        "utt-${System.currentTimeMillis()}-${Random.nextInt()}"

    // Voice timing (ASR)
    private var asrStartMs: Long? = null
    private var sawPartialInThisUtterance = false

    // Pending clip (khi clip xong trước transcript)
    private var pendingClipPath: String? = null
    private var pendingClipDurationMs: Long? = null

    // Delta buffer (UI mượt + DB throttled)
    private val pendingDelta = StringBuilder()
    private var flushJob: Job? = null
    private val flushIntervalMs = 40L

    // ====== Guard kết nối để auto-connect an toàn ======
    @Volatile private var connecting = false
    private var connectJob: Job? = null

    /** Gọi nhiều lần cũng an toàn; chỉ connect 1 lần, có thể thêm retry/backoff nếu muốn */
    fun ensureConnected() {
        if (_connected.value || connecting) return
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            connecting = true
            try {
                val ok = runCatching { realtime.connect() }.getOrDefault(false)
                _connected.value = ok
            } finally {
                connecting = false
            }
        }
    }

    /* ------------ Paging (FINAL-only, ASC), map -> UiRow ------------ */
    val pagingUi: Flow<PagingData<UiRow>> =
        threadId
            .flatMapLatest { tid ->
                if (tid == null || tid <= 0L) {
                    flowOf(PagingData.empty())
                } else {
                    Pager(
                        PagingConfig(pageSize = 50, prefetchDistance = 2, enablePlaceholders = false)
                    ) { messageDao.pagingLiteByThreadAsc(tid) }
                        .flow
                        .map { paging -> paging.map { it.toUiRow() } }
                }
            }
            .cachedIn(viewModelScope)

    init {
        realtime.listener = object : RealtimeListener {

            /* -------- Assistant streaming lifecycle -------- */

            override fun onResponseStart() {
                _streaming.value = true
                pendingDelta.setLength(0)
                flushJob?.cancel()

                // Xác lập base cho turn (ổn định vị trí assistant trong DB)
                val tid = currentThreadId ?: return
                val base = currentBaseSortKey ?: chatDbRepo.newTurnBaseSortKey()
                currentBaseSortKey = base

                // UI: tạo assistant bubble tạm có gắn baseKey
                _liveMessages.value = _liveMessages.value + UiMessage(
                    role = "assistant",
                    text = "",
                    inputMode = "text",
                    baseKey = base
                )
                ensureAssistantIndex()

                // DB: begin draft assistant theo baseSortKey + gắn clientTurnId để cặp đúng lượt
                viewModelScope.launch {
                    currentAssistantDraftId = chatDbRepo.beginAssistantDraft(
                        threadId = tid,
                        baseSortKey = base,
                        responseId = null,
                        serverOrder = null,
                        clientTurnId = currentClientTurnId // << NEW
                    )
                }
            }

            override fun onTextDelta(delta: String) {
                if (delta.isEmpty()) return
                ensureAssistantIndex()
                pendingDelta.append(delta)

                if (flushJob?.isActive == true) return
                flushJob = viewModelScope.launch {
                    while (true) {
                        if (pendingDelta.isNotEmpty()) {
                            val chunk = pendingDelta.toString()
                            pendingDelta.setLength(0)

                            // UI
                            applyDeltaToAssistantBubble(chunk)
                            // DB
                            currentAssistantDraftId?.let { draftId ->
                                chatDbRepo.appendAssistantDeltaThrottled(
                                    scope = this,
                                    draftId = draftId,
                                    delta = chunk,
                                    periodMs = 240L
                                )
                            }
                        }
                        if (!_streaming.value && pendingDelta.isEmpty()) break
                        delay(flushIntervalMs)
                    }
                }
            }

            override fun onResponseDone() {
                _streaming.value = false
                // Cho UI flush nốt phần delta nhỏ
                viewModelScope.launch { delay(flushIntervalMs * 2) }

                val draftId = currentAssistantDraftId
                currentAssistantDraftId = null
                viewModelScope.launch {
                    if (draftId != null) chatDbRepo.finalizeAssistant(draftId, finalTextIfAny = null)
                }

                // **QUAN TRỌNG**: Gỡ bubble assistant tạm (đã có bản FINAL trong DB → Paging hiển thị)
                removeTrailingAssistantLiveBubbleIfAny()
            }

            /* -------- User STT lifecycle -------- */

            override fun onUserTranscriptPartial(text: String) {
                if (asrStartMs == null) asrStartMs = System.currentTimeMillis()
                sawPartialInThisUtterance = true
                _userPartial.value = text

                val tid = currentThreadId ?: return
                if (currentUserDraftId == null) {
                    val base = chatDbRepo.newTurnBaseSortKey()
                    currentBaseSortKey = base

                    // Mỗi utterance mới: sinh turn id + utterance id
                    val turnId = currentClientTurnId ?: newClientTurnId().also { currentClientTurnId = it }
                    val utterId = newUtteranceLocalId()

                    viewModelScope.launch {
                        val (draftId, _) = chatDbRepo.beginUserDraft(
                            threadId = tid,
                            baseSortKey = base,
                            inputMode = "voice",
                            clientTurnId = turnId,       // << NEW
                            utteranceLocalId = utterId   // << NEW
                        )
                        currentUserDraftId = draftId
                    }
                }
                currentUserDraftId?.let { draftId ->
                    chatDbRepo.appendUserPartialThrottled(
                        scope = viewModelScope,
                        draftId = draftId,
                        delta = text,
                        periodMs = 120L
                    )
                }
            }

            override fun onUserTranscriptFinal(text: String) {
                val now = System.currentTimeMillis()
                val durationRaw = if (asrStartMs != null) now - asrStartMs!! else 0L
                val duration = if (durationRaw <= 0L) 1L else durationRaw
                _userPartial.value = null

                // UI: thêm bubble user final
                val ui = UiMessage(
                    role = "user",
                    text = text,
                    inputMode = "voice",
                    asrProcessMs = duration,
                    clipPath = pendingClipPath,
                    clipDurationMs = pendingClipDurationMs
                )
                appendLive(ui)
                lastUserVoiceIndex = _liveMessages.value.indexOfLast { it.role == "user" && it.text == text }

                // DB: finalize
                val tid = currentThreadId ?: return
                viewModelScope.launch {
                    val draftId = currentUserDraftId
                    if (draftId != null) {
                        chatDbRepo.finalizeUserDraft(
                            draftId = draftId,
                            finalTextTail = null,
                            clipPath = pendingClipPath,
                            clipDurationMs = pendingClipDurationMs,
                            asrProcessMs = duration
                        )
                    } else {
                        val turnId = currentClientTurnId ?: newClientTurnId().also { currentClientTurnId = it }
                        val (_, base) = chatDbRepo.addUserFinalOneShot(
                            threadId = tid,
                            text = text,
                            inputMode = "voice",
                            asrProcessMs = duration,
                            clipPath = pendingClipPath,
                            clipDurationMs = pendingClipDurationMs,
                            clientTurnId = turnId,       // << NEW
                            utteranceLocalId = null
                        )
                        currentBaseSortKey = base
                    }
                }

                // reset utterance & pending clip
                asrStartMs = null
                sawPartialInThisUtterance = false
                pendingClipPath = null
                pendingClipDurationMs = null
            }

            override fun onUserClipReady(localFilePath: String, durationMs: Long) {
                val idx = lastUserVoiceIndex
                if (idx != null && idx in _liveMessages.value.indices) {
                    val list = _liveMessages.value.toMutableList()
                    val old = list[idx]
                    if (old.role == "user") {
                        list[idx] = old.copy(
                            clipPath = localFilePath,
                            clipDurationMs = durationMs
                        )
                        _liveMessages.value = list
                    }
                } else {
                    pendingClipPath = localFilePath
                    pendingClipDurationMs = durationMs
                }

                viewModelScope.launch {
                    val uid = currentUserDraftId
                    if (uid != null) {
                        chatDbRepo.updateUserVoiceClipById(uid, localFilePath, durationMs)
                    } else {
                        val tid = currentThreadId ?: return@launch
                        chatDbRepo.updateLastUserVoiceClip(tid, localFilePath, durationMs)
                    }
                }
            }

            /* -------- Misc -------- */

            override fun onSpeaking(levelRmsDb: Float) {
                val pct = normalizeDbTo01(levelRmsDb)
                _audioLevel.value = pct
                _speaking.value = pct > 0.06f
            }

            override fun onError(message: String) {
                // appendLive(UiMessage("system", "Realtime error: $message"))
            }
        }
    }

    /* ------------ Public actions ------------ */

    fun attachThread(id: Long) {
        if (id <= 0) return
        if (threadId.value == id) return
        threadId.value = id
        _liveMessages.value = emptyList()
        resetTurn()
        // Auto-connect khi vừa attach thread
        ensureConnected()
    }

    fun clearThread() {
        if (threadId.value != null) threadId.value = null
        _liveMessages.value = emptyList()
        resetTurn()
    }

    /** Giữ API cũ: gọi connect() sẽ đảm bảo gọi ensureConnected() */
    fun connect() = viewModelScope.launch { ensureConnected() }

    fun disconnect() {
        realtime.disconnect()
        _connected.value = false
        _speaking.value = false
        _streaming.value = false
        _audioLevel.value = 0f
        _userPartial.value = null
        _liveMessages.value = emptyList()
        resetTurn()
    }

    fun setHandsFree(context: Context, enabled: Boolean) {
        _handsFree.value = enabled
        realtime.setHandsFree(context, enabled)
        if (enabled) {
            asrStartMs = null
            sawPartialInThisUtterance = false
            pendingClipPath = null
            pendingClipDurationMs = null
        }
    }

    /** Text turn: tạo user message one-shot để có baseSortKey ổn định cho assistant */
    fun askTextRealtime(prompt: String) {
        if (prompt.isBlank()) return
        appendLive(UiMessage("user", prompt, inputMode = "text"))
        val tid = currentThreadId ?: return

        // sinh turn id cho lượt text này
        val turnId = newClientTurnId()
        currentClientTurnId = turnId

        viewModelScope.launch {
            val (_, baseKey) = chatDbRepo.addUserFinalOneShot(
                threadId = tid,
                text = prompt,
                inputMode = "text",
                asrProcessMs = 0L,
                clipPath = null,
                clipDurationMs = null,
                clientTurnId = turnId    // << NEW
            )
            currentBaseSortKey = baseKey
        }
        realtime.askText(prompt)
    }

    fun startVoice(context: Context) {
        if (_handsFree.value) return
        asrStartMs = System.currentTimeMillis()
        sawPartialInThisUtterance = false
        lastUserVoiceIndex = null
        pendingClipPath = null
        pendingClipDurationMs = null

        // sinh turn id riêng cho lượt voice này
        currentClientTurnId = newClientTurnId()

        realtime.startVoice(context)
    }

    fun commitVoice() {
        if (_handsFree.value) return
        realtime.commitAndRequest()
    }

    fun askTextImages(text: String?, images: List<String>) = viewModelScope.launch {
        val uiTxt = text ?: if (images.isNotEmpty()) "[ảnh]" else ""
        appendLive(
            UiMessage(
                role = "user",
                text = uiTxt,
                inputMode = if (images.isNotEmpty()) "image" else "text",
                asrProcessMs = 0
            )
        )
        val tid = currentThreadId ?: return@launch

        val turnId = newClientTurnId()
        currentClientTurnId = turnId

        val (_, baseKey) = chatDbRepo.addUserFinalOneShot(
            threadId = tid,
            text = uiTxt,
            inputMode = if (images.isNotEmpty()) "image" else "text",
            asrProcessMs = 0L,
            clientTurnId = turnId     // << NEW
        )
        currentBaseSortKey = baseKey

        val out = runCatching { repo.askTextImages(text, images) }
            .getOrElse { e -> "Lỗi: ${e.message ?: "unknown"}" }

        // UI live (gắn baseKey)
        appendLive(UiMessage("assistant", out, inputMode = "text", baseKey = baseKey))

        // DB assistant: finalize ngay, kèm clientTurnId để trace
        val draftId = chatDbRepo.beginAssistantDraft(
            tid, baseKey, responseId = null, serverOrder = null,
            clientTurnId = turnId      // << NEW
        )
        chatDbRepo.finalizeAssistant(draftId, finalTextIfAny = out)

        // Final đã có trong DB → bỏ bubble live để tránh double
        removeTrailingAssistantLiveBubbleIfAny()
    }

    /* ------------ Internal helpers ------------ */

    private fun resetTurn() {
        pendingDelta.setLength(0)
        flushJob?.cancel(); flushJob = null
        currentBaseSortKey = null
        currentUserDraftId = null
        currentAssistantDraftId = null
        lastUserVoiceIndex = null
        asrStartMs = null
        sawPartialInThisUtterance = false
        pendingClipPath = null
        pendingClipDurationMs = null
        currentClientTurnId = null        // << NEW
    }

    private fun ensureAssistantIndex() {
        if (_liveMessages.value.lastOrNull()?.role != "assistant") {
            val base = currentBaseSortKey
            _liveMessages.value = _liveMessages.value + UiMessage("assistant", "", inputMode = "text", baseKey = base)
        }
    }

    private fun applyDeltaToAssistantBubble(delta: String) {
        val list = _liveMessages.value.toMutableList()
        val base = currentBaseSortKey
        val lastIdx = list.indexOfLast { it.role == "assistant" && it.baseKey == base }
            .takeIf { it != -1 } ?: list.indexOfLast { it.role == "assistant" }

        if (lastIdx == -1) {
            list += UiMessage("assistant", delta, inputMode = "text", baseKey = base)
        } else {
            val old = list[lastIdx]
            list[lastIdx] = old.copy(text = old.text + delta)
        }
        _liveMessages.value = list
    }

    private fun appendLive(msg: UiMessage) {
        if (msg.text.isBlank() && msg.role != "assistant") return
        _liveMessages.value = _liveMessages.value + msg
    }

    /** Sau khi finalize assistant, bỏ bubble assistant live để không trùng với Paging item FINAL */
    private fun removeTrailingAssistantLiveBubbleIfAny() {
        val cur = _liveMessages.value
        if (cur.isNotEmpty() && cur.last().role == "assistant") {
            _liveMessages.value = cur.dropLast(1)
        }
    }

    /** Chuẩn hoá dBFS [-45..0] -> [0..1] */
    private fun normalizeDbTo01(db: Float): Float {
        val clamped = max(-45f, min(0f, db))
        val linear = 1f - abs(clamped) / 45f
        return linear.coerceIn(0f, 1f)
    }
}

/* ---------- Mapping cho paging ---------- */
private fun MessageLite.toUiMessage() = UiMessage(
    role = role,
    text = text.orEmpty(),
    inputMode = inputMode ?: "text",
    asrProcessMs = asrProcessMs ?: 0L,
    clipPath = clipPath,
    clipDurationMs = clipDurationMs,
    baseKey = this.baseSortKey
)

private fun MessageLite.toUiRow() = UiRow(
    id = id,
    msg = this.toUiMessage()
)
