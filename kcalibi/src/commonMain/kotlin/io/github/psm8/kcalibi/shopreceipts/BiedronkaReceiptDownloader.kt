package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** @property details where a receipt of this list is, before its id. */
private enum class ReceiptList(val address: String, val details: String) {
    Fresh("v8/transactions/", "v8/transactions/"),

    /** Only version 7 is known to have this list and its receipts. */
    Archived("v7/transactions/archived/", "v7/transactions/"),
}

/**
 * The errors that can belong to one receipt, which may never come. Any other one, such as 429,
 * concerns the shop or the app, so asking for the next receipt would only make it worse.
 */
private val ERRORS_OF_ONE_RECEIPT =
    listOf(400, 404, 410, 500).map(BiedronkaError::HttpStatus) + BiedronkaError.NoReceipt

/**
 * How many receipts to start with when none is stored yet. Older ones are never asked for, so it
 * covers a week of a big household that shares a card, without asking the shop for too much at
 * once.
 */
private const val FIRST_RECEIPTS = 20

internal class BiedronkaReceiptDownloader(private val connection: BiedronkaConnectionService) {
    /**
     * Downloads the receipts newer than the oldest listed one that is [stored] or [missing], or the
     * newest few when none is. Starts with the oldest, so that a download that ends early leaves no
     * gap behind a newer receipt. The missing ones come last, so that they hold up no new one.
     *
     * @param missing ids given to [onMissing] before.
     * @param onReceipt gets the id of each receipt and what the shop sent.
     * @param onMissing gets the id of each receipt that the shop did not send, and why. It has to
     *   be remembered, because the shop may not list it again.
     * @return the id of the newest listed receipt, which may not have arrived, or null when none is
     *   listed. An error when a list could not be read or the login or connection was lost.
     */
    suspend fun downloadNew(
        stored: Set<String>,
        missing: Set<String>,
        onReceipt: suspend (String, String) -> Unit,
        onMissing: suspend (String, BiedronkaError) -> Unit,
    ): Result<String?, BiedronkaError> {
        val known = stored + missing
        val listed = linkedMapOf<String, ReceiptList>()
        addIds(listed, ReceiptList.Fresh, known)?.let {
            return Err(it)
        }
        val archiveError = addIds(listed, ReceiptList.Archived, known)
        // Once the fresh receipts are stored, nothing asks for those between them and the known
        // ones.
        if (archiveError != null && known.isNotEmpty()) return Err(archiveError)

        val ids = listed.keys.toList()
        val oldestKnown = ids.indexOfLast { it in known }
        val new = ids.take(if (oldestKnown < 0) FIRST_RECEIPTS else oldestKnown) - known
        for (id in new.asReversed() + (missing - stored)) {
            when (val answer = download(id, listed[id])) {
                is Result.Success -> onReceipt(id, answer.data)
                is Result.Error if answer.error in ERRORS_OF_ONE_RECEIPT ->
                    onMissing(id, answer.error)
                // The user has to know about a lost login or connection, whichever receipt was
                // asked for.
                is Result.Error if answer.error.toShopProblem() != ShopProblem.ShopNotWorking ->
                    return answer
                is Result.Error -> break
            }
        }
        return archiveError?.let(::Err) ?: Ok(ids.firstOrNull())
    }

    /** @param list null when the receipt is no longer listed. It can be in the archive by now. */
    private suspend fun download(id: String, list: ReceiptList?): Result<String, BiedronkaError> {
        val answer = downloadFrom(list ?: ReceiptList.Fresh, id)
        if (list != null || answer !is Result.Error || answer.error !in ERRORS_OF_ONE_RECEIPT)
            return answer
        return downloadFrom(ReceiptList.Archived, id)
    }

    private suspend fun downloadFrom(
        list: ReceiptList,
        id: String,
    ): Result<String, BiedronkaError> {
        val answer = connection.get("${list.details}${id.encodeURLPathPart()}/")
        // Stored, it would take the place of the receipt.
        if (answer is Result.Success && !isReceipt(answer.data))
            return Err(BiedronkaError.NoReceipt)
        return answer
    }

    /** Also in a form the app does not know. A receipt has a list of lines, unlike an error. */
    private fun isReceipt(answer: String): Boolean =
        biedronkaJson.decodeOrNull<JsonObject>(answer)?.values.orEmpty().any { it is JsonArray }

    /**
     * Adds the ids in [list] until there is a [known] one, or enough to start with. Returns the
     * error that ended it early.
     */
    private suspend fun addIds(
        ids: MutableMap<String, ReceiptList>,
        list: ReceiptList,
        known: Set<String>,
    ): BiedronkaError? {
        val idsOfList = mutableSetOf<String>()
        var page = 0
        while (ids.keys.none { it in known } && (known.isNotEmpty() || ids.size < FIRST_RECEIPTS)) {
            page++
            val answer =
                when (val answer = connection.get("${list.address}?page=$page")) {
                    is Result.Error -> return answer.error
                    is Result.Success ->
                        biedronkaJson.decodeOrNull<PageNetwork>(answer.data)
                            ?: return BiedronkaError.UnknownAnswer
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
}

@Serializable
private class PageNetwork(
    @SerialName("transactions") val receipts: List<ReceiptIdNetwork>,
    @SerialName("page_count") val pageCount: Int,
)

@Serializable private class ReceiptIdNetwork(val id: JsonPrimitive)
