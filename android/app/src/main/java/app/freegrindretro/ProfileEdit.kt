package app.freegrindretro

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Names and choices of the profile fields (FGProfileFields). */
object ProfileFields {
	private val fetched = java.util.concurrent.ConcurrentHashMap<String, List<Pair<Any, String>>>()

	fun options(key: String): List<Pair<Any, String>> {
		val same = mapOf("sexualPosition" to "sexualPositions", "grindrTribes" to "tribes", "tribesImInto" to "tribes", "bodyType" to "bodyTypes",
			"lookingFor" to "lookingFor", "meetAt" to "meetAt", "nsfw" to "nsfwPics", "relationshipStatus" to "relationshipStatuses")
		same[key]?.let { list -> return Filters.lists.first { it.first == list }.third.filter { it.first >= 0 }.map { it.first as Any to it.second } }
		return when (key) {
			"ethnicity" -> listOf(1 to "Asian", 2 to "Black", 3 to "Latino", 4 to "Middle Eastern", 5 to "Mixed", 6 to "Native American", 9 to "South Asian", 7 to "White", 8 to "Other")
			"hivStatus" -> listOf(1 to "Negative", 2 to "Negative, on PrEP", 3 to "Positive", 4 to "Positive, undetectable", 5 to "Prefer to discuss")
			"sexualHealth" -> listOf(1 to "Condoms", 2 to "DoxyPEP", 3 to "PrEP", 4 to "HIV undetectable", 5 to "Prefer to discuss", 6 to "Sober", 7 to "Drug-free")
			"vaccines" -> listOf(1 to "COVID-19", 2 to "Mpox", 3 to "Meningitis")
			else -> return fetched[key] ?: emptyList()
		}.map { it.first as Any to it.second }
	}

