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

class PurposeAndStashTest {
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
            PurposeAndStash(PhotoPurpose.Left, listOf(work, cabin), work),
            choice(),
        )

    @Test
    fun untrackedCopyInTheStash_countsAsTheFood() =
        assertEquals(
            PhotoPurpose.Left,
            choice(batches = listOf(batch(home, ham.anonymize()))).purpose,
        )

    @Test
    fun foodThatLeftTheStash_isNewInTheFirstStash() =
        assertEquals(
            PurposeAndStash(PhotoPurpose.New, listOf(home, work, cabin), home),
            choice(food = salad.id),
        )

    @Test
    fun secondPack_goesWhereTheFoodAlreadyIs() =
        assertEquals(work, choice(purpose = PhotoPurpose.New).stash)

    @Test
    fun chosenStash_isUsedOnlyWhenItHasTheFood() {
        assertEquals(cabin, choice(stashId = cabin.id).stash)
        assertEquals(work, choice(stashId = home.id).stash)
        assertEquals(home, choice(purpose = PhotoPurpose.New, stashId = home.id).stash)
    }

    @Test
    fun leftChosenForFoodInNoStash_staysChosenWithoutAStash() {
        val choice = choice(food = salad.id, purpose = PhotoPurpose.Left)

        assertEquals(PhotoPurpose.Left, choice.purpose)
        assertNull(choice.stash)
    }

    private fun choice(
        food: FoodSnapshotId = ham.id,
        purpose: PhotoPurpose? = null,
        stashId: StashId? = null,
        batches: List<Batch> = this.batches,
    ) =
        purposeAndStash(
            food,
            purpose,
            stashId,
            listOf(home, work, cabin),
            batches,
        )

    private fun batch(
        stash: Stash,
        food: MeasuredFoodSnapshot = ham,
    ) = Batch(BatchId(), stash.id, food, instant("2026-01-05T08:00"))
}
