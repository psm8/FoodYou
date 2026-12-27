package io.github.psm8.kcalibi.packaging

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.grams
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PackagingWeightsTest {
    private val hamInItsPack =
        PackagingOnScale(82.grams, isSeen = true, 12.grams, isSubtractionChosen = null)

    @Test
    fun hamAt82gInA12gPack_is70gUnlessSwitchedOff() {
        assertTrue(hamInItsPack.isSubtracted)
        assertEquals(70.grams, hamInItsPack.foodWeight)

        val switchedOff = hamInItsPack.copy(isSubtractionChosen = false)
        assertFalse(switchedOff.isSubtracted)
        assertEquals(82.grams, switchedOff.foodWeight)
    }

    @Test
    fun hamAt82gInAPackOfUnknownWeight_is82gWithPackagingIncluded() {
        val unknown = hamInItsPack.copy(weight = null)

        assertTrue(unknown.isIncluded)
        assertEquals(82.grams, unknown.foodWeight)
        assertFalse(hamInItsPack.isIncluded)
    }

    @Test
    fun noPackagingSeen_is82gUntilTheUserTurnsTheSwitchOn() {
        val onAPlate = hamInItsPack.copy(isSeen = false)

        assertFalse(onAPlate.isSubtracted)
        assertEquals(82.grams, onAPlate.foodWeight)
        assertFalse(onAPlate.copy(weight = null).isIncluded)
        assertEquals(70.grams, onAPlate.copy(isSubtractionChosen = true).foodWeight)
    }

    @Test
    fun packAsHeavyAsTheScaleShowsOrHeavier_leavesNoFood() {
        val almost = hamInItsPack.copy(weight = 81.grams)
        assertEquals(1.grams, almost.foodWeight)
        assertFalse(almost.isTooHeavy)

        listOf(82.grams, 100.grams).forEach {
            val tooHeavy = hamInItsPack.copy(weight = it)
            assertNull(tooHeavy.foodWeight)
            assertTrue(tooHeavy.isTooHeavy)
        }
    }

    @Test
    fun scaleNotRead_hasNoFoodWeightAndBlamesNoPackaging() {
        val unread = hamInItsPack.copy(shown = null)

        assertNull(unread.foodWeight)
        assertFalse(unread.isTooHeavy)
        assertFalse(unread.copy(weight = null).isIncluded)
    }

    @Test
    fun typedPackagingWeight_isReadInGramsAndNothingOrZeroMeansNone() {
        mapOf<String, Result<Weight?, PackagingWeightError>>(
                "12" to Ok(12.grams),
                " 12.5 " to Ok(12.5.grams),
                "" to Ok(null),
                "0" to Ok(null),
                "-1" to Err(PackagingWeightError.Negative),
                "12 g" to Err(PackagingWeightError.NotANumber),
                "NaN" to Err(PackagingWeightError.NotANumber),
                "1e999" to Err(PackagingWeightError.NotANumber),
            )
            .forEach { (text, weight) -> assertEquals(weight, parsePackagingWeight(text), text) }
    }
}
