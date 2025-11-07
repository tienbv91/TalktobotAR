package com.ai.talktobotar.feature.home.impl.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ai.talktobotar.core.contracts.media.SceneModelControllerPort
import com.ai.talktobotar.core.designsystem.R
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import com.ai.talktobotar.feature.home.impl.model.Character
import com.ai.talktobotar.feature.home.impl.model.Action
import com.ai.talktobotar.featureapi.LocalServices
import com.ai.talktobotar.featureapi.home.SceneHost
import com.ai.talktobotar.featureapi.home.SceneHostUiPort
import com.ai.talktobotar.featureapi.toolbar.ToolbarController
import com.ai.talktobotar.featureapi.toolbar.ToolbarSpec
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    onOpenRoute: (String) -> Unit,
    routesPreview: List<String> = emptyList()
) {
    val viewModel : HomeViewModel = hiltViewModel()
    val ui by viewModel.ui.collectAsState()
    val characters = ui.characters
    if (characters.isEmpty()) return
    val initialIndex = 1.coerceIn(0, characters.lastIndex)
    var selectedIndex by remember { mutableIntStateOf(initialIndex) }
    val selected = characters.getOrElse(selectedIndex) { characters.first() }
    val services = LocalServices.current
    // Lấy port typesafe từ ServiceLocator
    val ctrl = services.get<ToolbarController>()
    LaunchedEffect(selected) {
        ctrl.update {
            ToolbarSpec.Home(
                name = selected.name,
                progress = selected.progress,
                avatarRes = selected.image,
                muteOnRes = R.drawable.ic_volume_on,
                muteOffRes = R.drawable.ic_volume_off,
                muted = false,
                onToggleMute = {
                    ctrl.update { (it as? ToolbarSpec.Home)?.copy(muted = !it.muted) ?: it }
                }
            )
        }
    }

    // ==== Bubble state (UI) ====
    var bubbleText by remember { mutableStateOf("Xin chào, tôi là ${selected.name}") }
    var bubblePos by remember { mutableStateOf(IntOffset(0, 0)) }
    var bubbleScale by remember { mutableStateOf(1f) }
    var bubbleVisible by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF4A6CF7), Color(0xFF4A90E2))))
            .windowInsetsPadding(WindowInsets.statusBars),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ==== 3D Viewer (SceneModelViewer) + Overlay ====
        key(selected.glbAssetPath) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .padding(top = 16.dp, bottom = 16.dp)
            ) {
                var controller by remember { mutableStateOf<SceneModelControllerPort?>(null) }

                SceneHost(
                    glbPath = selected.glbAssetPath,
                    modifier = Modifier.fillMaxSize(),
                    onReady = { bubbleVisible = true },
                    onControllerReady = { controller = it },
                    onAnchorChanged = { x, y, scale ->
                        bubblePos = IntOffset(x, y)
                        bubbleScale = scale
                        if (!bubbleVisible) bubbleVisible = true
                    }
                )

                if (selected.actions.isNotEmpty()) {
                    ActionFabMenu(
                        actions = selected.actions,
                        onAction = { a ->
                            when (a) {
                                Action.MOVE -> {
                                    bubbleText = "Đi thôi!"
                                    controller?.goTo(0f, 0f, -0.6f, 700)
                                }
                                Action.ROTATE -> {
                                    bubbleText = "Xoay xoay!"
                                    controller?.rotateY(45f)
                                }
                                Action.LOOK -> {
                                    bubbleText = "Nhìn kìa!"
                                    controller?.lookAt(0f, 1.6f, -2f)
                                }
                                Action.JUMP -> {
                                    bubbleText = "Nhảy nè!"
                                    controller?.jump(0.35f, 520)
                                }
                                Action.DODGE -> {
                                    bubbleText = "Né đây!"
                                    controller?.dodge(0.45f, 220, true)
                                }
                            }
                            // Nếu có GLB override cho action thì swap
                            selected.actionGlbs[a]?.let { path ->
                                if (path.isNotBlank()) controller?.swap(path)
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .zIndex(10f)
                    )
                }

                // Bubble Popup (UI thuần — luôn nổi trên SurfaceView)
                if (bubbleVisible) {
                    var bubbleW by remember { mutableStateOf(0) }
                    var bubbleH by remember { mutableStateOf(0) }

                    val density = LocalDensity.current
                    val tailPx = with(density) { 2.dp.toPx().toInt() }
                    val extraLiftPxBase = with(density) { 16.dp.toPx() }
                    val padOuterH = with(density) { 16.dp.toPx().toInt() }
                    val padOuterV = with(density) { 12.dp.toPx().toInt() }

                    val config = LocalConfiguration.current
                    val screenW = with(density) { config.screenWidthDp.dp.toPx().toInt() }
                    val screenH = with(density) { config.screenHeightDp.dp.toPx().toInt() }

                    val cx = bubblePos.x
                    val cy = bubblePos.y
                    val extraLiftPx = (extraLiftPxBase / bubbleScale).toInt()

                    val wantedX = cx - bubbleW / 2
                    val wantedY = cy - bubbleH - tailPx - extraLiftPx

                    val minX = padOuterH
                    val maxX = (screenW - padOuterH - bubbleW).coerceAtLeast(minX)
                    val minY = padOuterV
                    val maxY = (screenH - padOuterV - bubbleH).coerceAtLeast(minY)

                    val offX = wantedX.coerceIn(minX, maxX)
                    val offY = wantedY.coerceIn(minY, maxY)

                    val tailOffsetFraction = if (bubbleW > 0) {
                        ((cx - offX).toFloat() / bubbleW.toFloat()).coerceIn(0f, 1f)
                    } else 0.5f

                    Popup(
                        properties = PopupProperties(
                            focusable = false,
                            excludeFromSystemGesture = true,
                            clippingEnabled = false
                        ),
                        offset = IntOffset(offX, offY)
                    ) {
                        ChatBubble(
                            text = bubbleText,
                            modifier = Modifier.graphicsLayer {
                                scaleX = bubbleScale
                                scaleY = bubbleScale
                                transformOrigin = TransformOrigin(0.5f, 1f)
                            },
                            tailOffsetFraction = tailOffsetFraction,
                            onSize = { w, h -> bubbleW = w; bubbleH = h }
                        )
                    }
                }
            }
        }

        // ==== Carousel ====
        CharactersCarousel(
            characters = characters,
            initiallySelected = selectedIndex,
            onDownload = { /* TODO: handle download */ },
            onSelect = { c ->
                selectedIndex = characters.indexOfFirst { it.id == c.id }.coerceAtLeast(0)
                // Reset bubble text khi đổi nhân vật
                bubbleText = "Xin chào, tôi là ${c.name}"
            }
        )
    }
}

