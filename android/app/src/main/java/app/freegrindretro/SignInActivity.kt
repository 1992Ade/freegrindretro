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
		column.addView(go, wide(dp(24)))
		column.addView(label(L("Google, Facebook, Apple and the QR code come in the next test version."), 13f, T.muted).apply {
			gravity = Gravity.CENTER
		}, wide(0))
		root.addView(ScrollView(this).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, MATCH))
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
