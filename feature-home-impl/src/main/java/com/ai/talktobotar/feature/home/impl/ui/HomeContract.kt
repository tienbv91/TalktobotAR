package com.ai.talktobotar.feature.home.impl.ui

import com.ai.talktobotar.feature.home.impl.model.Action
import com.ai.talktobotar.feature.home.impl.model.Character

data class HomeUiState(
    val characters: List<Character> = emptyList(),
    val selectedIndex: Int = 0
) {
    val selected: Character? get() = characters.getOrNull(selectedIndex)
}

sealed interface HomeAction {
    data class SelectIndex(val index: Int) : HomeAction
    data class Download(val character: Character) : HomeAction
    data class Perform(val action: Action) : HomeAction
}