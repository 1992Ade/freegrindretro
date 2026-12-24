package app.freegrindretro

import android.content.Context
import java.util.Locale

/** The iPhone app's texts (Resources/<lang>.lproj/Localizable.strings): the English text is the key. */
object Strings {
	private var table: Map<String, String> = emptyMap()
	var code = "en"
		private set

	val all = listOf("en" to "English", "fr" to "Français", "de" to "Deutsch", "es" to "Español", "it" to "Italiano",
		"pt" to "Português", "ru" to "Русский", "zh-Hans" to "简体中文")

	fun load(ctx: Context) {
		val saved = Prefs.p.getString("fg.lang", "") ?: ""
		val system = Locale.getDefault().language
		val wanted = saved.ifEmpty { if (system == "zh") "zh-Hans" else system }
		code = if (all.any { it.first == wanted }) wanted else "en"
		table = if (code == "en") emptyMap() else read(ctx, "lproj/$code.lproj/Localizable.strings")
	}

	private fun read(ctx: Context, path: String): Map<String, String> = try {
		val text = ctx.assets.open(path).bufferedReader(Charsets.UTF_8).readText()
		val line = Regex("^\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*=\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*;", RegexOption.MULTILINE)
		line.findAll(text).associate { unescape(it.groupValues[1]) to unescape(it.groupValues[2]) }
	} catch (e: Exception) {
		emptyMap()
	}

	private fun unescape(s: String) = s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\")

	fun get(en: String): String = table[en] ?: en

	private val formats = Regex("%(\\d+\\$)?(?:@|l{1,2}[du])")

	/** iOS formats (%@, %ld, %lu) made Java ones. */
	fun format(en: String, vararg args: Any?): String {
		// Not with "$1": where there is no number, old Androids (5.0) write "null" there.
		val f = get(en).replace(formats) { m -> "%" + (m.groups[1]?.value ?: "") + (if (m.value.endsWith("@")) "s" else "d") }
		return try {
			String.format(Locale.getDefault(), f, *args)
		} catch (e: Exception) {
			f
		}
	}
}

fun L(en: String): String = Strings.get(en)
fun Lf(en: String, vararg args: Any?): String = Strings.format(en, *args)
