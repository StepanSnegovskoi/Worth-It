@file:OptIn(ExperimentalLayoutApi::class)

package com.metes.worthit.feature.save.item

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metes.worthit.core.common.toLocalDateFromUtc
import com.metes.worthit.core.common.toUtcEpochMilli
import com.metes.worthit.core.designsystem.R as DesignR
import com.metes.worthit.core.designsystem.component.animation.WorthItAnimatedVisibility
import com.metes.worthit.core.designsystem.component.button.WorthItIconButton
import com.metes.worthit.core.designsystem.component.defaults.WorthItCardDefaults
import com.metes.worthit.core.designsystem.component.defaults.WorthItFloatingActionButtonDefaults
import com.metes.worthit.core.designsystem.component.error.ErrorScreen
import com.metes.worthit.core.designsystem.component.image.WorthItIcon
import com.metes.worthit.core.designsystem.component.image.WorthItSubcomposeImage
import com.metes.worthit.core.designsystem.component.nav.WorthItTopAppBar
import com.metes.worthit.core.designsystem.component.preview.PreviewBottomTab
import com.metes.worthit.core.designsystem.component.preview.ThemePreviewConfig
import com.metes.worthit.core.designsystem.component.preview.ThemePreviewParameter
import com.metes.worthit.core.designsystem.component.preview.WorthItScreenPreview
import com.metes.worthit.core.designsystem.component.progress.LoadingScreen
import com.metes.worthit.core.designsystem.component.text.WorthItText
import com.metes.worthit.core.designsystem.snackbar.WorthItSnackbar
import com.metes.worthit.core.designsystem.theme.AppTheme
import com.metes.worthit.core.designsystem.util.rememberDateFormatter
import com.metes.worthit.core.domain.entity.Currency
import com.metes.worthit.core.domain.error.BusinessError
import com.metes.worthit.core.presentation.ObserveAsEvents
import com.metes.worthit.core.presentation.UiText
import com.metes.worthit.core.presentation.toUiText
import com.metes.worthit.feature.save.item.SaveItemCommand.ChangeCurrency
import com.metes.worthit.feature.save.item.SaveItemCommand.ChangeDescription
import com.metes.worthit.feature.save.item.SaveItemCommand.ChangeName
import com.metes.worthit.feature.save.item.SaveItemCommand.ChangePrice
import com.metes.worthit.feature.save.item.SaveItemCommand.SelectBoughtDate
import com.metes.worthit.feature.save.item.component.button.SaveItemFloatingActionButton
import com.metes.worthit.feature.save.item.component.button.SaveItemTopBarButton
import com.metes.worthit.feature.save.item.component.currency.CurrenciesDialog
import com.metes.worthit.feature.save.item.component.date.DateField
import com.metes.worthit.feature.save.item.component.date.PastOrPresentDatePickerDialog
import com.metes.worthit.feature.save.item.component.input.field.DescriptionTextField
import com.metes.worthit.feature.save.item.component.input.field.NameTextField
import com.metes.worthit.feature.save.item.component.input.field.PriceField
import com.metes.worthit.feature.save.item.component.time.unit.PricePerTimeUnitField
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
fun SaveItemRoute(
    modifier: Modifier = Modifier,
    viewModel: SaveItemViewModel,
    onNavigateToItems: () -> Unit,
    onBackClick: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val name by viewModel.name.collectAsStateWithLifecycle()
    val price by viewModel.price.collectAsStateWithLifecycle()
    val description by viewModel.description.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val nameFocusRequester = remember { FocusRequester() }
    val priceFocusRequester = remember { FocusRequester() }

    val photoPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                viewModel.processCommand(SaveItemCommand.SelectImage(uri))
            }
        }

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            SaveItemEvent.NavigateToPreviousScreen -> onNavigateToItems()

            is SaveItemEvent.ShowErrors -> {
                val error = event.errors.firstOrNull() ?: return@ObserveAsEvents

                when (error) {
                    BusinessError.ItemNameIsBlank -> {
                        nameFocusRequester.requestFocus()
                    }

                    BusinessError.ItemPriceCanContainOnlyNumbers,
                    is BusinessError.ItemPriceCantBeMoreThan,
                    BusinessError.ItemPriceCantBeNegative,
                    -> {
                        priceFocusRequester.requestFocus()
                    }

                    else -> launch {
                        snackbarHostState.showSnackbar(
                            message = error.toUiText().asString(context),
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
            }
        }
    }

    when (val currentState = uiState) {
        SaveItemUiState.Loading -> LoadingScreen(modifier = modifier)

        is SaveItemUiState.Success -> SaveItemScreen(
            uiState = currentState,
            snackbarHostState = snackbarHostState,
            name = name,
            description = description,
            price = price,
            nameFocusRequester = nameFocusRequester,
            priceFocusRequester = priceFocusRequester,
            modifier = modifier,
            onAddItemClick = { viewModel.processCommand(SaveItemCommand.SaveItem) },
            onNameChange = { viewModel.processCommand(ChangeName(it)) },
            onPriceChange = { viewModel.processCommand(ChangePrice(it)) },
            onDescriptionChange = {
                viewModel.processCommand(ChangeDescription(it))
            },
            onBackClick = onBackClick,
            onImageClick = {
                photoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onCurrencyChange = { viewModel.processCommand(ChangeCurrency(it)) },
            onRemoveImageClick = { viewModel.processCommand(SaveItemCommand.RemoveImage) },
            onRemoveNameClick = { viewModel.processCommand(SaveItemCommand.RemoveName) },
            onRemoveItemClick = { viewModel.processCommand(SaveItemCommand.RemoveItem) },
            onRemoveDescriptionClick = {
                viewModel.processCommand(SaveItemCommand.RemoveDescription)
            },
            onSelectBoughtDate = { viewModel.processCommand(SelectBoughtDate(it)) },
        )

        is SaveItemUiState.Error -> ErrorScreen(
            message = currentState.message.asString(),
            onClick = onNavigateToItems,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SaveItemScreen(
    uiState: SaveItemUiState.Success,
    snackbarHostState: SnackbarHostState,
    name: String,
    description: String,
    price: String,
    nameFocusRequester: FocusRequester,
    priceFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onAddItemClick: () -> Unit,
    onNameChange: (String) -> Unit,
    onPriceChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onBackClick: () -> Unit,
    onImageClick: () -> Unit,
    onRemoveImageClick: () -> Unit,
    onRemoveNameClick: () -> Unit,
    onRemoveItemClick: () -> Unit,
    onRemoveDescriptionClick: () -> Unit,
    onCurrencyChange: (Currency) -> Unit,
    onSelectBoughtDate: (Long) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dateFormatter = rememberDateFormatter()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val formattedDate = remember(uiState.dateOfPurchaseMillis) {
        dateFormatter.format(Instant.ofEpochMilli(uiState.dateOfPurchaseMillis))
    }

    val showDatePicker = rememberSaveable { mutableStateOf(false) }
    val showCurrencies = rememberSaveable { mutableStateOf(false) }
    val isImeVisible = WindowInsets.isImeVisible

    CurrenciesDialog(
        show = showCurrencies.value,
        onDismissRequest = { showCurrencies.value = false },
        contentPadding = PaddingValues(vertical = WorthItCardDefaults.elevation * 2),
        onCurrencyClick = {
            showCurrencies.value = false
            onCurrencyChange(it)
        },
    )

    PastOrPresentDatePickerDialog(
        show = showDatePicker.value,
        currentDate = uiState.currentDate,
        selectedDate = uiState.dateOfPurchaseMillis.toLocalDateFromUtc(),
        onDismissRequest = { showDatePicker.value = false },
        onDateSelected = { date ->
            onSelectBoughtDate(date.toUtcEpochMilli())
            showDatePicker.value = false
        },
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppTheme.colorScheme.background)
            .imePadding()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                focusManager.clearFocus()
            },
    ) {
        // Column for TopBar with scroll behavior
        Column(modifier = Modifier.fillMaxSize()) {
            TopBar(
                isEditingMode = uiState.isEditingMode,
                isRemoveIconButtonVisible = uiState.imageUri != null,
                keyboardController = keyboardController,
                onBackClick = onBackClick,
                scrollBehavior = scrollBehavior,
                onRemoveImageClick = onRemoveImageClick,
                isImeVisible = isImeVisible,
                onAddItemClick = onAddItemClick,
            )
            // Column for content
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = WorthItFloatingActionButtonDefaults.scrollableFabClearance)
                    .padding(top = 8.dp, start = 8.dp, end = 8.dp),
            ) {
                WorthItSubcomposeImage(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 8.dp)
                        .size(240.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onImageClick),
                    model = uiState.imageUri,
                    contentScale = ContentScale.Fit,
                    defaultImageDrawableRes = R.drawable.image_search_24dp,
                    contentDescription = stringResource(R.string.select_image_desc),
                )

                NameTextField(
                    name = name,
                    nameError = uiState.nameError,
                    modifier = Modifier.focusRequester(nameFocusRequester),
                    onRemoveNameClick = onRemoveNameClick,
                    onNameChange = onNameChange,
                )

                DescriptionTextField(
                    description = description,
                    onRemoveDescriptionClick = onRemoveDescriptionClick,
                    onDescriptionChange = onDescriptionChange,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
//                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    DateField(
                        date = formattedDate,
                        modifier = Modifier.weight(1f),
                        onIconClick = { showDatePicker.value = true },
                    )

                    PriceField(
                        price = price,
                        currency = uiState.currency,
                        priceError = uiState.priceError,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(priceFocusRequester),
                        onIconClick = { showCurrencies.value = true },
                        onPriceChange = onPriceChange,
                    )
                }

                uiState.getPricesPerTimeUnits(price).fastForEach { pricePerTimeUnit ->
                    PricePerTimeUnitField(
                        price = pricePerTimeUnit.amount,
                        timeUnit = pricePerTimeUnit.timeUnit,
                        timeUnitsFromPurchase = pricePerTimeUnit.timeUnitsFromPurchase,
                        modifier = Modifier
                            .fillMaxWidth(),
                    )
                }

                if (uiState.isEditingMode) {
                    Spacer(Modifier.height(16.dp))
                    WorthItIconButton(
                        onClick = {
                            keyboardController?.hide()
                            onRemoveItemClick()
                        },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(56.dp),
                    ) {
                        WorthItIcon(
                            modifier = Modifier.size(56.dp),
                            drawableRes = DesignR.drawable.delete_48dp,
                            contentDescriptionRes = R.string.cd_remove_image,
                        )
                    }
                }
            }
        }

        WorthItAnimatedVisibility(
            visible = !isImeVisible,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = WorthItFloatingActionButtonDefaults.fabSpaceAround,
                    bottom = WorthItFloatingActionButtonDefaults.fabSpaceAround,
                ),
        ) {
            SaveItemFloatingActionButton(
                isEditingMode = uiState.isEditingMode,
            ) {
                keyboardController?.hide()
                onAddItemClick()
            }
        }

        WorthItSnackbar(
            snackbarHostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    bottom = if (isImeVisible) {
                        0.dp
                    } else {
                        WorthItFloatingActionButtonDefaults.scrollableFabClearance
                    },
                ),
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun TopBar(
    isEditingMode: Boolean,
    isRemoveIconButtonVisible: Boolean,
    keyboardController: SoftwareKeyboardController?,
    onBackClick: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    onRemoveImageClick: () -> Unit,
    isImeVisible: Boolean,
    onAddItemClick: () -> Unit,
) {
    WorthItTopAppBar(
        title = {
            WorthItText(
                text = stringResource(
                    if (isEditingMode) R.string.editing_item else R.string.adding_item,
                ),
            )
        },
        navigationIcon = {
            WorthItIconButton(
                onClick = {
                    keyboardController?.hide()
                    onBackClick()
                },
                content = {
                    WorthItIcon(
                        drawableRes = DesignR.drawable.back_24dp,
                        contentDescriptionRes = R.string.cd_back,
                    )
                },
            )
        },
        scrollBehavior = scrollBehavior,
        actions = {
            Row(
                modifier = Modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                WorthItAnimatedVisibility(
                    visible = isRemoveIconButtonVisible,
                    modifier = Modifier.size(36.dp),
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally(),
                ) {
                    WorthItIconButton(onClick = onRemoveImageClick) {
                        WorthItIcon(
                            drawableRes = R.drawable.remove_image_36dp,
                            contentDescriptionRes = R.string.cd_remove_image,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                WorthItAnimatedVisibility(
                    visible = isImeVisible,
                    modifier = Modifier.size(36.dp),
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally(),
                ) {
                    SaveItemTopBarButton(
                        isEditingMode = isEditingMode,
                    ) {
                        keyboardController?.hide()
                        onAddItemClick()
                    }
                }
            }
        },
    )
}

@Preview
@Composable
private fun SaveItemScreenPreview(
    @PreviewParameter(ThemePreviewParameter::class) theme: ThemePreviewConfig,
) {
    val nameFocusRequester = remember { FocusRequester() }
    val priceFocusRequester = remember { FocusRequester() }

    WorthItScreenPreview(
        theme = theme,
        selectedTab = PreviewBottomTab.SaveItem,
    ) { _, modifier ->
        SaveItemScreen(
            uiState = SaveItemUiState.Success(
                imageUri = null,
                currency = Currency.EUR,
                dateOfPurchaseMillis = LocalDate.now().toUtcEpochMilli(),
                currentDate = LocalDate.now(),
                nameError = UiText.StringResource(R.string.enter_name),
                priceError = UiText.StringResource(R.string.price_must_be_a_number),
                isEditingMode = true,
            ),
            snackbarHostState = SnackbarHostState(),
            name = "Bike",
            price = "1999",
            description = "This is my first bike",
            nameFocusRequester = nameFocusRequester,
            priceFocusRequester = priceFocusRequester,
            modifier = modifier,
            onAddItemClick = { },
            onNameChange = { },
            onPriceChange = { },
            onDescriptionChange = { },
            onBackClick = { },
            onImageClick = { },
            onRemoveImageClick = { },
            onRemoveNameClick = { },
            onRemoveItemClick = { },
            onRemoveDescriptionClick = { },
            onCurrencyChange = { },
            onSelectBoughtDate = { },
        )
    }
}
