package io.github.psm8.kcalibi.packaging

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class PackagingWeightsTest {
    private val hamInItsPack = photo(hasPackaging = true)

    @Test
    fun hamAt82gInA12gPack_is70gWith12gSubtracted() =
        assertEquals(
            PackagingOnScale(isSeen = true, 12.grams, isSubtracted = true, 70.grams),
            packagingOnScale(82.grams, hamInItsPack, 12.grams, isSubtractionChosen = null),
        )

    @Test
    fun hamAt82gInA12gPack_switchedOff_is82g() =
        assertEquals(
            PackagingOnScale(isSeen = true, 12.grams, isSubtracted = false, 82.grams),
            packagingOnScale(82.grams, hamInItsPack, 12.grams, isSubtractionChosen = false),
        )

    @Test
    fun hamAt82gInAPackOfUnknownWeight_is82gWithPackagingSeen() =
        assertEquals(
            PackagingOnScale(isSeen = true, weight = null, isSubtracted = false, 82.grams),
            packagingOnScale(82.grams, hamInItsPack, null, isSubtractionChosen = null),
        )

    @Test
    fun hamOnAPlate_hasNoPackagingToSubtract() =
        assertNull(
            packagingOnScale(
                82.grams,
                photo(hasPackaging = false),
                12.grams,
                isSubtractionChosen = null,
            )
        )

    @Test
    fun weightTypedInsteadOfTheOneRead_isReducedOnlyWhenTheUserSaysSo() {
        fun typed(isSubtractionChosen: Boolean?) =
            packagingOnScale(70.grams, hamInItsPack, 12.grams, isSubtractionChosen)?.foodWeight

        assertEquals(70.grams, typed(isSubtractionChosen = null))
        assertEquals(58.grams, typed(isSubtractionChosen = true))
    }

    @Test
    fun photoThatWasNotRead_offersToSubtractWithoutClaimingToSeePackaging() {
        assertEquals(
            PackagingOnScale(isSeen = false, 12.grams, isSubtracted = false, 82.grams),
            packagingOnScale(82.grams, recognition = null, 12.grams, isSubtractionChosen = null),
        )
        assertEquals(
            70.grams,
            packagingOnScale(82.grams, recognition = null, 12.grams, isSubtractionChosen = true)
                ?.foodWeight,
        )
    }

    @Test
    fun packAsHeavyAsTheScaleShowsOrHeavier_leavesNoFood() {
        fun foodIn(pack: Weight) =
            packagingOnScale(82.grams, hamInItsPack, pack, isSubtractionChosen = null)?.foodWeight

        assertEquals(1.grams, foodIn(81.grams))
        assertNull(foodIn(82.grams))
        assertNull(foodIn(100.grams))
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

    private fun photo(hasPackaging: Boolean) =
        Recognition(
            Uuid.random(),
            RecognisedFood.UnknownPackage,
            82.grams,
            isWithoutScale = false,
            hasPackaging = hasPackaging,
        )
}
