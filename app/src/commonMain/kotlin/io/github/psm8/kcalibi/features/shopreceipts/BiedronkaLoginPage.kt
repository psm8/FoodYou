package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin

/**
 * The shop's own page for [login]. [onRedirect] gets the address that the page sends the user to
 * afterwards, which holds the code to log in with. It can be called more than once.
 */
@Composable
expect fun BiedronkaLoginPage(
    login: BiedronkaLogin,
    onRedirect: (String) -> Unit,
    modifier: Modifier = Modifier,
)
