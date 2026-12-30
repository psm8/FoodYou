package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Result
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/** @property details where a receipt of this list is, before its id. */
private enum class ReceiptList(val address: String, val details: String) {
    Fresh("v8/transactions/", "v8/transactions/"),

    /** Only version 7 is known to have this list and its receipts. */
    Archived("v7/transactions/archived/", "v7/transactions/"),
}

/**
 * The statuses that can belong to one receipt, which may never come. Any other one, such as 429,
 * concerns the shop or the app, so asking for the next receipt would only make it worse.
 */
private val ERRORS_OF_ONE_RECEIPT =
    setOf(BiedronkaError.HttpStatus(404), BiedronkaError.HttpStatus(500))

/** How many receipts to start with when none is stored yet. */
private const val FIRST_RECEIPTS = 10

internal class BiedronkaReceiptDownloader(private val connection: BiedronkaConnectionService) {
    /**
     * Downloads the receipts that are newer than the oldest listed one of the [stored] ids, or the
     * newest few when none is. Starts with the oldest, so that a download that ends early leaves no
     * gap behind a newer receipt.
     *
     * @param onReceipt gets the id of each receipt and what the shop sent.
     * @return why receipts are missing, or null when none that matters is.
     */
    suspend fun downloadNew(
        stored: Set<String>,
        onReceipt: suspend (String, String) -> Unit,
    ): BiedronkaError? {
        val listed = linkedMapOf<String, ReceiptList>()
        addIds(listed, ReceiptList.Fresh, stored)?.let {
            return it
        }
        // The fresh receipts are of use without the archive.
        val archiveError = addIds(listed, ReceiptList.Archived, stored)

        val ids = listed.keys.toList()
        val oldestStored = ids.indexOfLast { it in stored }
        val new = ids.take(if (oldestStored < 0) FIRST_RECEIPTS else oldestStored) - stored
        for (id in new.asReversed()) {
            val address = listed.getValue(id).details
            when (val answer = connection.get("$address${id.encodeURLPathPart()}/")) {
                is Result.Success -> onReceipt(id, answer.data)
                is Result.Error -> {
                    if (answer.error !in ERRORS_OF_ONE_RECEIPT) return answer.error
                    // The user waits for the newest one. An older one that never comes would be
                    // reported each time, so it is only tried again.
                    if (id == ids.first()) return answer.error
                }
            }
        }
        return archiveError
    }

    /**
     * Adds the ids in [list] until there is a [stored] one, or enough to start with. Returns the
     * error that ended it early.
     */
    private suspend fun addIds(
        ids: MutableMap<String, ReceiptList>,
        list: ReceiptList,
        stored: Set<String>,
    ): BiedronkaError? {
        val idsOfList = mutableSetOf<String>()
        var page = 0
        while (
            ids.keys.none { it in stored } && (stored.isNotEmpty() || ids.size < FIRST_RECEIPTS)
        ) {
            page++
            val answer =
                when (val answer = connection.get("${list.address}?page=$page")) {
                    is Result.Error -> return answer.error
                    is Result.Success ->
                        readPage(answer.data) ?: return BiedronkaError.UnknownAnswer
                }
            val idsOfPage = answer.receipts.map { it.id.content }
            // The shop can count pages that are empty or repeat another one.
            if (!idsOfList.addAll(idsOfPage)) break
            // An id already known from the fresh receipts stays one of them.
            idsOfPage.forEach {
                val _ = ids.getOrPut(it) { list }
            }
            if (page >= answer.pageCount) break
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
