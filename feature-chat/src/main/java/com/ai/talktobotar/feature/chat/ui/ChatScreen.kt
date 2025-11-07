package com.ai.talktobotar.feature.chat.ui

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import com.ai.talktobotar.feature.chat.presentation.ChatViewModel
import com.ai.talktobotar.feature.chat.presentation.UiMessage
import com.ai.talktobotar.feature.chat.presentation.UiRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/* ───────────────── Scroll helpers ───────────────── */

/** Kiểm tra “đang ở đáy” bằng pixel thay vì đếm item – mượt hơn */
private fun LazyListState.isAtBottomPx(thresholdPx: Int = 16): Boolean {
    val info = layoutInfo
    val total = info.totalItemsCount
    if (total == 0) return true
    val last = info.visibleItemsInfo.lastOrNull() ?: return false
    val viewportEnd = info.viewportEndOffset
    val lastEnd = last.offset + last.size
    return (viewportEnd - lastEnd) in 0..thresholdPx
}

/** Tính index phần tử cuối cùng hiện có (paging + tail) */
private fun lastIndex(pagingCount: Int, tailCount: Int) =
    (pagingCount + tailCount - 1).coerceAtLeast(0)

/* ───────────────── Screen ───────────────── */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(openDetail: (String) -> Unit,
    threadId: Long,
    vm: ChatViewModel = hiltViewModel()
) {
    // Gắn thread và auto-connect (idempotent)
    LaunchedEffect(threadId) { vm.attachThread(threadId) }
    LaunchedEffect(Unit) { vm.ensureConnected() }

    // Tiết kiệm tài nguyên: rời màn thì ngắt kết nối (nếu muốn giữ luôn, bỏ DisposableEffect này)
    DisposableEffect(Unit) {
        onDispose { vm.disconnect() }
    }

    // Thu state theo vòng đời để tránh rò rỉ/đè recompose
    val connected   by vm.connected.collectAsStateWithLifecycle()
    val tailMessages by vm.liveMessages.collectAsStateWithLifecycle()
    val speaking    by vm.speaking.collectAsStateWithLifecycle()
    val audioLevel  by vm.audioLevel.collectAsStateWithLifecycle()
    val streaming   by vm.streaming.collectAsStateWithLifecycle()
    val userPartial by vm.userPartial.collectAsStateWithLifecycle()
    val handsFree   by vm.handsFree.collectAsStateWithLifecycle()

    val pagingItems: LazyPagingItems<UiRow> = vm.pagingUi.collectAsLazyPagingItems()

    TalkToBotContentUIHybrid(
        connected   = connected,
        tailMessages= tailMessages,
        pagingItems = pagingItems,
        speaking    = speaking,
        audioLevel  = audioLevel,
        streaming   = streaming,
        userPartial = userPartial,
        handsFree   = handsFree,
        onConnect   = vm::connect,       // vẫn giữ để thao tác thủ công nếu cần
        onDisconnect= vm::disconnect,
        onAskText   = vm::askTextRealtime,
        onAskImages = vm::askTextImages,
        onToggleHandsFree = { ctx, enabled -> vm.setHandsFree(ctx, enabled) },
        onStartVoice= { ctx -> vm.startVoice(ctx) },
        onCommitVoice = vm::commitVoice
    )
}

