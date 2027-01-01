package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.event.EventHandler

/** Adds the food of each receipt that was downloaded. */
class AddReceiptFoodHandler(private val receiptFoodService: ReceiptFoodService) :
    EventHandler<ReceiptDownloadedEvent> {
    override suspend fun handle(event: ReceiptDownloadedEvent) = receiptFoodService.addFood()
}
