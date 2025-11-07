package com.ai.talktobotar.core.designsystem.toolbar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.talktobotar.featureapi.toolbar.ToolbarSpec


@Composable
fun FlexibleToolbar(
    spec: ToolbarSpec,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    gradientBackground: Boolean = false,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
    translucent: Float = 0f,
) {
    val clamped = translucent.coerceIn(0f, 1f)

    val bgBrush = when {
        gradientBackground -> Brush.verticalGradient(
            colors = listOf(
                backgroundColor.copy(alpha = (clamped + 0.2f).coerceAtMost(1f)),
                backgroundColor.copy(alpha = clamped)
            )
        )
        clamped > 0f -> Brush.verticalGradient(
            colors = listOf(
                backgroundColor.copy(alpha = clamped),
                backgroundColor.copy(alpha = clamped)
            )
        )
        else -> Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color.Transparent)
        )
    }
    Surface(color = Color.Transparent) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(height)
                .background(bgBrush),
            contentAlignment = Alignment.Center
        ) {
            when (spec) {
                is ToolbarSpec.Home -> HomeToolbar(spec)
                is ToolbarSpec.Media -> TODO()
                is ToolbarSpec.Search -> TODO()
                is ToolbarSpec.Tabs -> TODO()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeToolbar(toolbar: ToolbarSpec.Home) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // LEFT content
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (toolbar.showNavIcon) {
                toolbar.navIconRes?.let { id ->
                    AnimatedVisibility(visible = true) {
                        IconButton(
                            modifier = Modifier.size(40.dp),
                            onClick = { toolbar.onNavClick?.invoke() }
                        ) {
                            Icon(
                                painter = painterResource(id),
                                contentDescription = "Navigate back",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            if (toolbar.showAvatar && toolbar.avatarRes != 0) {
                AnimatedVisibility(visible = true) {
                    Image(
                        painter = painterResource(toolbar.avatarRes),
                        contentDescription = "Avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .padding(start = if (toolbar.showNavIcon && toolbar.navIconRes != null) 4.dp else 0.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White, CircleShape)
                    )
                }
            }

            if (toolbar.showAvatar || (toolbar.showNavIcon && toolbar.navIconRes != null)) {
                Spacer(Modifier.width(8.dp))
            }

            Text(
                text = "${toolbar.name} (Lượt: ${toolbar.progress})",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // RIGHT content
        Row(verticalAlignment = Alignment.CenterVertically) {
            toolbar.rightActions?.let { it() }

            if (toolbar.showMute) {
                AnimatedVisibility(visible = true) {
                    IconButton(onClick = { toolbar.onToggleMute?.invoke() }) {
                        Icon(
                            painter = painterResource(
                                if (toolbar.muted) toolbar.muteOnRes else toolbar.muteOffRes
                            ),
                            contentDescription = if (toolbar.muted) "Unmute" else "Mute",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
