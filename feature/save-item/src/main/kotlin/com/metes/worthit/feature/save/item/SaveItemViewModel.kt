@file:OptIn(ExperimentalCoroutinesApi::class)

package com.metes.worthit.feature.save.item

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metes.worthit.core.common.toLocalDateFromUtc
import com.metes.worthit.core.common.toUtcEpochMilli
import com.metes.worthit.core.domain.entity.Currency
import com.metes.worthit.core.domain.entity.TimeUnit
import com.metes.worthit.core.domain.entity.between
import com.metes.worthit.core.domain.entity.calculatePrice
import com.metes.worthit.core.domain.error.BusinessError
import com.metes.worthit.core.domain.error.Error
import com.metes.worthit.core.domain.usecase.DeleteItemUseCase
import com.metes.worthit.core.domain.usecase.GetItemByIdUseCase
import com.metes.worthit.core.domain.usecase.SaveItemUseCase
import com.metes.worthit.core.domain.utils.DateProvider
import com.metes.worthit.core.domain.utils.UserSettings
import com.metes.worthit.core.domain.utils.onError
import com.metes.worthit.core.domain.utils.onResult
import com.metes.worthit.core.domain.utils.onSuccess
import com.metes.worthit.core.domain.validator.ItemValidator
import com.metes.worthit.core.presentation.UiText
import com.metes.worthit.core.presentation.toUiText
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val KEY_NAME = "item_name"
private const val KEY_PRICE = "item_price"
private const val KEY_DESCRIPTION = "item_description"
private const val KEY_IMAGE_PATH = "item_image_path"
private const val KEY_BOUGHT_DATE_MILLIS = "item_bought_date"
private const val KEY_HAS_ATTEMPTED_SAVE = "has_attempted_save"
private const val KEY_CURRENCY = "currency"

