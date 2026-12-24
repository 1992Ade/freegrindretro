package app.freegrindretro

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONObject

/** The account passed from one Free Grind Retro app to another by QR code,
 *  in the iPhone app's format: "FGR1:" + {"s": session, "t": seconds}. */
object Transfer {
	const val MARK = "FGR1:"

	fun code(): String? {
		val r = Json.parse(try { Core.exportSession() } catch (e: Throwable) { "" }) as? JSONObject ?: return null
		val session = r.optJSONObject("session") ?: return null
		// The theme goes with the account: the device that scans takes it (same keys as the iPhone).
		val theme = JSONObject()
		for (k in THEME_KEYS) Prefs.p.getString(k, null)?.let { theme.put(k, it) }
		val acct = JSONObject().put("m", Prefs.p.getString("fg.account.method", "")).put("e", Prefs.p.getString("fg.account.email", ""))
		return MARK + JSONObject().put("s", session).put("t", System.currentTimeMillis() / 1000).put("th", theme).put("a", acct).put("p", org.json.JSONArray(Phrases.all())).toString()
	}

	val THEME_KEYS = listOf("fg.theme", "fg.theme.dark.background", "fg.theme.dark.accent", "fg.theme.dark.received",
		"fg.theme.light.background", "fg.theme.light.accent", "fg.theme.light.received")

	/** The theme and account kind of the code last read, applied once the account is open. */
	var theme: JSONObject? = null
	var account: JSONObject? = null
	var phrases: org.json.JSONArray? = null

	fun applyTheme(ctx: android.content.Context) {
		account?.let { a -> a.optString("m").takeIf { it.isNotEmpty() }?.let { Account.remember(it, a.optString("e")) } }
		account = null
		// The other device's phrases, joined with mine (Grindr keeps the account's for subscribers).
		phrases?.let { p -> val mine = Phrases.all().toMutableList(); for (i in 0 until p.length()) { val s = p.optString(i).trim(); if (s.isNotEmpty() && s !in mine) mine.add(s) }; Phrases.save(mine) }
		phrases = null
		val th = theme ?: return
		theme = null
		if (th.length() == 0) return
		val e = Prefs.p.edit()
		for (k in THEME_KEYS) { val v = th.optString(k); if (v.isNotEmpty()) e.putString(k, v) else e.remove(k) }
		e.commit()
		T.refresh(ctx)
	}

	fun bitmap(text: String, size: Int): Bitmap {
		val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 2))
		val pixels = IntArray(m.width * m.height) { if (m.get(it % m.width, it / m.width)) Color.BLACK else Color.WHITE }
		return Bitmap.createBitmap(pixels, m.width, m.height, Bitmap.Config.RGB_565)
	}

	/** null and a reason when the code is not one, or too old (3 minutes). */
	fun read(text: String?): Pair<JSONObject?, String?> {
		if (text == null || !text.startsWith(MARK)) return null to L("This is not a Free Grind Retro code.")
		val d = Json.parse(text.removePrefix(MARK)) as? JSONObject ?: return null to L("This is not a Free Grind Retro code.")
		val session = d.optJSONObject("s") ?: return null to L("This is not a Free Grind Retro code.")
		theme = d.optJSONObject("th")
		account = d.optJSONObject("a")
		phrases = d.optJSONArray("p")
		if (Math.abs(System.currentTimeMillis() / 1000.0 - d.optDouble("t", 0.0)) > 180) return null to L("This code is too old. Close it and open it again on the other device.")
		return session to null
	}
}

/** Me › Open on another device: the code, drawn again every 110 s. */
class TransferActivity : Screen() {
	private lateinit var code: ImageView
	private lateinit var note: android.widget.TextView
	private val timer = Handler(Looper.getMainLooper())
	private val redraw = object : Runnable {
		override fun run() {
			draw()
			timer.postDelayed(this, 110_000)
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		bar(L("Open on another device"))
		val column = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			gravity = Gravity.CENTER_HORIZONTAL
			setPadding(dp(24), dp(16), dp(24), dp(24))
		}
		column.addView(label(L("On the other device, open Free Grind Retro and tap “From another Free Grind Retro app” on the sign-in screen, then point its camera at this code."), 15f, T.text).justified())
		code = ImageView(this).apply { setBackgroundColor(Color.WHITE) }
		val side = resources.displayMetrics.widthPixels - dp(48)
		column.addView(code, LinearLayout.LayoutParams(side, side).apply { topMargin = dp(18); bottomMargin = dp(18) })
		note = label(L("This code opens your account without a password: show it to nobody else and don't take a screenshot."), 13f, T.muted).justified()
		column.addView(note)
		root.addView(ScrollView(this).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, MATCH))
		// No screenshots of a code that opens the account.
		window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
	}

	private fun draw() {
		Phrases.sync()   // my phrases on the account, for the device that scans
		Net.bg {
			val text = Transfer.code()
			val bmp = text?.let { Transfer.bitmap(it, 600) }
			Net.ui {
				if (bmp == null) note.text = L("Not signed in.") else code.setImageBitmap(bmp)
			}
		}
	}

	override fun onResume() {
		super.onResume()
		redraw.run()
	}

	override fun onPause() {
		super.onPause()
		timer.removeCallbacks(redraw)
		code.setImageDrawable(null)
	}
}
