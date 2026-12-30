package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedCompositeFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class DishIngredientsTest {
    private val home = Stash(StashId(), "Home")
    private val pasta =
        MeasuredFoodSnapshot(
            TrackedLeafFoodSnapshot(
                id = FoodSnapshotId.OpenFoodFacts("1"),
                name = FoodName(fallback = "Pasta"),
                brand = null,
                image = null,
                nutritionFacts = NutritionFacts(),
            ),
            FoodSnapshotQuantity.Weight(500.grams, null, null),
        )
    private val stew =
        MeasuredFoodSnapshot(
            TrackedCompositeFoodSnapshot(
                id = FoodSnapshotId.UserRecipe(Uuid.random()),
                name = FoodName(fallback = "Stew"),
                brand = null,
                image = null,
                components = listOf(pasta),
            ),
            pasta.quantity,
        )

    @Test
    fun areTaken_yesUntilDeclinedAlsoWhenThereIsNothingToTakeYet() {
        val answer = mutableStateOf<Boolean?>(null)
        fun ingredients(vararg foods: MeasuredFoodSnapshot) =
            DishIngredients(stashes(*foods), cookedBefore = emptyList(), answer)

        assertTrue(ingredients(pasta).areTakenFor(stew))
        assertTrue(ingredients().areTakenFor(stew))
        assertFalse(ingredients(pasta).areTakenFor(pasta))

        answer.value = false
        assertFalse(ingredients(pasta).areTakenFor(stew))
    }

    private fun stashes(vararg foods: MeasuredFoodSnapshot) =
        EntryStashes(
            stashes = listOf(home),
            batches =
                foods.map {
                    Batch(BatchId(), home.id, it, Instant.parse("2026-01-05T12:00:00Z"))
                },
            released = emptySet(),
        )
}
