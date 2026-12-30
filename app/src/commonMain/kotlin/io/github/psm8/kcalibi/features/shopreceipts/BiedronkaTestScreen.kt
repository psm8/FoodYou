package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.maksimowiczm.foodyou.shared.ui.component.ArrowBackIconButton
import com.maksimowiczm.foodyou.shared.ui.extension.add
import com.maksimowiczm.foodyou.shared.ui.utility.LocalDateFormatter
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.shopreceipts.BarcodeResult
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnection
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.DownloadedReceipts
import io.github.psm8.kcalibi.shopreceipts.Money
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptLine
import kotlin.math.absoluteValue
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Shows whether the receipts of Biedronka are good enough to build on. */
@Composable
fun BiedronkaTestScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: BiedronkaTestViewModel = koinViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val connection by viewModel.savedConnection.collectAsStateWithLifecycle()
    val login = state.login

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.headline_biedronka_test)) },
                navigationIcon = {
                    ArrowBackIconButton(if (login != null) viewModel::closeLogin else onBack)
                },
            )
        },
    ) { contentPadding ->
        if (login != null) {
            NavigationBackHandler(
                state = rememberNavigationEventState(NavigationEventInfo.None),
                onBackCompleted = viewModel::closeLogin,
            )
            BiedronkaLoginPage(
                login = login,
                onRedirect = viewModel::finishLogin,
                modifier = Modifier.fillMaxSize().padding(contentPadding).imePadding(),
            )
            return@Scaffold
        }
        LazyColumn(
            // The system stops lookups soon after the screen turns off.
            modifier = if (state.lookupsLeft != null) Modifier.keepScreenOn() else Modifier,
            contentPadding = contentPadding.add(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Connection(state, connection, viewModel) }
            state.downloaded?.let { item { Count(state, it, viewModel::lookUpBarcodes) } }
            state.receipts.forEachIndexed { receiptIndex, receipt ->
                item { ReceiptHeader(receipt) }
                itemsIndexed(receipt.lines) { lineIndex, line ->
                    val position = LinePosition(receiptIndex, lineIndex)
                    Line(
                        line = line,
                        result = line.barcode?.let(state.results::get),
                        isFood = position !in state.notFood,
                        onFoodChange = { viewModel.setFood(position, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Connection(
    state: BiedronkaTestUiState,
    connection: BiedronkaConnection?,
    viewModel: BiedronkaTestViewModel,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { Text(it.text(), color = MaterialTheme.colorScheme.error) }
        if (connection != null) {
            Text(stringResource(Res.string.neutral_logged_in_at, connection.connectedAt.text()))
            Text(
                connection.refreshedAt?.let {
                    stringResource(Res.string.neutral_login_refreshed_at, it.text())
                } ?: stringResource(Res.string.neutral_login_not_refreshed)
            )
        }
        Button(onClick = viewModel::openLogin, enabled = state.isIdle) {
            Text(stringResource(Res.string.action_log_in_to_biedronka))
        }
        if (connection != null) {
            Button(onClick = viewModel::refreshLogin, enabled = state.isIdle) {
                Text(stringResource(Res.string.action_refresh_login))
            }
            Button(onClick = viewModel::download, enabled = state.isIdle) {
                Text(stringResource(Res.string.action_download_receipts, RECEIPTS_TO_TEST))
            }
        }
    }
}

@Composable
private fun Count(
    state: BiedronkaTestUiState,
    downloaded: DownloadedReceipts,
    onLookUp: () -> Unit,
) {
    val count = state.count
    val lookupsLeft = state.lookupsLeft
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(
                Res.string.neutral_receipts_add_up,
                downloaded.receipts.size,
                downloaded.receipts.count { it.addsUp },
            )
        )
        if (downloaded.error != null)
            Text(
                stringResource(
                    Res.string.error_download_incomplete,
                    downloaded.receipts.size + downloaded.unreadable,
                    RECEIPTS_TO_TEST,
                ),
                color = MaterialTheme.colorScheme.error,
            )
        if (downloaded.unreadable > 0)
            Text(
                stringResource(Res.string.error_receipts_unreadable, downloaded.unreadable),
                color = MaterialTheme.colorScheme.error,
            )
        if (downloaded.notSent > 0)
            Text(
                stringResource(Res.string.error_receipts_not_sent, downloaded.notSent),
                color = MaterialTheme.colorScheme.error,
            )
        Text(stringResource(Res.string.neutral_food_lines, count.foodLines))
        Text(
            stringResource(
                Res.string.neutral_lines_with_calories,
                count.withCalories,
                count.percentWithCalories,
            )
        )
        Text(
            stringResource(
                Res.string.neutral_lines_with_calories_and_pack_size,
                count.withCaloriesAndPackSize,
                count.percentWithCaloriesAndPackSize,
            )
        )
        if (count.open > 0)
            Text(
                stringResource(Res.string.neutral_result_not_final, count.open, count.failed),
                color = MaterialTheme.colorScheme.error,
            )
        if (count.failed > 0) Text(stringResource(Res.string.description_failed_lookups))
        if (lookupsLeft != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(Res.string.neutral_lookups_left, lookupsLeft))
        }
        Text(
            stringResource(Res.string.description_untick_what_is_not_food),
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = onLookUp,
            enabled = count.open > 0 && state.isIdle,
        ) {
            Text(stringResource(Res.string.action_look_up_barcodes))
        }
    }
}

@Composable
private fun ReceiptHeader(receipt: Receipt) {
    Column(Modifier.padding(top = 16.dp)) {
        Text(
            // Without the seconds and the offset.
            receipt.date.orEmpty().take(16).replace('T', ' '),
            style = MaterialTheme.typography.titleMedium,
        )
        val total = receipt.total.text()
        if (receipt.addsUp) Text(stringResource(Res.string.neutral_receipt_adds_up, total))
        else
            Text(
                stringResource(
                    Res.string.error_receipt_does_not_add_up,
                    receipt.sum.text(),
                    total,
                ),
                color = MaterialTheme.colorScheme.error,
            )
        if (receipt.deposits.grosze != 0L)
            Text(stringResource(Res.string.neutral_deposits, receipt.deposits.text()))
    }
}

@Composable
private fun Line(
    line: ReceiptLine,
    result: BarcodeResult?,
    isFood: Boolean,
    onFoodChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = isFood, onCheckedChange = onFoodChange)
        Column {
            Text(line.name)
            val unit =
                stringResource(
                    if (line.isWeighed) Res.string.unit_receipt_kilograms
                    else Res.string.unit_receipt_pieces
                )
            val discount = if (line.discount.grosze == 0L) "" else " - ${line.discount.text()}"
            Text(
                "${line.amount} $unit, ${line.price.text()}$discount",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "${line.barcode?.code ?: "-"}: ${line.resultText(result)}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ReceiptLine.resultText(result: BarcodeResult?): String =
    stringResource(
        when (result) {
            is BarcodeResult.Found ->
                when {
                    !result.hasCalories -> Res.string.neutral_barcode_without_calories
                    !result.hasPackSize -> Res.string.neutral_barcode_without_pack_size
                    else -> Res.string.neutral_barcode_complete
                }
            BarcodeResult.NotFound -> Res.string.neutral_barcode_not_found
            BarcodeResult.Failed -> Res.string.neutral_barcode_failed
            null ->
                if (barcode?.isOfShop != false) Res.string.neutral_barcode_of_shop
                else Res.string.neutral_barcode_not_looked_up
        }
    )

@Composable
private fun BiedronkaError.text(): String =
    when (this) {
        BiedronkaError.NotConnected -> stringResource(Res.string.error_biedronka_not_connected)
        BiedronkaError.LoginRejected -> stringResource(Res.string.error_biedronka_login_rejected)
        BiedronkaError.LoginNotSaved -> stringResource(Res.string.error_biedronka_login_not_saved)
        BiedronkaError.BlockedByBotProtection -> stringResource(Res.string.error_biedronka_blocked)
        BiedronkaError.NoConnection -> stringResource(Res.string.error_biedronka_no_connection)
        is BiedronkaError.HttpStatus -> stringResource(Res.string.error_biedronka_http, code)
        BiedronkaError.UnknownAnswer -> stringResource(Res.string.error_biedronka_unknown_answer)
    }

private fun Money.text(): String {
    val sign = if (grosze < 0) "-" else ""
    val (whole, rest) = grosze.absoluteValue.let { it / 100 to it % 100 }
    return "$sign$whole.${rest.toString().padStart(2, '0')} zł"
}

@Composable
private fun Instant.text(): String =
    LocalDateFormatter.current.formatDateTime(toLocalDateTime(TimeZone.currentSystemDefault()))
