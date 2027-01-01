package app.freegrindretro

import android.content.Context
import android.content.res.Configuration
import android.os.Build

/** The palettes of the iPhone app: dark (yellow) and light (bright orange),
 *  each changeable (background, buttons, received messages; cards, borders and
 *  text follow). "auto" goes from one to the other with Android 10+. */
object T {
	var light = false
		private set
	private var custom = false
	private var bg = 0; private var bgSurface = 0; private var bgSurface2 = 0; private var bgBorder = 0; private var customAccent = 0; private var customReceived = 0
	private var signature = ""

	/** Stored as "RRGGBBAA", null when not set; returned as an Android ARGB int. */
	private fun stored(key: String): Int? {
		val hex = Prefs.p.getString(key, "") ?: ""
		val v = if (hex.length == 8) hex.toLongOrNull(16) else null
		return v?.let { (((it and 0xFF) shl 24) or (it ushr 8)).toInt() }
	}

	/** which: "dark.background", "light.accent"…; the palette's own colour when not changed. */
	fun customColor(which: String): Int {
		stored("fg.theme.$which")?.let { return it }
		val l = which.startsWith("light.")
		return when {
			which.endsWith("received") -> if (l) 0xFFD6E8FB.toInt() else 0xFFB3D4F5.toInt()
			which.endsWith("accent") -> if (l) 0xFFFF7400.toInt() else 0xFFFFCC01.toInt()
			else -> if (l) 0xFFF5F7FA.toInt() else 0xFF0F131A.toInt()
		}
	}

	fun isCustom(side: String) = listOf("background", "accent", "received").any { Prefs.p.contains("fg.theme.$side.$it") }

	fun setCustomColor(which: String, argb: Int?) {
		val e = Prefs.p.edit()
		if (argb == null) e.remove("fg.theme.$which")
		else e.putString("fg.theme.$which", "%06X%02X".format(argb and 0xFFFFFF, (argb ushr 24) and 0xFF))
		e.apply()
	}

	/** Conversations on a textured background (Me › Theme), on by default. */
	var chatPattern: Boolean
		get() = Prefs.p.getBoolean("fg.chat.pattern", true)
		set(v) { Prefs.p.edit().putBoolean("fg.chat.pattern", v).apply() }

	/** The background of a conversation: the background colour, with the pattern drawn in that same
	 *  colour, a little darker on a light background and a little lighter on a dark one, so that it
	 *  follows any colour chosen and stays discreet behind the bubbles. */
	fun chatBackground(ctx: Context): android.graphics.drawable.Drawable {
		val plain = android.graphics.drawable.ColorDrawable(background)
		if (!chatPattern) return plain
		val base = background
		val ink = if (luma(base) > 0.5) mix(base, 0, 0.03) else mix(base, 255, 0.027)
		val id = ctx.resources.getIdentifier("chat_pattern", "drawable", ctx.packageName)
		val tile = (if (id != 0) ctx.getDrawable(id) else null) as? android.graphics.drawable.BitmapDrawable ?: return plain
		tile.mutate()
		tile.setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
		tile.colorFilter = android.graphics.PorterDuffColorFilter(ink, android.graphics.PorterDuff.Mode.SRC_IN)
		return android.graphics.drawable.LayerDrawable(arrayOf(plain, tile))
	}

	fun luma(c: Int) = (0.2126 * ((c shr 16) and 0xFF) + 0.7152 * ((c shr 8) and 0xFF) + 0.0722 * (c and 0xFF)) / 255.0

	/** toward 255 white, 0 black. */
	private fun mix(c: Int, toward: Int, amount: Double): Int {
		fun ch(v: Int) = (v + (toward - v) * amount).toInt().coerceIn(0, 255)
		return (0xFF shl 24) or (ch((c shr 16) and 0xFF) shl 16) or (ch((c shr 8) and 0xFF) shl 8) or ch(c and 0xFF)
	}

	/** The background's transparency lets black show through. */
	private fun workOutCustom(side: String) {
		val c = customColor("$side.background")
		val a = ((c ushr 24) and 0xFF) / 255.0
		bg = mix(c, 0, 1 - a)
		light = luma(bg) > 0.55
		bgSurface = if (light) mix(bg, 255, 0.55) else mix(bg, 255, 0.05)
		bgSurface2 = if (light) mix(bg, 0, 0.06) else mix(bg, 255, 0.11)
		bgBorder = if (light) mix(bg, 0, 0.15) else mix(bg, 255, 0.18)
		customAccent = customColor("$side.accent")
		customReceived = mix(customColor("$side.received"), 0, 0.0)
	}

	fun mode(): String {
		val m = Prefs.p.getString("fg.theme", "dark") ?: "dark"
		// The former "Custom" theme becomes the dark or light palette, by its background.
		if (m == "custom") {
			val side = if ((stored("fg.theme.background")?.let { luma(it) } ?: 0.0) > 0.55) "light" else "dark"
			val e = Prefs.p.edit()
			for (k in listOf("background", "accent", "received")) {
				Prefs.p.getString("fg.theme.$k", null)?.let { e.putString("fg.theme.$side.$k", it) }
				e.remove("fg.theme.$k")
			}
			e.putString("fg.theme", side).commit()
			return side
		}
		return if (m == "light" || m == "auto") m else "dark"
	}

	/** "auto" follows Android 10+; earlier versions have no dark mode setting: dark. */
	fun refresh(ctx: Context): Boolean {
		val wanted = when (mode()) {
			"light" -> true
			"auto" -> Build.VERSION.SDK_INT >= 29 &&
				(ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_NO
			else -> false
		}
		val side = if (wanted) "light" else "dark"
		custom = isCustom(side)
		if (custom) workOutCustom(side) else light = wanted
		val s = "$side $light " + listOf("background", "accent", "received").joinToString(" ") { Prefs.p.getString("fg.theme.$side.$it", "") ?: "" }
		val changed = s != signature && signature.isNotEmpty() || signature.isEmpty() && (light || custom)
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
	/** A pale light blue in both palettes, with dark text (as on the iPhone), or the colour chosen. */
	val received get() = if (custom) customReceived else c(0xFFD6E8FB, 0xFFB3D4F5)
	val receivedText get() = if (luma(received) > 0.55) 0xFF14161B.toInt() else 0xFFF3F5F8.toInt()
	/** Behind typed text: a little darker than what is around it. */
	val field get() = mix(surface, 0, if (light) 0.05 else 0.35)
	val online get() = c(0xFF16A34A, 0xFF3DDC84)
	val danger get() = c(0xFFDC2626, 0xFFFF5C5C)
	/** A plane instead of the green dot, when offline. */
	val offline = 0xFFA6A6A6.toInt()
	val rightNow = 0xFF757DFF.toInt()
	/** Favourites: always yellow, whatever the theme. */
	val star = 0xFFFFCC01.toInt()
	val read = 0xFF54BDEB.toInt()
}
