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
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
    fun answer_isYesUntilDeclinedAndStaysWithTheUserWhenTheStashChanges() {
        val isAccepted = mutableStateOf(true)
        fun answer(vararg foods: MeasuredFoodSnapshot, cookedBefore: MeasuredFoodSnapshot? = null) =
            DishIngredients(stashes(*foods), listOfNotNull(cookedBefore), isAccepted)
                .answerFor(stew)

        assertEquals(true, answer(pasta))
        isAccepted.value = false
        assertEquals(false, answer(pasta))
        assertEquals(false, answer(pasta, pasta))
        // Nothing is asked, so nothing is answered.
        assertNull(answer())
        assertNull(answer(pasta, cookedBefore = stew))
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