	/** Genders, pronouns and tags come from Grindr. Background thread. */
	fun prepare() {
		if (fetched["genders"] == null) {
			val r = Net.finish(try { Core.requestPublic("GET", "/public/v2/genders", null) } catch (e: Throwable) { "" })
			val list = (r.json as? JSONArray)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: r.json.objects("genders")
			if (list.isNotEmpty()) fetched["genders"] = list.sortedBy { if (it.given("sortProfile")) it.optDouble("sortProfile") else 1e6 }
				.filter { it.given("genderId") && it.str("gender").isNotEmpty() }.map { it.opt("genderId") to it.str("gender") }
		}
		if (fetched["pronouns"] == null) {
			val r = Net.finish(try { Core.request("GET", "/v1/pronouns", null) } catch (e: Throwable) { "" })
			val a = r.json as? JSONArray
			if ((a?.length() ?: 0) > 0) fetched["pronouns"] = (0 until a!!.length()).mapNotNull { a.optJSONObject(it) }
				.filter { it.given("pronounId") && it.str("pronoun").length > 1 }.map { it.opt("pronounId") to it.str("pronoun") }
		}
		if (fetched["profileTags"] == null) {
			val r = Net.finish(try { Core.request("GET", "/v1/tags", null) } catch (e: Throwable) { "" })
			val a = r.json as? JSONArray
			val languages = (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) }
			val mine = Strings.code.substringBefore("-")
			val chosen = languages.firstOrNull { it.str("language").startsWith(mine) } ?: languages.firstOrNull { it.str("language").startsWith("en") } ?: languages.firstOrNull()
			val seen = HashSet<String>()
			val out = ArrayList<Pair<Any, String>>()
			for (c in chosen.objects("categoryCollection")) for (t in c.objects("tags")) {
				val k = t.str("key"); val text = t.str("text")
				if (k.isNotEmpty() && text.isNotEmpty() && seen.add(k)) out.add(k to text)
			}
			if (out.isNotEmpty()) fetched["profileTags"] = out.sortedBy { it.second.lowercase(Locale.ROOT) }
		}
	}

	fun text(value: Any?, key: String): String? {
		val values: List<Any> = when (value) {
			is JSONArray -> (0 until value.length()).mapNotNull { value.opt(it) }
			null, JSONObject.NULL -> emptyList()
			else -> listOf(value)
		}
		val opts = options(key)
		val names = values.mapNotNull { v -> opts.firstOrNull { it.first.toString() == v.toString() }?.second?.let { L(it) } ?: (v as? String) }
		return if (names.isEmpty()) null else names.joinToString(", ")
	}

	fun month(ms: Double): String {
		val l = Locale.forLanguageTag(Strings.code)
		return java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(l, "MMMyyyy"), l).format(java.util.Date(ms.toLong()))
	}

	fun height(cm: Double): String {
		val inches = Math.round(cm / 2.54).toInt()
		return if (Prefs.p.getBoolean("fg.imperial", false)) "${inches / 12}'${inches % 12}\"" else "%.0f cm".format(cm)
	}
	fun weight(kg: Double) = if (Prefs.p.getBoolean("fg.imperial", false)) "%.0f lb".format(kg * 2.20462) else "%.0f kg".format(kg)

	/** Section, name, text: what a profile shows under its photos, in the iPhone app's order. */
	fun linesFor(p: JSONObject): List<Triple<String, String, String>> {
		val out = ArrayList<Triple<String, String, String>>()
		fun add(section: String, name: String, text: String?) { if (!text.isNullOrEmpty()) out.add(Triple(section, name, text)) }
		fun field(section: String, name: String, key: String) = add(section, name, text(p.opt(key), key))
		val cm = p.num("height"); val kg = p.num("weight") / 1000
		field("Stats", "Tags", "profileTags")
		add("Stats", "Height", if (cm > 0) height(cm) else null)
		add("Stats", "Weight", if (kg > 0) weight(kg) else null)
		field("Stats", "Body type", "bodyType")
		field("Stats", "Position", "sexualPosition")
		field("Stats", "Ethnicity", "ethnicity")
		field("Stats", "Relationship status", "relationshipStatus")
		field("Stats", "Tribes", "grindrTribes")
		field("Expectations", "Looking for", "lookingFor")
		field("Expectations", "Meet at", "meetAt")
		field("Expectations", "Accepts NSFW pics", "nsfw")
		field("Expectations", "Tribes I'm into", "tribesImInto")
		field("Identity", "Gender", "genders")
		field("Identity", "Pronouns", "pronouns")
		field("Health", "HIV status", "hivStatus")
		add("Health", "Last tested", p.num("lastTestedDate").let { if (it > 0) month(it) else null })
		field("Health", "Health practices", "sexualHealth")
		field("Health", "Vaccines", "vaccines")
		for ((k, name) in networks) add("Social networks", name, p.str("socialNetworks.$k.userId"))
		add("Travel", "Trips", p.objects("travelPlans").filter { it.str("locationName").isNotEmpty() }
			.joinToString(", ") { "${it.str("locationName")} (${month(it.num("startDate"))})" })
		return out
	}

	val networks = listOf("instagram" to "Instagram", "twitter" to "X", "facebook" to "Facebook")
}

/** Edit profile: every part of the official editor that the API takes (FGEditProfileViewController). */
class ProfileEditActivity : Screen() {
	private var form: JSONObject? = null
	private var saved = ""
	private var homeName: String? = null
	private var travel = ""   // OFF, ON, AUTO
	private lateinit var list: Form
	private lateinit var save: TextView

