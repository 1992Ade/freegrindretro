package app.freegrindretro

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Names and choices of the profile fields (FGProfileFields). */
object ProfileFields {
	private val fetched = HashMap<String, List<Pair<Any, String>>>()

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
			fetched["genders"] = list.sortedBy { if (it.has("sortProfile")) it.optDouble("sortProfile") else 1e6 }
				.filter { it.has("genderId") && it.str("gender").isNotEmpty() }.map { it.opt("genderId") to it.str("gender") }
		}
		if (fetched["pronouns"] == null) {
			val r = Net.finish(try { Core.request("GET", "/v1/pronouns", null) } catch (e: Throwable) { "" })
			val a = r.json as? JSONArray
			fetched["pronouns"] = (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) }
				.filter { it.has("pronounId") && it.str("pronoun").length > 1 }.map { it.opt("pronounId") to it.str("pronoun") }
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
			fetched["profileTags"] = out.sortedBy { it.second.lowercase(Locale.ROOT) }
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
}

/** Edit profile: every part of the official editor that the API takes (FGEditProfileViewController). */
class ProfileEditActivity : Screen() {
	private var form: JSONObject? = null
	private var saved = ""
	private lateinit var column: LinearLayout
	private lateinit var save: TextView

	// key, title, kind
	private val sections = listOf(
		"" to listOf(Triple("photos", "My photos", "page"), Triple("displayName", "Display name", "text"), Triple("aboutMe", "About me", "long"), Triple("profileTags", "Tags", "many")),
		"Stats" to listOf(Triple("age", "Age", "number"), Triple("showAge", "Show my age", "switch"), Triple("height", "Height (cm)", "number"), Triple("weight", "Weight (kg)", "number"),
			Triple("bodyType", "Body type", "one"), Triple("sexualPosition", "Position", "one"), Triple("showPosition", "Show my position", "switch"),
			Triple("ethnicity", "Ethnicity", "one"), Triple("relationshipStatus", "Relationship status", "one")),
		"Tribes" to listOf(Triple("grindrTribes", "My tribes", "many"), Triple("showTribes", "Show my tribes", "switch"), Triple("tribesImInto", "Tribes I'm into", "many")),
		"Expectations" to listOf(Triple("lookingFor", "Looking for", "many"), Triple("meetAt", "Meet at", "many"), Triple("nsfw", "Accepts NSFW pics", "one")),
		"Identity" to listOf(Triple("genders", "Gender", "many"), Triple("pronouns", "Pronouns", "many")),
		"Health" to listOf(Triple("hivStatus", "HIV status", "one"), Triple("sexualHealth", "Health practices", "many"), Triple("vaccines", "Vaccines", "many")),
		"Travel" to listOf(Triple("trips", "Trips", "page"), Triple("home", "Home", "page"),
			Triple("travel", "Show that I travel", "page"), Triple("showDistance", "Show my distance", "switch")))

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(L("Edit profile"))
		save = label(L("Save"), 16f, T.accent, true).apply { setPadding(dp(12), 0, dp(12), 0); visibility = android.view.View.GONE; setOnClickListener { send() } }
		bar.addView(save)
		column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(24)) }
		root.addView(ScrollView(this).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, MATCH))
		column.addView(label(L("Loading…"), 15f, T.muted).apply { setPadding(dp(16), dp(20), dp(16), dp(20)) })
		Net.bg {
			ProfileFields.prepare()
			val r = Net.finish(try { Core.request("GET", "/v7/profiles/${App.me}", null) } catch (e: Throwable) { "" })
			val p = r.json.objects("profiles").firstOrNull()
			Net.ui {
				// Saving replaces the whole profile: only from a complete one.
				val complete = p != null && listOf("showAge", "showPosition", "showTribes", "showDistance", "approximateDistance").all { p.opt(it) is Boolean } &&
					p.has("lookingFor") && p.has("grindrTribes") && p.str("profileType") != "PARTIAL"
				if (!complete) { column.removeAllViews(); column.addView(label(L("Could not load your profile") + (r.error?.let { "\n$it" } ?: ""), 15f, T.danger).apply { setPadding(dp(16), dp(20), dp(16), dp(20)) }); return@ui }
				val f = JSONObject()
				for (k in listOf("displayName", "aboutMe", "age", "height", "weight", "bodyType", "sexualPosition", "ethnicity", "relationshipStatus", "nsfw", "hivStatus", "lastTestedDate"))
					f.put(k, p!!.opt(k) ?: JSONObject.NULL)
				for (k in listOf("showAge", "showPosition", "showTribes", "showDistance", "approximateDistance")) f.put(k, p!!.optBoolean(k))
				for (k in listOf("profileTags", "genders", "pronouns", "grindrTribes", "tribesImInto", "lookingFor", "meetAt", "sexualHealth", "vaccines"))
					f.put(k, p!!.optJSONArray(k) ?: JSONArray())
				if (p!!.opt("showOnMap") is Boolean) f.put("showOnMap", p.optBoolean("showOnMap"))
				val social = JSONObject()
				for (n in listOf("instagram", "twitter", "facebook")) {
					val who = p.str("socialNetworks.$n.userId")
					if (who.isNotEmpty()) social.put(n, JSONObject().put("userId", who))
				}
				f.put("socialNetworks", social)
				form = f
				saved = f.toString()
				build()
			}
		}
	}

	private fun changed() {
		save.visibility = if (form != null && form.toString() != saved) android.view.View.VISIBLE else android.view.View.GONE
		build()
	}

	private fun build() {
		val f = form ?: return
		column.removeAllViews()
		for ((section, rows) in sections) {
			if (section.isNotEmpty()) column.addView(label(L(section).uppercase(), 13f, T.muted).apply { setPadding(dp(16), dp(18), dp(16), dp(6)) })
			for ((key, title, kind) in rows) {
				val r = LinearLayout(this).apply {
					gravity = Gravity.CENTER_VERTICAL
					setBackgroundColor(T.surface)
					setPadding(dp(16), dp(if (kind == "switch") 6 else 13), dp(12), dp(if (kind == "switch") 6 else 13))
				}
				r.addView(label(L(title), 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
				if (kind == "switch") {
					r.addView(Switch(this).apply { isChecked = f.optBoolean(key); setOnCheckedChangeListener { _, v -> f.put(key, v); changed() } })
				} else {
					val v = f.opt(key)
					val shown = when (kind) {
						"page" -> "›"
						"text", "long" -> (v as? String).orEmpty()
						"number" -> if (v is Number && v.toDouble() > 0) "%.0f".format(if (key == "weight") v.toDouble() / 1000 else v.toDouble()) else L("Not specified")
						else -> ProfileFields.text(v, key) ?: L("Not specified")
					}
					r.addView(label(shown, 15f, T.muted).apply { maxLines = 2; maxWidth = dp(190); gravity = Gravity.END })
					r.setOnClickListener { edit(key, title, kind) }
				}
				column.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
			}
		}
		column.addView(label(L("Changes are saved to your Grindr profile. Grindr may review some of them."), 13f, T.muted).apply { setPadding(dp(16), dp(12), dp(16), dp(12)) })
	}

	private fun edit(key: String, title: String, kind: String) {
		val f = form ?: return
		when (kind) {
			"page" -> when (key) {
				"trips" -> startActivity(Intent(this, TripsActivity::class.java))
				"home" -> startActivityForResult(Intent(this, LocationActivity::class.java).putExtra("pick", true).putExtra("title", L("Home")), HOME)
				"travel" -> pickTravel()
				else -> startActivity(Intent(this, MyPhotosActivity::class.java))
			}
			"text", "long", "number" -> {
				val field = EditText(this).apply {
					setTextColor(T.text)
					val v = f.opt(key)
					setText(when { kind == "number" && v is Number && v.toDouble() > 0 -> "%.0f".format(if (key == "weight") v.toDouble() / 1000 else v.toDouble()); v is String -> v; else -> "" })
					inputType = if (kind == "number") InputType.TYPE_CLASS_NUMBER else if (kind == "long") InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES else InputType.TYPE_CLASS_TEXT
					if (kind == "long") minLines = 4
				}
				dialog().setTitle(L(title)).setView(field).setNegativeButton(L("Cancel"), null)
					.setPositiveButton(L("OK")) { _, _ ->
						val t = field.text.toString()
						if (kind == "number") {
							val n = t.toDoubleOrNull()
							f.put(key, if (n == null || n <= 0) JSONObject.NULL else if (key == "weight") n * 1000 else n)
						} else f.put(key, t.trim())
						changed()
					}.show()
			}
			"one" -> {
				val opts = ProfileFields.options(key)
				val names = (listOf(L("Not specified")) + opts.map { L(it.second) }).toTypedArray()
				val cur = opts.indexOfFirst { it.first.toString() == f.opt(key)?.toString() } + 1
				dialog().setTitle(L(title)).setSingleChoiceItems(names, cur) { d, i ->
					d.dismiss()
					f.put(key, if (i == 0) JSONObject.NULL else opts[i - 1].first)
					changed()
				}.show()
			}
			"many" -> {
				val opts = ProfileFields.options(key)
				if (opts.isEmpty()) { toast(L("Loading…")); return }
				val cur = f.optJSONArray(key) ?: JSONArray()
				val chosen = (0 until cur.length()).map { cur.opt(it).toString() }
				val on = BooleanArray(opts.size) { opts[it].first.toString() in chosen }
				dialog().setTitle(L(title)).setMultiChoiceItems(opts.map { L(it.second) }.toTypedArray(), on) { _, i, v -> on[i] = v }
					.setNegativeButton(L("Cancel"), null)
					.setPositiveButton(L("OK")) { _, _ -> f.put(key, JSONArray(opts.filterIndexed { i, _ -> on[i] }.map { it.first })); changed() }
					.show()
			}
		}
	}

	private fun send() {
		val f = form ?: return
		if (f.optDouble("age", 0.0) < 18) { toast(Lf("Between %.0f and %.0f", 18.0, 99.0)); return }
		save.alpha = 0.4f
		val sent = f.toString()
		Net.req("PUT", "/v3.1/me/profile", JSONObject(sent)) { r ->
			save.alpha = 1f
			if (r.error != null) { dialog().setTitle(L("Not saved")).setMessage(r.error + "\n" + L("Grindr also refuses some words in the name and the text.")).setPositiveButton(L("OK"), null).show(); return@req }
			saved = sent
			changed()
			toast(L("Saved"))
		}
	}

	/** Show that I travel: a plane replaces the green dot away from home. Off / On / Auto. */
	private fun pickTravel() {
		Net.req("GET", "/v1/visiting/settings") { r ->
			val current = (r.json as? JSONObject)?.optString("setting").orEmpty()
			val options = listOf("OFF" to "Off", "ON" to "On", "AUTO" to "Auto")
			val names = options.map { L(it.second) }.toTypedArray()
			val cur = options.indexOfFirst { it.first == current }
			dialog().setTitle(L("Show that I travel"))
				.setMessage(L("A plane replaces your green dot when you are away from home. Auto: Grindr decides from your position."))
				.setSingleChoiceItems(names, cur) { d, i ->
					d.dismiss()
					Net.req("PUT", "/v1/visiting/settings", mapOf("setting" to options[i].first)) { s ->
						if (s.error != null) toast(L("Failed") + " (${s.error})")
					}
				}.show()
		}
	}

	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (requestCode == HOME && resultCode == RESULT_OK && data != null) {
			val lat = data.getDoubleExtra("lat", 0.0)
			val lon = data.getDoubleExtra("lon", 0.0)
			Net.req("PUT", "/v1/visiting/home", mapOf("lat" to lat, "lon" to lon)) { r ->
				toast(if (r.error != null) L("Failed") + " (${r.error})" else L("Saved"))
			}
		}
	}

	companion object { private const val HOME = 61 }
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
		grid.addView(label(if (hashes.isEmpty()) L("No photos yet. Add one with +.") else L("Tap a photo to make it the main one or remove it. Grindr reviews new photos."), 13f, T.muted).apply { setPadding(dp(12), dp(12), dp(12), dp(12)) })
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
