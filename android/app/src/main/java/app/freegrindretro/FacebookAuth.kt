package app.freegrindretro

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import java.security.SecureRandom
import android.util.Base64

/**
 * Facebook sign-in via a WebView loading Facebook's OAuth dialog with
 * Grindr Web's app ID and redirect URI (https://web.grindr.com/). Facebook
 * sends the result in the URL fragment of the redirect, which we intercept
 * before it loads web.grindr.com. Flow lifted from Open Grind's web client
 * (src-tauri/src/api/facebook_oauth/dialog.rs).
 *
 * Replaces the broken Custom Tab + fb{APP}grindr://authorize flow in
 * ThirdParty.kt, which Facebook rejects on Android (redirect scheme is iOS-only).
 */
class FacebookAuthActivity : android.app.Activity() {
	companion object {
		var done: ((token: String?, error: String?) -> Unit)? = null
		private const val DIALOG_URL = "https://www.facebook.com/v16.0/dialog/oauth"
		private const val APP_ID = "1273378622718674"
		private const val SCOPE = "public_profile,email"
		private const val REDIRECT_URI = "https://web.grindr.com/"
	}

	private var finished = false
	private val state: String by lazy {
		val b = ByteArray(24); SecureRandom().nextBytes(b)
		Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
	}

	@SuppressLint("SetJavaScriptEnabled")
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		title = L("Sign in with Facebook")

		val web = WebView(this)
		web.settings.javaScriptEnabled = true
		web.settings.domStorageEnabled = true
		CookieManager.getInstance().removeAllCookies(null)
		CookieManager.getInstance().setAcceptCookie(true)

		web.webViewClient = object : WebViewClient() {
			@Deprecated("Still the one called before Android 7")
			override fun shouldOverrideUrlLoading(view: WebView, url: String) = caught(Uri.parse(url))
			override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = caught(request.url)
			override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) { caught(Uri.parse(url)) }
		}
		setContentView(web)

		val url = Uri.parse(DIALOG_URL).buildUpon()
			.appendQueryParameter("client_id", APP_ID)
			.appendQueryParameter("redirect_uri", REDIRECT_URI)
			.appendQueryParameter("response_type", "token")
			.appendQueryParameter("scope", SCOPE)
			.appendQueryParameter("display", "popup")
			.appendQueryParameter("state", state)
			.build()
			.toString()
		web.loadUrl(url)
	}

	private fun caught(uri: Uri?): Boolean {
		if (uri == null) return false
		if (uri.host != "web.grindr.com" || uri.path != "/") return false

		// Facebook puts the result in the fragment (response_type=token). Query is also possible on error.
		val raw = uri.encodedFragment ?: uri.encodedQuery ?: return false
		val fields = HashMap<String, String>()
		for (kv in raw.split("&")) {
			val i = kv.indexOf('=')
			if (i > 0) fields[Uri.decode(kv.substring(0, i))] = Uri.decode(kv.substring(i + 1))
		}
		when {
			fields["error"] == "access_denied" -> finish(null, null)   // user cancelled
			fields["error"] != null -> finish(null, fields["error_description"] ?: fields["error_message"] ?: fields["error"])
			fields["access_token"] == null -> finish(null, L("Sign-in could not be verified."))
			fields["state"] != state -> finish(null, L("Sign-in could not be verified."))
			else -> finish(fields["access_token"], null)
		}
		return true
	}

	private fun finish(token: String?, error: String?) {
		if (finished) return
		finished = true
		val d = done
		done = null
		d?.invoke(token, error)
		finish()
	}

	@Deprecated("Back closes the page: cancelled")
	override fun onBackPressed() { finish(null, null) }
	override fun onDestroy() { if (!finished) { finished = true; done?.invoke(null, null); done = null }; super.onDestroy() }
}
