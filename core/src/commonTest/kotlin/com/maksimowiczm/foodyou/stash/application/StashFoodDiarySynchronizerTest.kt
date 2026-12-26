package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.event.subscribe
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.application.QuickFoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCompositionRepository
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryDeletedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntrySnapshotChangedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.FakeBatchRepository
import com.maksimowiczm.foodyou.stash.FakeEventStore
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.breadFood
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.StashCorrectionReason
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.goneWhenLeft
import com.maksimowiczm.foodyou.stash.packages
import com.maksimowiczm.foodyou.stash.profile
import com.maksimowiczm.foodyou.stash.servings
import com.maksimowiczm.foodyou.stash.toast
import com.maksimowiczm.foodyou.stash.weight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/** Diary commands in, what is left in the stash out. */
class StashFoodDiarySynchronizerTest {
    private val monday = Instant.parse("2026-01-05T12:00:00Z")
    private val friday = Instant.parse("2026-01-09T12:00:00Z")

    @Test
    fun log_200gFromTwoPackagesOf500g_leaves800gInPackages() = runStashTest {
        add(bread(packages(2.0)))

        log(bread(200.0))

        assertEquals(listOf(packages(1.6)), left())
    }

    @Test
    fun log_packagesFromGrams_comparesByWeight() = runStashTest {
        add(bread(1000.0))

        log(bread(packages(0.4)))

        assertEquals(listOf(weight(800.0)), left())
    }

    @Test
    fun log_entrySpanningTwoBatches_archivesTheOlderAndLowersTheNewer() = runStashTest {
        add(bread(100.0))
        add(bread(500.0))

        log(bread(150.0))

        assertEquals(listOf(weight(450.0)), left())
    }

    @Test
    fun log_moreThanTheStashHas_savesTheFullEntryAndEmptiesTheStash() = runStashTest {
        add(bread(200.0))

        val id = log(bread(300.0))

        assertEquals(bread(300.0), diary.observe(id).first()?.snapshot)
        assertEquals(emptyList(), left())
    }

