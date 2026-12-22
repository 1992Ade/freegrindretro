package app.freegrindretro

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import org.json.JSONArray
import org.json.JSONObject

/** The filters of the grid and of Messages, as on the iPhone (FGFiltersViewController). */
object Filters {
	/** key, title */
	val gridToggles = listOf("favorites" to "★ Favorites", "onlineOnly" to "● Online now", "rightNow" to "Right Now",
		"photoOnly" to "With photos", "faceOnly" to "Face photos", "hasAlbum" to "Has albums",
		"notRecentlyChatted" to "Haven't chatted today", "fresh" to "New faces")
	val inboxToggles = listOf("unreadOnly" to "Unread", "favoritesOnly" to "★ Favorites", "onlineNowOnly" to "● Online now",
		"rightNowOnly" to "Right Now", "readByThem" to "Read by the other person", "photoOnly" to "With photos")

	/** key, title, options (value, label) */
	val lists: List<Triple<String, String, List<Pair<Int, String>>>> = listOf(
		Triple("sexualPositions", "Position", listOf(1 to "Top", 5 to "Vers top", 3 to "Versatile", 4 to "Vers bottom", 2 to "Bottom", 6 to "Side", -1 to "Not specified")),
		Triple("tribes", "Tribes", listOf(1 to "Bear", 2 to "Clean-cut", 3 to "Daddy", 4 to "Discreet", 5 to "Geek", 6 to "Jock", 7 to "Leather", 8 to "Otter", 9 to "Poz", 10 to "Rugged", 11 to "Trans", 12 to "Twink", 13 to "Sober")),
		Triple("bodyTypes", "Body type", listOf(1 to "Toned", 2 to "Average", 3 to "Large", 4 to "Muscular", 5 to "Slim", 6 to "Stocky")),
		Triple("lookingFor", "Looking for", listOf(2 to "Chat", 3 to "Dates", 4 to "Friends", 5 to "Networking", 6 to "Relationship", 7 to "Hookups")),
		Triple("meetAt", "Meet at", listOf(1 to "My place", 2 to "Your place", 3 to "Bar", 4 to "Coffee shop", 5 to "Restaurant")),
		Triple("nsfwPics", "Accepts NSFW pics", listOf(1 to "Never", 2 to "Not at first", 3 to "Yes please")),
		Triple("relationshipStatuses", "Relationship status", listOf(1 to "Single", 2 to "Dating", 3 to "Exclusive", 4 to "Committed", 5 to "Partnered", 6 to "Engaged", 7 to "Married", 8 to "Open relationship")),
		Triple("sexualHealth", "Health practices", listOf(1 to "Condoms", 2 to "DoxyPEP", 3 to "PrEP", 4 to "HIV undetectable", 5 to "Prefer to discuss")),
	)

	/** key, title, unit */
	val ranges = listOf(Triple("ageMin", "Minimum age", ""), Triple("ageMax", "Maximum age", ""),
		Triple("heightCmMin", "Minimum height", "cm"), Triple("heightCmMax", "Maximum height", "cm"),
		Triple("weightGramsMin", "Minimum weight", "kg"), Triple("weightGramsMax", "Maximum weight", "kg"))

	private fun key(inbox: Boolean) = if (inbox) "fg.inbox.filters" else "fg.filters"
	fun get(inbox: Boolean): JSONObject = Json.parse(Prefs.p.getString(key(inbox), "")) as? JSONObject ?: JSONObject()
	fun set(inbox: Boolean, f: JSONObject) = Prefs.p.edit().putString(key(inbox), f.toString()).apply()
	fun put(inbox: Boolean, k: String, v: Any?) = set(inbox, get(inbox).apply { if (v == null) remove(k) else put(k, v) })

	fun ints(f: JSONObject, k: String): List<Int> = f.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: emptyList()

	/** Open Grind's cascade rules: booleans only when on, lists only when not
	 *  empty (comma-joined), ranges with both ends, only when they narrow. */
	fun cascadeQuery(): String {
		val f = get(false)
		val q = ArrayList<String>()
		for ((k, _) in gridToggles) if (f.optBoolean(k)) q.add("$k=true")
		for ((k, _, _) in lists) ints(f, k).takeIf { it.isNotEmpty() }?.let { q.add("$k=" + it.joinToString(",")) }
		for ((base, lo, hi) in listOf(Triple("age", 18.0, 99.0), Triple("heightCm", 121.0, 241.0), Triple("weightGrams", 40823.0, 272156.0))) {
			var mn = f.optDouble("${base}Min", 0.0).let { if (it > 0) it.coerceIn(lo, hi) else lo }
			var mx = f.optDouble("${base}Max", 0.0).let { if (it > 0) it.coerceIn(lo, hi) else hi }
			if (mn > mx) mn = mx.also { mx = mn }
			if (mn == lo && mx == hi) continue
			q.add("${base}Min=${Math.round(mn)}")
			q.add("${base}Max=${Math.round(mx)}")
		}
		return q.joinToString("&")
	}

