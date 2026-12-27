package com.maksimowiczm.foodyou.features.personalization

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.account.domain.HomeCard
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HomeCardsSection(
    order: List<HomeCard>,
    onMove: (HomeCard, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            text = stringResource(Res.string.headline_home_cards),
            modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium,
        )
        Column(
            modifier = Modifier.clip(MaterialTheme.shapes.large),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            order.forEachIndexed { index, card ->
                key(card) {
                    HomeCardListItem(
                        card = card,
                        isFirst = index == 0,
                        isLast = index == order.lastIndex,
                        onMove = { onMove(card, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeCardListItem(
    card: HomeCard,
    isFirst: Boolean,
    isLast: Boolean,
    onMove: (Int) -> Unit,
) {
    val name = card.stringResource()

    ListItem(
        headlineContent = { Text(name) },
        supportingContent =
            if (card == HomeCard.Stash) {
                { Text(stringResource(Res.string.description_stash_home_card)) }
            } else null,
        trailingContent = {
            Row {
                IconButton(
                    onClick = { onMove(-1) },
                    shapes = IconButtonDefaults.shapes(),
                    enabled = !isFirst,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowUp,
                        contentDescription = "${stringResource(Res.string.action_move_up)} $name",
                    )
                }
                IconButton(
                    onClick = { onMove(1) },
                    shapes = IconButtonDefaults.shapes(),
                    enabled = !isLast,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = "${stringResource(Res.string.action_move_down)} $name",
                    )
                }
            }
        },
        colors =
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    )
}

@Composable
private fun HomeCard.stringResource(): String =
    when (this) {
        HomeCard.Calendar -> stringResource(Res.string.headline_calendar)
        HomeCard.MealCards -> stringResource(Res.string.headline_meals)
        HomeCard.Stash -> stringResource(Res.string.headline_stashes)
        HomeCard.Goal -> stringResource(Res.string.headline_daily_goal)
        HomeCard.LeftoverCheck -> stringResource(Res.string.headline_leftover_check)
        HomeCard.CurrentMeal -> stringResource(Res.string.headline_current_meal)
    }