    @Test
    fun log_mealFromBeforeThePurchase_leavesTheBatchUnchanged() = runStashTest {
        add(bread(500.0), addedAt = friday)

        log(bread(200.0), at = monday)

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun log_200gForTwoProfiles_takes400g() = runStashTest {
        add(bread(500.0))

        log(bread(200.0), profiles = setOf(profile, ProfileId()))

        assertEquals(listOf(weight(100.0)), left())
    }

    @Test
    fun edit_entryLowered_givesTheDifferenceBack() = runStashTest {
        add(bread(500.0))
        val id = log(bread(250.0))

        edit(id) { it.copy(snapshot = bread(170.0)) }

        assertEquals(listOf(weight(330.0)), left())
    }

    @Test
    fun edit_entryRaisedBeyondWhatIsLeft_emptiesItsBatchAndNoOther() = runStashTest {
        add(bread(160.0))
        val id = log(bread(100.0))
        add(bread(500.0))

        edit(id) { it.copy(snapshot = bread(200.0)) }

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun log_fromTheNewerBatch_everyLaterChangeFollowsThatBatch() = runStashTest {
        add(bread(500.0), addedAt = monday)
        add(bread(300.0), addedAt = friday)
        val newer = batches().last()

        val id = log(bread(100.0), source = StashSource.FromBatch(newer.id))
        assertEquals(listOf(weight(500.0), weight(200.0)), left())

        edit(id) { it.copy(snapshot = bread(150.0)) }
        assertEquals(listOf(weight(500.0), weight(150.0)), left())

        edit(id) { null }
        assertEquals(listOf(weight(500.0), weight(300.0)), left())
    }

    @Test
    fun log_eatenDownToZero_archivesTheBatchAndNoOther() = runStashTest {
        add(bread(500.0))
        add(bread(packages(0.3)))
        val batch = batches().last()
        val eaten = checkNotNull(batch.goneWhenLeft(packages(0.0)))

        val _ = log(eaten, source = StashSource.FromBatch(batch.id))

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun correctAmount_createdEventHandledAgain_leavesTheTypedAmount() = runStashTest {
        add(cheese(200.0))
        val batch = batches().single()
        val id = log(cheese(50.0), source = StashSource.FromBatch(batch.id))
        test.runCurrent()
        val created =
            eventStore.load("FoodDiaryEntry-${id.id}").first() as FoodDiaryEntryCreatedEntryEvent

        synchronizer.handle(created)
        assertEquals(listOf(weight(150.0)), left())

        stash.correctAmount(batch.id, weight(80.0), StashCorrectionReason.WrongCount)
        synchronizer.handle(created)
        assertEquals(listOf(weight(80.0)), left())
    }

    @Test
    fun correctAmount_dishInServings_entriesFollowInTheirOwnUnits() = runStashTest {
        add(toast(servings(3.0)))
        val id = log(toast(300.0))
        test.runCurrent()

        stash.correctAmount(batches().single().id, servings(0.5), StashCorrectionReason.ThrownAway)
        assertEquals(listOf(servings(0.5)), left())

        edit(id) { it.copy(snapshot = toast(150.0)) }
        assertEquals(listOf(servings(1.0)), left())
    }

    @Test
    fun edit_eventsAnnouncedOutOfOrder_followsTheStoredEntry() = runStashTest {
        add(bread(500.0))
        val id = log(bread(300.0))
        edit(id) { it.copy(snapshot = bread(150.0)) }
        test.runCurrent()

        synchronizer.handle(FoodDiaryEntrySnapshotChangedEntryEvent(id, bread(300.0)))

        assertEquals(listOf(weight(350.0)), left())
    }

    @Test
    fun edit_entryThatSpannedTwoBatches_changesOnlyTheOpenOne() = runStashTest {
        add(bread(100.0))
        add(bread(500.0))
        val id = log(bread(150.0))

        edit(id) { it.copy(snapshot = bread(120.0)) }
        assertEquals(listOf(weight(480.0)), left())

        edit(id) { it.copy(snapshot = bread(80.0)) }
        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun edit_oldBreadUsedUp_leavesTheNewBreadUnchanged() = runStashTest {
        add(bread(200.0), addedAt = monday)
        val id = log(bread(200.0), at = monday)
        add(bread(500.0), addedAt = monday)

        edit(id) { it.copy(snapshot = bread(100.0)) }
        edit(id) { it.copy(snapshot = bread(300.0)) }

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun edit_entryThatUsedNoBatch_doesNotStartUsingOne() = runStashTest {
        val id = log(bread(100.0))
        add(bread(500.0), addedAt = monday)

        edit(id) { it.copy(snapshot = bread(200.0)) }

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun edit_dateMovedBeforeThePurchaseAndBack_givesTheFoodBackAndTakesItAgain() = runStashTest {
        add(bread(500.0), addedAt = monday)
        val id = log(bread(200.0))

        edit(id) { it.copy(timestamp = monday - 7.days) }
        assertEquals(listOf(weight(500.0)), left())

        edit(id) { it.copy(snapshot = bread(100.0)) }
        assertEquals(listOf(weight(500.0)), left())

        edit(id) { it.copy(timestamp = friday) }
        assertEquals(listOf(weight(400.0)), left())
    }

    @Test
    fun edit_otherFood_givesTheFoodBackAndTakesNoOther() = runStashTest {
        add(bread(500.0))
        add(cheese(400.0))
        val id = log(bread(200.0))

        edit(id) { it.copy(snapshot = cheese(200.0)) }

        assertEquals(listOf(weight(500.0), weight(400.0)), left())
    }

    @Test
    fun edit_entryMadeUntracked_changesNothing() = runStashTest {
        add(bread(500.0))
        val id = log(bread(200.0))

        edit(id) { it.copy(snapshot = it.snapshot.anonymize()) }

        assertEquals(listOf(weight(300.0)), left())
    }

    @Test
    fun edit_oneOfTwoProfilesRemoved_givesOnePortionBack() = runStashTest {
        add(bread(500.0))
        val id = log(bread(200.0), profiles = setOf(profile, ProfileId()))

        edit(id) { it.copy(profileIds = setOf(profile)) }

        assertEquals(listOf(weight(300.0)), left())
    }

    @Test
    fun delete_batchHasFoodLeft_givesEverythingBack() = runStashTest {
        add(bread(500.0))
        val id = log(bread(200.0))

        edit(id) { null }

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun delete_batchIsUsedUp_changesNothing() = runStashTest {
        add(bread(200.0))
        val id = log(bread(200.0))
        add(bread(500.0))

        edit(id) { null }

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun packageSizeChange_followsOnlyBatchesTheEntriesUsed() = runStashTest {
        val beforeStash = log(bread(packages(0.5)))
        add(bread(1000.0))
        val fromStash = log(bread(packages(0.5)))
        entriesWithBread += listOf(beforeStash, fromStash)

        diary.updateEntriesUsing(breadFood, packageQuantity = 400.grams.toAbsoluteQuantity())

        assertEquals(listOf(weight(800.0)), left())
    }

    @Test
    fun import_diaryEntryAndItsLaterEdit_changeNoStash() = runStashTest {
        add(bread(500.0), addedAt = monday)
        val id = FoodDiaryEntryId()

        diary.handle(
            id,
            FoodDiaryEntryCommand.ImportFoodYou3(
                id = id,
                profileId = profile,
                snapshot = bread(200.0),
                mealId = null,
                entryDate = LocalDate(2026, 1, 9),
            ),
        )
        assertEquals(listOf(weight(500.0)), left())

        edit(id) { it.copy(snapshot = bread(300.0)) }
        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun quickEntry_changesNoStash() = runStashTest {
        add(bread(500.0))
        val id = QuickFoodDiaryEntryId()

        quickDiary.handle(
            id,
            QuickFoodDiaryEntryCommand.Create(
                id = id,
                profileIds = setOf(profile),
                name = "Bread",
                nutritionFacts = NutritionFacts(),
                mealId = MealId(),
                entryTimestamp = friday,
            ),
        )

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun handle_sameEventTwice_changesNothing() = runStashTest {
        add(bread(100.0))
        add(bread(500.0))
        val mealId = MealId()
        val id = log(bread(150.0), mealId = mealId)
        test.runCurrent()

        synchronizer.handle(
            FoodDiaryEntryCreatedEntryEvent(id, setOf(profile), bread(150.0), mealId, friday)
        )
        assertEquals(listOf(weight(450.0)), left())

        edit(id) { it.copy(snapshot = bread(120.0)) }
        test.runCurrent()
        synchronizer.handle(FoodDiaryEntrySnapshotChangedEntryEvent(id, bread(120.0)))
        assertEquals(listOf(weight(480.0)), left())

        edit(id) { null }
        test.runCurrent()
        synchronizer.handle(FoodDiaryEntryDeletedEntryEvent(id))
        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun handle_createdAgainAfterBuyingMore_leavesTheNewBatchUnchanged() = runStashTest {
        add(bread(200.0))
        val mealId = MealId()
        val id = log(bread(300.0), mealId = mealId)
        add(bread(500.0))

        synchronizer.handle(
            FoodDiaryEntryCreatedEntryEvent(id, setOf(profile), bread(300.0), mealId, friday)
        )

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun log_notFromStash_changesNoStashNowOrLater() = runStashTest {
        add(bread(500.0))
        val mealId = MealId()

        val id = log(bread(200.0), mealId = mealId, source = StashSource.NotFromStash)
        assertEquals(listOf(weight(500.0)), left())

        edit(id) { it.copy(snapshot = bread(300.0)) }
        assertEquals(listOf(weight(500.0)), left())

        synchronizer.handle(
            FoodDiaryEntryCreatedEntryEvent(id, setOf(profile), bread(200.0), mealId, friday)
        )
        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun log_fromTheSecondStash_leavesTheFirstUnchanged() = runStashTest {
        add(bread(500.0), stashId = home)
        add(bread(300.0), stashId = work)

        log(bread(200.0), source = StashSource.FromStash(work))

        assertEquals(listOf(weight(500.0), weight(100.0)), left())
    }

    @Test
    fun changeSource_fromHomeToWork_givesBackAtHomeAndLowersWork() = runStashTest {
        add(bread(500.0), stashId = home)
        add(bread(300.0), stashId = work)
        val mealId = MealId()
        val id = log(bread(200.0), mealId = mealId)

        changeSource(id, StashSource.FromStash(work))
        assertEquals(listOf(weight(500.0), weight(100.0)), left())

        edit(id) { it.copy(snapshot = bread(250.0)) }
        assertEquals(listOf(weight(500.0), weight(50.0)), left())

        synchronizer.handle(
            FoodDiaryEntryCreatedEntryEvent(id, setOf(profile), bread(200.0), mealId, friday)
        )
        assertEquals(listOf(weight(500.0), weight(50.0)), left())

        edit(id) { null }
        assertEquals(listOf(weight(500.0), weight(300.0)), left())
    }

    @Test
    fun changeSource_toNotFromStash_givesTheFoodBackForGood() = runStashTest {
        add(bread(500.0), stashId = home)
        val id = log(bread(200.0))

        changeSource(id, StashSource.NotFromStash)
        edit(id) { it.copy(snapshot = bread(300.0)) }

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun changeSource_toWorkAndBackHome_takesFromHomeAgain() = runStashTest {
        add(bread(500.0), stashId = home)
        add(bread(300.0), stashId = work)
        val id = log(bread(200.0))

        changeSource(id, StashSource.FromStash(work))
        changeSource(id, StashSource.FromStash(home))
        edit(id) { it.copy(snapshot = bread(100.0)) }

        assertEquals(listOf(weight(400.0), weight(300.0)), left())
    }

    @Test
    fun changeSource_awayFromAUsedUpBatch_takesTheWholeAmountAndLeavesItUsedUp() = runStashTest {
        add(bread(200.0), stashId = home)
        add(bread(300.0), stashId = work)
        val id = log(bread(200.0))

        changeSource(id, StashSource.FromStash(work))
        assertEquals(listOf(weight(100.0)), left())

        edit(id) { it.copy(snapshot = bread(250.0)) }
        assertEquals(listOf(weight(50.0)), left())
    }

    @Test
    fun changeSource_backToTheUsedUpBatch_takesNothingFromTheNewBread() = runStashTest {
        add(bread(200.0), stashId = home)
        add(bread(300.0), stashId = work)
        val id = log(bread(200.0))
        add(bread(500.0), stashId = home)

        changeSource(id, StashSource.FromStash(work))
        changeSource(id, StashSource.FromStash(home))

        assertEquals(listOf(weight(300.0), weight(500.0)), left())
    }

    @Test
    fun changeSource_withARaisedAmount_doesNotUseUpTheOldSource() = runStashTest {
        add(bread(250.0), stashId = home)
        add(bread(500.0), stashId = work)
        val id = log(bread(200.0))
        val raised: (FoodDiaryEntry) -> FoodDiaryEntry = { it.copy(snapshot = bread(400.0)) }

        save(id, StashSource.FromStash(work), raised)

        assertEquals(listOf(weight(250.0), weight(100.0)), left())
    }

    @Test
    fun changeSource_entryThatUsedNoBatch_startsUsingTheStash() = runStashTest {
        val id = log(bread(200.0))
        add(bread(500.0), stashId = home)

        changeSource(id, StashSource.FromStash(home))

        assertEquals(listOf(weight(300.0)), left())
    }

    @Test
    fun edit_dateMovedAwayAndBack_takesFromHomeAgainDespiteBreadAtWork() = runStashTest {
        add(bread(500.0), addedAt = friday, stashId = home)
        add(bread(300.0), addedAt = monday, stashId = work)
        val id = log(bread(200.0))

        save(id, source = null) { it.copy(timestamp = friday - 2.days) }
        assertEquals(listOf(weight(300.0), weight(500.0)), left())

        save(id, source = null) { it.copy(timestamp = friday) }
        assertEquals(listOf(weight(300.0), weight(300.0)), left())
    }

    @Test
    fun edit_notFromStashPickedWhileNoStashCanFeedTheEntry_takesNothingLater() = runStashTest {
        add(bread(500.0), addedAt = friday, stashId = home)
        val id = log(bread(200.0))

        save(id, StashSource.NotFromStash) { it.copy(timestamp = friday - 2.days) }
        save(id, source = null) { it.copy(timestamp = friday) }

        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun add_threeServingsOf300g_makes900gAndLeavesTheIngredients() = runStashTest {
        add(bread(500.0))
        add(cheese(500.0))

        add(toast(servings(3.0)))
        assertEquals(listOf(weight(500.0), weight(500.0), servings(3.0)), left())

        log(toast(600.0))
        assertEquals(listOf(weight(500.0), weight(500.0), servings(1.0)), left())
    }

    @Test
    fun edit_recipeAfterTheDishWasAdded_followsTheIngredientsItUsed() = runStashTest {
        add(bread(500.0))
        val id = log(toast(300.0))
        add(cheese(500.0))
        add(toast(900.0))

        edit(id) { it.copy(snapshot = toast(150.0)) }
        assertEquals(listOf(weight(400.0), weight(500.0), weight(900.0)), left())

        edit(id) { null }
        assertEquals(listOf(weight(500.0), weight(500.0), weight(900.0)), left())
    }

    @Test
    fun edit_recipeThatUsedUpTheDish_takesNoIngredients() = runStashTest {
        add(toast(300.0))
        val id = log(toast(300.0))
        add(bread(500.0))
        add(toast(900.0))

        edit(id) { it.copy(snapshot = toast(600.0)) }
        edit(id) { null }

        assertEquals(listOf(weight(500.0), weight(900.0)), left())
    }

    @Test
    fun edit_recipeWithOneIngredientUsedUp_changesOnlyTheOpenOne() = runStashTest {
        add(bread(200.0))
        add(cheese(500.0))
        val id = log(toast(300.0))
        add(bread(500.0))

        edit(id) { it.copy(snapshot = toast(150.0)) }

        assertEquals(listOf(weight(450.0), weight(500.0)), left())
    }

    @Test
    fun changeSource_ofARecipeFromTwoStashes_givesBackInTheOther() = runStashTest {
        add(bread(500.0), stashId = home)
        add(cheese(500.0), stashId = work)
        val id = log(toast(300.0))
        assertEquals(listOf(weight(300.0), weight(400.0)), left())

        save(id, StashSource.FromStash(home)) { it.copy(snapshot = toast(600.0)) }

        assertEquals(listOf(weight(100.0), weight(500.0)), left())
    }

    @Test
    fun changeSource_backToAutomatic_takesFromBothStashesAgain() = runStashTest {
        add(bread(500.0), stashId = home)
        add(cheese(500.0), stashId = work)
        val id = log(toast(300.0))

        changeSource(id, StashSource.FromStash(home))
        changeSource(id, StashSource.Automatic)
        assertEquals(listOf(weight(300.0), weight(400.0)), left())

        changeSource(id, StashSource.NotFromStash)
        changeSource(id, StashSource.Automatic)
        edit(id) { it.copy(snapshot = toast(600.0)) }
        assertEquals(listOf(weight(100.0), weight(300.0)), left())
    }

    @Test
    fun changeSource_fromTheOtherStashesToAutomatic_givesBackThere() = runStashTest {
        add(bread(500.0), stashId = home)
        add(bread(500.0), stashId = work)
        add(cheese(500.0), stashId = work)
        val id = log(toast(300.0), source = StashSource.FromStash(work))
        assertEquals(listOf(weight(500.0), weight(300.0), weight(400.0)), left())

        changeSource(id, StashSource.Automatic)
        assertEquals(listOf(weight(300.0), weight(500.0), weight(400.0)), left())

        // More bread than Home has, which must not reach the bread it gave back.
        edit(id) { it.copy(snapshot = toast(900.0)) }
        assertEquals(listOf(weight(500.0), weight(200.0)), left())
    }

    @Test
    fun changeSource_backToAutomaticAfterUsingUpTheBread_takesNoOtherBread() = runStashTest {
        add(bread(200.0), stashId = home)
        add(cheese(500.0), stashId = work)
        val id = log(toast(300.0))
        add(bread(500.0), stashId = work)

        changeSource(id, StashSource.NotFromStash)
        changeSource(id, StashSource.Automatic)

        assertEquals(listOf(weight(400.0), weight(500.0)), left())
    }

    @Test
    fun changeSource_backToAutomaticAfterUsingUpTheBreadAtWork_takesNoNewBreadAtHome() =
        runStashTest {
            add(bread(200.0), stashId = work)
            add(cheese(500.0), stashId = home)
            val id = log(toast(300.0))
            add(bread(500.0), stashId = home)

            changeSource(id, StashSource.NotFromStash)
            changeSource(id, StashSource.Automatic)

            assertEquals(listOf(weight(400.0), weight(500.0)), left())
        }

    @Test
    fun changeSource_backToTheUsedUpDish_takesNoIngredients() = runStashTest {
        add(toast(200.0), stashId = home)
        add(bread(500.0), stashId = home)
        add(toast(900.0), stashId = work)
        val id = log(toast(300.0))

        changeSource(id, StashSource.FromStash(work))
        changeSource(id, StashSource.FromStash(home))

        assertEquals(listOf(weight(500.0), weight(900.0)), left())
    }

    @Test
    fun changePriority_workAboveHome_takesFromWorkFirst() = runStashTest {
        add(bread(500.0), stashId = home)
        add(bread(300.0), stashId = work)

        stash.handle(StashListCommand.ChangePriority(work, by = -1))
        log(bread(200.0))

        assertEquals(listOf(weight(500.0), weight(100.0)), left())
    }

    @Test
    fun moveBatch_entryLoweredAndDeletedAfterwards_givesTheFoodBackInTheNewStash() = runStashTest {
        add(bread(500.0), stashId = home)
        val id = log(bread(200.0), source = StashSource.FromStash(home))
        add(bread(500.0), stashId = home)
        val used = batches().first()

        stash.moveBatch(used.id, work)
        edit(id) { it.copy(snapshot = bread(150.0)) }

        val moved = batches().first()
        assertEquals(work, moved.stashId)
        assertEquals(used.addedAt, moved.addedAt)
        assertEquals(listOf(weight(350.0), weight(500.0)), left())

        edit(id) { null }
        assertEquals(listOf(weight(500.0), weight(500.0)), left())
    }

    @Test
    fun moveBatch_toADeletedStash_leavesItWhereItIs() = runStashTest {
        add(bread(500.0), stashId = home)
        stash.handle(StashListCommand.Delete(work))

        stash.moveBatch(batches().single().id, work)

        assertEquals(home, batches().single().stashId)
    }

    @Test
    fun deleteStash_withFood_removesItsBatchesAndKeepsTheDiary() = runStashTest {
        add(bread(500.0), stashId = home)
        add(bread(300.0), stashId = work)
        val id = log(bread(200.0))
        test.runCurrent()

        stash.handle(StashListCommand.Delete(home))

        assertEquals(listOf(work), stash.observeStashes().first().map { it.id })
        assertEquals(listOf(weight(300.0)), left())
        assertEquals(bread(200.0), diary.observe(id).first()?.snapshot)
    }

    @Test
    fun deleteStash_entriesThatUsedItAreEdited_touchNoOtherBatch() = runStashTest {
        add(bread(500.0), stashId = home)
        val usedPart = log(bread(200.0))
        val usedTheRest = log(bread(300.0), source = StashSource.FromStash(home))
        add(bread(100.0), stashId = home)
        val fromOpenBatch = log(bread(50.0))
        add(bread(500.0), stashId = work)
        test.runCurrent()

        stash.handle(StashListCommand.Delete(home))
        listOf(usedPart, usedTheRest, fromOpenBatch).forEach { id ->
            val edits =
                listOf<(FoodDiaryEntry) -> FoodDiaryEntry>(
                    { it.copy(snapshot = bread(400.0)) },
                    { it.copy(snapshot = bread(10.0)) },
                    { it.copy(timestamp = monday - 7.days) },
                    { it.copy(timestamp = friday) },
                )
            edits.forEach {
                save(id, source = null, it)
                assertEquals(listOf(weight(500.0)), left())
            }
            edit(id) { null }
            assertEquals(listOf(weight(500.0)), left())
        }
    }

    @Test
    fun deleteStash_entryAlsoFollowsABatchThatWasMovedAway_keepsWhatTheRemovedOneGave() =
        runStashTest {
            add(bread(100.0), stashId = home)
            add(bread(500.0), stashId = home)
            val id = log(bread(150.0))
            test.runCurrent()
            stash.moveBatch(batches().last().id, work)

            stash.handle(StashListCommand.Delete(home))
            edit(id) { it.copy(snapshot = bread(160.0)) }

            assertEquals(listOf(weight(440.0)), left())
        }

    @Test
    fun deleteStash_createdEventHandledAgain_takesFromNoOtherStash() = runStashTest {
        add(bread(500.0), stashId = home)
        add(bread(300.0), stashId = work)
        val mealId = MealId()
        val id = log(bread(200.0), mealId = mealId)
        test.runCurrent()

        stash.handle(StashListCommand.Delete(home))
        synchronizer.handle(
            FoodDiaryEntryCreatedEntryEvent(id, setOf(profile), bread(200.0), mealId, friday)
        )

        assertEquals(listOf(weight(300.0)), left())
    }

    @Test
    fun deleteStash_entryIsGivenAnotherSource_takesTheWholeAmountThere() = runStashTest {
        add(bread(500.0), stashId = home)
        add(bread(300.0), stashId = work)
        val id = log(bread(200.0))
        test.runCurrent()

        stash.handle(StashListCommand.Delete(home))
        changeSource(id, StashSource.FromStash(work))

        assertEquals(listOf(weight(100.0)), left())
    }

    private fun runStashTest(block: suspend Fixture.() -> Unit) = runTest {
        Fixture(this).block()
    }

    private inner class Fixture(val test: TestScope) {
        val entriesWithBread = mutableListOf<FoodDiaryEntryId>()

        val eventStore = FakeEventStore()
        private val notifier = InMemoryEventNotifier()
        private val batches = FakeBatchRepository()
        val stash = StashService(eventStore, notifier, batches)
        val diary =
            FoodDiaryService(
                eventStore,
                notifier,
                object : FoodDiaryEntryCompositionRepository {
                    override suspend fun findEntriesUsing(id: FoodSnapshotId.Tracked) =
                        entriesWithBread

                    override suspend fun saveReferences(
                        id: FoodDiaryEntryId,
                        trackedIds: Set<FoodSnapshotId.Tracked>,
                    ) = Unit

                    override suspend fun removeReferences(id: FoodDiaryEntryId) = Unit
                },
                object : FoodDiaryEntryMealRepository {
                    override suspend fun findEntriesUsing(mealId: MealId) =
                        emptyList<FoodDiaryEntryId>()

                    override suspend fun saveReference(
                        diaryEntryId: FoodDiaryEntryId,
                        mealId: MealId,
                    ) = Unit

                    override suspend fun removeReference(entryId: FoodDiaryEntryId) = Unit
                },
            )
        val quickDiary =
            QuickFoodDiaryService(
                eventStore,
                notifier,
                object : QuickFoodDiaryEntryMealRepository {
                    override suspend fun findEntriesUsing(mealId: MealId) =
                        emptyList<QuickFoodDiaryEntryId>()

                    override suspend fun saveReference(
                        diaryEntryId: QuickFoodDiaryEntryId,
                        mealId: MealId,
                    ) = Unit

                    override suspend fun removeReference(entryId: QuickFoodDiaryEntryId) = Unit
                },
            )
        val synchronizer = StashFoodDiarySynchronizer(stash, diary)
        val home = StashId()
        val work = StashId()

        init {
            val _ = notifier.subscribe(test.backgroundScope, synchronizer)
            test.runCurrent()
        }

        suspend fun add(
            food: MeasuredFoodSnapshot,
            addedAt: Instant = monday,
            stashId: StashId? = null,
        ) {
            test.runCurrent()
            if (stashId != null) {
                stash.handle(StashListCommand.Create(home, "Home"))
                stash.handle(StashListCommand.Create(work, "Work"))
            }
            stash.addFoods(listOf(food), stashId = stashId, addedAt = addedAt)
        }

        suspend fun changeSource(
            id: FoodDiaryEntryId,
            source: StashSource?,
            change: (FoodDiaryEntry) -> FoodDiaryEntry = { it },
        ) {
            test.runCurrent()
            val saved = checkNotNull(diary.observe(id).first())
            stash.changeSource(change(saved), saved, source)
        }

        suspend fun log(
            food: MeasuredFoodSnapshot,
            at: Instant = friday,
            profiles: Set<ProfileId> = setOf(profile),
            mealId: MealId = MealId(),
            source: StashSource? = null,
        ): FoodDiaryEntryId {
            val id = FoodDiaryEntryId()
            stash.chooseSource(FoodDiaryEntry(id, profiles, food, at, mealId), source)
            diary.handle(id, FoodDiaryEntryCommand.Create(id, profiles, food, mealId, at))
            return id
        }

        /** Saves the entry form. */
        suspend fun save(
            id: FoodDiaryEntryId,
            source: StashSource?,
            change: (FoodDiaryEntry) -> FoodDiaryEntry,
        ) {
            changeSource(id, source, change)
            edit(id, change)
        }

        suspend fun edit(id: FoodDiaryEntryId, change: (FoodDiaryEntry) -> FoodDiaryEntry?) =
            diary.handle(id, FoodDiaryEntryCommand.Update(change))

        suspend fun left(): List<FoodSnapshotQuantity> = batches().map { it.amountLeft }

        suspend fun batches(): List<Batch> {
            test.runCurrent()
            return stash.observeBatches().first()
        }
    }
}
