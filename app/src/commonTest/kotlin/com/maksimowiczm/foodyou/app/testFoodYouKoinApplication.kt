package com.maksimowiczm.foodyou.app

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.maksimowiczm.foodyou.app.infrastructure.FoodYouConfig
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.event.LoggingEventNotifier
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.databasesDir
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.path
import io.github.vinceglb.filekit.resolve
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath
import org.koin.core.Koin
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.bind
import org.koin.dsl.module

fun TestScope.testFoodYouKoinApplication(config: KoinAppDeclaration? = null): KoinApplication =
    initFoodYouKoinApplication(
        appModule =
            AppModule(
                foodYouConfig = { single { FoodYouConfig("TEST") } },
                coroutineScope = { backgroundScope },
            )
    ) {
        modules(
            module {
                single { LoggingEventNotifier(get<InMemoryEventNotifier>(), get()) }
                    .bind<EventNotifier>()
            }
        )
        platformConfig.invoke(this)
        config?.invoke(this)
    }

expect val TestScope.platformConfig: KoinAppDeclaration

suspend inline fun TestScope.runKoin(vararg modules: Module, block: suspend Koin.() -> Unit) {
    // Ends with the test, because only one DataStore at a time can have the file open. The files
    // are
    // written in real time, so not on the test dispatcher.
    val dataStoreJob = SupervisorJob(backgroundScope.coroutineContext.job)
    val dataStore = module {
        single<DataStore<Preferences>> {
            PreferenceDataStoreFactory.createWithPath(
                scope = CoroutineScope(Dispatchers.IO + dataStoreJob)
            ) {
                FileKit.databasesDir.resolve("test.preferences_pb").path.toPath()
            }
        }
    }
    val koin = testFoodYouKoinApplication {
        allowOverride(true)
        modules(dataStore, *modules)
    }
    try {
        block(koin.koin)
    } finally {
        koin.close()
        // Waits for a write that is still running, which would bring the folder back.
        withContext(NonCancellable) { dataStoreJob.cancelAndJoin() }
        FileKit.databasesDir.delete(recursively = true)
    }
}
