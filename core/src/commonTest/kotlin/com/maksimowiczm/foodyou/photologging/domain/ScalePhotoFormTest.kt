package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.grams
import kotlin.test.Test
import kotlin.test.assertEquals

class ScalePhotoFormTest {
    private val ham = FoodSnapshotId.OpenFoodFacts("1")
    private val bread = FoodSnapshotId.OpenFoodFacts("2")

    @Test
    fun filledInFrom_knownHamAt30g_replacesBothFields() {
        val form =
            ScalePhotoForm(bread, 50.0)
                .filledInFrom(Recognition(RecognisedFood.Listed(ham), 30.grams))

        assertEquals(ScalePhotoForm(ham, 30.0), form)
    }

    @Test
    fun filledInFrom_unknownMealWithoutAWeight_keepsWhatTheUserFilledIn() {
        val typed = ScalePhotoForm(bread, 50.0)

        assertEquals(typed, typed.filledInFrom(Recognition(RecognisedFood.UnknownMeal, null)))
    }
}