	/** key, title, kind (text, long, number, one, many, switch, date, social, page, home, travel) */
	private val sections = listOf(
		"" to listOf(Triple("photos", "My photos", "page"), Triple("displayName", "Display name", "text"), Triple("aboutMe", "About me", "long"), Triple("profileTags", "Tags", "many")),
		"Stats" to listOf(Triple("age", "Age", "number"), Triple("showAge", "Show my age", "switch"), Triple("height", "Height (cm)", "number"), Triple("weight", "Weight (kg)", "number"),
			Triple("bodyType", "Body type", "one"), Triple("sexualPosition", "Position", "one"), Triple("showPosition", "Show my position", "switch"),
			Triple("ethnicity", "Ethnicity", "one"), Triple("relationshipStatus", "Relationship status", "one")),
		"Tribes" to listOf(Triple("grindrTribes", "My tribes", "many"), Triple("showTribes", "Show my tribes", "switch"), Triple("tribesImInto", "Tribes I'm into", "many")),
		"Expectations" to listOf(Triple("lookingFor", "Looking for", "many"), Triple("meetAt", "Meet at", "many"), Triple("nsfw", "Accepts NSFW pics", "one")),
		"Identity" to listOf(Triple("genders", "Gender", "many"), Triple("pronouns", "Pronouns", "many")),
		"Health" to listOf(Triple("hivStatus", "HIV status", "one"), Triple("lastTestedDate", "Last tested", "date"), Triple("sexualHealth", "Health practices", "many"), Triple("vaccines", "Vaccines", "many")),
		"Travel" to listOf(Triple("trips", "Trips", "page"), Triple("home", "Home", "home"), Triple("travel", "Show that I travel", "travel"), Triple("showDistance", "Show my distance", "switch")),
		"Social networks" to listOf(Triple("instagram", "Instagram", "social"), Triple("twitter", "X", "social"), Triple("facebook", "Facebook", "social")))

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		save = barText(bar(L("Edit profile")), L("Save"), true) { send() }.apply { visibility = android.view.View.GONE }
		list = page()
		list.header(L("Loading…"))
		loadHome()
		Net.bg {
			ProfileFields.prepare()
			val r = Net.finish(try { Core.request("GET", "/v7/profiles/${App.me}", null) } catch (e: Throwable) { "" })
			val p = r.json.objects("profiles").firstOrNull()
			Net.ui {
				// Saving replaces the whole profile: only from a complete one.
				val complete = p != null && listOf("showAge", "showPosition", "showTribes", "showDistance", "approximateDistance").all { p.opt(it) is Boolean } &&
					p.has("lookingFor") && p.has("grindrTribes") && p.str("profileType") != "PARTIAL"
				if (!complete) { list.clear(); alert(L("Could not load your profile"), r.error); return@ui }
				val f = JSONObject()
				for (k in listOf("displayName", "aboutMe", "age", "height", "weight", "bodyType", "sexualPosition", "ethnicity", "relationshipStatus", "nsfw", "hivStatus", "lastTestedDate"))
					f.put(k, p!!.opt(k) ?: JSONObject.NULL)
				for (k in listOf("showAge", "showPosition", "showTribes", "showDistance", "approximateDistance")) f.put(k, p!!.optBoolean(k))
				for (k in listOf("profileTags", "genders", "pronouns", "grindrTribes", "tribesImInto", "lookingFor", "meetAt", "sexualHealth", "vaccines"))
					f.put(k, p!!.optJSONArray(k) ?: JSONArray())
				if (p!!.opt("showOnMap") is Boolean) f.put("showOnMap", p.optBoolean("showOnMap"))
				val social = JSONObject()
				for ((n, _) in ProfileFields.networks) {
					val who = p.str("socialNetworks.$n.userId")
					if (who.isNotEmpty()) social.put(n, JSONObject().put("userId", who))
				}
				f.put("socialNetworks", social)
				form = f
				saved = f.toString()
				changed()
			}
		}
	}

	/** Back from a page of choices, from the text, from the map. */
	override fun onResume() { super.onResume(); changed() }

	/** Home and "show that I travel" are saved at once, apart from the profile. */
	private fun loadHome() {
		Net.req("GET", "/v1/visiting/home") { r ->
			homeName = r.json.str("name").ifEmpty { if (r.error != null && r.status != 404) "" else L("Not set") }
			changed()
		}
		Net.req("GET", "/v1/visiting/settings") { r -> travel = r.json.str("setting"); changed() }
	}

	private fun changed() {
		if (form == null) return
		save.visibility = if (form.toString() != saved) android.view.View.VISIBLE else android.view.View.GONE
		build()
	}

	private fun text(key: String, kind: String): String {
		val f = form ?: return ""
		val v = f.opt(key)
		val n = (v as? Number)?.toDouble() ?: 0.0
		return when (kind) {
			"page" -> ""
			"home" -> homeName.orEmpty()
			"travel" -> mapOf("OFF" to "Off", "ON" to "On", "AUTO" to "Auto")[travel]?.let { L(it) } ?: travel
			"one", "many" -> ProfileFields.text(v, key) ?: "—"
			"social" -> f.str("socialNetworks.$key.userId").ifEmpty { "—" }
			"date" -> if (n > 0) java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(n.toLong())) else "—"
			"number" -> if (n <= 0) "—" else if (key == "weight") (Math.round(n / 100) / 10.0).let { if (it % 1.0 == 0.0) "%.0f".format(it) else "$it" } else "%.0f".format(n)
			else -> (v as? String)?.ifEmpty { null } ?: "—"
		}
	}

	private fun build() {
		val f = form ?: return
		val y = list.scroll.scrollY
		list.clear()
		for ((section, rows) in sections) {
			if (section.isEmpty()) list.gap() else list.header(L(section))
			for ((key, title, kind) in rows) {
				if (kind == "switch") list.toggle(L(title), on = f.optBoolean(key)) { v -> f.put(key, v); save.visibility = if (form.toString() != saved) android.view.View.VISIBLE else android.view.View.GONE }
				else list.row(L(title), text(key, kind), big = kind == "long" || kind == "many") { edit(key, L(title), kind) }
			}
			if (section.isEmpty()) list.footer(L("Changes are saved to your Grindr profile. Grindr may review some of them."))
		}
		list.gap()
		list.scroll.post { list.scroll.scrollTo(0, y) }
	}

	private fun edit(key: String, title: String, kind: String) {
		val f = form ?: return
		when (kind) {
			"page" -> startActivity(Intent(this, if (key == "trips") TripsActivity::class.java else MyPhotosActivity::class.java))
			"home" -> startActivityForResult(Intent(this, LocationActivity::class.java).putExtra("pick", true).putExtra("title", L("Home")).putExtra("button", L("Set as home")), HOME)
			"travel" -> pickTravel()
			"one", "many" -> {
				val single = kind == "one"
				val options = ProfileFields.options(key)
				if (options.isEmpty()) {
					Net.bg { ProfileFields.prepare(); Net.ui { if (ProfileFields.options(key).isNotEmpty()) edit(key, title, kind) else toast(L("Could not load")) } }
					return
				}
				val most = if (single) 1 else mapOf("genders" to 3, "pronouns" to 3, "profileTags" to 10)[key] ?: 0
				val now: List<Any> = if (single) listOfNotNull(f.opt(key).takeIf { it is Number }) else f.optJSONArray(key).let { a -> (0 until (a?.length() ?: 0)).mapNotNull { a?.opt(it) } }
				ChecklistActivity.open(this, ChecklistActivity.Ask(title, options, now, most, if (most > 1) Lf("%ld at most.", most) else "") { p ->
					f.put(key, if (single) p.firstOrNull() ?: JSONObject.NULL else JSONArray(p))
				})
			}
			"date" -> pickDate(key)
			"long" -> TextPageActivity.open(this, title, (f.opt(key) as? String).orEmpty(), 255) { t -> f.put(key, t.trim().ifEmpty { null } ?: JSONObject.NULL) }
			else -> {
				val field = field(text = text(key, kind).let { if (it == "—") "" else it }).apply {
					inputType = when {
						key == "weight" -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
						kind == "number" -> InputType.TYPE_CLASS_NUMBER
						kind == "social" -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
						else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
					}
					if (key == "displayName") filters = arrayOf(android.text.InputFilter.LengthFilter(25))
				}
				dialog().setTitle(title).setView(boxed(field)).setNegativeButton(L("Cancel"), null)
					.setPositiveButton(L("OK")) { _, _ -> typed(key, kind, field.text.toString().trim()) }.show()
			}
		}
	}

	private fun typed(key: String, kind: String, text: String) {
		val f = form ?: return
		if (kind == "social") {
			val who = text.removePrefix("@")
			val social = f.optJSONObject("socialNetworks") ?: JSONObject()
			if (who.isEmpty()) social.remove(key) else social.put(key, JSONObject().put("userId", who))
			f.put("socialNetworks", social)
		} else if (kind == "number") {
			val n = text.replace(',', '.').toDoubleOrNull() ?: 0.0
			val (lo, hi) = mapOf("age" to (18.0 to 99.0), "height" to (120.0 to 250.0), "weight" to (30.0 to 250.0))[key]!!
			if (text.isNotEmpty() && (n < lo || n > hi)) { alert(Lf("Between %.0f and %.0f", lo, hi)); return }
			if (key == "age" && text.isEmpty()) return   // always sent
			f.put(key, if (text.isEmpty()) JSONObject.NULL else Math.round(if (key == "weight") n * 1000 else n))
		} else f.put(key, if (text.isEmpty()) JSONObject.NULL else text.take(25))
		changed()
	}

	private fun pickDate(key: String) {
		val f = form ?: return
		val cal = java.util.Calendar.getInstance()
		(f.opt(key) as? Number)?.toLong()?.takeIf { it > 0 }?.let { cal.timeInMillis = it }
		android.app.DatePickerDialog(this, { _, y, m, d -> cal.set(y, m, d); f.put(key, minOf(cal.timeInMillis, System.currentTimeMillis())); changed() },
			cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)).apply {
			datePicker.maxDate = System.currentTimeMillis()
			setButton(android.content.DialogInterface.BUTTON_NEUTRAL, L("Clear")) { _, _ -> f.put(key, JSONObject.NULL); changed() }
		}.show()
	}

	private fun send() {
		val f = form ?: return
		if (f.optDouble("age", 0.0).let { it.isNaN() || it < 18 }) { alert(L("Age"), Lf("Between %.0f and %.0f", 18.0, 99.0)); return }
		save.isEnabled = false; save.alpha = 0.4f
		val sent = f.toString()
		Net.req("PUT", "/v3.1/me/profile", JSONObject(sent)) { r ->
			save.isEnabled = true; save.alpha = 1f
			if (r.error != null) { alert(L("Not saved"), r.error + "\n" + L("Grindr also refuses some words in the name and the text.")); return@req }
			saved = sent
			changed()
			toast(L("Saved"))
		}
	}

	/** A plane replaces the green dot away from home. Off / On / Auto. */
	private fun pickTravel() {
		val options = listOf("OFF" to "Off", "ON" to "On", "AUTO" to "Auto")
		// A dialog shows either a message or a list: the explanation is part of the title.
		val head = boxed(label(L("Show that I travel"), 18f, T.text, true), label(L("A plane replaces your green dot when you are away from home. Auto: Grindr decides from your position."), 14f, T.muted).justified())
			.apply { setPadding(dp(24), dp(20), dp(24), dp(6)) }
		dialog().setCustomTitle(head).setSingleChoiceItems(options.map { L(it.second) }.toTypedArray(), options.indexOfFirst { it.first == travel }) { d, i ->
			d.dismiss()
			Net.req("PUT", "/v1/visiting/settings", mapOf("setting" to options[i].first)) { s ->
				if (s.error != null) alert(L("Not saved"), s.error) else { travel = options[i].first; changed() }
			}
		}.setNegativeButton(L("Cancel"), null).show()
	}

	@Deprecated("Activity result")
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (requestCode == HOME && resultCode == RESULT_OK && data != null)
			Net.req("PUT", "/v1/visiting/home", mapOf("lat" to data.getDoubleExtra("lat", 0.0), "lon" to data.getDoubleExtra("lon", 0.0))) { r ->
				if (r.error != null) alert(L("Not saved"), r.error) else loadHome()
			}
	}

	companion object { private const val HOME = 61 }
}

