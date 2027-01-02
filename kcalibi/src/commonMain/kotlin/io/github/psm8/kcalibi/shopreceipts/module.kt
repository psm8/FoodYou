package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.event.di.eventHandlerOf
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.qualifier.named
import org.koin.dsl.onClose

private val httpClientQualifier = named("BiedronkaHttpClient")

internal fun Module.shopReceipts() {
    single(httpClientQualifier) { biedronkaHttpClient() }.onClose { it?.close() }
    factoryOf(::BiedronkaConnectionRepository)
    factoryOf(::ReceiptSettingsRepository)
    // Not a factory: its lock and the app version the shop named live in the instance.
    single {
        BiedronkaConnectionService(BiedronkaApi(get(httpClientQualifier)), get(), get(), get())
    }
    factoryOf(::BiedronkaReceiptDownloader)
    // Not a factory: the running download lives in the instance.
    single {
        BiedronkaReceiptService(
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            applicationCoroutineScope(),
            get(),
            get(),
        )
    }
    factoryOf(::BarcodeFoodFinder)
    factoryOf(::NameSuggester)
    // Not a factory: the lock and the running lookups live in the instance.
    single {
        ReceiptFoodService(
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            applicationCoroutineScope(),
            get(),
            get(),
        )
    }
    eventHandlerOf(::AddReceiptFoodHandler)
    eventHandlerOf(::TeachPhotoServerHandler)
}
