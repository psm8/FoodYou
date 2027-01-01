package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.SearchViewModel
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.features.userrecipe.FoodPicker
import com.maksimowiczm.foodyou.shared.ui.component.ArrowBackIconButton
import com.maksimowiczm.foodyou.shared.ui.extension.LaunchedCollectWithLifecycle
import com.maksimowiczm.foodyou.shared.ui.extension.add
import com.maksimowiczm.foodyou.shared.ui.saveable.jsonSaver
import com.maksimowiczm.foodyou.shared.ui.utility.LocalDateFormatter
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.userproduct.domain.UserProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.features.assumedeating.ChangeUsePlanDialog
import io.github.psm8.kcalibi.features.assumedeating.UnchosenUsePeriod
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.Money
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import io.github.psm8.kcalibi.shopreceipts.Shop
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Connects shops and shows what was bought there. The user says there what a product is.
 *
 * @param onCreateProduct opens the form for an own product, filled in.
 * @param createdProductId a product made with [onCreateProduct], used for the line it was made for.
 */
@Composable
fun ShopReceiptsScreen(
    onBack: () -> Unit,
    onCreateProduct: (UserProduct) -> Unit,
    createdProductId: UserProductId?,
    onCreatedProductUsed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: ShopReceiptsViewModel = koinViewModel()
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val chosenFood by viewModel.chosenFood.collectAsStateWithLifecycle()
    val loginPage = state?.login?.page

    // The line a product is being made for.
    var productLineId by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf<ReceiptLineId?>(null) }
    LaunchedEffect(createdProductId) {
        if (createdProductId != null) {
            productLineId?.let { viewModel.correct(it, createdProductId) }
            onCreatedProductUsed()
        }
    }

    // The line the user is saying what it is, and whether they are searching for its food.
    var matchedLineId by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf<ReceiptLineId?>(null) }
    var isSearching by rememberSaveable { mutableStateOf(false) }
    val matchedLine = matchedLineId?.let { state?.receipts?.find(it) }
    val closeMatch = {
        matchedLineId = null
        isSearching = false
    }

    val suggestion = matchedLine?.suggestion
    val suggestedFood =
        viewModel.suggestedFood.collectAsStateWithLifecycle().value?.takeIfFor(matchedLine)
    LaunchedEffect(suggestion) {
        if (suggestion is NameSuggestion.Food) viewModel.loadSuggestedFood(suggestion)
    }

    // So that the user is back at the same line after the search.
    val receiptsState = rememberSaveableStateHolder()
    val snackbarHostState = remember { SnackbarHostState() }
    MatchMessages(viewModel.uiEvents, snackbarHostState)

    if (matchedLine != null && isSearching)
        return LineFoodPicker(
            initialSearch = suggestion?.nameToSearch(suggestedFood),
            onPick = {
                closeMatch()
                viewModel.chooseFood(matchedLine, it)
            },
            onBack = closeMatch,
            modifier = modifier,
        )
    if (matchedLine != null)
        MatchLineSheet(
            state = matchedLine,
            suggestedFood = suggestedFood,
            onDismissRequest = closeMatch,
            onConfirmSuggestedFood = {
                closeMatch()
                viewModel.confirmSuggestedFood(matchedLine)
            },
            onEnterPackSize = {
                closeMatch()
                matchedLine.found?.let { viewModel.enterPackSize(matchedLine, it) }
            },
            onChooseFood = { isSearching = true },
            onOwnProduct = {
                closeMatch()
                productLineId = matchedLine.id
                onCreateProduct(matchedLine.toOwnProduct())
            },
            onNotFood = {
                closeMatch()
                viewModel.matchToNotFood(matchedLine.id)
            },
        )
    chosenFood?.let {
        ChosenFoodDialog(it, viewModel::closeChosenFood, viewModel::matchChosenFood)
    }

    if (loginPage != null)
        LoginScreen(loginPage, viewModel::finishLogin, viewModel::closeLogin, modifier)
    else
        receiptsState.SaveableStateProvider("receipts") {
            ShopReceiptsScreen(
                state = state,
                onBack = onBack,
                onLogin = viewModel::openLogin,
                onCheck = viewModel::checkForReceipts,
                onDisconnect = viewModel::disconnect,
                onTickOffered = viewModel::tickOffered,
                onAddTicked = viewModel::addTicked,
                onAskBeforeAdding = viewModel::setAskBeforeAdding,
                onTickLine = viewModel::tickLine,
                onConfirm = viewModel::confirm,
                onNotMine = viewModel::markNotMine,
                onMine = viewModel::takeBack,
                onMatch = { matchedLineId = it },
                snackbarHostState = snackbarHostState,
                modifier = modifier,
            )
        }
}

