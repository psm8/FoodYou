package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.StaticConfig
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.event.StreamCommand
import com.maksimowiczm.foodyou.common.infrastructure.network.SuspendingRateLimiter
import com.maksimowiczm.foodyou.common.infrastructure.network.WindowedRequestLog
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsApiError
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeCommand
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.EatingFixture
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import io.github.psm8.kcalibi.assumedeating.day
import io.github.psm8.kcalibi.assumedeating.food
import io.github.psm8.kcalibi.assumedeating.grams
import io.github.psm8.kcalibi.assumedeating.instant
import io.github.psm8.kcalibi.assumedeating.kilocalories
import io.github.psm8.kcalibi.assumedeating.meal
import io.github.psm8.kcalibi.assumedeating.testClock
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import io.github.psm8.kcalibi.photologging.FakeCredentials
import io.github.psm8.kcalibi.photologging.FakePhotoServer
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentials
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.testCredentials
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
import io.github.psm8.kcalibi.stash.application.BatchChecksToStore
import io.github.psm8.kcalibi.stash.application.StashProductSynchronizer
import io.github.psm8.kcalibi.stash.domain.Batch
import io.github.psm8.kcalibi.stash.domain.BatchAddedEvent
import io.github.psm8.kcalibi.stash.domain.BatchAmountCorrectedEvent
import io.github.psm8.kcalibi.stash.domain.BatchCheck
import io.github.psm8.kcalibi.stash.domain.StashCorrectionReason
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.io.IOException

/** All receipts and products here are made up. */
class ReceiptFoodServiceTest {
    private val connectedAt = Instant.parse("2026-01-01T00:00:00Z")

    // The evening of the receipts.
    private var now = instant("2026-01-10T20:00")
    private var asksBeforeAdding = false

    private val products = mutableMapOf<String, OpenFoodFactsProduct>()
    private var answer: suspend (String) -> RemoteData<OpenFoodFactsProduct> = ::productOf
    private var eating = EatingFixture(meal("Dinner", 17, 19))
    private val eventStore = eating.eventStore
    private val databases = FakeFoodDatabases(eventStore) { answer(it) }
    private val crashes = mutableListOf<Throwable>()
    private val logged = mutableListOf<String>()
    private val photoServer = FakePhotoServer()

    /** Null while no photo server is set up. */
    private var photoServerCredentials: PhotoServerCredentials? = null
    private val suggestableFoods = listOf(ListedFood(FoodSnapshotId.OpenFoodFacts("1"), "Ham"))

    @Test
    fun twoPacks_of400g_add800gToTheFirstStashFromTheDayOfTheReceipt() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        eating.add(food("Rice", grams(1.0)), addedAt = instant("2026-01-02T12:00"))
        val stash = eating.stashService.observeStashes().first().single()
        now = instant("2026-01-12T09:00")

        download("1", line(YOGHURT, amount = 2.0))

