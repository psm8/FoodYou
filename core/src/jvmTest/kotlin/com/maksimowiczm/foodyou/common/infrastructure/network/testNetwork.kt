package com.maksimowiczm.foodyou.common.infrastructure.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestPipeline
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/** A client whose every request ends with [error], like a phone without a connection. */
fun failingHttpClient(error: Exception) =
    HttpClient().apply { requestPipeline.intercept(HttpRequestPipeline.Before) { throw error } }

/** Answers every request with this [json] without a network and adds its address to [requests]. */
fun answeringHttpClient(json: String, requests: MutableList<HttpUrl>, status: Int = 200) =
    HttpClient(OkHttp) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        engine {
            addInterceptor { chain ->
                requests += chain.request().url
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("")
                    .header("Content-Type", "application/json")
                    .body(json.toResponseBody())
                    .build()
            }
        }
    }

object UnlimitedRate : RateLimiter {
    override suspend fun acquire() = true
}

object TestNetworkConfig : NetworkConfig {
    override val userAgent = "test"
}
