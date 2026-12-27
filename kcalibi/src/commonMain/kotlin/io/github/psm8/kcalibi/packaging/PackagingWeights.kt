@file:MustUseReturnValues

package io.github.psm8.kcalibi.packaging

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.grams
import io.github.psm8.kcalibi.assumedeating.tracked
import kotlinx.serialization.Serializable

/** What the empty pack of a [food] weighs, null when that is not known. */
@Serializable data class PackagingWeight(val food: FoodSnapshotId.Tracked, val weight: Weight?)

/** The known packaging weights. All profiles share them, because a pack weighs the same for all. */
data class PackagingWeights(private val byFood: Map<FoodSnapshotId.Tracked, Weight> = emptyMap()) {
    fun of(food: FoodSnapshotId): Weight? = byFood[food.tracked]

    internal fun changedBy(event: PackagingWeightEvent): PackagingWeights =
        when (event) {
            is PackagingWeightSetEvent ->
                PackagingWeights(byFood + (event.food to event.grams.grams))
            is PackagingWeightRemovedEvent -> PackagingWeights(byFood - event.food)
        }
}

enum class PackagingWeightError {
    NotANumber,
    Negative,
}

/** Reads a weight typed in grams. Nothing and zero mean that there is none. */
fun parsePackagingWeight(text: String): Result<Weight?, PackagingWeightError> {
    if (text.isBlank()) return Ok(null)
    val grams = text.trim().toDoubleOrNull()
    return when {
        grams == null || !grams.isFinite() -> Err(PackagingWeightError.NotANumber)
        grams < 0 -> Err(PackagingWeightError.Negative)
        grams == 0.0 -> Ok(null)
        else -> Ok(grams.grams)
    }
}

/** Weights that are stored already change nothing. */
data class SetPackagingWeights(val weights: List<PackagingWeight>)

private fun PackagingWeights.decide(command: SetPackagingWeights): List<PackagingWeightEvent> =
    command.weights
        .filter { (food, weight) -> of(food) != weight }
        .map { (food, weight) ->
            if (weight == null) PackagingWeightRemovedEvent(food)
            else PackagingWeightSetEvent(food, weight.grams)
        }

val packagingWeightsDecider =
    Decider<SetPackagingWeights, PackagingWeightEvent, PackagingWeights>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.changedBy(event) },
        initialState = PackagingWeights(),
    )