@Composable
private fun MatchMessages(events: Flow<MatchUiEvent>, snackbarHostState: SnackbarHostState) {
    val scope = rememberCoroutineScope()
    val nameSelector = LocalFoodNameSelector.current
    LaunchedCollectWithLifecycle(events) { event ->
        // Launched, because showing it suspends and would hold back the next event.
        scope.launch {
            val message =
                when (event) {
                    MatchUiEvent.FoodUnavailable -> getString(Res.string.error_food_not_loaded)
                    is MatchUiEvent.NoCalories ->
                        getString(
                            Res.string.error_food_without_calories,
                            event.food.headline(nameSelector),
                        )
                    is MatchUiEvent.CountsLater ->
                        getString(
                            Res.string.neutral_counts_later,
                            event.food.headline(nameSelector),
                        )
                }
            snackbarHostState.currentSnackbarData?.dismiss()
            val _ = snackbarHostState.showSnackbar(message)
        }
    }
}

/** Null for a suggestion that the user can confirm, because then they look for something else. */
private fun NameSuggestion.nameToSearch(suggested: SuggestedFood?): String? =
    when (this) {
        is NameSuggestion.NameOnly -> name
        is NameSuggestion.Food ->
            name.takeIf {
                suggested != null && !suggested.isLoading && suggested.food == null
            }
        is NameSuggestion.NotFood -> null
    }

@Composable
private fun LineFoodPicker(
    initialSearch: String?,
    onPick: (FoodSnapshotId.Tracked) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val searchViewModel: SearchViewModel = koinViewModel { parametersOf(null) }
    // The view model outlives this screen, and with it the search for the line before.
    LaunchedEffect(Unit) { searchViewModel.search(initialSearch) }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        onBackCompleted = onBack,
    )
    FoodPicker(
        textFieldState = rememberTextFieldState(initialSearch.orEmpty()),
        onPick = onPick,
        onBack = onBack,
        searchViewModel = searchViewModel,
        modifier = modifier,
    )
}

@Composable
private fun LoginScreen(
    login: BiedronkaLogin,
    onRedirect: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        onBackCompleted = onClose,
    )
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.headline_log_in_to_biedronka)) },
                navigationIcon = { ArrowBackIconButton(onClose) },
            )
        },
    ) { contentPadding ->
        BiedronkaLoginPage(
            login = login,
            onRedirect = onRedirect,
            modifier = Modifier.fillMaxSize().padding(contentPadding).imePadding(),
        )
    }
}

