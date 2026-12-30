package io.github.psm8.kcalibi.shopreceipts

import io.ktor.http.URLBuilder
import io.ktor.http.parseQueryString
import io.ktor.http.parseUrl
import kotlin.uuid.Uuid
import okio.ByteString.Companion.encodeUtf8

internal const val BIEDRONKA_LOGIN_ADDRESS = "https://konto.biedronka.pl"
internal const val TOKEN_PATH = "/realms/loyalty/protocol/openid-connect/token"
internal const val CLIENT_ID = "cma20"
internal const val REDIRECT_ADDRESS = "app://cma20.biedronka.pl"

/**
 * One login on the shop's own page. Not a data class, because its text would show the [verifier].
 *
 * @property verifier proves to the shop that the app that exchanges the code asked for it.
 */
class BiedronkaLogin internal constructor(internal val verifier: String) {
    // Two of them, because the shop expects at least 43 characters.
    constructor() : this(Uuid.random().toHexString() + Uuid.random().toHexString())

    val pageAddress: String =
        URLBuilder("$BIEDRONKA_LOGIN_ADDRESS/realms/loyalty/protocol/openid-connect/auth")
            .apply {
                parameters.append("response_type", "code")
                parameters.append("client_id", CLIENT_ID)
                parameters.append("redirect_uri", REDIRECT_ADDRESS)
                parameters.append("code_challenge", pkceChallenge(verifier))
                parameters.append("code_challenge_method", "S256")
            }
            .buildString()

    companion object {
        /** Whether the page has finished and sends the user back to the shop's own app. */
        fun isRedirect(address: String): Boolean =
            address.startsWith(REDIRECT_ADDRESS, ignoreCase = true)
    }
}

internal fun pkceChallenge(verifier: String): String =
    verifier.encodeUtf8().sha256().base64Url().trimEnd('=')

/** Null when the shop did not let the user in. */
internal fun loginCodeOrNull(redirect: String): String? {
    val url = parseUrl(redirect) ?: return null
    // Both ported clients look in the fragment too.
    return url.parameters["code"] ?: parseQueryString(url.encodedFragment)["code"]
}
