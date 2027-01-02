package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.event.EventHandler

/** Adds the food of receipts that were downloaded or chosen. */
class AddReceiptFoodHandler(private val receiptFoodService: ReceiptFoodService) :
    EventHandler<ReceiptEvent> {
    override suspend fun handle(event: ReceiptEvent) = receiptFoodService.addFood()
}
