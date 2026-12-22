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
		column.addView(label("Free Grind Retro", 24f, T.text, true).apply { setPadding(0, dp(14), 0, dp(24)) })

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
					if (r?.optBoolean("ok") == true) done() else toast(r?.optString("error").orEmpty().ifEmpty { L("Sign-in failed") })
				}
			}
		}
		column.addView(go, wide(dp(12)))
		// The account of another Free Grind Retro app (iPhone or Android), by its QR code.
		column.addView(button(L("From another Free Grind Retro app"), false) { scan() }, wide(dp(20)))
		column.addView(label(L("Google, Facebook and Apple come in a next test version. Meanwhile, sign in with one of them in the iPhone app and open the account here with its QR code."), 13f, T.muted).apply {
			gravity = Gravity.CENTER
		}, wide(0))
		root.addView(ScrollView(this).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, MATCH))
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
				if (r?.optBoolean("ok") == true) done() else toast(r?.optString("error").orEmpty().ifEmpty { L("Sign-in failed") })
			}
		}
	}

	private fun field(hint: String, type: Int) = EditText(this).apply {
		this.hint = hint
		inputType = type
		setSingleLine()
		setTextColor(T.text)
		setHintTextColor(T.muted)
		background = rounded(T.surface2, dp(12).toFloat(), dp(1), T.border)
		setPadding(dp(14), dp(12), dp(14), dp(12))
	}

	private fun wide(bottom: Int) = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = bottom }

	private fun done() {
		App.hasSession = true
		startActivity(Intent(this, MainActivity::class.java))
		finish()
	}
}
