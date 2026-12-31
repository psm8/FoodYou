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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.maksimowiczm.foodyou.shared.ui.component.ArrowBackIconButton
import com.maksimowiczm.foodyou.shared.ui.extension.add
import com.maksimowiczm.foodyou.shared.ui.utility.LocalDateFormatter
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.Money
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import io.github.psm8.kcalibi.shopreceipts.Shop
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Connects shops and shows what was bought there. */
@Composable
fun ShopReceiptsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: ShopReceiptsViewModel = koinViewModel()
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val loginPage = state?.login?.page

    if (loginPage != null)
        LoginScreen(loginPage, viewModel::finishLogin, viewModel::closeLogin, modifier)
    else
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
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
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
                    )
                ReceiptCard(
                    receipt,
                    isOpenAtFirst = receipt.id == state.receipts.opened,
                    onNotMine,
                    onMine,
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

@Composable
private fun ReceiptCard(
    readableReceipt: ReadableReceipt,
    isOpenAtFirst: Boolean,
    onNotMine: (ReceiptLineId) -> Unit,
    onMine: (ReceiptLineId) -> Unit,
) {
    val (id, receipt, lines) = readableReceipt
    var isOpen by rememberSaveable { mutableStateOf(isOpenAtFirst) }

    Card {
        Column {
            Surface(
                onClick = { isOpen = !isOpen },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                ReceiptHeader(id.shop, receipt, isOpen)
            }
            if (isOpen) {
                HorizontalDivider()
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    lines.forEach { Line(it, onNotMine, onMine) }
                    Deposits(receipt)
                }
            }
        }
    }
}

@Composable
private fun ReceiptHeader(shop: Shop, receipt: Receipt, isOpen: Boolean) {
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
        val end = Modifier.align(Alignment.End)
        when (state.outcome) {
            is LineOutcome.Added,
            is LineOutcome.NothingLeft ->
                LineButton(Res.string.action_not_mine, end) { onNotMine(state.id) }
            is LineOutcome.NotMine -> LineButton(Res.string.action_mine, end) { onMine(state.id) }
            else -> Unit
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

@Composable
private fun LineButton(text: StringResource, modifier: Modifier, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = modifier, shapes = ButtonDefaults.shapes()) {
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
