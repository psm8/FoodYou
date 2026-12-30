package io.github.psm8.kcalibi.packaging

import com.maksimowiczm.foodyou.common.domain.DeleteStrategy
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import io.github.psm8.kcalibi.assumedeating.ConfirmedPhoto
import io.github.psm8.kcalibi.assumedeating.EatingFixture
import io.github.psm8.kcalibi.assumedeating.ForgetDeletedFoodHandler
import io.github.psm8.kcalibi.assumedeating.ScalePhotoSavedEvent
import io.github.psm8.kcalibi.assumedeating.food
import io.github.psm8.kcalibi.assumedeating.grams
import io.github.psm8.kcalibi.assumedeating.instant
import io.github.psm8.kcalibi.assumedeating.meal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class PackagingWeightServiceTest {
    private val fixture = EatingFixture(meal("Dinner", from = 16, until = 19))
    private val service = PackagingWeightService(fixture.eventStore, InMemoryEventNotifier())
    private val ham = FoodSnapshotId.OpenFoodFacts("1")
    private val milk = FoodSnapshotId.OpenFoodFacts("2")

    @Test
    fun weightOfHam_canBeChangedAndRemovedAndLeavesMilkAlone() = runTest {
        service.set(PackagingWeight(ham, 12.grams))
        service.set(PackagingWeight(milk, 30.grams))
        assertEquals(12.grams, weightOf(ham))
        assertEquals(12.grams, weightOf(FoodSnapshotId.Anonymous(trackedId = ham)))

        service.set(PackagingWeight(ham, 14.5.grams))
        assertEquals(14.5.grams, weightOf(ham))

        service.set(PackagingWeight(ham, null))
        assertNull(weightOf(ham))
        assertEquals(30.grams, weightOf(milk))
    }

    @Test
    fun sameWeightAgain_isNotStoredAgain() = runTest {
        repeat(2) { service.set(PackagingWeight(ham, 12.grams)) }
        service.set(PackagingWeight(milk, null))

        assertEquals(
            listOf<PackagingWeightEvent>(PackagingWeightSetEvent(ham, 12.0)),
            fixture.eventStore.writes.flatten().filterIsInstance<PackagingWeightEvent>(),
        )
    }

    @Test
    fun weightEnteredWithAPhoto_isStoredInTheSameWriteAndOnlyOnce() = fixture.runConnectedTest {
        val cheese = food("Cheese", grams(100.0))
        fixture.add(cheese, addedAt = instant("2026-01-05T08:00"))
        val home = checkNotNull(fixture.stashService.observeStashes().first().firstOrNull()).id
        val photo = ConfirmedPhoto.Left(FoodDiaryEntryId(), home, cheese)
        val food = cheese.id as FoodSnapshotId.Tracked
        suspend fun save(grams: Int) =
            fixture.service.savePhotos(
                listOf(photo),
                instant("2026-01-05T09:00"),
                isTracked = true,
                listOf(PackagingWeight(food, grams.grams)),
            )

        save(12)
        save(99)

        assertEquals(12.grams, weightOf(food))
        val write = fixture.eventStore.writes.single { it.any { e -> e is ScalePhotoSavedEvent } }
        assertTrue(PackagingWeightSetEvent(food, 12.0) in write)
    }

    @Test
    fun weightOfFoodOnTwoPhotos_isStoredOnce() = fixture.runConnectedTest {
        val cheese = food("Cheese", grams(100.0))
        fixture.add(cheese, addedAt = instant("2026-01-05T08:00"))
        val home = fixture.stashService.observeStashes().first().first().id
        val food = cheese.id as FoodSnapshotId.Tracked

        fixture.service.savePhotos(
            List(2) { ConfirmedPhoto.Left(FoodDiaryEntryId(), home, cheese) },
            instant("2026-01-05T09:00"),
            isTracked = true,
            List(2) { PackagingWeight(food, 12.grams) },
        )

        assertEquals(
            listOf<PackagingWeightEvent>(PackagingWeightSetEvent(food, 12.0)),
            fixture.eventStore.writes.flatten().filterIsInstance<PackagingWeightEvent>(),
        )
    }

    @Test
    fun deletedProduct_hasNoPackagingWeight() = runTest {
        val product = UserProductId()
        val food = FoodSnapshotId.UserProduct(product.value)
        service.set(PackagingWeight(food, 12.grams))

        ForgetDeletedFoodHandler(fixture.service, service)
            .handle(UserProductDeletedEvent(product, DeleteStrategy.Delete))

        assertNull(weightOf(food))
    }

    private suspend fun weightOf(food: FoodSnapshotId) = service.observe().first().of(food)
}
