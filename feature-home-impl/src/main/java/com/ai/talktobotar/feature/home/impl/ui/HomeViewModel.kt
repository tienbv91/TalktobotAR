package com.ai.talktobotar.feature.home.impl.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.talktobotar.feature.home.impl.data.HomeRepository
import com.ai.talktobotar.feature.home.impl.model.Action
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
internal class HomeViewModel @Inject constructor(
    private val repo: HomeRepository
) : ViewModel() {

    private val _ui = MutableStateFlow(HomeUiState())
    val ui: StateFlow<HomeUiState> = _ui

    init {
        // Nếu getCharacters() là suspend => chạy trong scope
        viewModelScope.launch {
            val list = repo.getCharacters()
            _ui.value = HomeUiState(
                characters = list,
                selectedIndex = (1).coerceIn(0, (list.lastIndex).coerceAtLeast(0))
            )
            // KHÔNG gọi media.render() nữa – SceneModelViewer nhận glbPath từ UI state.
        }
    }

    fun onAction(a: HomeAction) {
        when (a) {
            is HomeAction.SelectIndex -> {
                _ui.update { state ->
                    val max = (state.characters.lastIndex).coerceAtLeast(0)
                    state.copy(selectedIndex = a.index.coerceIn(0, max))
                }
                // UI sẽ tự lấy glbPath mới từ state và chuyển cho SceneModelViewer.
            }
            is HomeAction.Download -> {
                // TODO: implement logic tải xuống nếu cần (repo.download(...)…)
            }
            is HomeAction.Perform -> handleAction(a.action)
        }
    }

    private fun handleAction(action: Action) {
        // Ghi nhận analytics / business rule nếu cần.
        // Các hiệu ứng tức thời (xoay/nhảy/né) đã được làm ở UI qua SceneModelController.
    }
}