/* =========================
   Carousel & Thumb
   ========================= */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CharactersCarousel(
    characters: List<Character>,
    initiallySelected: Int = 1,
    onDownload: (Character) -> Unit,
    onSelect: (Character) -> Unit
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initiallySelected)
    val scope = rememberCoroutineScope()

    val itemWidth: Dp = 180.dp
    val sideScale = 0.96f
    val spacing = 16.dp

    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val sidePadding = (screenWidth - itemWidth) / 2
    val fling = rememberSnapFlingBehavior(lazyListState = listState)

    LaunchedEffect(Unit) { listState.scrollToItem(initiallySelected, 0) }

    val centerIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            if (info.visibleItemsInfo.isEmpty()) initiallySelected else {
                val center = info.viewportStartOffset +
                        (info.viewportEndOffset - info.viewportStartOffset) / 2
                info.visibleItemsInfo.minByOrNull { item ->
                    val itemCenter = item.offset + item.size / 2
                    abs(itemCenter - center)
                }?.index ?: initiallySelected
            }
        }
    }

    LaunchedEffect(centerIndex) { characters.getOrNull(centerIndex)?.let(onSelect) }

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LazyRow(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(horizontal = sidePadding),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(items = characters, key = { _, c -> c.id }) { index, c ->
                val isCentered = index == centerIndex
                val scale by animateFloatAsState(
                    targetValue = if (isCentered) 1f else sideScale,
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    label = "thumbScale"
                )
                Box(
                    modifier = Modifier
                        .width(itemWidth)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .clickable { scope.launch { listState.animateScrollToItem(index, 0) } }
                ) {
                    CharacterThumb(
                        character = c,
                        isSelected = isCentered,
                        width = itemWidth,
                        onClickDownload = { onDownload(c) }
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun CharacterThumb(
    character: Character,
    isSelected: Boolean,
    width: Dp,
    onClickDownload: () -> Unit
) {
    val outerShape = RoundedCornerShape(14.dp)
    val borderWidth = if (isSelected) 2.dp else 1.dp
    val borderColor = if (isSelected) Color(0xFF2F80ED) else Color(0xFFE7ECF6)
    val elevation = if (isSelected) 10.dp else 4.dp
    val scale = if (isSelected) 1.0f else 0.96f

    OutlinedCard(
        shape = outerShape,
        border = BorderStroke(borderWidth, borderColor),
        elevation = CardDefaults.outlinedCardElevation(defaultElevation = elevation),
        colors = CardDefaults.outlinedCardColors(containerColor = Color.White),
        modifier = Modifier.width(width).scale(scale)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isSelected) 100.dp else 60.dp)
                    .background(Color(0xFFF4F6FA), RoundedCornerShape(12.dp))
            ) {
                Image(
                    painter = painterResource(character.image),
                    contentDescription = character.name,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color(0xFF2F80ED), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("${character.progress}%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = character.name,
                color = Color.Black,
                fontSize = if (isSelected) 14.sp else 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
                style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                maxLines = 1
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onClickDownload,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF1F6FF)),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.height(32.dp).fillMaxWidth()
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Tải xuống",
                        color = Color(0xFF2F80ED),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                        style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/* =========================
   Bubble UI
   ========================= */

@Composable
private fun ChatBubble(
    text: String,
    modifier: Modifier = Modifier,
    bubbleColor: Color = Color.White.copy(alpha = 0.95f),
    contentColor: Color = Color(0xFF1F2D3D),
    tailOffsetFraction: Float = 0.5f, // hiện tại không cần vẽ đuôi — vẫn giữ param nếu muốn mở rộng
    onSize: (widthPx: Int, heightPx: Int) -> Unit = { _, _ -> }
) {
    Card(
        modifier = modifier
            .wrapContentSize()
            .onSizeChanged{ onSize(it.width, it.height) }
            .zIndex(9f),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bubbleColor),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/* =========================
   Action FAB menu
   ========================= */

@Composable
private fun actionIconPainter(action: Action) = when (action) {
    Action.MOVE   -> painterResource(R.drawable.ic_action_move)
    Action.ROTATE -> painterResource(R.drawable.ic_action_rotate)
    Action.LOOK   -> painterResource(R.drawable.ic_action_look)
    Action.JUMP   -> painterResource(R.drawable.ic_action_jump)
    Action.DODGE  -> painterResource(R.drawable.ic_action_dodge)
}

@Composable
private fun ActionFabMenu(
    actions: Set<Action>,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
    radius: Dp = 72.dp,
    arcDegrees: Float = 70f,
    mainSize: Dp = 60.dp,
    itemSize: Dp = 44.dp
) {
    if (actions.isEmpty()) return

    val density = LocalDensity.current
    val elevBasePx = with(density) { 12.dp.toPx() }

    var expanded by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "fabArcProgress"
    )

    Box(
        modifier = modifier
            .wrapContentSize(Alignment.BottomEnd)
            .padding(16.dp)
            .zIndex(10f)
    ) {
        val rPx = with(density) { radius.toPx() }
        val phiEnd = Math.PI / 2.0
        val phiStart = phiEnd - Math.toRadians(arcDegrees.toDouble())
        val items = actions.toList()
        val count = items.size.coerceAtLeast(1)

        val showChildren = progress > 0.18f
        if (showChildren) {
            val childAlpha = ((progress - 0.18f) / (1f - 0.18f)).coerceIn(0f, 1f)
            items.forEachIndexed { index, action ->
                val t = if (count == 1) 1f else index.toFloat() / (count - 1).coerceAtLeast(1)
                val phi = phiStart + (phiEnd - phiStart) * t
                val tx = (-cos(phi) * rPx * progress).toFloat()
                val ty = (-sin(phi) * rPx * progress).toFloat()
                val scale = 0.85f + 0.15f * childAlpha
                val elevPx = elevBasePx * childAlpha

                Box(
                    modifier = Modifier
                        .size(itemSize)
                        .graphicsLayer {
                            translationX = tx
                            translationY = ty
                            this.alpha = childAlpha
                            scaleX = scale
                            scaleY = scale
                            shadowElevation = elevPx
                            shape = CircleShape
                            clip = false
                        }
                        .background(Color.White, CircleShape)
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() }
                        ) {
                            expanded = false
                            onAction(action)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = actionIconPainter(action),
                        contentDescription = action.name,
                        tint = Color(0xFF2F80ED),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        val mainIcon = if (expanded) painterResource(R.drawable.ic_close_24)
        else painterResource(R.drawable.ic_add_24)

        Box(
            modifier = Modifier
                .size(mainSize)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF4A6CF7), Color(0xFF2F80ED))),
                    CircleShape
                )
                .graphicsLayer {
                    shadowElevation = with(density) { 18.dp.toPx() }
                    shape = CircleShape
                    clip = false
                }
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { expanded = !expanded },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = mainIcon,
                contentDescription = if (expanded) "Close" else "Add",
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

/* =========================
   Preview
   ========================= */

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
fun HomePreview() {
    // SceneModelViewer tự early-return trong preview (LocalInspectionMode),
    // nên file này có thể preview an toàn.
    MaterialTheme { HomeScreen(onOpenRoute = {}, routesPreview = emptyList()) }
}
