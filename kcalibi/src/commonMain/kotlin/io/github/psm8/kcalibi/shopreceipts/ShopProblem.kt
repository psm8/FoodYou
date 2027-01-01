package io.github.psm8.kcalibi.shopreceipts

/** Why receipts of a connected shop are missing, as far as the user can do something about it. */
enum class ShopProblem {
    LoginExpired,
    NoConnection,
    ShopNotWorking,
}

fun BiedronkaError.toShopProblem(): ShopProblem =
    when (this) {
        // Also the answer when the saved login cannot be decrypted.
        BiedronkaError.NotConnected,
        BiedronkaError.LoginRejected,
        BiedronkaError.LoginNotSaved -> ShopProblem.LoginExpired
        BiedronkaError.NoConnection,
        BiedronkaError.ConnectionLost -> ShopProblem.NoConnection
        BiedronkaError.BlockedByBotProtection,
        BiedronkaError.UnknownAnswer,
        BiedronkaError.NoReceipt,
        is BiedronkaError.HttpStatus -> ShopProblem.ShopNotWorking
    }