/* ───────────────── Top bar ───────────────── */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TalkTopAppBar(
    connected: Boolean,
    speaking: Boolean,
    audioLevel: Float,
    handsFree: Boolean,
    onToggleHandsFree: (Boolean) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    CenterAlignedTopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Talk to Bot", fontWeight = FontWeight.SemiBold)
                SpeakingMeter(visible = speaking, level = audioLevel)
            }
        },
        actions = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { onToggleHandsFree(!handsFree) },
                    label = { Text("Hands-free") },
                    leadingIcon = {
                        Icon(
                            if (handsFree) Icons.Filled.Mic else Icons.Filled.MicOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    shape = RoundedCornerShape(50),
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = if (handsFree)
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        else
                            MaterialTheme.colorScheme.surfaceVariant
                    ),
                    border = AssistChipDefaults.assistChipBorder(
                        enabled = true,
                        borderColor = if (handsFree)
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                        else
                            MaterialTheme.colorScheme.outlineVariant
                    )
                )

                // Có thể ẩn nút Connect (vì auto-connect), mình giữ lại để debug/thao tác
                if (connected) {
                    FilledTonalButton(
                        onClick = onDisconnect,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) { Text("Disconnect") }
                } else {
                    FilledTonalButton(
                        onClick = onConnect,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(999.dp)
                    ) { Text("Connect") }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface
        )
    )
}

