package com.maksimowiczm.foodyou.features.privacy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** Says where scale photos go, and sets up or removes the photo server. */
@Composable
fun PhotoServerPrivacyCard(
    isSetUp: Boolean,
    onSetUp: () -> Unit,
    onRemove: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    PrivacyCard(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Text(
                    text = stringResource(Res.string.headline_photo_server),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
            }
        },
        shape = shape,
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        color = PrivacyCardDefaults.color(isSetUp),
        contentColor = PrivacyCardDefaults.contentColor(isSetUp),
        scope = remember(isSetUp) { PrivacyCardScope(isSetUp) },
    ) {
        Column {
            Text(stringResource(Res.string.description_photo_server))
            Spacer(Modifier.height(8.dp))
            Chip(
                onClick = if (isSetUp) onRemove else onSetUp,
                label = {
                    Text(
                        stringResource(
                            if (isSetUp) Res.string.action_remove_photo_server
                            else Res.string.action_set_up_photo_server
                        )
                    )
                },
            )
        }
    }
}
