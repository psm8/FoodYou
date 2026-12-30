package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Ends the search when the shop keeps repeating the same receipts. */
private const val MAX_PAGES = 20

/** @property unreadable how many receipts came in a form the app does not know. */
data class DownloadedReceipts(val receipts: List<Receipt>, val unreadable: Int)

class BiedronkaReceiptDownloader(private val connection: BiedronkaConnectionService) {
    suspend fun downloadNewest(count: Int): Result<DownloadedReceipts, BiedronkaError> {
        val ids =
            when (val ids = newestIds(count)) {
                is Result.Error -> return ids
                is Result.Success -> ids.data
            }
        val receipts = ids.map { id ->
            when (val answer = connection.get("transactions/${id.encodeURLPathPart()}/")) {
                is Result.Error -> return answer
                is Result.Success -> readBiedronkaReceipt(answer.data)
            }
        }
        return Ok(DownloadedReceipts(receipts.filterNotNull(), receipts.count { it == null }))
    }

    private suspend fun newestIds(count: Int): Result<List<String>, BiedronkaError> {
        val ids = linkedSetOf<String>()
        // The first list holds only fresh purchases, and the second one only older ones.
        for (list in listOf("transactions/", "transactions/archived/")) {
            for (page in 1..MAX_PAGES) {
                if (ids.size >= count) break
                val answer =
                    when (val answer = connection.get("$list?page=$page")) {
                        is Result.Error -> return answer
                        is Result.Success -> readPage(answer.data)
                    }
                if (answer == null) return Err(BiedronkaError.UnknownAnswer)
                ids += answer.ids
                if (page >= answer.pageCount) break
            }
        }
        return Ok(ids.take(count))
    }

    private fun readPage(answer: String): Page? =
        try {
            val page = biedronkaJson.decodeFromString<PageNetwork>(answer)
            Page(
                ids = page.receipts.map { requireNotNull(it.id.contentOrNull) { "No id" } },
                pageCount = page.pageCount ?: 1,
            )
        } catch (_: IllegalArgumentException) {
            // Not logged, because the message quotes the answer.
            null
        }

    private class Page(val ids: List<String>, val pageCount: Int)
}

@Serializable
private class PageNetwork(
    @SerialName("transactions") val receipts: List<ReceiptIdNetwork>,
    @SerialName("page_count") val pageCount: Int? = null,
)

@Serializable private class ReceiptIdNetwork(val id: JsonPrimitive)
