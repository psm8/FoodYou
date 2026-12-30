package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.shopreceipts.ShopProblem
import org.jetbrains.compose.resources.stringResource

/** Not one of the cards the user orders, because it is only there while receipts are missing. */
@Composable
fun ShopProblemCard(
    problem: ShopProblem,
    contentPadding: PaddingValues,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onOpen,
        modifier = modifier.padding(contentPadding).fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        ShopMessageText(problem.toMessage(), Modifier.padding(16.dp))
    }
}

@Composable
internal fun ShopMessageText(message: ShopMessage, modifier: Modifier = Modifier) {
    val (title, description) =
        when (message) {
            ShopMessage.LoginFailed -> Res.string.error_biedronka_login_failed to null
            ShopMessage.LoginExpired ->
                Res.string.error_biedronka_login_expired to
                    Res.string.description_biedronka_login_expired
            ShopMessage.NoConnection ->
                Res.string.error_biedronka_no_connection to
                    Res.string.description_biedronka_no_connection
            ShopMessage.ShopNotWorking ->
                Res.string.error_biedronka_not_working to
                    Res.string.description_biedronka_not_working
        }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = Icons.Outlined.Warning, contentDescription = null)
        Column {
            Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)
            if (description != null)
                Text(
                    text = stringResource(description),
                    style = MaterialTheme.typography.bodyMedium,
                )
        }
    }
}
