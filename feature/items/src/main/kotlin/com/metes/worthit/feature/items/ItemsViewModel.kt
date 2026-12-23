package com.metes.worthit.feature.items

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metes.worthit.core.common.DefaultDispatcher
import com.metes.worthit.core.domain.error.Error
import com.metes.worthit.core.domain.usecase.DeleteItemUseCase
import com.metes.worthit.core.domain.usecase.DeleteItemsUseCase
import com.metes.worthit.core.domain.usecase.ObserveItemsUseCase
import com.metes.worthit.core.domain.utils.onError
import com.metes.worthit.core.domain.utils.onSuccess
import com.metes.worthit.feature.items.mapper.toUiModels
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val KEY_SEARCH_QUERY = "search_query"

@HiltViewModel
class ItemsViewModel @Inject constructor(
    private val deleteItemUseCase: DeleteItemUseCase,
    private val deleteItemsUseCase: DeleteItemsUseCase,
    private val savedStateHandle: SavedStateHandle,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    observeItemsUseCase: ObserveItemsUseCase,
) : ViewModel() {

    private val selectedItemIds = MutableStateFlow<Set<Int>>(emptySet())
    val searchQuery = savedStateHandle.getStateFlow(KEY_SEARCH_QUERY, "")

    val itemsUiState = combine(
        observeItemsUseCase().map { it.toUiModels() },
        selectedItemIds,
        searchQuery,
    ) { uiItems, selectedItemIds, searchQuery ->
        val filteredItems = getFilteredItems(searchQuery = searchQuery, uiItems = uiItems)
        val filteredIds = filteredItems.map { it.id }.toSet()
        val realSelectedIds = selectedItemIds.intersect(filteredIds)

        ItemsUiState.Success(
            items = uiItems,
            filteredItemsByQuery = filteredItems,
            selectedItemIds = realSelectedIds,
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = ItemsUiState.Loading,
        )

    private val _events = Channel<ItemsEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun processCommand(command: ItemsCommand) {
        val currentState = itemsUiState.value
        if (currentState !is ItemsUiState.Success) return

        when (command) {
            is ItemsCommand.DeleteItem -> {
                viewModelScope.launch {
                    val result = deleteItemUseCase(command.itemId, command.itemLocalImagePath)
                    result.onError { errors ->
                        _events.send(ItemsEvent.ShowErrors(errors))
                    }.onSuccess {
                        selectedItemIds.value -= command.itemId
                    }
                }
            }

            is ItemsCommand.ClickItem -> {
                if (currentState.selectedItemIds.isEmpty()) {
                    navigateToSaveItem(command.itemId)
                } else {
                    changeSelectedStatus(command.itemId)
                }
            }

            is ItemsCommand.LongClickItem -> {
                if (currentState.selectedItemIds.isNotEmpty()) {
                    navigateToSaveItem(command.itemId)
                } else {
                    changeSelectedStatus(command.itemId)
                }
            }

            is ItemsCommand.DeleteItems -> {
                val selectedItemsLocalPaths = currentState.items
                    .filter { it.id in command.itemIds }
                    .map { it.localImagePath }
                    .toSet()

                viewModelScope.launch {
                    val result = deleteItemsUseCase(
                        itemIds = command.itemIds.toList(),
                        itemLocalImagePaths = selectedItemsLocalPaths,
                    )

                    result.onError { errors ->
                        _events.send(ItemsEvent.ShowErrors(errors))
                    }.onSuccess {
                        selectedItemIds.update { it - command.itemIds }
                    }
                }
            }

            is ItemsCommand.ChangeSearchQuery -> {
                savedStateHandle[KEY_SEARCH_QUERY] = command.query
            }

            ItemsCommand.UnselectItems -> {
                selectedItemIds.value = emptySet()
            }

            ItemsCommand.CleanSearchQueryClick -> {
                savedStateHandle[KEY_SEARCH_QUERY] = ""
            }
        }
    }

    private fun changeSelectedStatus(itemId: Int) {
        selectedItemIds.update { currentSet ->
            if (itemId in currentSet) currentSet - itemId else currentSet + itemId
        }
    }

    private fun navigateToSaveItem(itemId: Int) {
        viewModelScope.launch {
            _events.send(ItemsEvent.NavigateToSaveItem(itemId))
        }
    }

    private fun getFilteredItems(
        searchQuery: String,
        uiItems: List<ItemUiModel>,
    ): List<ItemUiModel> {
        val filteredItems = if (searchQuery.isBlank()) {
            uiItems
        } else {
            uiItems.filter { it.name.startsWith(searchQuery, ignoreCase = true) }
        }
        return filteredItems
    }
}

sealed interface ItemsCommand {
    data class DeleteItem(val itemId: Int, val itemLocalImagePath: String?) : ItemsCommand
    data class ClickItem(val itemId: Int) : ItemsCommand
    data class LongClickItem(val itemId: Int) : ItemsCommand
    data class DeleteItems(val itemIds: Set<Int>) : ItemsCommand
    data class ChangeSearchQuery(val query: String) : ItemsCommand
    data object CleanSearchQueryClick : ItemsCommand
    data object UnselectItems : ItemsCommand
}

sealed interface ItemsEvent {
    data class NavigateToSaveItem(val itemId: Int) : ItemsEvent
    data class ShowErrors(val errors: List<Error>) : ItemsEvent
}

@Immutable
sealed interface ItemsUiState {
    data object Loading : ItemsUiState

    data class Success(
        val items: List<ItemUiModel>,
        val filteredItemsByQuery: List<ItemUiModel>,
        val selectedItemIds: Set<Int>,
    ) : ItemsUiState
}

@Immutable
data class ItemUiModel(
    val id: Int,
    val name: String,
    val localImagePath: String?,
    val dateOfPurchase: LocalDate,
)
