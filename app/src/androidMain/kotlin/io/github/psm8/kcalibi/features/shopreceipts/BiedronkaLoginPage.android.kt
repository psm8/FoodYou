package io.github.psm8.kcalibi.features.shopreceipts

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin

// The login page and its bot protection do not work without JavaScript.
@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun BiedronkaLoginPage(
    login: BiedronkaLogin,
    onRedirect: (String) -> Unit,
    modifier: Modifier,
) {
    val currentOnRedirect by rememberUpdatedState(onRedirect)
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                // Pages that measure the window get a height of zero otherwise.
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                settings.javaScriptEnabled = true
                // Off by default, but the bot protection needs it.
                settings.domStorageEnabled = true
                webViewClient = RedirectCatcher { currentOnRedirect(it) }
                loadUrl(login.pageAddress)
            }
        },
        modifier = modifier,
        onRelease = {
            it.destroy()
            // The page would stay logged in, and that is not encrypted.
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
        },
    )
}

private class RedirectCatcher(private val onRedirect: (String) -> Unit) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        catch(request)

    /** Android does not ask the method above about every redirect that follows a sent form. */
    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        val _ = catch(request)
    }

    private fun catch(request: WebResourceRequest): Boolean {
        val address = request.url.toString()
        val isRedirect = BiedronkaLogin.isRedirect(address)
        if (isRedirect) onRedirect(address)
        return isRedirect
    }
}