/* ───────────────── Content ───────────────── */

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun TalkToBotContentUIHybrid(
    connected: Boolean,
    tailMessages: List<UiMessage>,
    pagingItems: LazyPagingItems<UiRow>,
    speaking: Boolean,
    audioLevel: Float,
    streaming: Boolean,
    userPartial: String?,
    handsFree: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onAskText: (String) -> Unit,
    onAskImages: (String?, List<String>) -> Unit,
    onToggleHandsFree: (Context, Boolean) -> Unit,
    onStartVoice: (Context) -> Unit,
    onCommitVoice: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val snackHost = remember { SnackbarHostState() }
    val inPreview = LocalInspectionMode.current

    var text by rememberSaveable { mutableStateOf("") }
    var images by remember { mutableStateOf<List<Uri>>(emptyList()) }

    // TTS
    var ttsReady by remember { mutableStateOf(false) }
    val tts: TextToSpeech? = remember(inPreview) {
        if (!inPreview) TextToSpeech(ctx) { status -> ttsReady = (status == TextToSpeech.SUCCESS) } else null
    }
    DisposableEffect(Unit) { onDispose { tts?.stop(); tts?.shutdown() } }

    // Image picker (giữ Uri, chỉ convert khi gửi)
    val pickImages = if (!inPreview) {
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            images = (images + uris.take(6)).distinct().take(6)
        }
    } else null

    // Push-to-talk
    var pttActive by remember { mutableStateOf(false) }
    var pttStartAt by remember { mutableLongStateOf(0L) }
    val elapsed by produceState(initialValue = 0L, pttActive) {
        while (pttActive) {
            value = System.currentTimeMillis() - pttStartAt
            delay(100)
        }
        value = 0
    }

    /* ===== Scroll logic giống chat app (chuẩn) ===== */

    // A) IME + đo chiều cao InputBar
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeVisible by remember { derivedStateOf { imeBottomPx > 0 } }

    var inputBarHeightPx by remember { mutableStateOf(0) }
    val inputBarHeightDp = with(density) { inputBarHeightPx.coerceAtLeast(0).toDp() }

    // B) Theo dõi “đang gần đáy” bằng pixel
    val isNearBottomFlow = remember { MutableStateFlow(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isAtBottomPx(thresholdPx = 32) }
            .distinctUntilChanged()
            .collect { atBottom -> isNearBottomFlow.value = atBottom }
    }

    // C) Tự cuộn khi có dữ liệu mới/typing/partial nếu đang gần đáy
    LaunchedEffect(pagingItems.itemCount, tailMessages.size, streaming, userPartial) {
        if (isNearBottomFlow.value) {
            val bottom = lastIndex(pagingItems.itemCount, tailMessages.size)
            if (bottom >= 0) runCatching { listState.animateScrollToItem(bottom) }
        }
    }

    // D) IME vừa mở → chờ layout ổn rồi cuộn nếu đang gần đáy
    LaunchedEffect(imeVisible, inputBarHeightDp) {
        if (imeVisible && isNearBottomFlow.value) {
            val bottom = lastIndex(pagingItems.itemCount, tailMessages.size)
            delay(120)
            if (bottom >= 0) runCatching { listState.animateScrollToItem(bottom) }
        }
    }

    // E) Lần đầu tải xong → jump một lần
    var didJumpToBottom by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pagingItems.loadState.refresh, pagingItems.itemCount, tailMessages.size) {
        val refreshDone = pagingItems.loadState.refresh is LoadState.NotLoading
        val total = pagingItems.itemCount + tailMessages.size
        if (!didJumpToBottom && refreshDone && total > 0) {
            val bottom = lastIndex(pagingItems.itemCount, tailMessages.size)
            runCatching { listState.scrollToItem(bottom) }
            didJumpToBottom = true
        }
    }

    // F) contentPadding.bottom = inputBarHeight + IME
    val listBottomPadding = inputBarHeightDp + if (imeVisible) with(density) { imeBottomPx.toDp() } else 0.dp

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        topBar = {
            TalkTopAppBar(
                connected = connected,
                speaking = speaking,
                audioLevel = audioLevel,
                handsFree = handsFree,
                onToggleHandsFree = { enabled -> onToggleHandsFree(ctx, enabled) },
                onConnect = onConnect,
                onDisconnect = onDisconnect
            )
        },
        snackbarHost = { SnackbarHost(snackHost) }
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            Column(Modifier.fillMaxSize()) {

                MessagesHybridList(
                    pagingItems = pagingItems,
                    tail = tailMessages,
                    listState = listState,
                    showTyping = streaming && (tailMessages.lastOrNull()?.let { it.role == "assistant" && it.text.isEmpty() } == true),
                    userPartial = userPartial,
                    tts = tts,
                    ttsReady = ttsReady,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )

                AnimatedVisibility(visible = images.isNotEmpty()) {
                    AttachmentsPreviewRow(
                        images = images,
                        onRemove = { idx -> images = images.toMutableList().also { it.removeAt(idx) } }
                    )
                }

                InputBar(
                    text = text,
                    onTextChange = { text = it },
                    canSend = text.isNotBlank() || images.isNotEmpty(),
                    onPickImages = { pickImages?.launch("image/*") },
                    onSend = {
                        scope.launch {
                            runCatching {
                                if (images.isEmpty()) {
                                    onAskText(text)
                                } else {
                                    val dataUrls = images.mapNotNull { uri -> uriToDataUrl(ctx, uri) }
                                    onAskImages(text.ifBlank { null }, dataUrls)
                                }
                            }.onFailure { e -> snackHost.showSnackbar(e.message ?: "Gửi thất bại") }
                            text = ""
                            images = emptyList()
                        }
                    },
                    voiceConnected = connected,
                    handsFree = handsFree,
                    pttActive = pttActive,
                    onPressHoldStart = {
                        if (connected && !handsFree && !pttActive) {
                            pttActive = true
                            pttStartAt = System.currentTimeMillis()
                            onStartVoice(ctx)
                        }
                    },
                    onPressHoldEnd = {
                        if (connected && !handsFree && pttActive) {
                            onCommitVoice()
                            pttActive = false
                        }
                    },
                    onFocusGained = {
                        // đảm bảo caret không che tin nhắn cuối
                        if (isNearBottomFlow.value) {
                            val bottom = lastIndex(pagingItems.itemCount, tailMessages.size)
                            scope.launch {
                                delay(60)
                                runCatching { listState.animateScrollToItem(bottom) }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .onGloballyPositioned { coords -> inputBarHeightPx = coords.size.height }
                )
            }

            // FAB scroll xuống đáy
            val isNearBottom by isNearBottomFlow.collectAsState()
            AnimatedVisibility(
                visible = !isNearBottom,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 120.dp, end = 16.dp)
            ) {
                FilledIconButton(
                    onClick = {
                        scope.launch {
                            val bottom = lastIndex(pagingItems.itemCount, tailMessages.size)
                            if (bottom >= 0) listState.animateScrollToItem(bottom)
                        }
                    }
                ) { Icon(Icons.Filled.ArrowDownward, contentDescription = "Scroll to bottom") }
            }

            // HUD ghi âm
            RecordingHUD(
                visible = pttActive,
                level = audioLevel,
                elapsedMs = elapsed
            )
        }
    }
}


