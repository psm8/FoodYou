package com.maksimowiczm.foodyou.features.personalization

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maksimowiczm.foodyou.account.domain.HomeCard
import com.maksimowiczm.foodyou.capabilities.theme.PreviewFoodYouTheme
import com.maksimowiczm.foodyou.shared.ui.component.ArrowBackIconButton
import com.maksimowiczm.foodyou.shared.ui.extension.add
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun HomeCardsOrderScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: HomeCardsOrderViewModel = koinViewModel()
    val order by viewModel.order.collectAsStateWithLifecycle()

    HomeCardsOrderScreen(
        order = order,
        onMove = viewModel::move,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
private fun HomeCardsOrderScreen(
    order: List<HomeCard>,
    onMove: (HomeCard, Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = modifier,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(Res.string.headline_home_cards)) },
                subtitle = { Text(stringResource(Res.string.description_home_cards)) },
                navigationIcon = { ArrowBackIconButton(onBack) },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = contentPadding.add(vertical = 8.dp),
        ) {
            itemsIndexed(items = order, key = { _, card -> card.name }) { index, card ->
                HomeCardListItem(
                    card = card,
                    isFirst = index == 0,
                    isLast = index == order.lastIndex,
                    onMove = { onMove(card, it) },
                    modifier = Modifier.animateItem(),
                )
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
    modifier: Modifier = Modifier,
) {
    val name = card.stringResource()

    ListItem(
        headlineContent = { Text(name) },
        modifier = modifier,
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
    )
}

@Composable
private fun HomeCard.stringResource(): String =
    when (this) {
        HomeCard.Calendar -> stringResource(Res.string.headline_calendar)
        HomeCard.MealCards -> stringResource(Res.string.headline_meals)
        HomeCard.Stash -> stringResource(Res.string.headline_stashes)
    }

@Preview
@Composable
private fun HomeCardsOrderScreenPreview() {
    PreviewFoodYouTheme {
        HomeCardsOrderScreen(order = HomeCard.defaultOrder, onMove = { _, _ -> }, onBack = {})
    }
}