@HiltViewModel(assistedFactory = SaveItemViewModel.Factory::class)
class SaveItemViewModel @AssistedInject constructor(
    private val saveItemUseCase: SaveItemUseCase,
    private val getItemByIdUseCase: GetItemByIdUseCase,
    private val deleteItemUseCase: DeleteItemUseCase,
    private val savedStateHandle: SavedStateHandle,
    private val userSettings: UserSettings,
    private val itemValidator: ItemValidator,
    private val clock: Clock,
    currentDateProvider: DateProvider,
    @Assisted private val itemId: Int? = null,
    @Assisted private val imageUri: Uri? = null,
) : ViewModel() {

    private val isEditingMode = itemId != null
    private var previousImageLocalPath: String? = null
    private val initialSelectedDateMillis = LocalDate.now(clock).toUtcEpochMilli()

    private val initializationState = MutableStateFlow<InitializationState>(
        InitializationState.Loading,
    )
    private val isSavingFlow = MutableStateFlow(false)

    private val hasAttemptedSaveFlow = savedStateHandle.getStateFlow(KEY_HAS_ATTEMPTED_SAVE, false)
    val name = savedStateHandle.getStateFlow(KEY_NAME, "")
    val price = savedStateHandle.getStateFlow(KEY_PRICE, "")
    val description = savedStateHandle.getStateFlow(KEY_DESCRIPTION, "")
    private val currentUriFlow = savedStateHandle.getStateFlow(KEY_IMAGE_PATH, imageUri)
    private val dateOfPurchaseMillisFlow = savedStateHandle.getStateFlow(
        key = KEY_BOUGHT_DATE_MILLIS,
        initialValue = initialSelectedDateMillis,
    )

    private val currencyFlow = combine(
        savedStateHandle.getStateFlow<String?>(KEY_CURRENCY, null),
        userSettings.preferences,
    ) { savedCurrencyName, preferences ->
        if (savedCurrencyName == null) {
            preferences.currency
        } else {
            Currency.fromNameOrDefault(savedCurrencyName)
        }
    }

    private val userInputFlow = combine(
        name,
        price,
        description,
        currentUriFlow,
        ::UserInputData,
    )

    private val metaDataFlow = combine(
        currencyFlow,
        dateOfPurchaseMillisFlow,
        hasAttemptedSaveFlow,
        currentDateProvider.currentDateFlow,
        ::MetaData,
    )

    private val formStateFlow = combine(userInputFlow, metaDataFlow) { userInput, metadata ->
        val nameError = itemValidator.validateName(userInput.name).onResult(
            onSuccess = { null },
            onError = {
                if (!metadata.hasAttemptedSave) {
                    null
                } else {
                    it.first().toUiText()
                }
            },
        )

        val priceError = itemValidator.validatePrice(userInput.price).onResult(
            onSuccess = { null },
            onError = {
                if (!metadata.hasAttemptedSave) {
                    null
                } else {
                    it.first().toUiText()
                }
            },
        )

        SaveItemUiState.Success(
            imageUri = userInput.imageUri,
            currency = metadata.currency,
            dateOfPurchaseMillis = metadata.dateOfPurchaseMillis,
            currentDate = metadata.currentDate,
            nameError = nameError,
            priceError = priceError,
            isEditingMode = isEditingMode,
        )
    }

    val uiState = initializationState.flatMapLatest { state ->
        when (state) {
            is InitializationState.Error -> flowOf(
                SaveItemUiState.Error(state.message),
            )
            InitializationState.Loading -> flowOf(SaveItemUiState.Loading)
            InitializationState.Success -> formStateFlow
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SaveItemUiState.Loading,
    )

    private val _events = Channel<SaveItemEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        setItem(itemId)
    }

    private fun setItem(itemId: Int?) {
        viewModelScope.launch {
            initializationState.value = InitializationState.Loading

            if (itemId == null) {
                initializationState.value = InitializationState.Success
                return@launch
            }

            getItemByIdUseCase(itemId).onError { errors ->
                initializationState.value = InitializationState.Error(errors.first().toUiText())
            }.onSuccess { item ->
                if (item == null) {
                    initializationState.value = InitializationState.Error(
                        message = BusinessError.ItemNotFound.toUiText(),
                    )
                    return@launch
                }

                previousImageLocalPath = item.imageLocalPath

                savedStateHandle[KEY_NAME] = item.name
                savedStateHandle[KEY_DESCRIPTION] = item.description
                savedStateHandle[KEY_PRICE] = item.price?.toString() ?: ""
                savedStateHandle[KEY_IMAGE_PATH] = item.imageLocalPath?.toUri()
                savedStateHandle[KEY_BOUGHT_DATE_MILLIS] = item.dateOfPurchase.toUtcEpochMilli()
                savedStateHandle[KEY_CURRENCY] = item.currency.name

                initializationState.value = InitializationState.Success
            }
        }
    }

    fun processCommand(command: SaveItemCommand) {
        when (command) {
            is SaveItemCommand.SaveItem -> {
                saveItem()
            }

            is SaveItemCommand.ChangeName -> {
                savedStateHandle[KEY_NAME] = command.name
            }

            is SaveItemCommand.ChangePrice -> {
                val price = itemValidator.normalizePriceInput(command.price)

                savedStateHandle[KEY_PRICE] = price
            }

            is SaveItemCommand.SelectImage -> {
                savedStateHandle[KEY_IMAGE_PATH] = command.uri
            }

            is SaveItemCommand.ChangeDescription -> {
                savedStateHandle[KEY_DESCRIPTION] = command.description
            }

            is SaveItemCommand.ChangeCurrency -> {
                savedStateHandle[KEY_CURRENCY] = command.currency.name
                viewModelScope.launch {
                    userSettings.saveCurrency(command.currency)
                }
            }

            is SaveItemCommand.SelectBoughtDate -> {
                savedStateHandle[KEY_BOUGHT_DATE_MILLIS] = command.boughtDateMillis
            }

            SaveItemCommand.RemoveImage -> {
                savedStateHandle[KEY_IMAGE_PATH] = null
            }

            SaveItemCommand.RemoveName -> {
                savedStateHandle[KEY_NAME] = ""
            }

            SaveItemCommand.RemoveItem -> {
                if (itemId == null) return

                viewModelScope.launch {
                    val result = deleteItemUseCase(itemId, previousImageLocalPath)

                    result.onError { error ->
                        _events.send(SaveItemEvent.ShowErrors(error))
                    }.onSuccess {
                        _events.send(SaveItemEvent.NavigateToPreviousScreen)
                    }
                }
            }

            SaveItemCommand.RemoveDescription -> {
                savedStateHandle[KEY_DESCRIPTION] = ""
            }
        }
    }

    private fun saveItem() {
        savedStateHandle[KEY_HAS_ATTEMPTED_SAVE] = true

        if (isSavingFlow.value) return

        isSavingFlow.value = true

        val currentState = uiState.value

        if (currentState !is SaveItemUiState.Success) {
            isSavingFlow.value = false
            return
        }

        viewModelScope.launch {
            val createdAt = Instant.now(clock)
            val dateOfPurchase = currentState.dateOfPurchaseMillis.toLocalDateFromUtc()

            saveItemUseCase(
                itemId = itemId,
                name = name.value,
                description = description.value,
                price = price.value,
                currency = currentState.currency,
                createdAt = createdAt,
                dateOfPurchase = dateOfPurchase,
                selectedImageUriString = currentState.imageUri?.toString(),
                previousImageLocalPath = previousImageLocalPath,
            ).onError { errors ->
                _events.send(SaveItemEvent.ShowErrors(errors))
                isSavingFlow.value = false
            }.onSuccess {
                _events.send(SaveItemEvent.NavigateToPreviousScreen)
            }
        }
    }

    @AssistedFactory
    interface Factory {

        fun create(itemId: Int? = null, imageUri: Uri? = null): SaveItemViewModel
    }
}

