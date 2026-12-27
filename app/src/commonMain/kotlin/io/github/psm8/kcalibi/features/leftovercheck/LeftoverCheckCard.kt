package io.github.psm8.kcalibi.features.leftovercheck

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** Shown without food to check too, so that the button is always in the same place. */
@Composable
internal fun LeftoverCheckCard(
    contentPadding: PaddingValues,
    onCheckLeftovers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val height = ButtonDefaults.LargeContainerHeight
    Button(
        onClick = onCheckLeftovers,
        shapes = ButtonDefaults.shapesFor(height),
        modifier = modifier.padding(contentPadding).fillMaxWidth().heightIn(min = height),
        contentPadding = ButtonDefaults.contentPaddingFor(height),
    ) {
        Text(
            text = stringResource(Res.string.headline_leftover_check),
            style = ButtonDefaults.textStyleFor(height),
        )
    }
}
