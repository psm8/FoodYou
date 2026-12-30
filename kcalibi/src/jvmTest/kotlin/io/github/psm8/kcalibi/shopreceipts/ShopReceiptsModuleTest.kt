package io.github.psm8.kcalibi.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import io.github.psm8.kcalibi.assumedeating.FakeEventStore
import io.github.psm8.kcalibi.fakes.InMemoryPreferences
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import org.koin.dsl.koinApplication
import org.koin.dsl.module

class ShopReceiptsModuleTest {
    private val koin = koinApplication {
        modules(
            module {
                shopReceipts()
                single<DataStore<Preferences>> { InMemoryPreferences() }
                single<EventStore> { FakeEventStore() }
                single<EventNotifier> { InMemoryEventNotifier() }
                single<SoftwareCrypto> { ReversingCrypto }
                single<Clock> { Clock.System }
                single<Logger> { Logger }
                applicationCoroutineScope { CoroutineScope(Job()) }
            }
        )
    }
        .koin

    @AfterTest fun tearDown() = koin.close()

    @Test
    fun services_thatHoldTheLockAndTheDownload_existOnce() {
        assertSame(koin.get<BiedronkaReceiptService>(), koin.get<BiedronkaReceiptService>())
        assertSame(koin.get<BiedronkaConnectionService>(), koin.get<BiedronkaConnectionService>())
    }
}