@Composable
private fun ShopReceiptsScreen(
    state: ShopReceiptsUiState?,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onCheck: () -> Unit,
    onDisconnect: () -> Unit,
    onTickOffered: (ReceiptId, Boolean) -> Unit,
    onAddTicked: () -> Unit,
    onAskBeforeAdding: (Boolean) -> Unit,
    onTickLine: (ReceiptLineId, Boolean) -> Unit,
    onConfirm: (ReadableReceipt) -> Unit,
    onNotMine: (ReceiptLineId) -> Unit,
    onMine: (ReceiptLineId) -> Unit,
    onMatch: (ReceiptLineId) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.headline_shop_receipts)) },
                navigationIcon = { ArrowBackIconButton(onBack) },
            )
        },
    ) { contentPadding ->
        if (state == null) return@Scaffold
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding.add(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { ConnectionCard(state, onLogin, onCheck, onDisconnect) }
            item { AskBeforeAddingCard(state.asksBeforeAdding, onAskBeforeAdding) }
            if (state.receipts.offered.isNotEmpty())
                item { OfferedReceiptsCard(state.receipts, onTickOffered, onAddTicked) }
            if (state.missing > 0)
                item { ReceiptsNote(Res.plurals.neutral_missing_receipts, state.missing) }
            if (state.receipts.unreadable > 0)
                item {
                    ReceiptsNote(
                        Res.plurals.neutral_unreadable_receipts,
                        state.receipts.unreadable,
                    )
                }
            if (state.hasNoReceipts)
                item {
                    Text(
                        text = stringResource(Res.string.neutral_no_receipts),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            items(state.receipts.readable, key = { it.id.toString() }) { receipt ->
                if (receipt.isUnconfirmed)
                    return@items ConfirmReceiptCard(
                        receipt,
                        onTickLine,
                        onConfirm = { onConfirm(receipt) },
                        onNotMine,
                        onMine,
                        onMatch,
                    )
                ReceiptCard(
                    receipt,
                    isOpenAtFirst = receipt.id == state.receipts.opened,
                    onNotMine,
                    onMine,
                    onMatch,
                )
            }
        }
    }
}

@Composable
private fun ReceiptsNote(text: PluralStringResource, receipts: Int) {
    Text(
        text = pluralStringResource(text, receipts, receipts),
        modifier = Modifier.padding(horizontal = 16.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun ConnectionCard(
    state: ShopReceiptsUiState,
    onLogin: () -> Unit,
    onCheck: () -> Unit,
    onDisconnect: () -> Unit,
) {
    var isDisconnecting by rememberSaveable { mutableStateOf(false) }
    if (isDisconnecting)
        DisconnectDialog(
            onDismissRequest = { isDisconnecting = false },
            onDisconnect = {
                isDisconnecting = false
                onDisconnect()
            },
        )

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(Res.string.headline_biedronka),
                style = MaterialTheme.typography.titleLarge,
            )
            if (state.problem != null)
                ShopProblemText(state.problem, isOfNewLogin = state.login.error != null)
            ConnectionStatus(state)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = if (state.needsLogin) onLogin else onCheck,
                    shapes = ButtonDefaults.shapes(),
                    enabled = !state.isBusy,
                ) {
                    Text(
                        stringResource(
                            when {
                                !state.isConnected -> Res.string.action_connect_shop
                                state.needsLogin -> Res.string.action_log_in_again
                                else -> Res.string.action_check_for_receipts
                            }
                        )
                    )
                }
                if (state.isConnected)
                    TextButton(
                        onClick = { isDisconnecting = true },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(Res.string.action_disconnect_shop))
                    }
            }
        }
    }
}