@Composable
private fun SpeakingMeter(visible: Boolean, level: Float) {
    AnimatedVisibility(visible = visible) {
        val pct = level.coerceIn(0f, 1f)
        val anim by animateFloatAsState(pct, label = "vu")
        Box(
            modifier = Modifier
                .size(56.dp, 8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x2200AAFF))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(anim)
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF1B74E4))
            )
        }
    }
}

@Composable
private fun MessagesHybridList(
    pagingItems: LazyPagingItems<UiRow>,
    tail: List<UiMessage>,
    listState: LazyListState,
    showTyping: Boolean,
    userPartial: String?,
    tts: TextToSpeech?,
    ttsReady: Boolean,
    modifier: Modifier = Modifier,
    extraBottomPadding: Dp = 0.dp
) {
    // lọc bỏ bubble live trùng với bản FINAL trong paging
    val recentFromPaging = remember(pagingItems.itemSnapshotList.items) {
        pagingItems.itemSnapshotList.items
            .map { it.msg }
            .takeLast(64)
            .map { Triple(it.role, it.text, (it.inputMode ?: "").lowercase()) }
            .toSet()
    }
    val assistantBaseKeysInPaging = remember(pagingItems.itemSnapshotList.items) {
        pagingItems.itemSnapshotList.items
            .map { it.msg }
            .filter { it.role.equals("assistant", true) }
            .mapNotNull { it.baseKey }
            .toSet()
    }
    val tailFiltered = remember(tail, recentFromPaging, assistantBaseKeysInPaging) {
        tail.filterNot { m ->
            val baseHit = m.role.equals("assistant", true) && m.baseKey != null &&
                    m.baseKey in assistantBaseKeysInPaging
            val textHit = Triple(m.role, m.text, (m.inputMode ?: "").lowercase()) in recentFromPaging
            baseHit || textHit
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = extraBottomPadding)
    ) {
        items(
            count = pagingItems.itemCount,
            key = { i -> pagingItems.peek(i)?.id ?: i.toLong() }
        ) { i ->
            val row = pagingItems[i] ?: return@items
            MessageRowOrVoiceClip(row.msg, tts, ttsReady)
        }

        when (val s = pagingItems.loadState.prepend) {
            is LoadState.Loading -> item("pg-loading") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Text("Đang tải tin nhắn cũ…", style = MaterialTheme.typography.bodySmall)
                }
            }
            is LoadState.Error -> item("pg-error") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Text("Lỗi tải lịch sử: ${s.error.message}", color = Color.Red, style = MaterialTheme.typography.bodySmall)
                }
            }
            else -> {}
        }

        items(
            items = tailFiltered,
            key = { m -> "tail-${m.role}-${m.baseKey ?: 0L}-${m.text.hashCode()}" }
        ) { m ->
            MessageRowOrVoiceClip(m, tts, ttsReady)
        }

        if (!userPartial.isNullOrBlank()) {
            item(key = "user-partial") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Box(Modifier.alpha(0.7f)) { MessageBubble(text = userPartial, isUser = true) }
                }
            }
        }

        if (showTyping) {
            item(key = "typing") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    TypingIndicatorBubble()
                }
            }
        }
    }
}