/** A long text on its own page, with the number of characters left (writeLong: on the iPhone). */
class TextPageActivity : Screen() {
	private class Ask(val title: String, val text: String, val limit: Int, val done: (String) -> Unit)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val a = pending
		if (a == null) { finish(); return }
		bar(a.title)
		val text = field(text = a.text, lines = 7).apply {
			inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
			minLines = 7
		}
		val left = label("", 12f, T.muted).apply { gravity = Gravity.END }
		fun count(t: String) {
			left.text = "${t.length} / ${a.limit}"
			left.setTextColor(if (t.length > a.limit) T.danger else T.muted)
			if (t.length <= a.limit) a.done(t)
		}
		count(a.text)
		text.addTextChangedListener(typed { count(it) })
		root.addView(text, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(12), dp(12), dp(12), dp(6)) })
		root.addView(left, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(12), 0, dp(14), 0) })
		text.requestFocus()
		window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
	}

	override fun onDestroy() { super.onDestroy(); if (isFinishing) pending = null }

	companion object {
		private var pending: Ask? = null
		fun open(act: android.app.Activity, title: String, text: String, limit: Int, done: (String) -> Unit) {
			pending = Ask(title, text, limit, done)
			act.startActivity(Intent(act, TextPageActivity::class.java))
		}
	}
}

