package com.maksimowiczm.foodyou.photologging.application

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.analytics.domain.AppLaunchedEvent
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.domain.DeleteStrategy
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.photologging.FakeCredentials
import com.maksimowiczm.foodyou.photologging.FakePhotoServer
import com.maksimowiczm.foodyou.photologging.InMemoryPreferences
import com.maksimowiczm.foodyou.photologging.ReversingCrypto
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentials
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate.DeleteAll
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate.DeletePhotosOf
import com.maksimowiczm.foodyou.photologging.infrastructure.PhotoUpdateRepositoryImpl
import com.maksimowiczm.foodyou.photologging.testCredentials
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeDeletedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class PhotoUpdateServiceTest {
    private val ham = confirmation(FoodSnapshotId.UserProduct(Uuid.random()))
    private val bread = confirmation(FoodSnapshotId.OpenFoodFacts("591"))

    private val server = FakePhotoServer()

    /** Outlives a restart of the app. */
    private val preferences = InMemoryPreferences()

    @Test
    fun add_offline_isSentWhenTheAppStartsAgain() = runTest {
        server.answer = { Err(PhotoServerError.NoConnection) }
        service().add(listOf(ham, bread))
        assertEquals(listOf(ham, bread), waiting())

        server.answer = { Ok() }
        server.updates.clear()
        SendPhotoUpdatesOnAppLaunchHandler(service())
            .handle(AppLaunchedEvent("1.0.0", Instant.DISTANT_PAST))

        assertEquals(emptyList(), waiting())
        assertEquals(listOf<PhotoUpdate>(ham, bread), server.updates)
    }

    @Test
    fun add_serverDoesNotAnswer_returnsWithTheUpdateStored() = runTest {
        server.gate = CompletableDeferred()

        service().add(listOf(ham))

        assertEquals(listOf<PhotoUpdate>(ham), waiting())
    }

    @Test
    fun add_noServerSetUp_keepsNothingForLater() = runTest {
        service(credentials = null).add(listOf(DeletePhotosOf(ham.foodId)))

        assertEquals(emptyList(), waiting())
        assertEquals(emptyList(), server.updates)
    }

    @Test
    fun add_photoIsGone_isNotSentAgain() = runTest {
        server.answer = { Err(PhotoServerError.Refused) }

        service().add(listOf(ham, bread))

        assertEquals(emptyList(), waiting())
        assertEquals(listOf<PhotoUpdate>(ham, bread), server.updates)
    }

    @Test
    fun add_failureThatCanPass_keepsTheUpdate() = runTest {
        listOf(
                PhotoServerError.NoConnection,
                PhotoServerError.WrongKey,
                PhotoServerError.DailyLimitReached,
                PhotoServerError.ServerFailed,
            )
            .forEach { error ->
                preferences.updateData { InMemoryPreferences().data.value }
                server.answer = { Err(error) }

                service().add(listOf(ham))

                assertEquals(listOf<PhotoUpdate>(ham), waiting(), "$error")
            }
    }

    @Test
    fun add_serverFailsForOnePhoto_stillReceivesTheOthers() = runTest {
        server.answer = { if (it == ham) Err(PhotoServerError.ServerFailed) else Ok() }

        service().add(listOf(ham, bread))

        assertEquals(listOf<PhotoUpdate>(ham), waiting())
    }

    @Test
    fun deletedProduct_confirmationsWaiting_dropsOnlyItsOwn() = runTest {
        server.answer = { Err(PhotoServerError.NoConnection) }
        val service = service()
        service.add(listOf(ham, bread))

        DeletePhotosOfProductHandler(service)
            .handle(UserProductDeletedEvent(hamId, DeleteStrategy.Unlink))

        assertEquals(listOf(bread, DeletePhotosOf(ham.foodId)), waiting())
    }

    @Test
    fun deletedProduct_confirmationOnItsWay_isDeletedAfterwards() = runTest {
        server.gate = CompletableDeferred()
        val service = service()
        service.add(listOf(ham))
        testScheduler.runCurrent()

        DeletePhotosOfProductHandler(service)
            .handle(UserProductDeletedEvent(hamId, DeleteStrategy.Unlink))
        testScheduler.runCurrent()
        assertEquals(listOf<PhotoUpdate>(ham), server.updates)
        server.gate.complete(Unit)

        assertEquals(emptyList(), waiting())
        assertEquals(listOf(ham, DeletePhotosOf(ham.foodId)), server.updates)
    }

    @Test
    fun deletedRecipe_serverSetUp_deletesItsPhotos() = runTest {
        val id = UserRecipeId()

        DeletePhotosOfRecipeHandler(service())
            .handle(UserRecipeDeletedEvent(id, DeleteStrategy.Unlink))

        assertEquals(emptyList(), waiting())
        assertEquals(
            listOf<PhotoUpdate>(DeletePhotosOf(FoodSnapshotId.UserRecipe(id.value))),
            server.updates,
        )
    }

    @Test
    fun deleteAll_olderUpdatesWaiting_areNeverSent() = runTest {
        server.answer = { Err(PhotoServerError.NoConnection) }
        val service = service()
        service.add(listOf(ham, DeletePhotosOf(bread.foodId)))

        service.add(listOf(DeleteAll))

        assertEquals(listOf<PhotoUpdate>(DeleteAll), waiting())
    }

    @Test
    fun deleteAll_serverFails_holdsBackLaterConfirmations() = runTest {
        server.answer = { if (it == DeleteAll) Err(PhotoServerError.ServerFailed) else Ok() }

        service().add(listOf(DeleteAll, ham))

        assertEquals(listOf(DeleteAll, ham), waiting())
        assertEquals(listOf<PhotoUpdate>(DeleteAll), server.updates)
    }

    @Test
    fun add_connectionReturnsLater_isSentWithoutAnythingElseHappening() = runTest {
        listOf(PhotoServerError.NoConnection, PhotoServerError.ServerFailed).forEach { error ->
            server.updates.clear()
            server.answer = { Err(error) }
            val service = service()
            service.add(listOf(ham))
            // More to send must not add a second loop.
            service.add(listOf(bread))
            testScheduler.runCurrent()

            server.updates.clear()
            testScheduler.advanceTimeBy(3.minutes + 1.seconds)
            assertEquals(3, server.updates.count { it == ham }, "$error")

            server.answer = { Ok() }
            testScheduler.advanceTimeBy(1.minutes)
            assertEquals(emptyList(), waiting(), "$error")
            server.updates.clear()
            testScheduler.advanceTimeBy(5.minutes)
            assertEquals(emptyList(), server.updates, "$error")
        }
    }

    @Test
    fun add_onlyTheUserOrTomorrowCanHelp_isNotTriedAgain() = runTest {
        listOf(PhotoServerError.WrongKey, PhotoServerError.DailyLimitReached).forEach { error ->
            server.updates.clear()
            server.answer = { Err(error) }

            service().add(listOf(DeleteAll))
            testScheduler.advanceTimeBy(5.minutes)

            assertEquals(listOf<PhotoUpdate>(DeleteAll), server.updates, "$error")
        }
    }

    @Test
    fun removeServer_updatesWaiting_neverReachAnotherServer() = runTest {
        server.gate = CompletableDeferred()
        val service = service()
        service.add(listOf(ham, bread))
        testScheduler.runCurrent()

        service.removeServer()
        server.gate.complete(Unit)
        testScheduler.runCurrent()
        service().sendWaiting()

        assertEquals(emptyList(), waiting())
        assertEquals(listOf<PhotoUpdate>(ham), server.updates)
    }

    private val hamId: UserProductId
        get() = UserProductId((ham.foodId as FoodSnapshotId.UserProduct).id)

    /** What a new service, as after a restart, still has to send. */
    private suspend fun TestScope.waiting(): List<PhotoUpdate> {
        testScheduler.runCurrent()
        return service().observeWaiting().first()
    }

    private fun TestScope.service(credentials: PhotoServerCredentials? = testCredentials) =
        PhotoUpdateService(
            server,
            FakeCredentials(credentials),
            PhotoUpdateRepositoryImpl(preferences),
            ReversingCrypto,
            Logger,
            backgroundScope,
        )

    private fun confirmation(foodId: FoodSnapshotId.Tracked) =
        PhotoUpdate.Confirm(Uuid.random(), foodId, 30.grams, FoodDiaryEntryId(), PhotoPurpose.Eaten)
}
