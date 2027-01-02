package io.github.psm8.kcalibi.photologging.application

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.StaticConfig
import com.maksimowiczm.foodyou.analytics.domain.AppLaunchedEvent
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.domain.DeleteStrategy
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeDeletedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import io.github.psm8.kcalibi.fakes.InMemoryPreferences
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import io.github.psm8.kcalibi.photologging.FakeCredentials
import io.github.psm8.kcalibi.photologging.FakePhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoPurpose
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentials
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate.DeleteAll
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate.DeleteLineMatches
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate.DeletePhotosOf
import io.github.psm8.kcalibi.photologging.infrastructure.PhotoUpdateRepositoryImpl
import io.github.psm8.kcalibi.photologging.testCredentials
import io.github.psm8.kcalibi.receiptmatching.LineAnswer
import io.github.psm8.kcalibi.receiptmatching.SentLine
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
import kotlinx.datetime.LocalDate

class PhotoUpdateServiceTest {
    private val ham = confirmation(FoodSnapshotId.UserProduct(Uuid.random()))
    private val bread = confirmation(FoodSnapshotId.OpenFoodFacts("591"))

    private val skyr =
        PhotoUpdate.RememberLineMatch(
            SentLine(
                shop = "biedronka",
                name = "SkyrNat150",
                amount = 1.0,
                perKilogram = false,
                price = 2.5,
                date = LocalDate(2026, 1, 10),
            ),
            LineAnswer.NotFood,
            matchedAt = Instant.parse("2026-01-10T18:00:00Z"),
        )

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
    fun deleteLineMatches_dropsMatchesThatWait_butNoPhotos() = runTest {
        server.answer = { Err(PhotoServerError.NoConnection) }
        val service = service()
        service.add(listOf(ham, skyr, DeleteLineMatches, skyr))

        service.add(listOf(DeleteLineMatches))

        assertEquals(listOf(ham, DeleteLineMatches), waiting())
    }

    @Test
    fun deleteAll_keepsWhatWaitsAboutReceipts() = runTest {
        server.answer = { Err(PhotoServerError.NoConnection) }
        val service = service()
        service.add(listOf(DeleteLineMatches, skyr, ham))

        service.add(listOf(DeleteAll))

        assertEquals(listOf(DeleteLineMatches, skyr, DeleteAll), waiting())
    }

    /** A later match would be deleted too. A photo that waits for a day is gone. */
    @Test
    fun deletionThatFails_holdsBackOnlyWhatItWouldDelete() = runTest {
        listOf(DeleteLineMatches to skyr, DeleteAll to ham).forEach { (deletion, later) ->
            val other = if (later == ham) skyr else ham
            preferences.updateData { InMemoryPreferences().data.value }
            server.updates.clear()
            server.answer = { if (it == deletion) Err(PhotoServerError.ServerFailed) else Ok() }

            service().add(listOf(deletion, later, other))

            assertEquals(listOf(deletion, later), waiting())
            assertEquals(listOf(deletion, other), server.updates)
        }
    }

    @Test
    fun refusedUpdates_areDropped() = runTest {
        server.answer = { if (it == bread) Ok() else Err(PhotoServerError.Refused) }

        service().add(listOf(DeleteAll, DeleteLineMatches, skyr, bread))

        assertEquals(emptyList(), waiting())
        assertEquals(listOf(DeleteAll, DeleteLineMatches, skyr, bread), server.updates)
    }

    /** As with a server that cannot store matches yet. */
    @Test
    fun matchThatFails_holdsBackTheOthersOfTheRun_butNoPhotos() = runTest {
        server.answer = { if (it == ham) Ok() else Err(PhotoServerError.ServerFailed) }
        val later = skyr.copy(matchedAt = skyr.matchedAt + 1.minutes)

        service().add(listOf(skyr, later, ham))

        assertEquals(listOf<PhotoUpdate>(later, skyr), waiting())
        assertEquals(listOf(skyr, ham), server.updates)
    }

    @Test
    fun matchThatAlwaysFails_doesNotKeepTheOthersFromTheNextRun() = runTest {
        server.answer = { if (it == skyr) Err(PhotoServerError.ServerFailed) else Ok() }
        val later = skyr.copy(matchedAt = skyr.matchedAt + 1.minutes)

        service().add(listOf(skyr, later))
        testScheduler.advanceTimeBy(1.minutes + 1.seconds)

        assertEquals(listOf<PhotoUpdate>(skyr, later, skyr), server.updates)
        assertEquals(listOf<PhotoUpdate>(skyr), waiting())
    }

    @Test
    fun matchThatFailsWhileItsDeletionIsAdded_isNotSentAgain() = runTest {
        server.gate = CompletableDeferred()
        server.answer = { if (it == skyr) Err(PhotoServerError.ServerFailed) else Ok() }
        val service = service()
        service.add(listOf(skyr))
        testScheduler.runCurrent()

        service.add(listOf(DeleteLineMatches))
        server.gate.complete(Unit)

        assertEquals(emptyList(), waiting())
        assertEquals(listOf(skyr, DeleteLineMatches), server.updates)
    }

    @Test
    fun matchThatIsNotTaken_isNotLogged() = runTest {
        val logged = mutableListOf<String>()
        val writer =
            object : LogWriter() {
                override fun log(
                    severity: Severity,
                    message: String,
                    tag: String,
                    throwable: Throwable?,
                ) {
                    logged += message
                }
            }
        server.answer = { Err(PhotoServerError.Refused) }

        service(logger = Logger(StaticConfig(logWriterList = listOf(writer)))).add(listOf(skyr))
        testScheduler.runCurrent()

        assertEquals(
            listOf("The photo server did not take RememberLineMatch: Refused"),
            logged,
        )
    }

    /** The update waits in this form, also during an update of the app. */
    @Test
    fun waitingMatch_keepsStoredFormat() = runTest {
        server.answer = { Err(PhotoServerError.NoConnection) }
        val answer = LineAnswer.Public("swiss", "7", "Skyr", brands = "A, B", packSize = "150 g")
        service().add(listOf(skyr, DeleteLineMatches))
        service().add(listOf(skyr.copy(answer = answer)))

        assertEquals(
            """[{"type":"delete_line_matches"},{"type":"remember_line_match","line":""" +
                """{"shop":"biedronka","name":"SkyrNat150","amount":1.0,"perKilogram":false,""" +
                """"price":2.5,"date":"2026-01-10"},"answer":{"type":"public",""" +
                """"database":"swiss","id":"7","name":"Skyr","brands":"A, B","packSize":"150 g"},""" +
                """"matchedAt":"2026-01-10T18:00:00Z"}]""",
            preferences.data.value.asMap().values.single(),
        )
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

    private fun TestScope.service(
        credentials: PhotoServerCredentials? = testCredentials,
        logger: Logger = Logger,
    ) =
        PhotoUpdateService(
            server,
            FakeCredentials(credentials),
            PhotoUpdateRepositoryImpl(preferences),
            ReversingCrypto,
            logger,
            backgroundScope,
        )

    private fun confirmation(foodId: FoodSnapshotId.Tracked) =
        PhotoUpdate.Confirm(Uuid.random(), foodId, 30.grams, FoodDiaryEntryId(), PhotoPurpose.Eaten)
}