sealed interface SaveItemCommand {
    data object SaveItem : SaveItemCommand
    data class ChangeName(val name: String) : SaveItemCommand
    data object RemoveName : SaveItemCommand
    data object RemoveItem : SaveItemCommand
    data class ChangePrice(val price: String) : SaveItemCommand
    data object RemoveDescription : SaveItemCommand
    data class ChangeDescription(val description: String) : SaveItemCommand
    data class SelectImage(val uri: Uri) : SaveItemCommand
    data class SelectBoughtDate(val boughtDateMillis: Long) : SaveItemCommand
    data object RemoveImage : SaveItemCommand
    data class ChangeCurrency(val currency: Currency) : SaveItemCommand
}

sealed interface SaveItemEvent {
    data object NavigateToPreviousScreen : SaveItemEvent
    data class ShowErrors(val errors: List<Error>) : SaveItemEvent
}

@Immutable
sealed interface SaveItemUiState {
    data object Loading : SaveItemUiState
    data class Success(
        val imageUri: Uri?,
        val currency: Currency,
        val dateOfPurchaseMillis: Long,
        val currentDate: LocalDate,
        val nameError: UiText?,
        val priceError: UiText?,
        val isEditingMode: Boolean,
    ) : SaveItemUiState {

        fun getPricesPerTimeUnits(price: String): List<PricePerTimeUnitModel> {
            val priceBigDecimal = price.toBigDecimalOrNull() ?: return emptyList()
            val dateOfPurchase = dateOfPurchaseMillis.toLocalDateFromUtc()

            return TimeUnit.entries.map { timeUnit ->
                PricePerTimeUnitModel(
                    timeUnit = timeUnit,
                    timeUnitsFromPurchase = timeUnit.between(dateOfPurchase, currentDate),
                    amount = timeUnit.calculatePrice(
                        price = priceBigDecimal,
                        currentDate = currentDate,
                        dateOfPurchase = dateOfPurchase,
                    ).toString(),
                )
            }
        }
    }

    data class Error(val message: UiText) : SaveItemUiState
}

private data class UserInputData(
    val name: String,
    val price: String,
    val description: String,
    val imageUri: Uri?,
)

private data class MetaData(
    val currency: Currency,
    val dateOfPurchaseMillis: Long,
    val hasAttemptedSave: Boolean,
    val currentDate: LocalDate,
)

data class PricePerTimeUnitModel(
    val timeUnit: TimeUnit,
    val timeUnitsFromPurchase: Int,
    val amount: String = "",
)

private sealed interface InitializationState {
    data object Loading : InitializationState
    data object Success : InitializationState
    data class Error(val message: UiText) : InitializationState
}
