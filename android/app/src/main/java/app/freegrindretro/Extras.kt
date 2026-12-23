package app.freegrindretro

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONArray
import org.json.JSONObject

/** Saved phrases, kept on the phone, as many as you like (FGPhrases). */
object Phrases {
	fun all(): List<String> = (Json.parse(Prefs.p.getString("fg.phrases", "")) as? JSONArray)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
	/** A phrase removed from the list is removed from the account too, so that the next sync does not bring it back. */
	fun save(list: List<String>) {
		val ids = ids()
		for (text in all()) if (text !in list) ids.remove(text)?.let { Net.req("DELETE", "/v3/me/prefs/phrases/" + android.net.Uri.encode(it)) }
		Prefs.p.edit().putString("fg.phrases", JSONArray(list).toString()).putString("fg.phrases.ids", JSONObject(ids as Map<*, *>).toString()).apply()
	}

	private fun ids(): HashMap<String, String> {
		val o = Json.parse(Prefs.p.getString("fg.phrases.ids", "")) as? JSONObject ?: return HashMap()
		return HashMap<String, String>().apply { for (k in o.keys()) put(k, o.optString(k)) }
	}

	/** Two-way, through the phrases Grindr keeps on the account (seen in its own app too):
	 *  both lists joined; a phrase deleted here is deleted there. Same as the iPhone. */
	fun sync() {
		if (!App.hasSession) return
		Prefs.p.edit().putLong("fg.phrases.synced", System.currentTimeMillis()).apply()
		Net.req("GET", "/v3/me/prefs") { r ->
			if (r.error != null) return@req
			val raw = (r.json as? JSONObject)?.opt("phrases")
			val items = when (raw) {
				is JSONArray -> (0 until raw.length()).mapNotNull { raw.optJSONObject(it) }
				is JSONObject -> raw.keys().asSequence().mapNotNull { raw.optJSONObject(it) }.toList()
				else -> emptyList()
			}
			val ids = HashMap<String, String>()
			val list = all().toMutableList()
			for (p in items) {
				val text = p.optString("phraseText").ifEmpty { p.optString("phrase") }.trim()
				val id = p.opt("phraseId")?.toString().orEmpty()
				if (text.isEmpty()) continue
				if (id.isNotEmpty()) ids[text] = id
				if (text !in list) list.add(text)   // from the other device, at the end
			}
			Prefs.p.edit().putString("fg.phrases", JSONArray(list).toString()).putString("fg.phrases.ids", JSONObject(ids as Map<*, *>).toString()).apply()
			// Grindr keeps saved phrases for its subscribers (402): then nothing is sent again;
			// the QR code carries them instead.
			if (Prefs.p.getBoolean("fg.phrases.paid", false)) return@req
			for (text in list) if (!ids.containsKey(text)) Net.req("POST", "/v3/me/prefs/phrases", mapOf("phrase" to text)) { a ->
				if (a.status == 402) { Prefs.p.edit().putBoolean("fg.phrases.paid", true).apply(); return@req }
				val id = (a.json as? JSONObject)?.opt("phraseId")?.toString().orEmpty()
				if (id.isNotEmpty()) {
					val now = ids()
					now[text] = id
					Prefs.p.edit().putString("fg.phrases.ids", JSONObject(now as Map<*, *>).toString()).apply()
				}
			}
		}
	}

	fun syncIfDue() { if (System.currentTimeMillis() - Prefs.p.getLong("fg.phrases.synced", 0) > 600_000) sync() }
	fun add(p: String) { val t = p.trim(); if (t.isNotEmpty() && t !in all()) save(all() + t) }
	private fun uses(): JSONObject = Json.parse(Prefs.p.getString("fg.phrases.uses", "")) as? JSONObject ?: JSONObject()
	fun used(p: String) { val u = uses(); u.put(p, u.optInt(p) + 1); Prefs.p.edit().putString("fg.phrases.uses", u.toString()).apply() }

	/** In the order chosen: mine (0), most used (1), A → Z (2). */
	fun sorted(): List<String> = when (Prefs.p.getInt("fg.phrases.order", 0)) {
		1 -> { val u = uses(); all().sortedByDescending { u.optInt(it) } }
		2 -> all().sortedBy { it.lowercase() }
		else -> all()
	}
}

