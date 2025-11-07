package com.ai.talktobotar.feature.chat.ui.preview

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.ai.talktobotar.feature.chat.presentation.UiMessage
import com.ai.talktobotar.feature.chat.presentation.UiRow
import com.ai.talktobotar.feature.chat.ui.TalkToBotContentUIHybrid
import kotlinx.coroutines.flow.flowOf

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun TalkToBotPreview() {
    val pagingRows = listOf(
        UiRow(id = 1L, msg = UiMessage(role = "user", text = "Xin chào!", inputMode = "text")),
        UiRow(id = 2L, msg = UiMessage(role = "assistant", text = "Chào bạn 👋 Mình giúp gì được?", inputMode = "text", baseKey = 111L))
    )
    val pagingItems = flowOf(PagingData.from(pagingRows)).collectAsLazyPagingItems()

    val tailMsgs = listOf(
        UiMessage("user", "Đọc lại câu này giúp mình.", inputMode = "voice", asrProcessMs = 420, clipPath = null),
        UiMessage("assistant", "Thời tiết hôm nay nhiều mây, ~28°C…", baseKey = 123L)
    )

    MaterialTheme {
        TalkToBotContentUIHybrid(
            connected = true,
            tailMessages = tailMsgs,
            pagingItems = pagingItems,
            speaking = true,
            audioLevel = 0.55f,
            streaming = false,
            userPartial = "đang nói…",
            handsFree = false,
            onConnect = {},
            onDisconnect = {},
            onAskText = {},
            onAskImages = { _, _ -> },
            onToggleHandsFree = { _, _ -> },
            onStartVoice = {},
            onCommitVoice = {}
        )
    }
}
