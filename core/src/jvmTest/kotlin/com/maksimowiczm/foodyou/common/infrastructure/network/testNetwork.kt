package com.maksimowiczm.foodyou.common.infrastructure.network

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestPipeline

/** A client whose every request ends with [error], like a phone without a connection. */
fun failingHttpClient(error: Exception) =
    HttpClient().apply { requestPipeline.intercept(HttpRequestPipeline.Before) { throw error } }

object UnlimitedRate : RateLimiter {
    override suspend fun acquire() = true
}

object TestNetworkConfig : NetworkConfig {
    override val userAgent = "test"
}