/** Me › Saved phrases: add, edit, delete, reorder, and the order used in chats. */
class PhrasesActivity : Screen() {
	private lateinit var list: LinearLayout

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(L("Saved phrases"))
		barButton(bar, "plus") { edit(null) }
		list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(MATCH, MATCH))
		build()
	}

	private fun build() {
		list.removeAllViews()
		val order = LinearLayout(this).apply { setPadding(dp(12), dp(10), dp(12), dp(10)) }
		for ((i, t) in listOf(L("My order"), L("Most used"), L("A → Z")).withIndex()) {
			val on = Prefs.p.getInt("fg.phrases.order", 0) == i
			order.addView(label(t, 14f, if (on) T.accentText else T.text, true).apply {
				gravity = Gravity.CENTER
				background = rounded(if (on) T.accent else T.surface2, dp(15).toFloat())
				setOnClickListener { Prefs.p.edit().putInt("fg.phrases.order", i).apply(); build() }
			}, LinearLayout.LayoutParams(0, dp(32), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
		}
		list.addView(order)
		val all = Phrases.all()
		for ((i, p) in all.withIndex()) {
			val row = LinearLayout(this).apply {
				gravity = Gravity.CENTER_VERTICAL
				setBackgroundColor(T.surface)
				setPadding(dp(16), dp(10), dp(8), dp(10))
				setOnClickListener { edit(i) }
			}
			row.addView(label(p, 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
			if (i > 0) row.addView(label("▲", 16f, T.muted).apply { setPadding(dp(10), dp(4), dp(10), dp(4)); setOnClickListener { move(i, -1) } })
			row.addView(label("✕", 16f, T.danger).apply { setPadding(dp(10), dp(4), dp(6), dp(4)); setOnClickListener { Phrases.save(all.filterIndexed { n, _ -> n != i }); build() } })
			list.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
		}
		list.addView(label(if (all.isEmpty()) L("No saved phrases. Add one with +, or press and hold a message in a chat.") else L("Tap a phrase to put it in your message. They stay on this iPhone, as many as you like.").replace("iPhone", "Android"), 13f, T.muted).apply { setPadding(dp(16), dp(12), dp(16), dp(12)) })
	}

	private fun move(i: Int, by: Int) {
		val l = Phrases.all().toMutableList()
		val j = i + by
		if (j < 0 || j >= l.size) return
		l[i] = l[j].also { l[j] = l[i] }
		Phrases.save(l)
		build()
	}

	private fun edit(i: Int?) {
		val l = Phrases.all().toMutableList()
		val field = EditText(this).apply { setText(i?.let { l[it] }.orEmpty()); setTextColor(T.text) }
		dialog().setTitle(L("Saved phrase")).setView(field).setNegativeButton(L("Cancel"), null)
			.setPositiveButton(L("Save")) { _, _ ->
				val t = field.text.toString().trim()
				if (t.isEmpty()) return@setPositiveButton
				if (i == null) Phrases.add(t) else { l[i] = t; Phrases.save(l) }
				build()
			}.show()
	}
}

/** The maps app chosen in Me (FGMaps): only installed ones, plus the web and geo: for any app. */
object Maps {
	private val apps = listOf(
		Triple("google", "Google Maps", "com.google.android.apps.maps"),
		Triple("waze", "Waze", "com.waze"),
		Triple("osmand", "OsmAnd", "net.osmand"),
		Triple("organic", "Organic Maps", "app.organicmaps"),
		Triple("here", "HERE WeGo", "com.here.app.maps"),
		Triple("citymapper", "Citymapper", "com.citymapper.app.release"))

	fun choices(act: Activity): List<Pair<String, String>> {
		val pm = act.packageManager
		val installed = apps.filter { (_, _, pkg) -> try { pm.getPackageInfo(pkg, 0); true } catch (e: Exception) { false } }
		return listOf("ask" to L("Ask each time")) + installed.map { it.first to it.second } + listOf("web" to L("Google Maps (website)"))
	}

	fun name(act: Activity): String {
		val k = Prefs.p.getString("fg.maps", "ask") ?: "ask"
		return choices(act).firstOrNull { it.first == k }?.second ?: L("Ask each time")
	}

	fun open(act: Activity, lat: Double, lon: Double, label: String) {
		val k = Prefs.p.getString("fg.maps", "ask") ?: "ask"
		val geo = Uri.parse("geo:$lat,$lon?q=$lat,$lon(" + Uri.encode(label.ifEmpty { L("Location") }) + ")")
		val intent = when (k) {
			"web" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$lat,$lon"))
			"ask" -> Intent.createChooser(Intent(Intent.ACTION_VIEW, geo), L("Open with"))
			else -> Intent(Intent.ACTION_VIEW, geo).setPackage(apps.firstOrNull { it.first == k }?.third)
		}
		try { act.startActivity(intent) } catch (e: Exception) {
			try { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$lat,$lon"))) } catch (x: Exception) { act.toast(L("No maps app")) }
		}
	}
}

/** Me › Check for updates: the latest release on GitHub, offered when different from this one. */
object Updates {
	fun check(act: Activity) {
		act.toast(L("Checking…"))
		Net.bg {
			val text = try {
				val c = java.net.URL("https://api.github.com/repos/1992Ade/freegrindretro/releases/latest").openConnection() as java.net.HttpURLConnection
				c.connectTimeout = 10000; c.readTimeout = 10000
				c.inputStream.bufferedReader().readText()
			} catch (e: Exception) { "" }
			val tag = (Json.parse(text) as? JSONObject)?.optString("tag_name").orEmpty().removePrefix("v")
			val mine = try { act.packageManager.getPackageInfo(act.packageName, 0).versionName } catch (e: Exception) { "" }
			Net.ui {
				if (tag.isEmpty()) act.toast(L("Could not check for updates"))
				else if (tag == mine) act.toast(L("You have the latest version."))
				else act.dialog().setTitle(Lf("Version %@ is available", tag)).setMessage(L("Download the .apk for your phone from the release page (universal if unsure)."))
					.setNegativeButton(L("Later"), null)
					.setPositiveButton(L("Open")) { _, _ -> act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/1992Ade/freegrindretro/releases/latest"))) }
					.show()
			}
		}
	}
}