@Composable
private fun MessageRowOrVoiceClip(
    m: UiMessage,
    tts: TextToSpeech?,
    ttsReady: Boolean
) {
    if (m.role.equals("assistant", true) && m.text.isBlank()) return

    val isUser = m.role.equals("user", ignoreCase = true)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        val isVoice = (m.inputMode?.equals("voice", ignoreCase = true) == true)
        val hasDur  = m.asrProcessMs >= 1
        val hasLocalClip = !m.clipPath.isNullOrBlank()

        if (isUser && isVoice && (hasDur || hasLocalClip)) {
            if (hasLocalClip) {
                AudioClipItem(
                    text = m.text,
                    filePath = m.clipPath!!,
                    clipDurationMs = m.clipDurationMs ?: m.asrProcessMs
                )
            } else {
                VoiceClipTtsFallbackItem(
                    text = m.text,
                    processMs = m.asrProcessMs,
                    canPlay = tts != null && ttsReady,
                    onPlay = { tts?.speak(m.text.take(500), TextToSpeech.QUEUE_FLUSH, null, "clip-${m.text.hashCode()}") }
                )
            }
        } else {
            MessageBubble(text = m.text, isUser = isUser)
        }
    }
}

@Composable
private fun VoiceClipTtsFallbackItem(
    text: String,
    processMs: Long,
    canPlay: Boolean,
    onPlay: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledIconButton(onClick = onPlay, enabled = canPlay) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Phát lại")
            }
            Column {
                Text(text, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    "ASR: ~${processMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun AudioClipItem(
    text: String,
    filePath: String,
    clipDurationMs: Long
) {
    var playing by remember { mutableStateOf(false) }
    var player: MediaPlayer? by remember { mutableStateOf(null as MediaPlayer?) }

    DisposableEffect(filePath) {
        onDispose {
            player?.stop()
            player?.release()
            player = null
            playing = false
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledIconButton(onClick = {
                if (!playing) {
                    try {
                        player?.release()
                        player = MediaPlayer().apply {
                            setDataSource(filePath)
                            setOnCompletionListener { playing = false }
                            prepare()
                            start()
                        }
                        playing = true
                    } catch (_: Throwable) {
                        playing = false
                    }
                } else {
                    try {
                        player?.stop()
                        player?.release()
                    } catch (_: Throwable) {}
                    player = null
                    playing = false
                }
            }) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Phát lại file")
            }
            Column {
                Text(text, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    "Clip local ~${clipDurationMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(text: String, isUser: Boolean) {
    val bg = if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant
    val tx = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = bg,
        shape = RoundedCornerShape(
            topStart = 16.dp, topEnd = 16.dp,
            bottomEnd = if (isUser) 2.dp else 16.dp,
            bottomStart = if (isUser) 16.dp else 2.dp
        )
    ) {
        Text(text = text, color = tx, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
    }
}

@Composable
private fun TypingIndicatorBubble() {
    val bg = MaterialTheme.colorScheme.surfaceVariant
    Surface(color = bg, shape = RoundedCornerShape(16.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DotBlink(delay = 60); DotBlink(delay = 120); DotBlink(delay = 240)
        }
    }
}

@Composable
private fun DotBlink(delay: Int) {
    val infinite = rememberInfiniteTransition(label = "dots")
    val alpha by infinite.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, delayMillis = delay, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotAlpha"
    )
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
    )
}

/* ───────────────── Attachments ───────────────── */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachmentsPreviewRow(
    images: List<Uri>,
    onRemove: (Int) -> Unit
) {
    var previewIndex by remember { mutableStateOf<Int?>(null) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Text(
            "Ảnh đính kèm (${images.size}/6)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            images.forEachIndexed { i, uri ->
                AttachmentThumb(
                    uri = uri,
                    onClick = { previewIndex = i },
                    onDelete = { onRemove(i) }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }

    if (previewIndex != null) {
        val idx = previewIndex!!
        Dialog(
            onDismissRequest = { previewIndex = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.95f))
            ) {
                SubcomposeAsyncImage(
                    model = images[idx],
                    contentDescription = "preview",
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center),
                    contentScale = ContentScale.Fit
                ) {
                    when (val state = painter.state) {
                        is coil.compose.AsyncImagePainter.State.Loading -> {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(40.dp)
                                    .align(Alignment.Center),
                                strokeWidth = 3.dp
                            )
                        }
                        is coil.compose.AsyncImagePainter.State.Error -> {
                            Text(
                                "Không tải được ảnh",
                                color = Color.White,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        else -> SubcomposeAsyncImageContent()
                    }
                }

                IconButton(
                    onClick = { previewIndex = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x66000000))
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Đóng", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun AttachmentThumb(
    uri: Uri,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    sizeDp: Int = 88
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        shape = shape,
        tonalElevation = 2.dp,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(shape)
            .clickable { onClick() }
    ) {
        Box {
            SubcomposeAsyncImage(
                model = uri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            ) {
                when (val state = painter.state) {
                    is coil.compose.AsyncImagePainter.State.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        }
                    }
                    is coil.compose.AsyncImagePainter.State.Error -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Lỗi", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    else -> SubcomposeAsyncImageContent()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x66000000),
                            1f to Color.Transparent
                        )
                    )
            )

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(0x66000000))
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Xoá",
                    tint = Color.White
                )
            }
        }
    }
}

