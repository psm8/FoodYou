package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhotoMeaningTest {
    private val home = Stash(StashId(), "Home")
    private val work = Stash(StashId(), "Work")
    private val cabin = Stash(StashId(), "Cabin")

    private val ham = food("Ham", grams(300.0))
    private val salad = food("Salad", grams(200.0))
    private val batches =
        listOf(batch(work), batch(work, ham.copy(quantity = grams(200.0))), batch(cabin))

    @Test
    fun foodInTheStash_isWhatIsLeftInTheFirstStashThatHasIt() =
        assertEquals(
            PhotoMeaning(PhotoPurpose.Left, listOf(work, cabin), work, expected = 500.grams),
            meaning(),
        )

    @Test
    fun untrackedCopyInTheStash_countsAsTheFood() =
        assertEquals(
            PhotoPurpose.Left,
            meaning(batches = listOf(batch(home, ham.anonymize()))).purpose,
        )

    @Test
    fun foodThatLeftTheStash_isNewInTheFirstStash() =
        assertEquals(
            PhotoMeaning(PhotoPurpose.New, listOf(home, work, cabin), home, expected = null),
            meaning(food = salad.id),
        )

    @Test
    fun secondPack_goesWhereTheFoodAlreadyIs() =
        assertEquals(work, meaning(purpose = PhotoPurpose.New).stash)

    @Test
    fun noLeftoverCheck_foodInTheStashWasEaten() =
        assertEquals(PhotoPurpose.Eaten, meaning(isLeftoverCheck = false).purpose)

    @Test
    fun chosenStash_isUsedOnlyWhenItHasTheFood() {
        assertEquals(300.grams, meaning(stashId = cabin.id).expected)
        assertEquals(work, meaning(stashId = home.id).stash)
        assertEquals(home, meaning(purpose = PhotoPurpose.New, stashId = home.id).stash)
    }

    @Test
    fun leftChosenForFoodInNoStash_staysChosenWithoutAStash() {
        val meaning = meaning(food = salad.id, purpose = PhotoPurpose.Left)

        assertEquals(PhotoPurpose.Left, meaning.purpose)
        assertNull(meaning.stash)
    }

    private fun meaning(
        food: FoodSnapshotId = ham.id,
        purpose: PhotoPurpose? = null,
        stashId: StashId? = null,
        isLeftoverCheck: Boolean = true,
        batches: List<Batch> = this.batches,
    ) =
        photoMeaning(
            food,
            purpose,
            stashId,
            isLeftoverCheck,
            listOf(home, work, cabin),
            batches,
        )

    private fun batch(
        stash: Stash,
        food: MeasuredFoodSnapshot = ham,
    ) = Batch(BatchId(), stash.id, food, instant("2026-01-05T08:00"))
}
