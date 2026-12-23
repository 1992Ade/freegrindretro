package app.freegrindretro

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Google sign-in via a WebView that reuses Open Grind's relay script
 * (shared/google-relay.js, assets/google-relay.js in this APK) and the OAuth
 * config from assets/google-authorize.json. The flow mirrors what Open Grind's
 * browser extension and Open Grind Google OAuth Android app do: open Google's
 * sign-in in a WebView with Grindr Web's client_id, create a fake
 * `window.opener` in the page so Google postMessages the token back there,
 * grab the access_token, hand it to Core.signInThirdParty("google", …).
 *
 * This replaces the previous Custom Tab flow in ThirdParty.kt, which was
 * broken on Android (Grindr's reverse-domain scheme is iOS-only; Google
 * refused the redirect, leaving the user on google.com).
 */
class GoogleAuthActivity : android.app.Activity() {
	companion object {
		var done: ((token: String?, error: String?) -> Unit)? = null
	}

	private var finished = false
	private lateinit var web: WebView
	private val requestId: String by lazy {
		// Google refuses a storagerelay request id that is not the right shape.
		val digits = 6
		val floor = Math.pow(10.0, (digits - 1).toDouble()).toLong()
		val random = SecureRandom().nextInt()
		(floor + (Math.floorMod(random.toLong(), 9 * floor))).toString()
	}

	@SuppressLint("SetJavaScriptEnabled")
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		title = L("Sign in with Google")

		web = WebView(this)
		web.settings.javaScriptEnabled = true
		web.settings.domStorageEnabled = true
		web.settings.userAgentString = web.settings.userAgentString   // keep default; Google needs a real browser UA, not a WebView-flagged one
		// A fresh cookie jar each time: the user picks the account they want.
		CookieManager.getInstance().removeAllCookies(null)
		CookieManager.getInstance().setAcceptCookie(true)

		web.addJavascriptInterface(Bridge(), "FGAndroid")

		web.webChromeClient = WebChromeClient()
		web.webViewClient = object : WebViewClient() {
			override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
				val uri = request.url ?: return false
				// The storagerelay:// redirect never gets a real page: catch it here to be safe.
				if (uri.scheme == "storagerelay") { finishWith(null, null); return true }
				return false
			}
			override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
				val u = Uri.parse(url)
				if (u.host == "accounts.google.com") injectRelay()
			}
			override fun onPageFinished(view: WebView, url: String) {
				val u = Uri.parse(url)
				if (u.host == "accounts.google.com") injectRelay()
			}
		}

		setContentView(web)

		// Build the authorize URL from assets/google-authorize.json.
		val cfg = try {
			JSONObject(assets.open("google-authorize.json").bufferedReader().use { it.readText() })
		} catch (e: Throwable) { JSONObject() }
		val endpoint = cfg.optString("endpoint", "https://accounts.google.com/o/oauth2/v2/auth")
		val redirectBase = cfg.optString("redirectUri", "storagerelay://https/web.grindr.com?id=auth")
		val params = cfg.optJSONObject("params") ?: JSONObject()
		val builder = Uri.parse(endpoint).buildUpon()
		for (k in params.keys()) builder.appendQueryParameter(k, params.optString(k))
		builder.appendQueryParameter("redirect_uri", redirectBase + requestId)
		web.loadUrl(builder.toString())
	}

	/** Reads assets/google-relay.js and the thin wrapper that hands the result to FGAndroid.deliverGoogleOAuth. */
	private var relayInjected = false
	private fun injectRelay() {
		// Run on every accounts.google.com navigation: Google's pages are SPA-ish and may reload.
		val relay = try {
			assets.open("google-relay.js").bufferedReader().use { it.readText() }
		} catch (e: Throwable) { return }
		val wrapper = """
			(function(){
				if (window.__fgGoogleDeliveryInstalled) return;
				window.__fgGoogleDeliveryInstalled = true;
				try {
					window.__grindrGoogleRelay.standIn(function(result){
						try {
							window.FGAndroid.deliverGoogleOAuth(JSON.stringify(result));
						} catch (e) {}
					});
				} catch (e) {}
			})();
		""".trimIndent()
		web.evaluateJavascript(relay + "\n" + wrapper, null)
		relayInjected = true
	}

	inner class Bridge {
		@JavascriptInterface
		fun deliverGoogleOAuth(resultJson: String) {
			val r = try { JSONObject(resultJson) } catch (e: Throwable) { JSONObject() }
			val token = r.optString("token").takeIf { it.isNotEmpty() }
			val error = r.optString("error").takeIf { it.isNotEmpty() }
			runOnUiThread { finishWith(token, error) }
		}
	}

	private fun finishWith(token: String?, error: String?) {
		if (finished) return
		finished = true
		val d = done
		done = null
		d?.invoke(token, error)
		finish()
	}

	@Deprecated("Back closes the page: cancelled")
	override fun onBackPressed() { finishWith(null, null) }
	override fun onDestroy() {
		if (!finished) { finished = true; done?.invoke(null, null); done = null }
		try { web.destroy() } catch (e: Throwable) {}
		super.onDestroy()
	}
}
