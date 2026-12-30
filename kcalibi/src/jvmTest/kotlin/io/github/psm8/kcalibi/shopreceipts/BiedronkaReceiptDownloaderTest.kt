package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import io.github.psm8.kcalibi.fakes.InMemoryPreferences
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlinx.coroutines.test.runTest

class BiedronkaReceiptDownloaderTest {
    private val answers = mutableMapOf<String, String>()
    private val client = biedronkaHttpClient()
    private val failures = mutableMapOf<String, Int>()
    private val shop = FakeBiedronka { request ->
        answers[request.path]?.let { Answer(200, it) } ?: Answer(failures[request.path] ?: 404)
    }

    @AfterTest
    fun tearDown() {
        client.close()
        shop.close()
    }

    @Test
    fun downloadNewest_enoughFreshOnes_leavesTheArchiveAlone() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 3, 1, 2)
        answers["/v8/transactions/?page=2"] = page(pageCount = 3, 3, 4)
        receipts(1, 2, 3, 4)

        assertEquals(listOf("1", "2", "3", "4"), downloader().downloadNewest(4).dates)
        assertEquals(
            listOf("/v8/transactions/?page=1", "/v8/transactions/?page=2") +
                listOf(1, 2, 3, 4).map { "/v8/transactions/$it/" },
            shop.requests.map { it.path },
        )
    }

    @Test
    fun downloadNewest_tooFewFreshOnes_fillsUpFromTheArchiveWithoutRepeats() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 1, 2)
        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 2, 1, 2)
        answers["/v7/transactions/archived/?page=2"] = page(pageCount = 2, 2, 3, 4)
        receipts(1, 2)
        archivedReceipts(3, 4)

        assertEquals(listOf("1", "2", "3", "4"), downloader().downloadNewest(10).dates)
    }

    @Test
    fun downloadNewest_noFreshOnes_takesTheArchive() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 0)
        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 1, 7)
        archivedReceipts(7)

        assertEquals(listOf("7"), downloader().downloadNewest(10).dates)
    }

    @Test
    fun downloadNewest_unknownList_isAnErrorNotAnEmptyAccount() = runTest {
        answers["/v8/transactions/?page=1"] = """{"receipts": [], "page_count": 1}"""

        assertEquals(
            DownloadedReceipts(
                emptyList(),
                unreadable = 0,
                notSent = 0,
                error = BiedronkaError.UnknownAnswer,
            ),
            downloader().downloadNewest(10),
        )
    }

    @Test
    fun downloadNewest_oneUnreadableReceipt_isCountedAndTheOthersKept() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 1, 2)
        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 0)
        receipts(1)
        answers["/v8/transactions/2/"] = """{"form": "new"}"""

        val downloaded = downloader().downloadNewest(10)

        assertEquals(listOf("1"), downloaded.dates)
        assertEquals(1, downloaded.unreadable)
    }

    @Test
    fun downloadNewest_receiptsNotSent_areCountedAndNotReplacedByOlderOnes() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 1, 2, 3, 4, 5)
        receipts(1, 4, 5)
        failures["/v8/transactions/3/"] = 500

        val downloaded = downloader().downloadNewest(4)

        assertEquals(listOf("1", "4"), downloaded.dates)
        assertEquals(2, downloaded.notSent)
        assertEquals(null, downloaded.error)
    }

    @Test
    fun downloadNewest_noReceiptSent_saysWhy() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 1, 2)

        val downloaded = downloader().downloadNewest(2)

        assertEquals(2, downloaded.notSent)
        assertEquals(BiedronkaError.HttpStatus(404), downloaded.error)
    }

    @Test
    fun downloadNewest_tooManyRequests_stopsWithThatErrorAndKeepsThoseBeforeIt() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 1, 2, 3)
        receipts(1, 3)
        failures["/v8/transactions/2/"] = 429

        // The archive fails too, but that is not what ended the download.
        val downloaded = downloader().downloadNewest(10)

        assertEquals(listOf("1"), downloaded.dates)
        assertEquals(BiedronkaError.HttpStatus(429), downloaded.error)
        assertEquals("/v8/transactions/2/", shop.requests.last().path)
    }

    @Test
    fun downloadNewest_blockedAtAReceipt_stops() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 1, 2)
        receipts(2)
        failures["/v8/transactions/1/"] = 403

        val downloaded = downloader().downloadNewest(2)

        assertEquals(emptyList(), downloaded.dates)
        assertEquals(BiedronkaError.BlockedByBotProtection, downloaded.error)
    }

    @Test
    fun downloadNewest_archiveFails_downloadsTheFreshOnesAndSaysSo() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 1, 2)
        receipts(1, 2)

        val downloaded = downloader().downloadNewest(10)

        assertEquals(listOf("1", "2"), downloaded.dates)
        assertEquals(BiedronkaError.HttpStatus(404), downloaded.error)
    }

    @Test
    fun downloadNewest_noPageCount_isAnUnknownAnswer() = runTest {
        answers["/v8/transactions/?page=1"] = """{"transactions": []}"""

        assertEquals(BiedronkaError.UnknownAnswer, downloader().downloadNewest(10).error)
    }

    @Test
    fun downloadNewest_pageCountTooHigh_stopsAtTheEmptyPage() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 0)
        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 99, 1)
        answers["/v7/transactions/archived/?page=2"] = page(pageCount = 99)
        archivedReceipts(1)

        val downloaded = downloader().downloadNewest(10)

        assertEquals(listOf("1"), downloaded.dates)
        assertEquals(null, downloaded.error)
    }

    @Test
    fun downloadNewest_samePageAgain_stopsThere() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 0)
        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 99, 1)
        answers["/v7/transactions/archived/?page=2"] = page(pageCount = 99, 1)
        archivedReceipts(1)

        val downloaded = downloader().downloadNewest(10)

        assertEquals(listOf("1"), downloaded.dates)
        assertEquals(null, downloaded.error)
    }

    private fun page(pageCount: Int, vararg ids: Int) =
        """{"transactions": [${ids.joinToString { """{"id": "$it", "total_price": 1.0}""" }}],
            "page_count": $pageCount}"""

    /** Receipts that have their number as date, to tell them apart. */
    private fun receipts(vararg ids: Int) = ids.forEach {
        answers["/v8/transactions/$it/"] = receipt(it)
    }

    private fun archivedReceipts(vararg ids: Int) = ids.forEach {
        answers["/v7/transactions/$it/"] = receipt(it)
    }

    private fun receipt(id: Int) = """{"date": "$id", "total_price": 0, "items": []}"""

    private val DownloadedReceipts.dates
        get() = receipts.map { it.date }

    private suspend fun downloader(): BiedronkaReceiptDownloader {
        val repository = BiedronkaConnectionRepository(InMemoryPreferences())
        repository.save(
            BiedronkaTokens("access", "refresh").encrypt(ReversingCrypto, Clock.System.now(), null)
        )
        return BiedronkaReceiptDownloader(
            BiedronkaConnectionService(
                BiedronkaApi(client, shop.address, shop.address),
                repository,
                ReversingCrypto,
                Clock.System,
                Logger,
            )
        )
    }
}
