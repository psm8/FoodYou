package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Result
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

private const val FRESH_RECEIPTS = "v8/transactions/"

/** Only version 7 is known to have this list. */
private const val ARCHIVED_RECEIPTS = "v7/transactions/archived/"

/**
 * @property unreadable how many receipts came in a form the app does not know.
 * @property notSent how many listed receipts the shop answered with an HTTP error.
 * @property error why receipts are missing, or null when nothing ended the download early.
 */
data class DownloadedReceipts(
    val receipts: List<Receipt>,
    val unreadable: Int,
    val notSent: Int,
    val error: BiedronkaError?,
)

class BiedronkaReceiptDownloader(private val connection: BiedronkaConnectionService) {
    /**
     * Goes on after a receipt the shop does not send, because asking again may never help. Stops at
     * any other error and returns the receipts before it.
     */
    suspend fun downloadNewest(count: Int): DownloadedReceipts {
        val ids = linkedSetOf<String>()
        var error = addIds(ids, FRESH_RECEIPTS, count) ?: addIds(ids, ARCHIVED_RECEIPTS, count)

        val receipts = mutableListOf<Receipt>()
        var unreadable = 0
        var notSent = 0
        for (id in ids.take(count)) {
            val answer = connection.get("$FRESH_RECEIPTS${id.encodeURLPathPart()}/")
            when (answer) {
                is Result.Error -> {
                    if (answer.error is BiedronkaError.HttpStatus) {
                        notSent++
                        continue
                    }
                    error = error ?: answer.error
                    break
                }
                is Result.Success -> {
                    val receipt = readBiedronkaReceipt(answer.data)
                    if (receipt == null) unreadable++ else receipts += receipt
                }
            }
        }
        return DownloadedReceipts(receipts, unreadable, notSent, error)
    }

    /** Adds the ids in [list] until there are [count]. Returns the error that ended it early. */
    private suspend fun addIds(
        ids: MutableSet<String>,
        list: String,
        count: Int,
    ): BiedronkaError? {
        var page = 0
        while (ids.size < count) {
            page++
            val answer =
                when (val answer = connection.get("$list?page=$page")) {
                    is Result.Error -> return answer.error
                    is Result.Success ->
                        readPage(answer.data) ?: return BiedronkaError.UnknownAnswer
                }
            ids += answer.receipts.map { it.id.content }
            // The shop can count pages that are empty.
            if (page >= answer.pageCount || answer.receipts.isEmpty()) break
        }
        return null
    }

    private fun readPage(answer: String): PageNetwork? =
        try {
            biedronkaJson.decodeFromString<PageNetwork>(answer)
        } catch (_: IllegalArgumentException) {
            // Not logged, because the message quotes the answer.
            null
        }
}

@Serializable
private class PageNetwork(
    @SerialName("transactions") val receipts: List<ReceiptIdNetwork>,
    @SerialName("page_count") val pageCount: Int,
)

@Serializable private class ReceiptIdNetwork(val id: JsonPrimitive)
