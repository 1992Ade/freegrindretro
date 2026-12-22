package app.freegrindretro

import android.content.Context
import android.content.res.Configuration
import android.os.Build

/** The palettes of the iPhone app: dark (yellow), light (bright orange) and
 *  custom (a background and a button colour; cards, borders and text follow). */
object T {
	var light = false
		private set
	private var custom = false
	private var bg = 0; private var bgSurface = 0; private var bgSurface2 = 0; private var bgBorder = 0; private var customAccent = 0; private var customReceived = 0
	private var signature = ""

	/** Stored as "RRGGBBAA"; returned as an Android ARGB int. */
	fun customColor(which: String): Int {
		val hex = Prefs.p.getString("fg.theme.$which", "") ?: ""
		val v = if (hex.length == 8) hex.toLongOrNull(16) else null
		if (v == null) return when (which) { "background" -> 0xFF0F131A.toInt(); "received" -> 0xFF24476E.toInt(); else -> 0xFFFFCC01.toInt() }
		return (((v and 0xFF) shl 24) or (v ushr 8)).toInt()
	}

	fun setCustomColor(which: String, argb: Int?) {
		val e = Prefs.p.edit()
		if (argb == null) e.remove("fg.theme.$which")
		else e.putString("fg.theme.$which", "%06X%02X".format(argb and 0xFFFFFF, (argb ushr 24) and 0xFF))
		e.apply()
	}

	fun luma(c: Int) = (0.2126 * ((c shr 16) and 0xFF) + 0.7152 * ((c shr 8) and 0xFF) + 0.0722 * (c and 0xFF)) / 255.0

	/** toward 255 white, 0 black. */
	private fun mix(c: Int, toward: Int, amount: Double): Int {
		fun ch(v: Int) = (v + (toward - v) * amount).toInt().coerceIn(0, 255)
		return (0xFF shl 24) or (ch((c shr 16) and 0xFF) shl 16) or (ch((c shr 8) and 0xFF) shl 8) or ch(c and 0xFF)
	}

	/** The background's transparency lets black show through. */
	private fun workOutCustom() {
		val c = customColor("background")
		val a = ((c ushr 24) and 0xFF) / 255.0
		bg = mix(c, 0, 1 - a)
		light = luma(bg) > 0.55
		bgSurface = if (light) mix(bg, 255, 0.55) else mix(bg, 255, 0.05)
		bgSurface2 = if (light) mix(bg, 0, 0.06) else mix(bg, 255, 0.11)
		bgBorder = if (light) mix(bg, 0, 0.15) else mix(bg, 255, 0.18)
		customAccent = customColor("accent")
		customReceived = mix(customColor("received"), 0, 0.0)
	}

	fun mode(): String = Prefs.p.getString("fg.theme", "dark") ?: "dark"

	/** "auto" follows Android 10+; earlier versions have no dark mode setting: dark. */
	fun refresh(ctx: Context): Boolean {
		custom = mode() == "custom"
		if (custom) {
			workOutCustom()
			val s = "custom ${Prefs.p.getString("fg.theme.background", "")} ${Prefs.p.getString("fg.theme.accent", "")} ${Prefs.p.getString("fg.theme.received", "")}"
			val changed = s != signature
			signature = s
			return changed
		}
		val wanted = when (mode()) {
			"light" -> true
			"auto" -> Build.VERSION.SDK_INT >= 29 &&
				(ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_NO
			else -> false
		}
		val s = "plain $wanted"
		val changed = s != signature && signature.isNotEmpty() || signature.isEmpty() && wanted
		light = wanted
		signature = s
		return changed
	}

	private fun c(lightColor: Long, darkColor: Long) = (if (light) lightColor else darkColor).toInt()
	val background get() = if (custom) bg else c(0xFFF5F7FA, 0xFF0F131A)
	val surface get() = if (custom) bgSurface else c(0xFFFFFFFF, 0xFF161D27)
	val surface2 get() = if (custom) bgSurface2 else c(0xFFE8E8EE, 0xFF1F2835)
	val border get() = if (custom) bgBorder else c(0xFFD2D2DB, 0xFF2B3646)
	val text get() = c(0xFF14161B, 0xFFF3F5F8)
	val muted get() = c(0xFF666E7C, 0xFF96A2B6)
	val accent get() = if (custom) customAccent else c(0xFFFF7400, 0xFFFFCC01)
	val accentFill get() = accent
	val accentText get() = if (custom) (if (luma(customAccent) > 0.6) 0xFF1A1A1A.toInt() else 0xFFFFFFFF.toInt()) else c(0xFFFFFFFF, 0xFF1A1A1A)
	val accentFillText get() = accentText
	/** Bubbles of the other person: deep blue (dark), pale blue (light), or chosen. */
	val received get() = if (custom) customReceived else c(0xFFDCEAFB, 0xFF24476E)
	val receivedText get() = if (custom) (if (luma(customReceived) > 0.55) 0xFF14161B.toInt() else 0xFFF3F5F8.toInt()) else c(0xFF14161B, 0xFFF3F5F8)
	val online get() = c(0xFF16A34A, 0xFF3DDC84)
	val danger get() = c(0xFFDC2626, 0xFFFF5C5C)
	val rightNow = 0xFF757DFF.toInt()
	/** Favourites: always yellow, whatever the theme. */
	val star = 0xFFFFCC01.toInt()
	val read = 0xFF54BDEB.toInt()
}
