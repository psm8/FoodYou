package io.github.psm8.kcalibi.photologging.infrastructure

import com.maksimowiczm.foodyou.common.infrastructure.network.NetworkConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestPipeline

/** A client whose every request ends with [error], like a phone without a connection. */
internal fun failingHttpClient(error: Exception) =
    HttpClient().apply { requestPipeline.intercept(HttpRequestPipeline.Before) { throw error } }

internal object TestNetworkConfig : NetworkConfig {
    override val userAgent = "test"
}
