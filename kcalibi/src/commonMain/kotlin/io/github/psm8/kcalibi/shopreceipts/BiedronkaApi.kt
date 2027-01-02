package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import io.ktor.http.userAgent
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds
import kotlinx.io.IOException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val API_ADDRESS = "https://api.prod.biedronka.cloud/api"

/** The shop names a newer one when it no longer accepts this one. */
private const val FIRST_APP_VERSION = "2.27.0"

/** The bot protection of the login address rejects clients that do not look like a browser. */
private const val BROWSER_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

/** Enough for a slow connection. A refresh cannot be cancelled, so it also has to end soon. */
private val TIMEOUT = 30.seconds

sealed interface BiedronkaError {
    data object NotConnected : BiedronkaError

    /** The user has to log in again. */
    data object LoginRejected : BiedronkaError

    /** The user has to log in again, because the shop no longer accepts the login saved before. */
    data object LoginNotSaved : BiedronkaError

    data object BlockedByBotProtection : BiedronkaError

    /** The shop was not asked. */
    data object NoConnection : BiedronkaError

    /** The shop may have been asked, but no answer arrived. */
    data object ConnectionLost : BiedronkaError

    data class HttpStatus(val code: Int) : BiedronkaError

    data object UnknownAnswer : BiedronkaError

    /** Something else came in place of one receipt, such as a page about maintenance. */
    data object NoReceipt : BiedronkaError
}

internal fun biedronkaHttpClient() = HttpClient {
    // On by default. A redirect would send the login to another address.
    followRedirects = false
    install(HttpTimeout) {
        connectTimeoutMillis = TIMEOUT.inWholeMilliseconds
        socketTimeoutMillis = TIMEOUT.inWholeMilliseconds
        requestTimeoutMillis = TIMEOUT.inWholeMilliseconds
    }
}

/**
 * The private interface of the shop's own app. Ported from home-assistant-mojabiedronka and
 * ha-lidl-app, see THIRD_PARTY_NOTICES.md. Nothing here is logged: answers hold tokens and personal
 * data.
 */
internal class BiedronkaApi(
    private val client: HttpClient,
    private val loginAddress: String = BIEDRONKA_LOGIN_ADDRESS,
    private val apiAddress: String = API_ADDRESS,
) {
    @Volatile private var appVersion = FIRST_APP_VERSION

    suspend fun exchange(
        code: String,
        login: BiedronkaLogin,
    ): Result<BiedronkaTokens, BiedronkaError> =
        requestTokens(
            mapOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "code_verifier" to login.verifier,
            ),
            oldRefreshToken = null,
        )

    /**
     * The shop no longer accepts [refreshToken] once it has sent a new one. OAuth lets it send
     * none, and then the old one stays valid (RFC 6749, section 6).
     */
    suspend fun refresh(refreshToken: String): Result<BiedronkaTokens, BiedronkaError> =
        requestTokens(
            mapOf("grant_type" to "refresh_token", "refresh_token" to refreshToken),
            oldRefreshToken = refreshToken,
        )

    /** @param path starts with the version of the interface. */
    suspend fun get(path: String, accessToken: String): Result<String, BiedronkaError> = call {
        suspend fun request() =
            client.get("$apiAddress/$path") {
                bearerAuth(accessToken)
                userAgent("Android/$appVersion")
                header(HttpHeaders.AcceptLanguage, "pl-PL")
                accept(ContentType.Application.Json)
            }

        var response = request()
        if (response.status == HttpStatusCode.UpgradeRequired) {
            response.requiredVersion()?.let {
                appVersion = it
                response = request()
            }
        }
        if (response.status.isSuccess()) Ok(response.bodyText()) else Err(response.toError())
    }

    private suspend fun requestTokens(
        fields: Map<String, String>,
        oldRefreshToken: String?,
    ): Result<BiedronkaTokens, BiedronkaError> = call {
        val response =
            client.submitForm(
                url = loginAddress + TOKEN_PATH,
                formParameters =
                    parameters {
                        append("client_id", CLIENT_ID)
                        append("redirect_uri", REDIRECT_ADDRESS)
                        fields.forEach { (name, value) -> append(name, value) }
                    },
            ) {
                userAgent(BROWSER_USER_AGENT)
            }
        when {
            response.status.isSuccess() -> parseTokens(response.bodyText(), oldRefreshToken)
            // How OAuth says that a code or a refresh token is not valid.
            response.status == HttpStatusCode.BadRequest -> Err(BiedronkaError.LoginRejected)
            else -> Err(response.toError())
        }
    }

    private fun parseTokens(
        answer: String,
        oldRefreshToken: String?,
    ): Result<BiedronkaTokens, BiedronkaError> {
        val tokens =
            biedronkaJson.decodeOrNull<TokensNetwork>(answer)
                ?: return Err(BiedronkaError.UnknownAnswer)
        val refresh =
            tokens.refresh.orEmpty().ifEmpty { oldRefreshToken }
                ?: return Err(BiedronkaError.UnknownAnswer)
        if (tokens.access.isEmpty()) return Err(BiedronkaError.UnknownAnswer)
        // No header can hold another character, and the error about it would show the token.
        if (!tokens.access.all { it in '!'..'~' }) return Err(BiedronkaError.UnknownAnswer)
        return Ok(BiedronkaTokens(tokens.access, refresh))
    }

    private suspend fun <T> call(
        block: suspend () -> Result<T, BiedronkaError>
    ): Result<T, BiedronkaError> =
        try {
            block()
        } catch (e: IOException) {
            // By name, because common code does not know the class that a phone without a network
            // throws.
            Err(
                if (e::class.simpleName == "UnknownHostException") BiedronkaError.NoConnection
                else BiedronkaError.ConnectionLost
            )
        }

    private fun HttpResponse.toError(): BiedronkaError =
        when (status) {
            HttpStatusCode.Unauthorized -> BiedronkaError.LoginRejected
            HttpStatusCode.Forbidden -> BiedronkaError.BlockedByBotProtection
            else -> BiedronkaError.HttpStatus(status.value)
        }

    /** Ignores the content type: ktor throws at a malformed one, and new tokens would be lost. */
    private suspend fun HttpResponse.bodyText(): String = bodyAsBytes().decodeToString()

    private suspend fun HttpResponse.requiredVersion(): String? =
        headers["min-supported-version-android"]?.trim()?.takeIf(VERSION::matches)
            ?: VERSION.find(bodyText())?.value

    private companion object {
        val VERSION = Regex("""\d+(\.\d+)+""")
    }
}

@Serializable
private class TokensNetwork(
    @SerialName("access_token") val access: String,
    @SerialName("refresh_token") val refresh: String? = null,
)
