package app.freegrindretro

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/** Google and Facebook in the phone's browser (Custom Tab), the flows the
 *  iPhone app uses: the provider's page comes back to the app's address. */
object ThirdParty {
	private const val GOOGLE_CLIENT = "1036042917246-aiep8hjgls1skgem6k3plu6q8gbmbts6"
	private const val FACEBOOK_APP = "1273378622718674"
	const val GOOGLE_SCHEME = "com.googleusercontent.apps.$GOOGLE_CLIENT"
	const val FACEBOOK_SCHEME = "fb${FACEBOOK_APP}grindr"

	private var provider = ""
	private var state = ""
	private var verifier = ""
	var done: ((List<String>?, String?) -> Unit)? = null

	private fun random(): String {
		val b = ByteArray(32); SecureRandom().nextBytes(b)
		return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
	}

	private fun form(m: Map<String, String>) = m.entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }

	fun start(act: Activity, which: String, then: (List<String>?, String?) -> Unit) {
		provider = which
		state = random()
		done = then
		val address = if (which == "google") {
			verifier = random()
			val challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
			"https://accounts.google.com/o/oauth2/v2/auth?" + form(mapOf(
				"client_id" to "$GOOGLE_CLIENT.apps.googleusercontent.com", "redirect_uri" to "$GOOGLE_SCHEME:/oauth2callback",
				"response_type" to "code", "scope" to "openid email profile", "state" to state,
				"code_challenge" to challenge, "code_challenge_method" to "S256", "include_granted_scopes" to "true", "prompt" to "select_account"))
		} else {
			"https://m.facebook.com/v17.0/dialog/oauth?" + form(mapOf(
				"client_id" to FACEBOOK_APP, "local_client_id" to "grindr", "redirect_uri" to "$FACEBOOK_SCHEME://authorize",
				"response_type" to "token", "scope" to "public_profile,email", "display" to "touch", "return_scopes" to "true", "state" to state))
		}
		try {
			CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(act, Uri.parse(address))
		} catch (e: Exception) {
			try { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) } catch (x: Exception) { finish(null, L("No browser on this phone.")) }
		}
	}

	private fun finish(tokens: List<String>?, error: String?) {
		val d = done
		done = null
		Net.ui { d?.invoke(tokens, error) }
	}

	/** The provider came back: Google gives a code to exchange, Facebook the token itself. */
	fun returned(uri: Uri) {
		val q = HashMap<String, String>()
		for (part in listOfNotNull(uri.encodedQuery, uri.encodedFragment)) for (kv in part.split("&")) {
			val i = kv.indexOf('=')
			if (i > 0) q[Uri.decode(kv.substring(0, i))] = Uri.decode(kv.substring(i + 1).replace("+", " "))
		}
		val cancelled = q["error"] == "access_denied" || q["error_reason"] == "user_denied"
		if (q["state"] != state) { finish(null, if (cancelled) "" else q["error_description"] ?: L("Sign-in could not be verified.")); return }
		if (provider == "facebook") {
			val t = q["access_token"]
			finish(if (t != null) listOf(t) else null, if (t != null) null else if (cancelled) "" else q["error_description"] ?: q["error_message"] ?: L("Sign-in could not be verified."))
			return
		}
		val code = q["code"] ?: run { finish(null, if (cancelled) "" else q["error"] ?: L("Sign-in could not be verified.")); return }
		Net.bg {
			val json = try {
				val c = URL("https://oauth2.googleapis.com/token").openConnection() as HttpURLConnection
				c.requestMethod = "POST"
				c.doOutput = true
				c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
				c.outputStream.use { it.write(form(mapOf("client_id" to "$GOOGLE_CLIENT.apps.googleusercontent.com", "code" to code, "code_verifier" to verifier,
					"grant_type" to "authorization_code", "redirect_uri" to "$GOOGLE_SCHEME:/oauth2callback")).toByteArray()) }
				val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
				JSONObject(stream.bufferedReader().readText())
			} catch (e: Exception) { JSONObject().put("error", e.message ?: "") }
			val tokens = listOf("access_token", "id_token").mapNotNull { json.optString(it).takeIf { s -> s.isNotEmpty() } }
			finish(tokens.ifEmpty { null }, if (tokens.isNotEmpty()) null else json.optString("error_description").ifEmpty { json.optString("error").ifEmpty { L("Sign-in could not be verified.") } })
		}
	}
}

/** Receives the provider's answer (the app's address) and closes at once. */
class AuthReturnActivity : Activity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		intent?.data?.let { ThirdParty.returned(it) }
		finish()
	}
}

/** Apple: Grindr Web's "Sign in with Apple" in a page inside the app, as on the iPhone
 *  (FGWebAuthViewController). The code comes back in the fragment of
 *  web.grindr.com/apple-login, which is caught before it loads. */
class AppleSignInActivity : Activity() {
	companion object {
		var done: ((String?, String?) -> Unit)? = null
	}

	private val state = run {
		val b = ByteArray(24); SecureRandom().nextBytes(b)
		Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
	}
	private var finished = false

	@android.annotation.SuppressLint("SetJavaScriptEnabled")
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val web = android.webkit.WebView(this)
		web.settings.javaScriptEnabled = true
		web.settings.domStorageEnabled = true
		android.webkit.CookieManager.getInstance().removeAllCookies(null)   // a fresh page each time, as on the iPhone
		web.webViewClient = object : android.webkit.WebViewClient() {
			@Deprecated("Still the one called before Android 7")
			override fun shouldOverrideUrlLoading(view: android.webkit.WebView, url: String) = caught(Uri.parse(url))
			override fun shouldOverrideUrlLoading(view: android.webkit.WebView, request: android.webkit.WebResourceRequest) = caught(request.url)
			override fun onPageStarted(view: android.webkit.WebView, url: String, favicon: android.graphics.Bitmap?) { caught(Uri.parse(url)) }
		}
		setContentView(web)
		title = L("Sign in with Apple")
		val address = "https://appleid.apple.com/auth/authorize?" + listOf(
			"client_id" to "com.grindrguy.grindrx.signin", "redirect_uri" to "https://web.grindr.com/apple-login",
			"response_type" to "code", "response_mode" to "fragment", "state" to state
		).joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }
		web.loadUrl(address)
	}

	private fun caught(uri: Uri): Boolean {
		if (uri.host != "web.grindr.com" || uri.path != "/apple-login") return false
		val f = HashMap<String, String>()
		for (kv in (uri.encodedFragment ?: uri.encodedQuery ?: "").split("&")) {
			val i = kv.indexOf('=')
			if (i > 0) f[Uri.decode(kv.substring(0, i))] = Uri.decode(kv.substring(i + 1))
		}
		when {
			f["error"] == "user_cancelled_authorize" -> finish(null, null)
			f["code"] != null && f["state"] == state -> finish(f["code"], null)
			else -> finish(null, L("Apple refused the sign-in."))
		}
		return true
	}

	private fun finish(code: String?, error: String?) {
		if (finished) return
		finished = true
		val d = done
		done = null
		d?.invoke(code, error)
		finish()
	}

	@Deprecated("Back closes the page: cancelled")
	override fun onBackPressed() { finish(null, null) }
	override fun onDestroy() { if (!finished) { finished = true; done?.invoke(null, null); done = null }; super.onDestroy() }
}
