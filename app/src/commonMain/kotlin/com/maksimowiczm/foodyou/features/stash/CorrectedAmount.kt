package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantityUpdateService
import com.maksimowiczm.foodyou.common.domain.food.amount
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantityOrNull
import com.maksimowiczm.foodyou.common.domain.food.type
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import com.maksimowiczm.foodyou.stash.domain.Batch

/** The amount left as the list shows it, without the unit. */
internal val Batch.shownAmountLeft: String
    get() = amountLeft.toQuantity().amount.formatCompact()

/**
 * The [text] in the amount field, which started as [prefilled]. Text the user has not edited
 * follows the batch, because an entry can change it while the field is open.
 */
internal fun Batch.amountText(text: String, prefilled: String): String =
    if (text == prefilled) shownAmountLeft else text

/**
 * The [typed] amount in the unit of the batch, or null when it is no amount or the one already
 * shown.
 */
internal fun Batch.correctedAmountOrNull(typed: String): FoodSnapshotQuantity? {
    val amount = typed.toDoubleOrNull() ?: return null
    // The shown amount is rounded, so a very small rest is shown as zero and can still be cleared.
    if (amount != 0.0 && amount == shownAmountLeft.toDouble()) return null

    val quantity = amountLeft.toQuantity().type.toQuantityOrNull(amount) ?: return null
    return FoodSnapshotQuantityUpdateService.map(
        quantity = quantity,
        servingQuantity = amountLeft.servingQuantity,
        packageQuantity = amountLeft.packageQuantity,
    )
}
