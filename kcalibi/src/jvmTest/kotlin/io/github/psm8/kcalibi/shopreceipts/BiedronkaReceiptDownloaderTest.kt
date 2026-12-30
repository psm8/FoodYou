package io.github.psm8.kcalibi.shopreceipts

import io.github.psm8.kcalibi.fakes.InMemoryPreferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun downloadNew_firstTime_takesTheNewestTenOldestFirst() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 3, 12, 11, 10, 9, 8, 7)
        answers["/v8/transactions/?page=2"] = page(pageCount = 3, 6, 5, 4, 3, 2, 1)
        receipts(*(1..12).toList().toIntArray())

        assertEquals(null, downloadNew())

        assertEquals((3..12).map(Int::toString), downloaded.keys.toList())
        assertEquals(2 + 10, shop.requests.size)
    }

    @Test
    fun downloadNew_tooFewFreshOnes_fillsUpFromTheArchiveWithoutRepeats() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 4, 3)
        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 2, 4, 3)
        answers["/v7/transactions/archived/?page=2"] = page(pageCount = 2, 3, 2, 1)
        receipts(4, 3)
        archivedReceipts(2, 1)

        assertEquals(null, downloadNew())

        assertEquals(listOf("1", "2", "3", "4"), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_someStored_takesOnlyNewerOnesUnchanged() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 9, 5, 4, 3, 2, 1)
        receipts(5, 4, 3, 2, 1)
        answers["/v8/transactions/5/"] = """{"form":  "new", "śmietana": 1.50}"""

        assertEquals(null, downloadNew("3"))

        assertEquals(
            mapOf("4" to receipt(4), "5" to """{"form":  "new", "śmietana": 1.50}"""),
            downloaded,
        )
        assertEquals("/v8/transactions/?page=1", shop.requests.first().path)
        assertEquals(3, shop.requests.size)
    }

    @Test
    fun downloadNew_moreNewOnesThanOnOnePage_goesOnToTheStoredOne() = runTest {
        answers["/v8/transactions/?page=1"] =
            page(pageCount = 9, *(20 downTo 11).toList().toIntArray())
        answers["/v8/transactions/?page=2"] = page(pageCount = 9, 10, 9, 8)
        receipts(*(8..20).toList().toIntArray())

        assertEquals(null, downloadNew("9"))

        assertEquals((10..20).map(Int::toString), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_storedOnesAreInTheArchive_findsThemThere() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 5)
        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 9, 4, 3, 2)
        receipts(5)
        archivedReceipts(4, 3, 2)

        assertEquals(null, downloadNew("3"))

        assertEquals(listOf("4", "5"), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_shopFailsOnTheSecondPage_leavesNoGapBehindNewerOnes() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 2, 5, 4)
        failures["/v8/transactions/?page=2"] = 500
        receipts(5, 4)

        assertEquals(BiedronkaError.HttpStatus(500), downloadNew("1"))

        assertEquals(emptyMap(), downloaded)
    }

    @Test
    fun downloadNew_firstTimeAndArchiveFails_downloadsTheFreshOnesAndSaysSo() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 2, 1)
        receipts(2, 1)

        assertEquals(BiedronkaError.HttpStatus(404), downloadNew())

        assertEquals(listOf("1", "2"), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_archiveWithTheStoredOneFails_leavesNoGapBehindTheFreshOnes() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 5)
        failures["/v7/transactions/archived/?page=1"] = 500
        receipts(5)
        archivedReceipts(4)

        assertEquals(BiedronkaError.HttpStatus(500), downloadNew("3"))
        assertEquals(emptyMap(), downloaded)

        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 1, 4, 3)
        assertEquals(null, downloadNew("3"))
        assertEquals(listOf("4", "5"), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_tooManyRequests_stopsAndTheNextDownloadGoesOnThere() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 4, 3, 2, 1)
        receipts(4, 2)
        failures["/v8/transactions/3/"] = 429

        assertEquals(BiedronkaError.HttpStatus(429), downloadNew("1"))
        assertEquals(listOf("2"), downloaded.keys.toList())
        assertEquals("/v8/transactions/3/", shop.requests.last().path)

        receipts(3)
        assertEquals(null, downloadNew("1", "2"))
        assertEquals(listOf("2", "3", "4"), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_blockedAtAReceipt_stops() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 3, 2, 1)
        receipts(3)
        failures["/v8/transactions/2/"] = 403

        assertEquals(BiedronkaError.BlockedByBotProtection, downloadNew("1"))

        assertEquals(emptyMap(), downloaded)
    }

    @Test
    fun downloadNew_olderReceiptsNotSent_areSkippedAndTriedAgainNextTime() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 4, 3, 2, 1)
        receipts(4)
        failures["/v8/transactions/2/"] = 404
        failures["/v8/transactions/3/"] = 500

        assertEquals(null, downloadNew("1"))
        assertEquals(listOf("4"), downloaded.keys.toList())

        receipts(3)
        assertEquals(null, downloadNew("1", "4"))
        assertEquals(listOf("4", "3"), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_newestReceiptNotSent_saysWhy() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 3, 2, 1)
        receipts(2)
        failures["/v8/transactions/3/"] = 500

        assertEquals(BiedronkaError.HttpStatus(500), downloadNew("1"))
        assertEquals(listOf("2"), downloaded.keys.toList())
        assertEquals(BiedronkaError.HttpStatus(500), downloadNew("1", "2"))

        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 4, 3, 2, 1)
        receipts(4)
        assertEquals(null, downloadNew("1", "2"))
        assertEquals(listOf("2", "4"), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_onlyMissingOnesKnown_takesAllNewerOnes() = runTest {
        missing += "1"
        answers["/v8/transactions/?page=1"] =
            page(pageCount = 1, *(12 downTo 1).toList().toIntArray())
        receipts(*(1..12).toList().toIntArray())

        assertEquals(null, downloadNew())

        assertEquals((1..12).map(Int::toString), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_tooManyRequestsForAMissingOne_stopsAtOnce() = runTest {
        missing += "1"
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 3, 2)
        receipts(3)
        failures["/v8/transactions/1/"] = 429

        assertEquals(BiedronkaError.HttpStatus(429), downloadNew("2"))

        assertEquals("/v8/transactions/1/", shop.requests.last().path)
    }

    @Test
    fun downloadNew_receiptListedLateBetweenStoredOnes_isDownloaded() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 1, 3, 2, 1)
        receipts(2)

        assertEquals(null, downloadNew("1", "3"))

        assertEquals(listOf("2"), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_missingReceiptAndNothingListed_isStillAskedFor() = runTest {
        missing += "1"
        answers["/v8/transactions/?page=1"] = page(pageCount = 0)
        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 0)

        assertEquals(null, downloadNew())
        assertEquals(setOf("1"), missing.toSet())

        archivedReceipts(1)
        assertEquals(null, downloadNew())
        assertEquals(listOf("1"), downloaded.keys.toList())
    }

    @Test
    fun downloadNew_unknownList_isAnErrorNotAnEmptyAccount() = runTest {
        answers["/v8/transactions/?page=1"] = """{"receipts": [], "page_count": 1}"""
        assertEquals(BiedronkaError.UnknownAnswer, downloadNew())

        answers["/v8/transactions/?page=1"] = """{"transactions": []}"""
        assertEquals(BiedronkaError.UnknownAnswer, downloadNew())
    }

    @Test
    fun downloadNew_pageCountTooHigh_stopsAtAnEmptyOrRepeatedPage() = runTest {
        answers["/v8/transactions/?page=1"] = page(pageCount = 0)
        answers["/v7/transactions/archived/?page=1"] = page(pageCount = 99, 1)
        archivedReceipts(1)
        for (secondPage in listOf(page(pageCount = 99), page(pageCount = 99, 1))) {
            answers["/v7/transactions/archived/?page=2"] = secondPage

            assertEquals(null, downloadNew())
        }
        assertEquals(listOf("1"), downloaded.keys.toList())
    }

    private val downloaded = linkedMapOf<String, String>()
    private val missing = linkedSetOf<String>()

    private suspend fun downloadNew(vararg stored: String) =
        downloader()
            .downloadNew(
                stored = stored.toSet(),
                missing = missing.toSet(),
                onReceipt = { id, content ->
                    downloaded[id] = content
                    missing -= id
                },
                onMissing = { id, _ -> missing += id },
            )

    private fun page(pageCount: Int, vararg ids: Int) =
        """{"transactions": [${ids.joinToString { """{"id": "$it", "total_price": 1.0}""" }}],
            "page_count": $pageCount}"""

    private fun receipts(vararg ids: Int) = ids.forEach {
        answers["/v8/transactions/$it/"] = receipt(it)
    }

    private fun archivedReceipts(vararg ids: Int) = ids.forEach {
        answers["/v7/transactions/$it/"] = receipt(it)
    }

    private fun receipt(id: Int) = """{"id": "$id", "total_price": 0, "items": []}"""

    private suspend fun downloader(): BiedronkaReceiptDownloader {
        val repository = BiedronkaConnectionRepository(InMemoryPreferences())
        repository.connect()
        return BiedronkaReceiptDownloader(shop.connectionService(client, repository))
    }
}