/* ───────────────── InputBar & Mic ───────────────── */

@Composable
private fun InputBar(
    text: String,
    onTextChange: (String) -> Unit,
    canSend: Boolean,
    onPickImages: () -> Unit,
    onSend: () -> Unit,
    voiceConnected: Boolean,
    handsFree: Boolean,
    pttActive: Boolean,
    onPressHoldStart: () -> Unit,
    onPressHoldEnd: () -> Unit,
    onFocusGained: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    Surface(tonalElevation = 2.dp) {
        Row(
            modifier = modifier
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPickImages) { Icon(Icons.Filled.Image, contentDescription = "Chọn ảnh") }

            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { if (it.isFocused) onFocusGained() },
                placeholder = { Text("Nhập câu hỏi…") },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() })
            )

            Spacer(Modifier.size(8.dp))

            val micEnabled = voiceConnected && !handsFree
            MicHoldButton(
                enabled = micEnabled,
                active = pttActive,
                onPressStart = {
                    focus.clearFocus(force = true)
                    keyboard?.hide()
                    onPressHoldStart()
                },
                onPressEnd = { onPressHoldEnd() }
            )
            Spacer(Modifier.size(8.dp))
            FilledIconButton(onClick = onSend, enabled = canSend) { Icon(Icons.Filled.Send, contentDescription = "Gửi") }
        }
    }
}

@Composable
private fun MicHoldButton(
    enabled: Boolean,
    active: Boolean,
    onPressStart: () -> Unit,
    onPressEnd: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val bg = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    else MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(bg)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onPressStart()
                        val up = waitForUpOrCancellation()
                        onPressEnd()
                        if (up == null) continue
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.Mic, contentDescription = "Nhấn & giữ để nói")
    }
}

/* ───────────────── HUD ───────────────── */

@Composable
private fun BoxScope.RecordingHUD(
    visible: Boolean,
    level: Float,
    elapsedMs: Long
) {
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(bottom = 72.dp)
            .padding(horizontal = 12.dp)
    ) {
        val pct = level.coerceIn(0f, 1f)
        val barW = (pct * 100f + 40f).dp

        Surface(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DotBlink(delay = 0)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Đang ghi… ${elapsedMs / 1000}s",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x22000000))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(barW)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
                Text(
                    "Nhả để gửi",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/* ───────────────── Helpers ───────────────── */

private suspend fun uriToDataUrl(ctx: Context, uri: Uri): String? =
    runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { ins ->
            val bytes = ins.readBytes()
            val mime = ctx.contentResolver.getType(uri) ?: "image/jpeg"
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:$mime;base64,$b64"
        }
    }.getOrNull()

/* ───────────────── Preview ───────────────── */

