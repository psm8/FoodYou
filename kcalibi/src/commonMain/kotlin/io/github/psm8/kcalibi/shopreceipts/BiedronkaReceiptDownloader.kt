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
 * The statuses that can belong to one receipt, which may never come. Any other one, such as 429,
 * concerns the shop or the app, so asking for the next receipt would only make it worse.
 */
private val ERRORS_OF_ONE_RECEIPT =
    setOf(BiedronkaError.HttpStatus(404), BiedronkaError.HttpStatus(500))

/**
 * @property unreadable how many receipts came in a form the app does not know.
 * @property notSent how many listed receipts the shop has a problem with.
 * @property error why receipts are missing, or null when at most single ones are.
 */
data class DownloadedReceipts(
    val receipts: List<Receipt>,
    val unreadable: Int,
    val notSent: Int,
    val error: BiedronkaError?,
)

class BiedronkaReceiptDownloader(private val connection: BiedronkaConnectionService) {
    /**
     * Goes on after a receipt the shop does not send. Stops at any other error and returns the
     * receipts before it.
     */
    suspend fun downloadNewest(count: Int): DownloadedReceipts {
        val ids = linkedSetOf<String>()
        var error = addIds(ids, FRESH_RECEIPTS, count) ?: addIds(ids, ARCHIVED_RECEIPTS, count)

        val receipts = mutableListOf<Receipt>()
        var unreadable = 0
        val notSent = mutableListOf<BiedronkaError>()
        for (id in ids.take(count)) {
            val answer = connection.get("$FRESH_RECEIPTS${id.encodeURLPathPart()}/")
            when (answer) {
                is Result.Error -> {
                    if (answer.error !in ERRORS_OF_ONE_RECEIPT) {
                        error = answer.error
                        break
                    }
                    notSent += answer.error
                }
                is Result.Success -> {
                    val receipt = readBiedronkaReceipt(answer.data)
                    if (receipt == null) unreadable++ else receipts += receipt
                }
            }
        }
        // Without any receipt it is the shop that fails, not single receipts.
        if (receipts.isEmpty() && unreadable == 0) error = error ?: notSent.firstOrNull()
        return DownloadedReceipts(receipts, unreadable, notSent.size, error)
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
