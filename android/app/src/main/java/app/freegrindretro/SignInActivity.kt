package app.freegrindretro

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONObject

class SignInActivity : Screen() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val column = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			gravity = Gravity.CENTER_HORIZONTAL
			setPadding(dp(24), dp(40), dp(24), dp(24))
		}
		column.addView(ImageView(this).apply {
			setImageResource(R.mipmap.ic_launcher)
			clipRounded(dp(18).toFloat(), T.surface2)
		}, LinearLayout.LayoutParams(dp(88), dp(88)))
		column.addView(label("Free Grind Retro", 24f, T.text, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(24)) })

		val email = field(L("Email"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
		val password = field(L("Password"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
		column.addView(email, wide(dp(10)))
		column.addView(password, wide(dp(16)))
		val go = button(L("Sign in")) {}
		go.setOnClickListener {
			val e = email.text.toString().trim()
			val p = password.text.toString()
			if (e.isEmpty() || p.isEmpty()) return@setOnClickListener
			go.isEnabled = false
			go.alpha = 0.5f
			Net.bg {
				val raw = try { Core.signInEmail(e, p, Geo.hash()) } catch (x: Throwable) { "" }
				val r = Json.parse(raw) as? JSONObject
				Net.ui {
					go.isEnabled = true
					go.alpha = 1f
					if (r?.optBoolean("ok") == true) { Account.remember("email", e); afterSignIn(r) } else toast(r?.optString("error").orEmpty().ifEmpty { L("Sign-in failed") })
				}
			}
		}
		column.addView(go, wide(dp(12)))
		// Google, Apple and Facebook, each on its own page inside the app.
		column.addView(button(L("Continue with Google"), false) { third("google") }, wide(dp(10)))
		column.addView(button(L("Continue with Apple"), false) { apple() }, wide(dp(10)))
		column.addView(button(L("Continue with Facebook"), false) { third("facebook") }, wide(dp(10)))
		// The account of another Free Grind Retro app (iPhone or Android), by its QR code.
		column.addView(button(L("From another Free Grind Retro app"), false) { scan() }, wide(dp(20)))
		root.addView(ScrollView(this).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, MATCH))
	}

	/** After Grindr accepted the sign-in: if the account is restricted (age check, ban…), say so
	 *  plainly, then go in anyway — the restriction is Grindr's, lifted only in the official app. */
	private fun afterSignIn(r: JSONObject?) {
		val rest = r?.optJSONObject("restriction")
		if (rest == null) { done(); return }
		val msg = when (rest.optString("kind")) {
			"age" -> L("Grindr needs this account's age verified. Open the official Grindr app once to complete it, then come back. Free Grind Retro can't do age verification.")
			"ban" -> { val until = rest.optLong("until"); if (until > 0) Lf("Grindr has suspended this account until %@.", java.text.DateFormat.getDateTimeInstance().format(java.util.Date(until))) else L("Grindr has suspended this account.") }
			"fraud" -> L("Grindr's anti-fraud check rejected this account. This is Grindr's decision; the official app may say more.")
			else -> L("Grindr reports a restriction on this account. The official app may say more.")
		}
		dialog().setTitle(L("Account restricted")).setMessage(msg).setPositiveButton(L("Continue")) { _, _ -> done() }.setCancelable(false).show()
	}

	/** Apple's page inside the app; Grindr takes its authorization code. */
	/** Apple's page inside the app; Grindr takes its authorization code. */
	private fun apple() {
		AppleSignInActivity.done = { code, error ->
			if (code == null) {
				if (!error.isNullOrEmpty()) toast(L("Sign-in failed") + " ($error)") else toast(L("Sign-in cancelled"))
			} else {
				toast(L("Opening your account…"))
				tryTokens("apple", listOf(code))
			}
		}
		startActivity(Intent(this, AppleSignInActivity::class.java))
	}

	private fun third(provider: String) {
		// Google and Facebook OAuth both go through dedicated in-app WebView
		// activities that reuse Open Grind's web client flow. The old
		// ThirdParty.kt Custom Tab path with the iOS reverse-domain scheme
		// was rejected by both Google and Facebook on Android.
		val activity: Class<*> = when (provider) {
			"google" -> GoogleAuthActivity::class.java
			"facebook" -> FacebookAuthActivity::class.java
			else -> {
				ThirdParty.start(this, provider) { tokens, error ->
					if (tokens.isNullOrEmpty()) {
						if (!error.isNullOrEmpty()) toast(L("Sign-in failed") + " ($error)") else toast(L("Sign-in cancelled"))
						return@start
					}
					toast(L("Opening your account…"))
					tryTokens(provider, tokens)
				}
				return
			}
		}
		val callback: (String?, String?) -> Unit = { token, error ->
			if (token.isNullOrEmpty()) {
				if (!error.isNullOrEmpty()) toast(L("Sign-in failed") + " ($error)") else toast(L("Sign-in cancelled"))
			} else {
				toast(L("Opening your account…"))
				tryTokens(provider, listOf(token))
			}
		}
		if (provider == "google") GoogleAuthActivity.done = callback
		else FacebookAuthActivity.done = callback
		startActivity(android.content.Intent(this, activity))
	}

	/** The first token Grindr accepts (Google: access token, then ID token). */
	private fun tryTokens(provider: String, tokens: List<String>) {
		Net.bg {
			val r = Json.parse(try { Core.signInThirdParty(provider, tokens.first(), Geo.hash()) } catch (e: Throwable) { "" }) as? JSONObject
			Net.ui {
				when {
					r?.optBoolean("ok") == true -> { Account.remember(provider, null); afterSignIn(r) }
					tokens.size > 1 -> tryTokens(provider, tokens.drop(1))
					else -> toast(r?.optString("error").orEmpty().ifEmpty { L("Sign-in failed") })
				}
			}
		}
	}

	private fun scan() {
		com.google.zxing.integration.android.IntentIntegrator(this)
			.setDesiredBarcodeFormats(com.google.zxing.integration.android.IntentIntegrator.QR_CODE)
			.setPrompt(L("Point the camera at the code shown by the other app (Me › Open on another device)."))
			.setOrientationLocked(false)
			.setBeepEnabled(false)
			.initiateScan()
	}

	@Deprecated("Activity result")
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		val result = com.google.zxing.integration.android.IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
		if (result == null) { super.onActivityResult(requestCode, resultCode, data); return }
		if (result.contents == null) return
		val (session, why) = Transfer.read(result.contents)
		if (session == null) { toast(why ?: ""); return }
		toast(L("Opening your account…"))
		Net.bg {
			val r = Json.parse(try { Core.importSession(session.toString()) } catch (e: Throwable) { "" }) as? JSONObject
			Net.ui {
				if (r?.optBoolean("ok") == true) { Transfer.applyTheme(this@SignInActivity); afterSignIn(r) } else toast(r?.optString("error").orEmpty().ifEmpty { L("Sign-in failed") })
			}
		}
	}

	private fun field(hint: String, type: Int) = EditText(this).apply {
		this.hint = hint
		inputType = type
		setSingleLine()
		setTextColor(T.text)
		setHintTextColor(T.muted)
		background = rounded(T.field, dp(12).toFloat(), dp(1), T.border)
		setPadding(dp(14), dp(12), dp(14), dp(12))
	}

	private fun wide(bottom: Int) = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = bottom }

	private fun done() {
		App.hasSession = true
		Phrases.sync()   // any sign-in (e-mail, Google, Apple, Facebook, QR): the account's phrases joined with mine
		startActivity(Intent(this, HomeActivity::class.java))
		finish()
	}
}