	/** The filters behind the "Filters" button, apart from the quick ones. */
	fun others(inbox: Boolean, quick: List<String>): Int {
		val f = get(inbox)
		var n = 0
		for (k in f.keys()) {
			if (k in quick) continue
			val v = f.opt(k)
			if ((v is JSONArray && v.length() > 0) || (v is Boolean && v) || (v is Number && v.toDouble() > 0)) n++
		}
		return n
	}

	/** Several choices in a dialog (FGChecklistViewController). */
	fun checklist(act: android.app.Activity, title: String, options: List<Pair<Int, String>>, chosen: List<Int>, done: (List<Int>) -> Unit) {
		val on = BooleanArray(options.size) { options[it].first in chosen }
		act.dialog().setTitle(L(title))
			.setMultiChoiceItems(options.map { L(it.second) }.toTypedArray(), on) { _, i, v -> on[i] = v }
			.setNegativeButton(L("Cancel"), null)
			.setNeutralButton(L("Reset")) { _, _ -> done(emptyList()) }
			.setPositiveButton(L("Done")) { _, _ -> done(options.filterIndexed { i, _ -> on[i] }.map { it.first }) }
			.show()
	}
}

/** All the filters, for the grid or for Messages ("inbox" extra). */
class FiltersActivity : Screen() {
	private var inbox = false
	private lateinit var column: LinearLayout

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		inbox = intent.getBooleanExtra("inbox", false)
		val bar = bar(L("Filters"))
		bar.addView(label(L("Reset"), 16f, T.accent).apply {
			setPadding(dp(12), 0, dp(12), 0)
			setOnClickListener { Filters.set(inbox, JSONObject()); build() }
		})
		column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(24)) }
		root.addView(ScrollView(this).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, MATCH))
		build()
	}

	private fun section(title: String) = column.addView(label(title.uppercase(), 13f, T.muted).apply { setPadding(dp(16), dp(18), dp(16), dp(6)) })

	private fun row(title: String, detail: String, onClick: () -> Unit) {
		val r = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(16), dp(13), dp(16), dp(13))
			setOnClickListener { onClick() }
		}
		r.addView(label(title, 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
		r.addView(label(detail, 15f, T.muted))
		column.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
	}

	private fun build() {
		column.removeAllViews()
		val f = Filters.get(inbox)
		section(L("Show"))
		for ((k, title) in if (inbox) Filters.inboxToggles else Filters.gridToggles) {
			val r = LinearLayout(this).apply {
				gravity = Gravity.CENTER_VERTICAL
				setBackgroundColor(T.surface)
				setPadding(dp(16), dp(6), dp(12), dp(6))
			}
			r.addView(label(L(title), 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
			r.addView(Switch(this).apply {
				isChecked = f.optBoolean(k)
				setOnCheckedChangeListener { _, v -> Filters.put(inbox, k, if (v) true else null) }
			})
			column.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
		}
		section(L("Ranges"))
		val numbers = (if (inbox) listOf(Triple("distance", "Maximum distance", "km")) else emptyList()) + Filters.ranges
		for ((k, title, unit) in numbers) {
			val v = f.optDouble(k, 0.0)
			val shown = when {
				v <= 0 -> L("Any")
				k == "distance" -> People.distance(v)
				k.startsWith("weight") -> "%.0f kg".format(v / 1000)
				else -> "%.0f %s".format(v, unit).trim()
			}
			row(L(title), shown) { askNumber(k, L(title), unit) }
		}
		section(L("Lists"))
		for ((k, title, options) in Filters.lists) {
			val chosen = Filters.ints(f, k)
			row(L(title), if (chosen.isEmpty()) L("Any") else chosen.size.toString()) {
				Filters.checklist(this, title, options, chosen) { picked -> Filters.put(inbox, k, if (picked.isEmpty()) null else JSONArray(picked)); build() }
			}
		}
	}

	private fun askNumber(k: String, title: String, unit: String) {
		val field = EditText(this).apply {
			inputType = InputType.TYPE_CLASS_NUMBER
			hint = when { k == "distance" -> "km"; unit.isNotEmpty() -> unit; else -> "" }
			setTextColor(T.text)
		}
		dialog().setTitle(title).setView(field)
			.setNegativeButton(L("Cancel"), null)
			.setNeutralButton(L("Any")) { _, _ -> Filters.put(inbox, k, null); build() }
			.setPositiveButton(L("OK")) { _, _ ->
				val n = field.text.toString().toDoubleOrNull()
				val stored = when {
					n == null || n <= 0 -> null
					k == "distance" -> n * 1000          // metres
					k.startsWith("weight") -> n * 1000   // grams
					else -> n
				}
				Filters.put(inbox, k, stored)
				build()
			}.show()
	}
}
