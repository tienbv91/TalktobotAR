package com.ai.talktobotar.featureapi.toolbar

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable

sealed interface ToolbarSpec {

    data class Home(
        val name: String = "",
        val progress: Int = 0,
        @DrawableRes val avatarRes: Int = 0,
        val muted: Boolean = false,

        // --- tất cả phần mở rộng UI đã được đưa vào đây ---
        val showNavIcon: Boolean = false,
        @DrawableRes val navIconRes: Int? = null,
        val onNavClick: (() -> Unit)? = null,

        val showAvatar: Boolean = true,

        val showMute: Boolean = true,
        @DrawableRes val muteOnRes: Int = 0,
        @DrawableRes val muteOffRes: Int = 0,
        val onToggleMute: (() -> Unit)? = null,

        val rightActions: (@Composable RowScope.() -> Unit)? = null
    ) : ToolbarSpec

    data class Search(
        val query: String,
        val placeholder: String = "Search…",
        val onChange: (String) -> Unit,
        val onSubmit: (String) -> Unit,
        val onClose: (() -> Unit)? = null,
        val trailingActions: (@Composable () -> Unit)? = null,
    ) : ToolbarSpec

    data class Tabs(
        val tabs: List<String>,
        val selected: Int,
        val onSelect: (Int) -> Unit,
        val title: String? = null,
    ) : ToolbarSpec

    data class Media(
        val title: String,
        val playing: Boolean,
        val onPlayPause: () -> Unit,
        val onNext: (() -> Unit)? = null,
        val onPrev: (() -> Unit)? = null,
    ) : ToolbarSpec
}
