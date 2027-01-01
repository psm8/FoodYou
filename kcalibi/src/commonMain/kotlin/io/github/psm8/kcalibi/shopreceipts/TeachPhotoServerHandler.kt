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
        val matchedAt = event.matchedAt ?: return
        val lineId = event.line ?: return
        val receipts = eventStore.load<ReceiptDownloadedEvent>(RECEIPTS_STREAM).map { it.read() }
        val (stored, line) = receipts.findLine(lineId) ?: return
        val date = stored.receipt?.date?.date ?: return
        // Without them the server would refuse the match.
        val sentLine = line.toSentLine(stored.id.shop, date) ?: return
        val answer = event.match.toLineAnswer() ?: return
        photoUpdates.add(listOf(PhotoUpdate.RememberLineMatch(sentLine, answer, matchedAt)))
    }
}
