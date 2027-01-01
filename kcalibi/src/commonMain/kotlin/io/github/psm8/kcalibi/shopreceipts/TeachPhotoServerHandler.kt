package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.load
import io.github.psm8.kcalibi.photologging.application.PhotoUpdateService
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate

/** Tells the photo server each match the user makes, so that it suggests better. */
class TeachPhotoServerHandler(
    private val eventStore: EventStore,
    private val photoUpdates: PhotoUpdateService,
) : EventHandler<ProductMatchedEvent> {
    override suspend fun handle(event: ProductMatchedEvent) {
        val (id, number) = event.line
        val receipt =
            eventStore
                .load<ReceiptDownloadedEvent>(RECEIPTS_STREAM)
                .find { it.receiptId == id }
                ?.read()
                ?.receipt ?: return
        val line = receipt.lines.find { it.number == number } ?: return
        // Without them the server would refuse the match.
        val sentLine = line.toSentLine(id.shop, receipt.date.date) ?: return
        val answer = event.match.toLineAnswer() ?: return
        photoUpdates.add(listOf(PhotoUpdate.RememberLineMatch(sentLine, answer, event.matchedAt)))
    }
}