@Composable
private fun ConnectionStatus(state: ShopReceiptsUiState) {
    val checkedAt = state.checkedAt
    when {
        state.isBusy -> {
            Text(
                stringResource(
                    if (state.login.isRunning) Res.string.neutral_logging_in
                    else Res.string.neutral_checking_for_receipts
                )
            )
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        !state.isConnected -> Text(stringResource(Res.string.description_connect_biedronka))
        state.problem == null -> {
            Text(stringResource(Res.string.neutral_connected))
            if (checkedAt != null) {
                val time = checkedAt.toLocalDateTime(TimeZone.currentSystemDefault())
                Text(
                    text =
                        stringResource(
                            Res.string.neutral_last_checked,
                            LocalDateFormatter.current.formatDateTime(time),
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun DisconnectDialog(onDismissRequest: () -> Unit, onDisconnect: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            Button(onClick = onDisconnect, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_disconnect_shop))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(stringResource(Res.string.question_disconnect_biedronka)) },
        text = { Text(stringResource(Res.string.description_disconnect_biedronka)) },
    )
}

/**
 * Shows the lines at once when [isOpenAtFirst] or when one waits for the user, otherwise when
 * tapped.
 */
@Composable
private fun ReceiptCard(
    readableReceipt: ReadableReceipt,
    isOpenAtFirst: Boolean,
    onNotMine: (ReceiptLineId) -> Unit,
    onMine: (ReceiptLineId) -> Unit,
    onMatch: (ReceiptLineId) -> Unit,
) {
    val (id, receipt, lines, unmatched) = readableReceipt
    var isOpen by rememberSaveable { mutableStateOf(isOpenAtFirst || unmatched > 0) }

    Card {
        Column {
            Surface(
                onClick = { isOpen = !isOpen },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                ReceiptHeader(id.shop, receipt, unmatched, isOpen)
            }
            if (isOpen) {
                HorizontalDivider()
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    lines.forEach { Line(it, onNotMine, onMine, onMatch) }
                    Deposits(receipt)
                }
            }
        }
    }
}

@Composable
private fun ReceiptHeader(shop: Shop, receipt: Receipt, unmatched: Int, isOpen: Boolean) {
    val lines = receipt.lines.size

    Row(
        modifier = Modifier.padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            ShopAndDate(shop, receipt)
            Text(
                text = pluralStringResource(Res.plurals.neutral_products_on_receipt, lines, lines),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (unmatched > 0)
                Text(
                    text =
                        pluralStringResource(
                            Res.plurals.neutral_not_counted_yet,
                            unmatched,
                            unmatched,
                        ),
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.labelLarge,
                )
        }
        Text(text = receipt.total.text(), style = MaterialTheme.typography.titleMedium)
        Icon(
            imageVector =
                if (isOpen) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
            contentDescription =
                stringResource(
                    if (isOpen) Res.string.action_collapse else Res.string.action_expand
                ),
        )
    }
}

@Composable
internal fun ShopAndDate(shop: Shop, receipt: Receipt) {
    Text(
        text =
            stringResource(
                when (shop) {
                    Shop.Biedronka -> Res.string.headline_biedronka
                }
            ),
        style = MaterialTheme.typography.titleMedium,
    )
    Text(
        text = LocalDateFormatter.current.formatDateTime(receipt.date),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
internal fun Line(
    state: LineUiState,
    onNotMine: (ReceiptLineId) -> Unit,
    onMine: (ReceiptLineId) -> Unit,
    onMatch: (ReceiptLineId) -> Unit,
) {
    val line = state.line
    val amount =
        stringResource(
            if (line.isWeighed) Res.string.neutral_bought_kilograms
            else Res.string.neutral_bought_pieces,
            line.amount.formatCompact(decimals = 3),
        )

    Column {
        NameAndPrice(line.name, line.paid)
        Text(
            text =
                if (line.discount.grosze == 0L) amount
                else
                    stringResource(
                        Res.string.neutral_with_discount,
                        amount,
                        line.discount.text(),
                    ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        LineOutcomeText(state.outcome)
        if (state.unchosenUsePeriod != null) UsePeriodQuestion(state.unchosenUsePeriod)
        Row(Modifier.align(Alignment.End)) {
            when (state.outcome) {
                is LineOutcome.Added,
                is LineOutcome.NothingLeft -> {
                    LineButton(Res.string.action_change_match) { onMatch(state.id) }
                    LineButton(Res.string.action_not_mine) { onNotMine(state.id) }
                }
                is LineOutcome.NotMine -> LineButton(Res.string.action_mine) { onMine(state.id) }
                LineOutcome.NotFood ->
                    LineButton(Res.string.action_change_match) { onMatch(state.id) }
                is LineOutcome.Unmatched ->
                    FilledTonalButton(
                        onClick = { onMatch(state.id) },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(Res.string.action_say_what_it_is))
                    }
                else -> Unit
            }
        }
    }
}

/** So that the lines add up to the total. */
@Composable
internal fun Deposits(receipt: Receipt) {
    if (receipt.deposits.grosze != 0L)
        NameAndPrice(
            name = stringResource(Res.string.neutral_bottle_deposits),
            price = receipt.deposits,
        )
}

/** Asks on the receipt, because the food was added without the user. */
@Composable
private fun UsePeriodQuestion(unchosen: UnchosenUsePeriod) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    if (isOpen)
        ChangeUsePlanDialog(unchosen.batch, unchosen.usePlan, onDismissRequest = { isOpen = false })

    Text(
        text = stringResource(Res.string.neutral_counts_in_one_meal),
        modifier = Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
    FilledTonalButton(onClick = { isOpen = true }, shapes = ButtonDefaults.shapes()) {
        Text(stringResource(Res.string.headline_how_long_will_it_last))
    }
}

@Composable
private fun LineButton(text: StringResource, onClick: () -> Unit) {
    TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) {
        Text(stringResource(text))
    }
}

@Composable
private fun NameAndPrice(name: String, price: Money) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text = name, modifier = Modifier.weight(1f))
        Text(price.text())
    }
}

@Composable
internal fun Card(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        content = content,
    )
}
