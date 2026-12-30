package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.map
import io.github.psm8.kcalibi.photologging.InMemoryPreferences
import io.github.psm8.kcalibi.photologging.ReversingCrypto
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlinx.coroutines.test.runTest

class BiedronkaReceiptDownloaderTest {
    private val answers = mutableMapOf<String, String>()
    private val client = biedronkaHttpClient()
    private val shop = FakeBiedronka { request ->
        answers[request.path]?.let { Answer(200, it) } ?: Answer(404)
    }

    @AfterTest
    fun tearDown() {
        client.close()
        shop.close()
    }

    @Test
    fun downloadNewest_enoughFreshOnes_leavesTheArchiveAlone() = runTest {
        answers["/transactions/?page=1"] = page(pageCount = 3, 1, 2)
        answers["/transactions/?page=2"] = page(pageCount = 3, 3, 4)
        receipts(1, 2, 3, 4)

        assertEquals(Ok(listOf("1", "2", "3")), downloadedDates(3))
        assertEquals(
            listOf("/transactions/?page=1", "/transactions/?page=2") +
                listOf(1, 2, 3).map { "/transactions/$it/" },
            shop.requests.map { it.path },
        )
    }

    @Test
    fun downloadNewest_tooFewFreshOnes_fillsUpFromTheArchiveWithoutRepeats() = runTest {
        answers["/transactions/?page=1"] = page(pageCount = 1, 1, 2)
        answers["/transactions/archived/?page=1"] = page(pageCount = 2, 2, 3)
        answers["/transactions/archived/?page=2"] = page(pageCount = 2, 4)
        receipts(1, 2, 3, 4)

        assertEquals(Ok(listOf("1", "2", "3", "4")), downloadedDates(10))
    }

    @Test
    fun downloadNewest_noFreshOnes_takesTheArchive() = runTest {
        answers["/transactions/?page=1"] = page(pageCount = 0)
        answers["/transactions/archived/?page=1"] = page(pageCount = 1, 7)
        receipts(7)

        assertEquals(Ok(listOf("7")), downloadedDates(10))
    }

    @Test
    fun downloadNewest_unknownList_isAnErrorNotAnEmptyAccount() = runTest {
        answers["/transactions/?page=1"] = """{"receipts": []}"""

        assertEquals(Err(BiedronkaError.UnknownAnswer), downloader().downloadNewest(10))
    }

    @Test
    fun downloadNewest_oneUnreadableReceipt_isCountedAndTheOthersKept() = runTest {
        answers["/transactions/?page=1"] = page(pageCount = 1, 1, 2)
        answers["/transactions/archived/?page=1"] = page(pageCount = 0)
        receipts(1)
        answers["/transactions/2/"] = """{"form": "new"}"""

        val downloaded = (downloader().downloadNewest(10) as Result.Success).data

        assertEquals(listOf<String?>("1"), downloaded.receipts.map { it.date })
        assertEquals(1, downloaded.unreadable)
    }

    private fun page(pageCount: Int, vararg ids: Int) =
        """{"transactions": [${ids.joinToString { """{"id": "$it", "total_price": 1.0}""" }}],
            "page_count": $pageCount}"""

    /** Receipts that have their number as date, to tell them apart. */
    private fun receipts(vararg ids: Int) = ids.forEach {
        answers["/transactions/$it/"] = """{"date": "$it", "total_price": 0, "items": []}"""
    }

    private suspend fun downloadedDates(count: Int) =
        downloader().downloadNewest(count).map { downloaded -> downloaded.receipts.map { it.date } }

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
