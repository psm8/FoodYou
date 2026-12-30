package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** Tells assumed food from logged food. */
@Composable
fun AssumedLabel(
    modifier: Modifier = Modifier,
    text: String = stringResource(Res.string.neutral_assumed_eaten),
) {
    LabelWithIcon(Icons.Outlined.HourglassEmpty, text, modifier)
}

/** A line of text with a small icon, in the text style and color around it. */
@Composable
internal fun LabelWithIcon(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(16.dp))
        Text(text)
    }
}