        val batch = batches().single { it.name == "Yoghurt" }
        assertEquals(800.0, batch.weightLeft.grams)
        assertEquals(stash.id, batch.stashId)
        assertEquals(instant("2026-01-10T17:00"), batch.addedAt)
        // It counts as eaten from that day on.
        assertEquals(10, eating.portions().first { it.food.name.fallback == "Yoghurt" }.date.day)
    }

    @Test
    fun ownProduct_isUsedBeforeThePublicOneWhichIsNotAskedFor() = runFoodTest {
        publicProduct(YOGHURT, "Public yoghurt", pack = "400 g")
        // The user can have scanned the form with 13 digits.
        val _ = databases.addOwn("0$MILK", "Own milk", pack = "900 g")
        publicProduct(MILK, "Public milk", pack = "1000 g")

        download("1", line(MILK), line(YOGHURT))

        assertEquals(mapOf("Own milk" to 900.0, "Public yoghurt" to 400.0), stash())
        assertEquals(listOf(YOGHURT), databases.requests)
    }

    @Test
    fun ownProduct_isAddedAlsoWhenOpenFoodFactsIsOff() = runFoodTest {
        databases.settings.allowRequests(false)
        val _ = databases.addOwn(MILK, "Own milk", pack = "900 g")

        download("1", line(MILK), line(YOGHURT))

        assertEquals(mapOf("Own milk" to 900.0), stash())
    }

    @Test
    fun foodWithoutCaloriesOrPackSize_orNoFood_addsNothingAndSaysWhy() = runFoodTest {
        publicProduct(MILK, "Milk", pack = "900 g", kcal = null)
        publicProduct(YOGHURT, "Yoghurt", pack = null, serving = "150 g")

        download("1", line(MILK), line(YOGHURT), line(BREAD))

        assertEquals(emptyMap(), stash())
        val (milk, yoghurt, bread) = outcomes("1")
        assertEquals("Milk", assertIs<LineOutcome.NoCalories>(milk).found.food.name.fallback)
        assertEquals("Yoghurt", assertIs<LineOutcome.NoPackSize>(yoghurt).found.food.name.fallback)
        assertEquals(LineOutcome.NoFood, bread)
    }

    @Test
    fun codesOfTheShop_andLinesWithoutACode_areNotLookedUp() = runFoodTest {
        val codes = listOf("2400000000001", "1234567", "59A0000000001", "")

        download("1", *codes.map { line(it) }.toTypedArray())

        assertEquals(emptyList(), databases.requests)
        assertEquals(List(codes.size) { LineOutcome.NoPublicBarcode }, outcomes("1"))
    }

    @Test
    fun shortestPublicBarcode_isLookedUp() = runFoodTest {
        download("1", line("59000001"))

        assertEquals(listOf("59000001"), databases.requests)
    }

    @Test
    fun weighedGoods_useTheWeightOnTheReceiptAndNeedNoPackSize() = runFoodTest {
        publicProduct(BREAD, "Cheese", pack = null)

        download("1", line(BREAD, amount = 0.62, unit = "KG"))

        assertEquals(mapOf("Cheese" to 620.0), stash())
    }

    @Test
    fun manyBarcodes_areLookedUpAtMost15InAMinute() = runFoodTest {
        val asked = mutableListOf<Instant>()
        val clock = testClock { Instant.fromEpochMilliseconds(testScheduler.currentTime) }
        // As in the app.
        val limiter =
            SuspendingRateLimiter(
                WindowedRequestLog(15, 1.minutes, clock),
                timeout = 1.seconds,
                minWaitTime = 100.milliseconds,
            )
        answer = {
            if (limiter.acquire()) {
                asked += clock.now()
                productOf(it)
            } else RATE_LIMITED
        }
        val barcodes = (10..49).map { "59000000000$it" }
        barcodes.forEach { publicProduct(it, it, pack = "100 g") }

        download("1", *barcodes.take(20).map { line(it) }.toTypedArray())
        download("2", *barcodes.drop(20).map { line(it) }.toTypedArray())

        assertEquals(barcodes.toSet(), stash().keys)
        assertEquals(40, asked.size)
        assertEquals(emptyList(), asked.windowed(16).filter { it.last() - it.first() < 1.minutes })
    }

    @Test
    fun noConnection_asksForNoOthersAndIsRepeatedLater() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        answer = { NO_CONNECTION }

        download("1", line(YOGHURT), line(MILK))

        assertEquals(List(2) { LineOutcome.NotLookedUp.TriedAgainLater }, outcomes("1"))
        assertEquals(1, databases.requests.size)

        answer = ::productOf
        addFood()
        assertEquals(mapOf("Yoghurt" to 400.0, "Milk" to 900.0), stash())
    }

    @Test
    fun failedLookup_holdsUpNeitherTheOtherLinesNorItselfLater() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        answer = { if (it == YOGHURT) SERVER_ERROR else productOf(it) }

        download("1", line(YOGHURT), line(MILK))
        assertEquals(mapOf("Milk" to 900.0), stash())
        assertEquals(LineOutcome.NotLookedUp.TriedAgainLater, outcomes("1").first())

        answer = ::productOf
        addFood()
        assertEquals(mapOf("Yoghurt" to 400.0, "Milk" to 900.0), stash())
    }

    @Test
    fun openFoodFactsOff_isSaidInsteadOfNotFound_andLookedUpWhenItIsOn() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        databases.settings.allowRequests(false)

        download("1", line(YOGHURT))
        assertEquals(LineOutcome.NotLookedUp.OpenFoodFactsOff, outcomes("1").single())

        databases.settings.allowRequests(true)
        addFood()
        assertEquals(mapOf("Yoghurt" to 400.0), stash())
    }

    @Test
    fun whileLookingUp_theLineSaysSo() = runFoodTest {
        var outcome: LineOutcome? = null
        answer = {
            outcome = outcomes("1").single()
            NO_CONNECTION
        }

        download("1", line(YOGHURT))

        assertEquals(LineOutcome.NotLookedUp.BeingLookedUp, outcome)
    }

    @Test
    fun receipt_isAddedInOneWriteAndNeverTwice() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")

        download("1", line(YOGHURT), line(MILK), line(YOGHURT), line(BREAD))
        val writes = eventStore.writes.size
        addFood()

        val write = eventStore.writes.single { it.any { event -> event is BatchAddedEvent } }
        assertEquals(3, write.count { it is BatchAddedEvent })
        assertEquals(
            listOf(4),
            write.filterIsInstance<ReceiptLinesDecidedEvent>().map { it.lines.size },
        )
        assertEquals(3, batches().size)
        assertEquals(writes, eventStore.writes.size)
    }

    @Test
    fun killedRightAfterTheWrite_addsNothingTwiceAndLosesNothing() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        storeReceipt("1", line(YOGHURT))
        eventStore.isKilledAfterWrite = true

        addFood()
        assertEquals(emptyMap(), stash())
        reopenApp()
        addFood()

        assertEquals(mapOf("Yoghurt" to 400.0), stash())
        assertEquals(1, eventStore.writes.flatten().count { it is BatchAddedEvent })
    }

    @Test
    fun storedFoodThatMissedTheStash_isBroughtThereTheNextTimeWithoutARestart() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        storeReceipt("1", line(YOGHURT))
        eventStore.isKilledAfterWrite = true
        addFood()
        assertEquals(emptyMap(), stash())

        addFood()

        assertEquals(mapOf("Yoghurt" to 400.0), stash())
    }

    @Test
    fun phoneFull_addsItLaterAndNeitherCrashesNorLogsWhatWasBought() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        storeReceipt("1", line(YOGHURT))
        eventStore.isWriteFailing = true

        addFood()
        assertEquals(emptyMap(), stash())
        assertEquals(1, logged.size)
        assertEquals(emptyList(), logged.filter { "disk" in it || "Yoghurt" in it })
        assertEquals(emptyList(), crashes)

        eventStore.isWriteFailing = false
        addFood()
        assertEquals(mapOf("Yoghurt" to 400.0), stash())
    }

    @Test
    fun receiptThatCannotBeStored_doesNotHoldUpTheNextOne() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        answer = {
            eventStore.isWriteFailing = it == YOGHURT
            productOf(it)
        }
        storeReceipt("1", line(YOGHURT))

        download("2", line(MILK))

        assertEquals(mapOf("Milk" to 900.0), stash())
    }

    @Test
    fun unknownBarcodeOnTwoReceipts_isAskedForOnce() = runFoodTest {
        storeReceipt("1", line(BREAD))

        download("2", line(BREAD))

        assertEquals(listOf(BREAD), databases.requests)
        assertEquals(List(2) { LineOutcome.NoFood }, outcomes("1") + outcomes("2"))
    }

    @Test
    fun boughtBeforeConnecting_isNeitherAddedNorLookedUp() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")

        storeReceipt("1", line(YOGHURT), connectedAt = Instant.parse("2026-01-10T16:00:01Z"))
        storeReceipt("2", line(YOGHURT), connectedAt = null)
        addFood()

        assertEquals(emptyMap(), stash())
        assertEquals(emptyList(), databases.requests)
        assertEquals(LineOutcome.BoughtBeforeConnecting, outcomes("1").single())
        assertEquals(LineOutcome.BoughtBeforeConnecting, outcomes("2").single())
    }

    @Test
    fun chosenReceipt_isAddedOnceForTheDayItWasBought_andTheOthersNever() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        now = instant("2026-01-12T09:00")
        storeReceipt("1", line(YOGHURT), connectedAt = now)
        storeReceipt("2", line(MILK), connectedAt = now)
        storeReceipt("3", line(MILK), connectedAt = now)
        offer("1", "2", isCountedAsToday = false)
        addFood()
        assertEquals(emptyMap(), stash())
        assertEquals(emptyList(), databases.requests)

        choose("1", "2")
        addFood()
        reopenApp()
        addFood()

        val batch = batches().single()
        assertEquals("Yoghurt", batch.name)
        assertEquals(instant("2026-01-10T17:00"), batch.addedAt)
        assertEquals(listOf(YOGHURT), databases.requests)
        assertEquals(LineOutcome.BoughtBeforeConnecting, outcomes("2").single())
        assertEquals(LineOutcome.BoughtBeforeConnecting, outcomes("3").single())
    }

    @Test
    fun receiptCountedAsToday_countsFromTheDayOfTheAnswer_alsoWhenLookedUpOrTakenBackLater() =
        runFoodTest {
            publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
            publicProduct(MILK, "Milk", pack = "900 g")
            download("1", line(MILK))
            service.markNotMine(lineId("1", 0))
            advanceUntilIdle()
            val answeredAt = instant("2026-02-10T09:00")
            now = answeredAt
            storeReceipt("2", line(YOGHURT), line(MILK), connectedAt = now)
            offer("2", isCountedAsToday = true)
            choose("2")
            answer = { NO_CONNECTION }
            addFood()
            assertEquals(emptyMap(), stash())

            now = instant("2026-02-12T09:00")
            answer = ::productOf
            addFood()
            // It started as not mine.
            service.takeBack(lineId("2", 1))
            advanceUntilIdle()

            assertEquals(
                mapOf("Yoghurt" to answeredAt, "Milk" to answeredAt),
                batches().associate { it.name to it.addedAt },
            )
            assertEquals(emptyList(), eating.logged())
        }

    @Test
    fun askBeforeAdding_countsNothingUntilTheUserConfirms_thenFromTheDayItWasBought() =
        runFoodTest {
            publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
            publicProduct(MILK, "Milk", pack = "900 g")
            asksBeforeAdding = true
            download("1", line(YOGHURT), line(MILK), line(BREAD))
            assertIs<LineOutcome.Unconfirmed>(outcomes("1")[0])
            assertIs<LineOutcome.Unconfirmed>(outcomes("1")[1])
            assertEquals(LineOutcome.NoFood, outcomes("1")[2])

            asksBeforeAdding = false
            addFood()
            reopenApp()
            // Long enough for food that counts to be logged.
            now = instant("2026-01-20T20:00")
            addFood()
            assertEquals(emptyMap(), stash())
            assertEquals(emptyList(), eating.portions())
            assertEquals(emptyList(), eating.logged())

            now = instant("2026-01-11T09:00")
            val writes = eventStore.writes.size
            confirm("1", 0 to true, 1 to false)

            assertEquals(mapOf("Yoghurt" to 400.0), stash())
            assertEquals(instant("2026-01-10T17:00"), batches().single().addedAt)
            assertIs<LineOutcome.NotMine>(outcomes("1")[1])
            val stored = eventStore.writes.drop(writes).filter { it.isNotEmpty() }
            assertEquals(1, stored.size)
            assertEquals(1, stored.first().count { it is BatchAddedEvent })
            assertEquals(1, stored.first().count { it is ReceiptLinesConfirmedEvent })
            // Home says what was added today.
            val food = service.observe().first()
            assertEquals(1, food.addedOn(LocalDate(2026, 1, 11), TimeZone.UTC).size)
        }

    @Test
    fun confirming_decidesHowLaterLinesOfTheProductStart() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        asksBeforeAdding = true
        download("1", line(YOGHURT), line(MILK))
        confirm("1", 0 to false, 1 to false)
        download("2", line(MILK))
        confirm("2", 0 to true)
        asksBeforeAdding = false

        download("3", line(YOGHURT), line(MILK, amount = 2.0))

        assertIs<LineOutcome.NotMine>(outcomes("3")[0])
        assertEquals(listOf(900.0, 1800.0), batches().map { it.weightLeft.grams }.sorted())
    }

    @Test
    fun productTwiceOnAReceipt_oneUntickedLineIsEnoughToLeaveItOutNextTime() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        asksBeforeAdding = true
        download("1", line(YOGHURT), line(YOGHURT), line(MILK), line(MILK))

        confirm("1", 0 to false, 1 to true, 2 to true, 3 to false)

        assertEquals(
            setOf<ShopProduct>(
                ShopProduct.Public(Barcode(YOGHURT)),
                ShopProduct.Public(Barcode(MILK).longestForm),
            ),
            service.observe().first().notMine,
        )
    }

    @Test
    fun confirmingTwice_keepsTheFirstAnswer() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        asksBeforeAdding = true
        download("1", line(YOGHURT))

        confirm("1", 0 to false)
        confirm("1", 0 to true)

        assertEquals(emptyMap(), stash())
        assertIs<LineOutcome.NotMine>(outcomes("1").single())
    }

    @Test
    fun lineThatIsLookedUpAfterTheOthersWereConfirmed_isNotAddedUnseen() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        asksBeforeAdding = true
        answer = { if (it == MILK) SERVER_ERROR else productOf(it) }
        download("1", line(YOGHURT), line(MILK))
        confirm("1", 0 to true)
        asksBeforeAdding = false

        answer = ::productOf
        addFood()
        // Answers for the lines the user saw, tapped twice.
        confirm("1", 0 to true)

        assertEquals(mapOf("Yoghurt" to 400.0), stash())
        assertIs<LineOutcome.Added>(outcomes("1")[0])
        assertIs<LineOutcome.Unconfirmed>(outcomes("1")[1])
        assertEquals(1, service.observe().first().unconfirmedReceipts)

        confirm("1", 1 to true)
        assertEquals(mapOf("Yoghurt" to 400.0, "Milk" to 900.0), stash())
        assertEquals(0, service.observe().first().unconfirmedReceipts)
    }

    @Test
    fun killedRightAfterConfirming_addsNothingTwiceAndLosesNothing() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        asksBeforeAdding = true
        download("1", line(YOGHURT))

        eventStore.isKilledAfterWrite = true
        confirm("1", 0 to true)
        assertEquals(emptyMap(), stash())
        reopenApp()
        addFood()
        confirm("1", 0 to true)

        assertEquals(mapOf("Yoghurt" to 400.0), stash())
        assertEquals(1, eventStore.writes.flatten().count { it is BatchAddedEvent })
    }

    @Test
    fun askBeforeAdding_doesNotAskAgainAboutAnOfferedReceipt() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        asksBeforeAdding = true
        storeReceipt("1", line(YOGHURT), connectedAt = now)
        storeReceipt("2", line(YOGHURT), connectedAt = now)
        offer("1", "2", isCountedAsToday = false)
        addFood()
        assertEquals(LineOutcome.BoughtBeforeConnecting, outcomes("1").single())

        choose("1", "2")
        addFood()

        assertEquals(mapOf("Yoghurt" to 400.0), stash())
        assertEquals(LineOutcome.BoughtBeforeConnecting, outcomes("2").single())
    }

    @Test
    fun confirming_addsAnOwnProductWithTheCorrectionsMadeMeanwhile() = runFoodTest {
        databases.addOwn(MILK, "Own milk", pack = "900 g")
        asksBeforeAdding = true
        download("1", line(MILK, amount = 2.0))

        databases.correctOwn(MILK, pack = "500 g")
        confirm("1", 0 to true)

        assertEquals(mapOf("Own milk" to 1000.0), stash())
    }

    @Test
    fun matchOnAnUnconfirmedReceipt_changesTheQuestionAndAddsNothingUntilItIsConfirmed() =
        runFoodTest {
            publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
            publicProduct(MILK, "Milk", pack = "900 g")
            asksBeforeAdding = true
            download("1", line(YOGHURT), line(MILK), line(BREAD))

            service.match(lineId("1", 0), rolls)
            service.match(lineId("1", 1), ProductMatch.NotFood)
            service.match(lineId("1", 2), rolls)
            advanceUntilIdle()

            val (changed, notFood, matched) = outcomes("1")
            assertEquals(
                "Rolls",
                assertIs<LineOutcome.Unconfirmed>(changed).food.snapshot.name.fallback,
            )
            assertEquals(LineOutcome.NotFood, notFood)
            assertIs<LineOutcome.Unconfirmed>(matched)
            assertEquals(emptyMap(), stash())

            confirm("1", 0 to true, 1 to true, 2 to false)
            assertEquals(mapOf("Rolls" to 500.0), stash())
        }

    @Test
    fun unconfirmedOwnProduct_thatIsDeleted_isNoLongerOffered() = runFoodTest {
        databases.addOwn(MILK, "Own milk", pack = "900 g")
        asksBeforeAdding = true
        download("1", line(MILK))
        assertIs<LineOutcome.Unconfirmed>(outcomes("1").single())

        databases.deleteOwn(MILK)
        addFood()
        confirm("1", 0 to true)

        assertEquals(LineOutcome.NoFood, outcomes("1").single())
        assertEquals(emptyMap(), stash())
    }

    @Test
    fun untickedLine_isNotMine_alsoWhenItsProductLostItsSizeMeanwhile() = runFoodTest {
        databases.addOwn(MILK, "Own milk", pack = "900 g")
        asksBeforeAdding = true
        download("1", line(MILK))

        databases.correctOwn(MILK, pack = null)
        confirm("1", 0 to false)

        assertIs<LineOutcome.NotMine>(outcomes("1").single())
        assertEquals(1, service.observe().first().notMine.size)
    }

    @Test
    fun confirmingAProductThatIsNotFoodSince_addsNothing() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        asksBeforeAdding = true
        download("1", line(YOGHURT))
        // So that the match is stored, but the line not decided yet.
        eventStore.isKilledAfterWrite = true
        match("1", ProductMatch.NotFood)
        reopenApp()
        assertIs<LineOutcome.Unconfirmed>(outcomes("1").single())

        confirm("1", 0 to true)

        assertEquals(LineOutcome.NotFood, outcomes("1").single())
        assertEquals(emptyMap(), stash())
    }

    @Test
    fun receiptThatArrives10DaysLate_isLoggedOnItsOwnDaysAtOnce() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        now = instant("2026-01-20T20:00")

        download("1", line(YOGHURT))

        assertEquals(10, eating.logged().firstOrNull()?.day)
    }

    @Test
    fun notMine_takesTheRestOutWithoutADiaryEntryAndTakingItBackAddsIt() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        download("1", line(YOGHURT), line(MILK))
        val batch = batches().single { it.name == "Yoghurt" }

        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(mapOf("Milk" to 900.0), stash())
        assertEquals(emptyList(), eating.portions().filter { it.food.name.fallback == "Yoghurt" })
        assertEquals(emptyList(), eating.logged())
        val correction =
            eventStore.writes.flatten().filterIsInstance<BatchAmountCorrectedEvent>().single()
        assertEquals(StashCorrectionReason.WrongCount, correction.reason)
        assertIs<LineOutcome.NotMine>(outcomes("1").first())
        assertIs<LineOutcome.Added>(outcomes("1").last())

        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(mapOf("Milk" to 900.0, "Yoghurt" to 400.0), stash())
        val added = batches().single { it.name == "Yoghurt" }
        assertEquals(now, added.addedAt)
        assertNotEquals(batch.id, added.id)
        assertIs<LineOutcome.Added>(outcomes("1").first())

        // Each time needs a new batch, but a double tap adds only one.
        service.markNotMine(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()
        assertEquals(2, batches().size)
        assertEquals(mapOf("Milk" to 900.0, "Yoghurt" to 400.0), stash())
    }

    @Test
    fun notMine_isRememberedForTheProductUntilItIsTakenBack() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()

        download("2", line(YOGHURT, amount = 2.0))
        assertEquals(emptyMap(), stash())
        assertIs<LineOutcome.NotMine>(outcomes("2").single())

        service.takeBack(lineId("2", 0))
        advanceUntilIdle()
        assertEquals(mapOf("Yoghurt" to 800.0), stash())
        assertEquals(instant("2026-01-10T17:00"), batches().single().addedAt)

        download("3", line(YOGHURT))
        assertEquals(1200.0, batches().sumOf { it.weightLeft.grams })
    }

    @Test
    fun notMine_countsForAnOfferedReceiptThatIsChosenLater() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()
        storeReceipt("2", line(YOGHURT), connectedAt = now)
        offer("2", isCountedAsToday = false)

        choose("2")
        addFood()

        assertIs<LineOutcome.NotMine>(outcomes("2").single())
    }

    @Test
    fun notMine_saidWhileALaterReceiptIsLookedUp_countsForItToo() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        answer = {
            service.markNotMine(lineId("1", 0))
            delay(1.seconds)
            productOf(it)
        }

        download("2", line(YOGHURT))

        assertIs<LineOutcome.NotMine>(outcomes("2").single())
        assertEquals(emptyMap(), stash())
    }

    @Test
    fun takingBackAnOwnProduct_addsItWithTheCorrectionsMadeMeanwhile() = runFoodTest {
        val _ = databases.addOwn(MILK, "Own milk", pack = "900 g")
        val _ = databases.addOwn(YOGHURT, "Own yoghurt", pack = "400 g")
        download("1", line(MILK), line(YOGHURT))
        service.markNotMine(lineId("1", 0))
        service.markNotMine(lineId("1", 1))
        advanceUntilIdle()

        databases.correctOwn(MILK, pack = "900 g", kcal = 64.0)
        databases.deleteOwn(YOGHURT)
        service.takeBack(lineId("1", 0))
        service.takeBack(lineId("1", 1))
        advanceUntilIdle()

        assertEquals(mapOf("Own milk" to 900.0, "Own yoghurt" to 400.0), stash())
        val kcal = batches().associate { it.name to it.snapshot.kilocalories.roundToInt() }
        assertEquals(mapOf("Own milk" to 576, "Own yoghurt" to 200), kcal)
    }

    @Test
    fun takingBack_showsTheFoodAndAmountThatReallyWentIntoTheStash() = runFoodTest {
        val _ = databases.addOwn(MILK, "Own milk", pack = "40 g")
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(MILK), line(YOGHURT))
        val yoghurt = batches().single { it.name == "Yoghurt" }
        eating.stashService.correctAmount(
            yoghurt.id,
            grams(150.0),
            StashCorrectionReason.WrongCount,
        )
        service.markNotMine(lineId("1", 0))
        service.markNotMine(lineId("1", 1))
        advanceUntilIdle()

        databases.correctOwn(MILK, pack = "400 g")
        service.takeBack(lineId("1", 0))
        service.takeBack(lineId("1", 1))
        advanceUntilIdle()

        val shown = outcomes("1").map { assertIs<LineOutcome.Added>(it).food }
        assertEquals(listOf(400, 150), shown.map { it.grams.roundToInt() })
        assertEquals(batches().map { it.snapshot }.toSet(), shown.toSet())
    }

    @Test
    fun takingBack_usesAnOwnProductThatWasMadeMeanwhile() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()
        // Starts as not mine.
        download("2", line(YOGHURT, amount = 2.0))

        val _ = databases.addOwn(YOGHURT, "Own yoghurt", pack = "150 g")
        service.takeBack(lineId("2", 0))
        advanceUntilIdle()
        // Without calories it would count as nothing.
        databases.correctOwn(YOGHURT, pack = "150 g", kcal = null)
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(mapOf("Own yoghurt" to 300.0, "Yoghurt" to 400.0), stash())
    }

    @Test
    fun takingBackFoodThatWasPartlyEaten_addsOnlyWhatWasLeft() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        val batch = batches().single()
        eating.stashService.correctAmount(batch.id, grams(150.0), StashCorrectionReason.WrongCount)

        service.markNotMine(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(mapOf("Yoghurt" to 150.0), stash())
    }

    @Test
    fun takingBackFoodThatWasPartlyLogged_countsFromThenOnAndLeavesTheLoggedDaysAlone() =
        runFoodTest {
            publicProduct(YOGHURT, "Yoghurt", pack = "1000 g")
            logTwoOfTenDays()
            assertEquals(listOf(1 to 100, 2 to 100), logged())

            service.markNotMine(lineId("1", 0))
            service.takeBack(lineId("1", 0))
            advanceUntilIdle()

            assertEquals(listOf(1 to 100, 2 to 100), logged())
            assertEquals(
                (10..19).map { it to 80 },
                eating.portions().map { it.date.day to it.food.grams.roundToInt() },
            )
        }

    @Test
    fun takingBackFoodAfterACheckThatNothingWasEaten_countsFromThenOn() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        now = instant("2026-01-05T20:00")
        download("1", line(YOGHURT, amount = 2.0), date = "2026-01-05T12:00:00")
        now = instant("2026-01-08T12:00")
        val batch = batches().single()
        eating.service.checkBatch(
            batch.id,
            left = batch.amountLeft,
            isThrownAway = false,
            at = now,
            isTracked = true,
        )

        service.markNotMine(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        val portions = eating.portions()
        assertEquals(8, portions.minOf { it.date.day })
        assertEquals(800, portions.sumOf { it.food.grams }.roundToInt())
    }

    @Test
    fun takingBackFoodWhosePackGotSmallerThanWhatIsGone_addsNothing() = runFoodTest {
        val _ = databases.addOwn(MILK, "Own milk", pack = "400 g")
        download("1", line(MILK))
        logInGrams(100.0)
        correctPackInStash("50 g")

        service.markNotMine(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(emptyMap(), stash())
        assertIs<LineOutcome.NothingLeft>(outcomes("1").single())
    }

    @Test
    fun takingBackFoodThatLeftTheStashWithItsDeletedProduct_addsNothing() = runFoodTest {
        val _ = databases.addOwn(MILK, "Own milk", pack = "400 g")
        download("1", line(MILK))
        databases.deleteOwn(MILK)
        followOwnProduct()

        service.markNotMine(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(emptyMap(), stash())
        assertIs<LineOutcome.NothingLeft>(outcomes("1").single())
    }

    @Test
    fun notMine_whileTheStashIsChanging_takesBackOnlyWhatThatLeft() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        val check = launch {
            val noEntries: (FoodDiaryEntryCommand.Create) -> StreamCommand = { error("Not used") }
            eating.stashService.checkBatches(noEntries, addedAt = now) { batches, _ ->
                delay(1.seconds)
                val left = grams(150.0).absoluteQuantity.forceWeight()
                BatchChecksToStore(
                    listOf(BatchCheck(batches.single(), emptyList(), left)),
                    emptyList(),
                )
            }
        }
        runCurrent()

        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()
        check.join()
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(mapOf("Yoghurt" to 150.0), stash())
    }

    @Test
    fun takingBackAnOwnProduct_usesItsCorrectedPackSizeButTheWeightOnTheReceipt() = runFoodTest {
        val _ = databases.addOwn(MILK, "Own milk", pack = "40 g")
        val _ = databases.addOwn(YOGHURT, "Own yoghurt", pack = "400 g")
        val _ = databases.addOwn(BREAD, "Own cheese", pack = "40 g")
        download("1", line(MILK), line(YOGHURT), line(BREAD, amount = 0.62, unit = "KG"))
        (0..2).forEach { service.markNotMine(lineId("1", it)) }
        advanceUntilIdle()
        // Starts as not mine.
        download("2", line(MILK, amount = 2.0))

        databases.correctOwn(MILK, pack = "400 g")
        databases.correctOwn(YOGHURT, pack = null)
        databases.correctOwn(BREAD, pack = "300 g")
        (0..2).forEach { service.takeBack(lineId("1", it)) }
        service.takeBack(lineId("2", 0))
        advanceUntilIdle()

        val grams =
            batches().map { it.name to it.weightLeft.grams.roundToInt() }.sortedBy { it.second }
        assertEquals(
            listOf(
                "Own milk" to 400,
                "Own yoghurt" to 400,
                "Own cheese" to 620,
                "Own milk" to 800,
            ),
            grams,
        )
    }

    @Test
    fun takingBackFoodThatWasUsedUp_addsNothing() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        eating.stashService.correctAmount(
            batches().single().id,
            grams(0.0),
            StashCorrectionReason.WrongCount,
        )

        service.markNotMine(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(emptyMap(), stash())
        assertIs<LineOutcome.NothingLeft>(outcomes("1").single())

        service.markNotMine(lineId("1", 0))
        download("2", line(YOGHURT))
        assertIs<LineOutcome.NotMine>(outcomes("1").single())
        assertIs<LineOutcome.NotMine>(outcomes("2").single())
    }

    @Test
    fun killedRightAfterNotMineOrTakingBack_neitherIsHalfDone() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))

        eventStore.isKilledAfterWrite = true
        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()
        reopenApp()
        addFood()
        assertEquals(emptyMap(), stash())
        assertIs<LineOutcome.NotMine>(outcomes("1").single())

        eventStore.isKilledAfterWrite = true
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()
        reopenApp()
        addFood()
        assertEquals(mapOf("Yoghurt" to 400.0), stash())
        assertIs<LineOutcome.Added>(outcomes("1").single())
    }

    @Test
    fun depositsBagsReturnsAndDiscounts_addNothingAndChangeNoAmounts() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Bag", pack = "10 g")

        download(
            "1",
            line(MILK, name = "KAUCJA 0,50"),
            line(MILK, name = "Torba papierowa"),
            line(MILK, name = "REKLAMÓWKA duża"),
            line(MILK, name = "Reklamowka"),
            line(YOGHURT, discount = 2.5),
            line(YOGHURT, amount = -1.0),
        )

        assertEquals(mapOf("Yoghurt" to 400.0), stash())
        assertEquals(1, batches().size)
        assertEquals(listOf(YOGHURT), databases.requests)
        val outcomes = outcomes("1")
        assertEquals(List(3) { LineOutcome.Bag }, outcomes.take(3))
        assertIs<LineOutcome.Added>(outcomes[3])
        assertEquals(LineOutcome.Returned, outcomes[4])
    }

    @Test
    fun addedOn_countsTheDayItWasAddedAndLeavesOutWhatIsNotMine() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        now = instant("2026-01-12T09:00")
        download("1", line(YOGHURT), line(MILK), line(BREAD))
        service.markNotMine(lineId("1", 1))
        advanceUntilIdle()

        val food = service.observe().first()
        fun addedOn(day: Int) =
            food.addedOn(LocalDate(2026, 1, day), TimeZone.currentSystemDefault()).map {
                it.snapshot.name.fallback
            }
        assertEquals(listOf("Yoghurt"), addedOn(12))
        assertEquals(emptyList(), addedOn(10))
    }

    @Test
    fun chosenFood_isAddedForAllUnmatchedLinesFromTheirOwnDaysAndForLaterReceipts() = runFoodTest {
        download("1", line(BREAD), date = "2026-01-09T17:00:00")
        download("2", line(BREAD, amount = 2.0), line(MILK))

        match("1", rolls)

        assertEquals(
            listOf(instant("2026-01-09T17:00") to 500.0, instant("2026-01-10T17:00") to 1000.0),
            batches().map { it.addedAt to it.weightLeft.grams },
        )
        assertEquals(LineOutcome.NoFood, outcomes("2").last())

        databases.requests.clear()
        download("3", line(BREAD))
        assertEquals(3, batches().count { it.name == "Rolls" })
        assertEquals(emptyList(), databases.requests)
    }

    @Test
    fun matchMadeTwice_addsTheFoodOnce() = runFoodTest {
        download("1", line(BREAD))

        service.match(lineId("1", 0), rolls)
        service.match(lineId("1", 0), rolls)
        advanceUntilIdle()

        assertEquals(1, batches().size)
    }

    @Test
    fun enteredPackSize_isUsedForThisAndLaterReceipts() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = null)
        download("1", line(YOGHURT, amount = 2.0))
        val found = assertIs<LineOutcome.NoPackSize>(outcomes("1").single()).found

        match("1", found.copy(pieceQuantity = grams(400.0).absoluteQuantity))
        download("2", line(YOGHURT))

        assertEquals(listOf(800.0, 400.0), batches().map { it.weightLeft.grams })
    }

    @Test
    fun enteredPackSize_givesWayToAnOwnProductWithTheBarcode() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = null)
        download("1", line(YOGHURT))
        val found = assertIs<LineOutcome.NoPackSize>(outcomes("1").single()).found
        match("1", found.copy(pieceQuantity = grams(400.0).absoluteQuantity))

        val _ = databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g")
        download("2", line(YOGHURT))

        assertEquals(mapOf("Yoghurt" to 400.0, "Own yoghurt" to 350.0), stash())
    }

    @Test
    fun enteredPackSizeOfAnOwnProduct_isUsedForLaterReceipts() = runFoodTest {
        val _ = databases.addOwn(MILK, "Own milk", pack = null)
        download("1", line(MILK))
        val found = assertIs<LineOutcome.NoPackSize>(outcomes("1").single()).found

        match("1", found.copy(pieceQuantity = grams(400.0).absoluteQuantity))
        download("2", line(MILK, amount = 2.0))

        assertEquals(listOf(400.0, 800.0), batches().map { it.weightLeft.grams })
    }

    @Test
    fun matchedWeighedGoods_useTheWeightOnTheReceipt() = runFoodTest {
        download("1", line("2400000000001", amount = 0.62, unit = "KG"))

        match("1", rolls)

        assertEquals(mapOf("Rolls" to 620.0), stash())
    }

    @Test
    fun notFood_isRememberedAndCanBeChangedForLaterReceipts() = runFoodTest {
        download("1", line(BREAD))
        match("1", ProductMatch.NotFood)
        download("2", line(BREAD))
        assertEquals(
            listOf<LineOutcome>(LineOutcome.NotFood, LineOutcome.NotFood),
            outcomes("1") + outcomes("2"),
        )

        match("1", rolls)
        assertEquals(emptyMap(), stash())
        download("3", line(BREAD))
        assertEquals(mapOf("Rolls" to 500.0), stash())
    }

    @Test
    fun changedMatch_leavesAddedFoodAndIsUsedByLaterReceipts() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))

        match("1", rolls)
        assertEquals(mapOf("Yoghurt" to 400.0), stash())

        download("2", line(YOGHURT))
        assertEquals(mapOf("Yoghurt" to 400.0, "Rolls" to 500.0), stash())
    }

    @Test
    fun productMatchedMeanwhile_isUsedInsteadOfWhatTheLookupFound() = runFoodTest {
        publicProduct(BREAD, "Public bread", pack = "300 g")
        answer = {
            val matched =
                ProductMatchedEvent(
                    ShopProduct.Public(Barcode(BREAD)),
                    rolls,
                    lineId("1", 0),
                    now,
                )
            eventStore.publishAll(mapOf("ShopReceiptFood" to listOf(matched)))
            productOf(it)
        }

        download("1", line(BREAD))

        assertEquals(mapOf("Rolls" to 500.0), stash())
    }

    @Test
    fun ownProduct_replacesAMatchOfTheBarcodeButNotOneOfTheUser() = runFoodTest {
        publicProduct(MILK, "Public milk", pack = "1000 g")
        download("1", line(MILK), line(BREAD))
        service.match(lineId("1", 1), rolls)
        advanceUntilIdle()

        val _ = databases.addOwn(MILK, "Own milk", pack = "900 g")
        val _ = databases.addOwn(BREAD, "Own bread", pack = "300 g")
        download("2", line(MILK), line(BREAD))

        assertEquals(
            listOf("Public milk", "Rolls", "Own milk", "Rolls"),
            batches().map { it.name },
        )
    }

    @Test
    fun unmatchedLine_isAddedOnceAnOwnProductHasItsBarcode() = runFoodTest {
        download("1", line(BREAD))
        val _ = databases.addOwn(BREAD, "Own bread", pack = "300 g")

        addFood()

        assertEquals(mapOf("Own bread" to 300.0), stash())
        // Open Food Facts is asked only once for a line.
        assertEquals(listOf(BREAD), databases.requests)
    }

    @Test
    fun matchedOwnProduct_isUsedAsItIsNow_andAskedForAgainWhenItWasDeleted() = runFoodTest {
        val own = databases.addOwn(MILK, "Own milk", pack = "900 g")
        download("1", line("1234567"))
        match("1", checkNotNull(databases.finder.findOwn(own)))

        databases.correctOwn(MILK, pack = "750 g")
        advanceUntilIdle()
        download("2", line("1234567"))
        assertEquals(750.0, assertIs<LineOutcome.Added>(outcomes("2").single()).food.grams)

        databases.deleteOwn(MILK)
        download("3", line("1234567"))
        assertEquals(listOf<LineOutcome>(LineOutcome.NoPublicBarcode), outcomes("3"))
    }

    @Test
    fun matchedOwnProduct_keepsTheEnteredSizeOfAPiece() = runFoodTest {
        val own = databases.addOwn(MILK, "Own milk", pack = null)
        download("1", line("1234567", amount = 2.0))

        match(
            "1",
            checkNotNull(databases.finder.findOwn(own)).copy(pieceQuantity = rolls.pieceQuantity),
        )

        assertEquals(mapOf("Own milk" to 1000.0), stash())
    }

    @Test
    fun matchedProduct_isKnownByTheNumberOfTheShop() = runFoodTest {
        download("1", line("1234567"))
        match("1", rolls)

        val known = service.observe().first().lines.values.single()
        assertEquals(ShopProduct.Numbered(Shop.Biedronka, "1234567"), known.product)
    }

    @Test
    fun linesWithoutABarcode_areToldApartByTheNumberOfTheShopOrTheirName() = runFoodTest {
        download("1", line("1234567", name = "A"), line("", name = "B"))
        match("1", rolls)
        download(
            "2",
            line("1234567", name = "B"),
            line("", name = "1234567"),
            line("", name = "B"),
        )
        assertEquals(
            listOf(true, false, false),
            outcomes("2").map { it is LineOutcome.Added },
        )

        service.match(lineId("1", 1), rolls)
        advanceUntilIdle()
        assertEquals(
            listOf(true, false, true),
            outcomes("2").map { it is LineOutcome.Added },
        )
    }

    @Test
    fun unmatchedLines_areThoseTheUserCanSayWhatTheyAre() = runFoodTest {
        publicProduct(MILK, "Milk", pack = "900 g", kcal = null)
        publicProduct(YOGHURT, "Yoghurt", pack = null)
        storeReceipt("0", line(BREAD), connectedAt = null)
        download(
            "1",
            line(MILK),
            line(YOGHURT),
            line(BREAD),
            line("1234567"),
            line("", name = "Torba papierowa"),
            line("1234568", amount = -1.0),
        )
        assertEquals(4, service.unmatchedLines.first())

        databases.settings.allowRequests(false)
        download("2", line("5900000000009"))
        assertEquals(4, service.unmatchedLines.first())

        service.match(lineId("1", 2), rolls)
        service.match(lineId("1", 3), ProductMatch.NotFood)
        advanceUntilIdle()
        assertEquals(2, service.unmatchedLines.first())
    }

    @Test
    fun offeredReceipt_getsMatchesAndWaitsForTheUserOnlyOnceItIsChosen() = runFoodTest {
        now = instant("2026-01-12T09:00")
        storeReceipt("1", line(BREAD), line("1234567"), connectedAt = now)
        storeReceipt("2", line(BREAD), connectedAt = now)
        offer("1", "2", isCountedAsToday = true)
        download("3", line(BREAD))
        assertEquals(1, service.unmatchedLines.first())

        match("3", rolls)
        assertEquals(1, batches().size)

        choose("1", "2")
        addFood()

        assertEquals(listOf(instant("2026-01-10T17:00"), now), batches().map { it.addedAt })
        assertEquals(1, service.unmatchedLines.first())
    }

    @Test
    fun correctedProduct_replacesTheFoodInTheStashAndIsUsedLater() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT, amount = 2.0))
        val before = batches().single()

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g"))

        val after = batches().single()
        assertEquals(before.id to before.addedAt, after.id to after.addedAt)
        assertEquals("Own yoghurt" to 700.0, after.name to after.weightLeft.grams)
        val food = assertIs<LineOutcome.Added>(outcomes("1").single()).food
        assertEquals("Own yoghurt" to 700.0, food.snapshot.name.fallback to food.grams)

        download("2", line(YOGHURT))
        assertEquals(listOf(700.0, 350.0), batches().map { it.weightLeft.grams })
    }

    @Test
    fun correctedProduct_replacesAnEnteredPackSizeToo() = runFoodTest {
        download("1", line(YOGHURT))
        match("1", rolls)

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g"))

        assertEquals(mapOf("Own yoghurt" to 350.0), stash())
    }

    @Test
    fun correctedProduct_keepsAnAmountTheUserCorrected() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT, amount = 2.0))
        eating.stashService.correctAmount(
            batches().single().id,
            amountLeft = grams(200.0),
            reason = StashCorrectionReason.WrongCount,
        )

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = "400 g"))

        assertEquals(mapOf("Own yoghurt" to 200.0), stash())
    }

    @Test
    fun correctedProduct_leavesFoodThatIsPartlyLogged() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        logInGrams(100.0)

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g"))
        assertEquals(mapOf("Yoghurt" to 300.0), stash())

        download("2", line(YOGHURT))
        assertEquals(mapOf("Yoghurt" to 300.0, "Own yoghurt" to 350.0), stash())
    }

    @Test
    fun correctedProductWithoutCalories_leavesTheFoodInTheStash() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g", kcal = null))

        assertEquals(mapOf("Yoghurt" to 400.0), stash())
    }

    @Test
    fun correctedProduct_ofAnUnmatchedLine_addsIt() = runFoodTest {
        publicProduct(MILK, "Milk", pack = "900 g", kcal = null)
        download("1", line(MILK))

        correct("1", databases.addOwn(MILK, "Own milk", pack = "900 g"))

        assertEquals(mapOf("Own milk" to 900.0), stash())
    }

    @Test
    fun correctingFoodThatWasTakenBack_doesNotBringBackWhatWasGone() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        logInGrams(100.0)
        service.markNotMine(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = "400 g"))

        assertEquals(
            "Own yoghurt" to 300.0,
            batches().last().let { it.name to it.weightLeft.grams },
        )
    }

    @Test
    fun takingBack_usesWhatTheProductIsMatchedToNow() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        logInGrams(100.0)
        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()
        // Starts as not mine.
        download("2", line(YOGHURT, amount = 2.0))

        match("1", rolls)
        service.takeBack(lineId("1", 0))
        service.takeBack(lineId("2", 0))
        advanceUntilIdle()

        assertEquals(
            listOf("Rolls" to 300.0, "Rolls" to 1000.0),
            batches().map { it.name to it.weightLeft.grams }.sortedBy { it.second },
        )
    }

    @Test
    fun takingBackAnUntouchedLine_addsWhatANewLineGets() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        match("1", rolls)

        service.markNotMine(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(mapOf("Rolls" to 500.0), stash())
    }

    @Test
    fun correctingAnUntouchedLineThatWasTakenBack_usesTheNewPackSize() = runFoodTest {
        download("1", line(YOGHURT))
        match("1", rolls)
        service.markNotMine(lineId("1", 0))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g"))

        assertEquals(mapOf("Own yoghurt" to 350.0), stash())
    }

    @Test
    fun correctingTwice_usesTheLastPackSize() = runFoodTest {
        download("1", line(YOGHURT))
        match("1", rolls)

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g"))
        correct("1", databases.addOwn(YOGHURT, "Own skyr", pack = "450 g"))

        assertEquals(mapOf("Own skyr" to 450.0), stash())
    }

    @Test
    fun takingBackTwice_doesNotBringBackWhatWasEaten() = runFoodTest {
        download("1", line(BREAD))
        match("1", rolls)
        logInGrams(100.0)

        repeat(2) {
            service.markNotMine(lineId("1", 0))
            service.takeBack(lineId("1", 0))
        }
        advanceUntilIdle()

        assertEquals(mapOf("Rolls" to 400.0), stash())
    }

    @Test
    fun deletedOwnProduct_isNoMatchForTheLineThatWaitedForItsSize() = runFoodTest {
        publicProduct(MILK, "Milk", pack = "900 g")
        val _ = databases.addOwn(MILK, "Own milk", pack = null)
        val _ = databases.addOwn("1234567", "Own rolls", pack = null)
        download("1", line(MILK), line("1234567"))
        service.match(lineId("1", 1), checkNotNull(databases.finder.findOwn(Barcode("1234567"))))
        advanceUntilIdle()
        val found = outcomes("1").map { assertIs<LineOutcome.NoPackSize>(it).found }
        databases.deleteOwn(MILK)
        databases.deleteOwn("1234567")

        found.forEachIndexed { number, food ->
            service.match(
                lineId("1", number),
                food.copy(pieceQuantity = grams(400.0).absoluteQuantity),
            )
        }
        advanceUntilIdle()

        assertEquals(mapOf("Milk" to 900.0), stash())
        assertEquals(LineOutcome.NoPublicBarcode, outcomes("1").last())
    }

    @Test
    fun takingBack_afterAnotherLineWasCorrected_addsTheOwnProduct() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        download("2", line(YOGHURT))
        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()

        correct("2", databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g"))
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(
            List(2) { "Own yoghurt" to 350.0 },
            batches().map { it.name to it.weightLeft.grams },
        )
    }

    @Test
    fun takingBackAProductThatIsNotFoodNow_addsTheFoodItWas() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()

        match("1", ProductMatch.NotFood)
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(mapOf("Yoghurt" to 400.0), stash())
    }

    @Test
    fun killedRightAfterAMatchOrACorrection_neitherIsHalfDone() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(BREAD), line(YOGHURT))
        // So that the corrected food is not the last that was added.
        download("2", line(YOGHURT))

        eventStore.isKilledAfterWrite = true
        match("1", rolls)
        assertEquals(LineOutcome.NoFood, outcomes("1").first())
        reopenApp()
        addFood()
        assertEquals(500.0, stash()["Rolls"])

        val own = databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g")
        eventStore.isKilledAfterWrite = true
        service.correct(lineId("1", 1), own)
        advanceUntilIdle()
        reopenApp()
        addFood()
        assertEquals(mapOf("Own yoghurt" to 350.0, "Yoghurt" to 400.0, "Rolls" to 500.0), stash())
    }

    @Test
    fun correctedProductWithoutAPackSize_isAskedForOnLaterReceipts() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT, amount = 2.0))

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = null))

        download("2", line(YOGHURT))
        assertIs<LineOutcome.NoPackSize>(outcomes("2").single())
    }

    @Test
    fun match_isAlsoUsedForTheOtherWayToWriteTheBarcode() = runFoodTest {
        download("1", line("590000000002"))
        match("1", rolls)

        download("2", line("0590000000002"))

        assertEquals(listOf("Rolls", "Rolls"), batches().map { it.name })
    }

    @Test
    fun match_addsNothingOfReceiptsFromBeforeConnecting() = runFoodTest {
        storeReceipt("old", line("1234567"), connectedAt = null)
        download("1", line("1234567"))

        match("1", rolls)

        assertEquals(listOf("Rolls" to 500.0), batches().map { it.name to it.weightLeft.grams })
        assertEquals(listOf<LineOutcome>(LineOutcome.BoughtBeforeConnecting), outcomes("old"))
    }

    @Test
    fun match_addsEachOfTwoEqualLines() = runFoodTest {
        download("1", line(BREAD), line(BREAD))

        match("1", rolls)

        assertEquals(listOf(500.0, 500.0), batches().map { it.weightLeft.grams })
    }

    @Test
    fun matchedRecipe_isAddedAsTheWholeRecipe() = runFoodTest {
        val id = UserRecipeId()
        val soup =
            UserRecipe(
                id = id,
                name = FoodName(fallback = "Soup"),
                note = null,
                image = null,
                servings = 4.0,
                components = listOf(food("Vegetables", grams(1200.0))),
            )
        databases.userRecipeService.handle(id, UserRecipeCommand.Create(soup))
        download("1", line("1234567"))

        match("1", checkNotNull(databases.finder.findOwn(FoodSnapshotId.UserRecipe(id.value))))

        assertEquals(mapOf("Soup" to 1200.0), stash())
    }

    @Test
    fun correctedProduct_ofFoodThatIsGone_changesNothing() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        download("1", line(YOGHURT))
        val before = outcomes("1")
        eating.stashService.correctAmount(
            batches().single().id,
            amountLeft = grams(0.0),
            reason = StashCorrectionReason.WrongCount,
        )

        correct("1", databases.addOwn(YOGHURT, "Own yoghurt", pack = "350 g"))

        assertEquals(emptyMap(), stash())
        assertEquals(before, outcomes("1"))
    }

    @Test
    fun ownProductThatWaitsForItsSize_isStoredOnce() = runFoodTest {
        val _ = databases.addOwn(MILK, "Own milk", pack = null)
        download("1", line(MILK))
        val written = eventStore.writes.flatten().size

        addFood()

        assertEquals(written, eventStore.writes.flatten().size)
    }

    @Test
    fun ownProductDeletedDuringALookup_isNotAdded() = runFoodTest {
        publicProduct(MILK, "Milk", pack = "900 g")
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        val _ = databases.addOwn(MILK, "Own milk", pack = "750 g")
        answer = {
            if (it == YOGHURT) databases.deleteOwn(MILK)
            productOf(it)
        }

        download("1", line(MILK), line(YOGHURT))
        assertEquals(mapOf("Yoghurt" to 400.0), stash())

        addFood()
        assertEquals(mapOf("Yoghurt" to 400.0, "Milk" to 900.0), stash())
    }

    @Test
    fun notMineThatMissedTheStash_isBroughtThereWithoutARestart() = runFoodTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = "900 g")
        download("1", line(YOGHURT))
        download("2", line(MILK))
        eventStore.isKilledAfterWrite = true
        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()
        assertEquals(mapOf("Yoghurt" to 400.0, "Milk" to 900.0), stash())

        addFood()

        assertEquals(mapOf("Milk" to 900.0), stash())
    }

    @Test
    fun matchedLine_canBeMarkedAsNotMineAndTakenBackAsTheSameFood() = runFoodTest {
        download("1", line(BREAD))
        match("1", rolls)
        val _ = databases.addOwn(BREAD, "Own bread", pack = "300 g")

        service.markNotMine(lineId("1", 0))
        advanceUntilIdle()
        assertEquals(emptyMap(), stash())
        service.takeBack(lineId("1", 0))
        advanceUntilIdle()

        assertEquals(mapOf("Rolls" to 500.0), stash())
    }

    @Test
    fun unmatchedLines_getASuggestionWhichAddsAndMatchesNothing() = runSuggestionTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        publicProduct(MILK, "Milk", pack = null)
        val suggestions =
            listOf(
                NameSuggestion.NotFood(isUnsure = false),
                NameSuggestion.NameOnly("Rye bread", isUnsure = false),
            )
        photoServer.suggest = { Ok(suggestions) }

        // The size of the milk is missing, but it is known what it is.
        download(
            "1",
            line("1234567", name = "Soap"),
            line(YOGHURT),
            line(MILK),
            line(BREAD),
            line("1234567", name = "Soap"),
        )

        assertEquals(listOf(listOf("Soap", "Line")), askedNames())
        assertEquals(suggestableFoods, photoServer.askedFoods)
        val (soap, bread) = suggestions
        assertEquals(listOf(soap, null, null, bread, soap), suggestions("1"))
        assertEquals(mapOf("Yoghurt" to 400.0), stash())
        assertEquals(emptyMap(), service.observe().first().matches)
    }

    @Test
    fun offeredReceipt_isSentOnlyOnceItIsChosen() = runSuggestionTest {
        photoServer.suggest = { lines -> Ok(lines.map { NameSuggestion.NotFood(false) }) }
        storeReceipt("1", line(BREAD, name = "Chosen"), connectedAt = now)
        storeReceipt("2", line("", name = "Not chosen"), connectedAt = now)
        offer("1", "2", isCountedAsToday = false)
        addFood()
        assertEquals(emptyList(), askedNames())

        choose("1", "2")
        addFood()

        assertEquals(listOf(listOf("Chosen")), askedNames())
    }

    @Test
    fun askBeforeAdding_stillCountsUnmatchedLinesAndGetsSuggestions() = runSuggestionTest {
        val suggestion = NameSuggestion.NameOnly("Rye bread", isUnsure = false)
        photoServer.suggest = { lines -> Ok(lines.map { suggestion }) }
        asksBeforeAdding = true

        download("1", line(BREAD))

        assertEquals(1, service.unmatchedLines.first())
        assertEquals(listOf<NameSuggestion?>(suggestion), suggestions("1"))
    }

    @Test
    fun suggestedLines_areNotAskedAgain_butNewProductsAre() = runSuggestionTest {
        photoServer.suggest = { lines -> Ok(lines.map { NameSuggestion.NotFood(false) }) }
        download("1", line("", name = "Soap"))

        reopenApp()
        addFood()
        match("1", ProductMatch.NotFood)
        download("2", line("", name = "Soap"), line("", name = "Rolls"))

        assertEquals(listOf(listOf("Soap"), listOf("Rolls")), askedNames())
    }

    @Test
    fun manyProducts_areAskedInGroupsTheServerAccepts_newestFirst() = runSuggestionTest {
        photoServer.suggest = { lines -> Ok(lines.map { NameSuggestion.NotFood(false) }) }
        fun lines(from: Int, to: Int) = (from..to).map { line("", name = "P$it") }.toTypedArray()
        storeReceipt("1", *lines(1, 60), date = "2026-01-08T17:00:00")

        download("2", *lines(61, 70))

        val asked = askedNames()
        assertEquals(listOf(50, 20), asked.map { it.size })
        assertEquals((61..70).map { "P$it" }, asked.first().take(10))
        assertEquals(0, suggestions("1").count { it == null })
    }

    @Test
    fun noAnswer_leavesTheLinesToTheUser_andIsAskedAgainOnlyAfterAWhile() = runSuggestionTest {
        listOf(
                PhotoServerError.ServerFailed,
                PhotoServerError.DailyLimitReached,
                PhotoServerError.Refused,
            )
            .forEach { error ->
                photoServer.askedLines.clear()
                photoServer.suggest = { Err(error) }
                download("$error", line("", name = "$error"), line("", name = "Rolls"))

                service.match(lineId("$error", 0), ProductMatch.NotFood)
                advanceUntilIdle()
                now += 14.minutes
                addFood()
                assertEquals(1, photoServer.askedLines.size, "$error")
                assertEquals(LineOutcome.NotFood, outcomes("$error").first())

                now += 1.minutes
                addFood()
                assertEquals(listOf("Rolls"), askedNames().last(), "$error")
                now += 15.minutes
            }
    }

    @Test
    fun noConnectionOrAWrongKey_isAskedAgainTheNextTime() = runSuggestionTest {
        listOf(PhotoServerError.NoConnection, PhotoServerError.WrongKey).forEach { error ->
            photoServer.suggest = { Err(error) }
            download("$error", line("", name = "$error"))

            photoServer.suggest = { Ok(listOf(NameSuggestion.NotFood(false))) }
            addFood()

            assertEquals(
                listOf<NameSuggestion?>(NameSuggestion.NotFood(false)),
                suggestions("$error"),
            )
        }
    }

    @Test
    fun withoutAPhotoServer_nothingIsSent() = runFoodTest {
        download("1", line("", name = "Soap"))

        assertEquals(emptyList(), photoServer.askedLines)
    }

    @Test
    fun whileThePhotoServerThinks_receiptsAreAddedAndMatched() = runSuggestionTest {
        publicProduct(YOGHURT, "Yoghurt", pack = "400 g")
        photoServer.gate = CompletableDeferred()
        photoServer.suggest = { lines -> Ok(lines.map { NameSuggestion.NotFood(false) }) }
        download("1", line("", name = "Rolls"))

        download("2", line(YOGHURT))
        match("1", rolls)
        assertEquals(mapOf("Yoghurt" to 400.0, "Rolls" to 500.0), stash())

        photoServer.gate.complete(Unit)
        advanceUntilIdle()
        // What the user said stays, and there is nothing to suggest any more.
        assertEquals(listOf<NameSuggestion?>(null), suggestions("1"))
        assertEquals(mapOf("Yoghurt" to 400.0, "Rolls" to 500.0), stash())
    }

    private fun askedNames() = photoServer.askedLines.map { lines -> lines.map { it.name } }

    private suspend fun suggestions(number: String): List<NameSuggestion?> {
        val stored = stored(number)
        val food = service.observe().first()
        return stored.receipt!!.lines.map { food.suggestionFor(stored, it) }
    }

    private fun runSuggestionTest(block: suspend TestScope.() -> Unit): TestResult {
        photoServerCredentials = testCredentials
        return runFoodTest(block)
    }

    /** From 1 January on, until 10 January. */
    private suspend fun TestScope.logTwoOfTenDays() {
        now = instant("2026-01-01T13:00")
        download("1", line(YOGHURT), date = "2026-01-01T12:00:00")
        val tenDays = ChosenPlan(UsePeriod.Days(10))
        eating.service.changeUsePlan(batches().single().id, tenDays, at = now)
        now = instant("2026-01-10T12:00")
        eating.service.logSettledDays(now)
    }

    private suspend fun logInGrams(amount: Double) {
        val food = batches().single().snapshot.copy(quantity = grams(amount))
        eating.stashService.takeFood(
            FoodDiaryEntry(FoodDiaryEntryId(), setOf(eating.first.id), food, now, mealId = null)
        )
    }

    private fun logged() = eating.logged().map { it.day to it.snapshot.grams.roundToInt() }

    private suspend fun correctPackInStash(pack: String) {
        databases.correctOwn(MILK, pack)
        followOwnProduct()
    }

    /** The stash follows the last change of an own product, as in the app. */
    private suspend fun followOwnProduct() {
        val event = eventStore.writes.last().single() as UserProductEvent
        StashProductSynchronizer(eating.stashService).handle(event)
    }

    private lateinit var service: ReceiptFoodService
    private lateinit var app: CoroutineScope

    private fun runFoodTest(block: suspend TestScope.() -> Unit) = runTest {
        eating.setUp()
        app = appScope()
        service = service()
        block()
        app.cancel()
        assertEquals(emptyList(), crashes)
    }

    private fun TestScope.appScope() =
        CoroutineScope(
            StandardTestDispatcher(testScheduler) +
                SupervisorJob() +
                CoroutineExceptionHandler { _, crash -> crashes += crash }
        )

    private fun service() =
        ReceiptFoodService(
            databases.finder,
            databases.settings,
            NameSuggester(
                photoServer,
                FakeCredentials(photoServerCredentials),
                ReversingCrypto,
                { suggestableFoods },
                testClock { now },
                logger,
            ),
            eating.service,
            eating.stashService,
            eventStore,
            InMemoryEventNotifier(),
            app,
            testClock { now },
            logger,
        )

    private val logger =
        Logger(
            StaticConfig(
                logWriterList =
                    listOf(
                        object : LogWriter() {
                            override fun log(
                                severity: Severity,
                                message: String,
                                tag: String,
                                throwable: Throwable?,
                            ) {
                                logged += "$message $throwable"
                            }
                        }
                    )
            )
        )

    private fun TestScope.reopenApp() {
        app.cancel()
        runCurrent()
        eating = eating.reopened()
        app = appScope()
        service = service()
    }

    private suspend fun TestScope.download(
        number: String,
        vararg lines: String,
        date: String = RECEIPT_DATE,
    ) {
        storeReceipt(number, *lines, date = date)
        addFood()
    }

    private fun TestScope.addFood() {
        service.addFood()
        advanceUntilIdle()
    }

    private suspend fun storeReceipt(
        number: String,
        vararg lines: String,
        date: String = RECEIPT_DATE,
        connectedAt: Instant? = this.connectedAt,
    ) {
        val content =
            """{"date": "$date", "total_price": 1.0,
                "items": [${lines.joinToString()}]}"""
        storeReceiptEvent(
            ReceiptDownloadedEvent(receiptId(number), content, connectedAt, asksBeforeAdding)
        )
    }

    private val rolls =
        ProductMatch.Food(
            food("Rolls", grams(1.0)).snapshot,
            servingQuantity = null,
            packageQuantity = null,
            pieceQuantity = grams(500.0).absoluteQuantity,
        )

    /** Says what the first line of the receipt is. */
    private fun TestScope.match(receipt: String, match: ProductMatch) {
        service.match(lineId(receipt, 0), match)
        advanceUntilIdle()
    }

    private fun TestScope.correct(receipt: String, id: UserProductId) {
        service.correct(lineId(receipt, 0), id)
        advanceUntilIdle()
    }

    private suspend fun stored(number: String) =
        eventStore
            .load(RECEIPTS_STREAM)
            .filterIsInstance<ReceiptEvent>()
            .toStoredReceipts()
            .single { it.id.number == number }

    private suspend fun offer(vararg numbers: String, isCountedAsToday: Boolean) =
        storeReceiptEvent(ReceiptsOfferedEvent(numbers.map(::receiptId), isCountedAsToday))

    private suspend fun choose(chosen: String, vararg notChosen: String) =
        storeReceiptEvent(
            OfferedReceiptsChosenEvent(
                listOf(receiptId(chosen)),
                notChosen.map(::receiptId),
                chosenAt = now,
            )
        )

    private fun TestScope.confirm(receipt: String, vararg isMine: Pair<Int, Boolean>) {
        service.confirm(receiptId(receipt), isMine.toMap())
        advanceUntilIdle()
    }

    private suspend fun storeReceiptEvent(event: ReceiptEvent) =
        eventStore.publishAll(mapOf(RECEIPTS_STREAM to listOf(event)))

    private fun receiptId(number: String) = ReceiptId(Shop.Biedronka, number)

    private fun line(
        barcode: String,
        amount: Double = 1.0,
        unit: String = "SZT",
        name: String = "Line",
        discount: Double = 0.0,
    ) =
        """{"name": "$name", "ean": "$barcode", "quantity": $amount, "measure_unit": "$unit",
            "total_price_without_discount": 5.0, "total_discount": $discount, "total_price": 5.0}"""

    private fun lineId(receipt: String, number: Int) = ReceiptLineId(receiptId(receipt), number)

    private suspend fun outcomes(number: String): List<LineOutcome> {
        val stored = stored(number)
        val food = service.observe().first()
        val notLookedUp = service.notLookedUp.first()
        return stored.receipt!!.lines.map { food.outcomeOf(stored, it, notLookedUp) }
    }

    private suspend fun batches(): List<Batch> = eating.stashService.observeBatches().first()

    /** The grams left of each food. */
    private suspend fun stash() = batches().associate { it.name to it.weightLeft.grams }

    private val Batch.name
        get() = snapshot.snapshot.name.fallback

    private fun publicProduct(
        barcode: String,
        name: String,
        pack: String?,
        kcal: Double? = 60.0,
        serving: String? = null,
    ) {
        products[barcode] = publicProduct(barcode, name, kcal, pack, serving)
    }

    private fun productOf(barcode: String): RemoteData<OpenFoodFactsProduct> =
        products[barcode]?.let { RemoteData.Success(it) } ?: RemoteData.NotFound

    private companion object {
        /** On the clock of the shop. */
        const val RECEIPT_DATE = "2026-01-10T17:00:00"

        const val YOGHURT = "5900000000001"
        const val MILK = "590000000002"
        const val BREAD = "5900000000003"

        val NO_CONNECTION =
            RemoteData.Error(OpenFoodFactsApiError.Unknown(IOException("offline")), null)
        val SERVER_ERROR =
            RemoteData.Error(OpenFoodFactsApiError.Unknown(Exception("HTTP 500")), null)
        val RATE_LIMITED = RemoteData.Error(OpenFoodFactsApiError.RateLimitExceeded(), null)
    }
}
