package app.freegrindretro

import android.content.Context
import android.content.res.Configuration
import android.os.Build

/** The two palettes of the iPhone app: dark, and light with Free Grind's colours. */
object T {
	var light = false
		private set

	fun mode(): String = Prefs.p.getString("fg.theme", "dark") ?: "dark"

	/** "auto" follows Android 10+; earlier versions have no dark mode setting: dark. */
	fun refresh(ctx: Context): Boolean {
		val wanted = when (mode()) {
			"light" -> true
			"auto" -> Build.VERSION.SDK_INT >= 29 &&
				(ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_NO
			else -> false
		}
		val changed = wanted != light
		light = wanted
		return changed
	}

	private fun c(lightColor: Long, darkColor: Long) = (if (light) lightColor else darkColor).toInt()
	val background get() = c(0xFFF5F7FA, 0xFF0F131A)
	val surface get() = c(0xFFFFFFFF, 0xFF161D27)
	val surface2 get() = c(0xFFE8E8EE, 0xFF1F2835)
	val border get() = c(0xFFD2D2DB, 0xFF2B3646)
	val text get() = c(0xFF14161B, 0xFFF3F5F8)
	val muted get() = c(0xFF666E7C, 0xFF96A2B6)
	val accent get() = c(0xFF765900, 0xFFFFCC01)
	// The big buttons keep Free Grind's yellow with black text in both palettes.
	val accentFill = 0xFFFFCC01.toInt()
	val accentFillText = 0xFF1A1A1A.toInt()
	val accentText get() = c(0xFFFFFFFF, 0xFF1A1A1A)
	val online get() = c(0xFF16A34A, 0xFF3DDC84)
	val danger get() = c(0xFFDC2626, 0xFFFF5C5C)
	val rightNow = 0xFF757DFF.toInt()
	val read = 0xFF54BDEB.toInt()
}