/** My photos: the profile photos, the first one is the main photo (FGMyPhotosViewController). */
class MyPhotosActivity : Screen() {
	private val hashes = ArrayList<String>()
	private lateinit var grid: LinearLayout

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(L("My photos"))
		barButton(bar, "plus") { startActivityForResult(Media.pickIntent(), 51) }
		grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(4), dp(4), dp(4)) }
		root.addView(ScrollView(this).apply { addView(grid) }, LinearLayout.LayoutParams(MATCH, MATCH))
		load()
	}

	private fun load() {
		Net.req("GET", "/v7/profiles/${App.me}") { r ->
			hashes.clear()
			for (m in r.json.objects("profiles").firstOrNull().objects("medias")) m.str("mediaHash").takeIf { it.isNotEmpty() }?.let { hashes.add(it) }
			build()
		}
	}

	private fun build() {
		grid.removeAllViews()
		val side = (resources.displayMetrics.widthPixels - dp(16)) / 3
		var line: LinearLayout? = null
		for ((i, h) in hashes.withIndex()) {
			if (i % 3 == 0) { line = LinearLayout(this); grid.addView(line) }
			val box = FrameLayout(this).apply { clipRounded(dp(6).toFloat(), T.surface2) }
			val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
			Img.load(iv, Img.thumb(h), null, side)
			box.addView(iv, FrameLayout.LayoutParams(MATCH, MATCH))
			if (i == 0) box.addView(label(L("Main photo"), 11f, T.accentText, true).apply { background = rounded(T.accent, dp(8).toFloat()); setPadding(dp(6), dp(1), dp(6), dp(1)) },
				FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(4), 0, 0, dp(4)) })
			box.setOnClickListener { manage(i) }
			line!!.addView(box, LinearLayout.LayoutParams(side, side).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
		}
		grid.addView(label(if (hashes.isEmpty()) L("No photos yet. Add one with +.") else L("Tap a photo to make it the main one or remove it. Grindr reviews new photos."), 13f, T.muted).justified().apply { setPadding(dp(12), dp(12), dp(12), dp(12)) })
	}

	private fun manage(i: Int) {
		val items = if (i == 0) arrayOf(L("Remove")) else arrayOf(L("Make it the main photo"), L("Remove"))
		dialog().setItems(items) { _, n ->
			val list = ArrayList(hashes)
			val remove = items[n] == L("Remove")
			val h = list.removeAt(i)
			if (!remove) list.add(0, h)
			store(list)
		}.show()
	}

	private fun store(list: List<String>) {
		Net.req("PUT", "/v3/me/profile/images", mapOf("primaryImageHash" to (list.firstOrNull() ?: JSONObject.NULL), "secondaryImageHashes" to list.drop(1))) { r ->
			if (r.error != null) toast(L("Not saved") + " (${r.error})")
			load()
		}
	}

	@Deprecated("Activity result")
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (requestCode != 51 || resultCode != RESULT_OK) return
		val uris = Media.uris(data)
		toast(L("Uploading…"))
		Net.bg {
			val added = ArrayList<String>()
			for (u in uris) {
				val jpeg = Media.jpegOf(this, u) ?: continue
				val r = Net.finish(try { Core.upload("POST", "/v4/media/upload?takenOnGrindr=false", "image/jpeg", jpeg, false) } catch (e: Throwable) { "" })
				val h = r.json.objects("imageSizes").firstOrNull().str("mediaHash").ifEmpty { r.json.str("mediaHash") }
				if (h.isNotEmpty()) added.add(h)
			}
			Net.ui {
				if (added.isEmpty()) { toast(L("Upload failed")); return@ui }
				store(hashes + added)
			}
		}
	}
}
