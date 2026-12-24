package app.freegrindretro

import android.os.Bundle
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject

/** The filters of the grid and of Messages, as on the iPhone (FGFiltersViewController). */
object Filters {
	/** key, title */
	val gridToggles = listOf("favorites" to "Favorites", "onlineOnly" to "Online now", "rightNow" to "Right Now",
		"photoOnly" to "With photos", "faceOnly" to "Face photos", "hasAlbum" to "Has albums",
		"notRecentlyChatted" to "Haven't chatted today", "fresh" to "New faces")
	val inboxToggles = listOf("unreadOnly" to "Unread", "favoritesOnly" to "Favorites", "onlineNowOnly" to "Online now",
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

	/** Two thumbs on one line: name, stored keys, ends of the line (the limits of
	 *  Grindr's own search), and what one step is worth in the stored value. */
	class Range(val title: String, val lo: String, val hi: String, val min: Int, val max: Int, val unit: Int = 1)
	val ranges = listOf(Range("Age", "ageMin", "ageMax", 18, 99), Range("Height", "heightCmMin", "heightCmMax", 121, 241),
		Range("Weight", "weightGramsMin", "weightGramsMax", 41, 272, 1000))

	fun show(r: Range, v: Int): String {
		val imperial = Prefs.p.getBoolean("fg.imperial", false)
		return when (r.title) {
			"Height" -> if (imperial) { val inches = Math.round(v / 2.54).toInt(); "${inches / 12}'${inches % 12}\"" } else "$v cm"
			"Weight" -> if (imperial) "%.0f lb".format(v * 2.20462) else "$v kg"
			else -> "$v"
		}
	}

	private fun key(inbox: Boolean) = if (inbox) "fg.inbox.filters" else "fg.filters"
	fun get(inbox: Boolean): JSONObject = Json.parse(Prefs.p.getString(key(inbox), "")) as? JSONObject ?: JSONObject()
	fun set(inbox: Boolean, f: JSONObject) = Prefs.p.edit().putString(key(inbox), f.toString()).apply()
	fun put(inbox: Boolean, k: String, v: Any?) = set(inbox, get(inbox).apply { if (v == null) remove(k) else put(k, v) })

	fun ints(f: JSONObject, k: String): List<Int> = f.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: emptyList()

	fun strings(f: JSONObject, k: String): List<String> = f.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()

	/** The choice kept with "+", brought back with the heart. */
	fun saved(inbox: Boolean): JSONObject? = Json.parse(Prefs.p.getString(key(inbox) + ".saved", "")) as? JSONObject
	fun keep(inbox: Boolean) = Prefs.p.edit().putString(key(inbox) + ".saved", active(get(inbox)).toString()).apply()
	/** Only what filters something: a choice switched off then on again is the same choice. */
	fun active(f: JSONObject) = JSONObject().apply {
		for (k in f.keys().asSequence().toList().sorted()) {
			val v = f.opt(k)
			if ((v is JSONArray && v.length() > 0) || (v is Boolean && v) || (v is Number && v.toDouble() > 0)) put(k, v)
		}
	}

	/** Open Grind's cascade rules: booleans only when on, lists only when not
	 *  empty (comma-joined), ranges with both ends, only when they narrow. */
	fun cascadeQuery(): String {
		val f = get(false)
		val q = ArrayList<String>()
		for ((k, _) in gridToggles) if (f.optBoolean(k)) q.add("$k=true")
		for (k in listOf("genders", "tags")) strings(f, k).takeIf { it.isNotEmpty() }?.let { l -> q.add("$k=" + l.joinToString(",") { android.net.Uri.encode(it) }) }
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

	/** The positions, on their page (quick filter of the grid, of Messages and of Right Now). */
	fun positions(act: android.app.Activity, chosen: List<Int>, done: (List<Int>) -> Unit) {
		val (_, title, options) = lists.first()
		ChecklistActivity.open(act, ChecklistActivity.Ask(L(title), options, chosen) { p -> done(p.map { it as Int }) })
	}
}

/** All the filters, for the grid or for Messages ("inbox" extra). */
class FiltersActivity : Screen() {
	private var inbox = false
	private lateinit var form: Form
	private lateinit var heart: ImageView

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		inbox = intent.getBooleanExtra("inbox", false)
		val bar = bar(L("Filters"))
		// Clear everything, keep this choice, bring back the choice kept.
		barButton(bar, "close", label = L("Remove all filters")) { Filters.set(inbox, JSONObject()); build() }
		barButton(bar, "plus", label = L("Save these filters")) { save() }
		heart = barButton(bar, "heart", label = L("My saved filters")) { restore() }
		form = page()
		// Genders and tags come from Grindr.
		Net.bg { ProfileFields.prepare(); Net.ui { if (!isFinishing) build() } }
	}

	override fun onResume() { super.onResume(); build() }

	private fun save() {
		if (Filters.active(Filters.get(inbox)).length() == 0) { alert(L("Nothing to save"), L("Choose some filters first.")); return }
		fun go() { Filters.keep(inbox); build(); toast(L("Filters saved. The heart brings them back.")) }
		if (Filters.saved(inbox) == null) go() else confirm(L("Replace the saved filters?"), L("Replace")) { go() }
	}

	private fun restore() {
		val s = Filters.saved(inbox)
		if (s == null) { alert(L("No saved filters"), L("Choose your filters, then + keeps them. The heart brings them back.")); return }
		Filters.set(inbox, s)
		build()
	}

	private fun build() {
		val f = Filters.get(inbox)
		val saved = Filters.saved(inbox)
		// Filled when what is shown is what was kept.
		val same = saved != null && saved.toString() == Filters.active(f).toString()
		heart.setImageDrawable(icon(if (same) "heart-on" else "heart", if (saved != null) T.accent else T.muted))
		val y = form.scroll.scrollY
		form.clear()
		form.header(L("Show"))
		for ((k, title) in if (inbox) Filters.inboxToggles else Filters.gridToggles) {
			val t = Rich(this)
			when (k) {
				"favorites", "favoritesOnly" -> t.icon("star-on", T.star).text("  ")
				"onlineOnly", "onlineNowOnly" -> t.icon("dot", T.online).text("  ")
				"rightNow", "rightNowOnly" -> t.icon("splash", T.rightNow).text("  ")
			}
			form.toggle(t.text(L(title)).done(), on = f.optBoolean(k)) { v -> Filters.put(inbox, k, if (v) true else null); paintHeart() }
		}
		form.header(L("Age, height, weight"))
		if (inbox) form.row(L("Maximum distance"), f.optDouble("distance", 0.0).let { if (it > 0) People.distance(it) else L("Any") }) { pickDistance() }
		for (r in Filters.ranges) {
			val a = f.optDouble(r.lo, 0.0); val b = f.optDouble(r.hi, 0.0)
			form.view(rangeRow(L(r.title), r.min, r.max, if (a > 0) Math.round(a / r.unit).toInt() else r.min, if (b > 0) Math.round(b / r.unit).toInt() else r.max, { Filters.show(r, it) }) { lo, hi ->
				Filters.put(inbox, r.lo, lo?.times(r.unit)); Filters.put(inbox, r.hi, hi?.times(r.unit)); paintHeart()
			})
		}
		form.header(L("Details"))
		choice(f, "genders", "Gender", ProfileFields.options("genders"))
		choice(f, "tags", "Tags", ProfileFields.options("profileTags"))
		for ((k, title, options) in Filters.lists) choice(f, k, title, options)
		form.footer(if (inbox) L("Grindr does not sort conversations by these details: the app reads each profile once a day, so the list fills up little by little. Reading a profile this way is not a visit.")
			else L("Grindr may reserve some filters to subscribers and ignore them for free accounts."))
		form.gap()
		form.scroll.post { form.scroll.scrollTo(0, y) }
	}

	private fun paintHeart() {
		val saved = Filters.saved(inbox) ?: return
		heart.setImageDrawable(icon(if (saved.toString() == Filters.active(Filters.get(inbox)).toString()) "heart-on" else "heart", T.accent))
	}

	private fun choice(f: JSONObject, k: String, title: String, options: List<Pair<Any, String>>) {
		val chosen = Filters.strings(f, k)
		val names = options.filter { it.first.toString() in chosen }.map { L(it.second) }
		val shown = when { chosen.isEmpty() -> L("Any"); names.size > 2 || names.isEmpty() -> Lf("%lu selected", maxOf(names.size, chosen.size)); else -> names.joinToString(", ") }
		form.row(L(title), shown) {
			if (options.isEmpty()) { toast(L("Loading…")); return@row }
			ChecklistActivity.open(this, ChecklistActivity.Ask(L(title), options, chosen) { p -> Filters.put(inbox, k, if (p.isEmpty()) null else JSONArray(p)) })
		}
	}

	private fun pickDistance() {
		val miles = Prefs.p.getBoolean("fg.imperial", false)
		val steps = listOf(0.5, 1.0, 2.0, 3.0, 5.0, 10.0, 20.0, 30.0, 50.0)
		val names = steps.map { (if (it % 1.0 == 0.0) "%.0f" else "%.1f").format(it) + if (miles) " mi" else " km" } + L("Any")
		dialog().setTitle(L("Maximum distance")).setItems(names.toTypedArray()) { _, i ->
			Filters.put(inbox, "distance", steps.getOrNull(i)?.times(if (miles) 1609.344 else 1000.0)); build()
		}.setNegativeButton(L("Cancel"), null).show()
	}
}
