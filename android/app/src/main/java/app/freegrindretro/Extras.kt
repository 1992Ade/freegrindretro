package app.freegrindretro

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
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

/** Me › Saved phrases: add, a tap to edit, a swipe to the left to delete, the handle to put them
 *  in my order (FGPhrasesViewController). The order used in chats is chosen in the sheet. */
class PhrasesActivity : Screen() {
	private lateinit var list: RecyclerView
	private lateinit var help: android.widget.TextView
	private val phrases = ArrayList<String>()
	private var helper: androidx.recyclerview.widget.ItemTouchHelper? = null

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		barButton(bar(L("Saved phrases")), "plus", label = L("Add")) { edit(null) }
		help = label("", 13f, T.muted).justified().apply { setPadding(dp(16), dp(12), dp(16), dp(10)) }
		root.addView(help, LinearLayout.LayoutParams(MATCH, WRAP))
		list = RecyclerView(this)
		list.layoutManager = LinearLayoutManager(this)
		list.adapter = Rows()
		root.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
		helper = swipeAway(list, L("Delete"), T.danger, drag = { from, to -> phrases.add(to, phrases.removeAt(from)); Phrases.save(phrases.toList()) }) { i ->
			phrases.removeAt(i)
			Phrases.save(phrases.toList())
			list.adapter?.notifyItemRemoved(i)
			explain()
		}
		fill()
	}

	private fun fill() {
		phrases.clear(); phrases.addAll(Phrases.all())
		list.adapter?.notifyDataSetChanged()
		explain()
	}

	private fun explain() {
		help.text = if (phrases.isEmpty()) L("No saved phrases. Add one with +, or press and hold a message in a chat.")
			else L("Tap a phrase to change it, swipe it to the left to delete it, drag it by its handle to put it elsewhere.")
	}

	private class Row(v: LinearLayout, val text: android.widget.TextView, val handle: android.widget.ImageView) : RecyclerView.ViewHolder(v)

	private inner class Rows : RecyclerView.Adapter<Row>() {
		override fun getItemCount() = phrases.size
		override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): Row {
			val c = parent.context
			val text = c.label("", 16f, T.text).apply { setPadding(dp(16), dp(12), dp(8), dp(12)) }
			val handle = android.widget.ImageView(c).apply {
				setImageDrawable(c.icon("handle", T.muted)); setPadding(dp(12), dp(12), dp(12), dp(12)); contentDescription = L("Move")
			}
			val line = LinearLayout(c).apply {
				gravity = Gravity.CENTER_VERTICAL
				addView(text, LinearLayout.LayoutParams(0, WRAP, 1f))
				addView(handle, LinearLayout.LayoutParams(dp(48), dp(48)))
			}
			val box = LinearLayout(c).apply {
				orientation = LinearLayout.VERTICAL
				layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
				background = pressable(T.surface)
				addView(line)
				addView(android.view.View(c).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1).apply { leftMargin = dp(16) })
			}
			val row = Row(box, text, handle)
			box.setOnClickListener { if (row.adapterPosition >= 0) edit(row.adapterPosition) }
			@Suppress("ClickableViewAccessibility")
			handle.setOnTouchListener { _, e -> if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) helper?.startDrag(row); false }
			return row
		}
		override fun onBindViewHolder(h: Row, position: Int) { h.text.text = phrases[position] }
	}

	private fun edit(i: Int?) {
		val field = field(text = i?.let { phrases[it] }.orEmpty(), lines = 2).apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
		dialog().setTitle(L("Saved phrase")).setView(boxed(field)).setNegativeButton(L("Cancel"), null)
			.setPositiveButton(L("Save")) { _, _ ->
				val t = field.text.toString().trim()
				if (t.isEmpty()) return@setPositiveButton
				if (i == null) Phrases.add(t) else { phrases[i] = t; Phrases.save(phrases.toList()) }
				fill()
			}.show()
	}
}

/** The saved phrases, in a sheet from the bottom only as tall as they need (FGPhraseSheet):
 *  the order, "Edit", and a tap puts the phrase in the message. */
class PhraseSheet(private val act: Activity, private val pick: (String) -> Unit) {
	fun show() {
		val d = android.app.Dialog(act, android.R.style.Theme_Translucent_NoTitleBar)
		val card = LinearLayout(act).apply {
			orientation = LinearLayout.VERTICAL
			val r = act.dp(16).toFloat()
			background = android.graphics.drawable.GradientDrawable().apply { setColor(T.surface); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
			isClickable = true
		}
		card.addView(android.view.View(act).apply { background = rounded(T.border, act.dp(3).toFloat()) }, LinearLayout.LayoutParams(act.dp(36), act.dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = act.dp(8) })
		val head = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(act.dp(16), act.dp(8), act.dp(8), 0) }
		head.addView(act.label(L("Saved phrases"), 17f, T.text).apply { typeface = RowCell.MEDIUM }, LinearLayout.LayoutParams(0, WRAP, 1f))
		head.addView(act.label(L("Edit"), 16f, T.accent).apply {
			setPadding(act.dp(8), act.dp(6), act.dp(8), act.dp(6))
			setOnClickListener { d.dismiss(); act.startActivity(Intent(act, PhrasesActivity::class.java)) }
		})
		card.addView(head)
		val none = Phrases.all().isEmpty()
		card.addView(act.label(if (none) L("No saved phrases. Add one with +, or press and hold a message in a chat.") else L("Tap a phrase to put it in your message. They stay on this phone, as many as you like."), 13f, T.muted)
			.justified().apply { setPadding(act.dp(16), act.dp(4), act.dp(16), act.dp(10)) })
		val rows = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		fun fill() {
			rows.removeAllViews()
			for ((i, p) in Phrases.sorted().withIndex()) {
				if (i > 0) rows.addView(android.view.View(act).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1).apply { leftMargin = act.dp(16) })
				rows.addView(act.label(p, 16f, T.text).apply {
					setPadding(act.dp(16), act.dp(12), act.dp(16), act.dp(12))
					background = pressable(T.surface)
					setOnClickListener { Phrases.used(p); d.dismiss(); pick(p) }
				}, LinearLayout.LayoutParams(MATCH, WRAP))
			}
		}
		if (Phrases.all().size > 1) {
			val order = Segment(act, listOf(L("My order"), L("Most used"), L("A → Z"))) { Prefs.p.edit().putInt("fg.phrases.order", it).apply(); fill() }
			order.selected = Prefs.p.getInt("fg.phrases.order", 0)
			card.addView(order, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = act.dp(16); bottomMargin = act.dp(8) })
		}
		fill()
		// No taller than two thirds of the screen: then the phrases scroll.
		val most = act.resources.displayMetrics.heightPixels * 2 / 3
		card.addView(object : android.widget.ScrollView(act) {
			override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, android.view.View.MeasureSpec.makeMeasureSpec(most, android.view.View.MeasureSpec.AT_MOST))
		}.apply { addView(rows) }, LinearLayout.LayoutParams(MATCH, WRAP))
		card.addView(android.view.View(act), LinearLayout.LayoutParams(MATCH, act.dp(8)))
		val dim = android.widget.FrameLayout(act).apply { setOnClickListener { d.dismiss() } }
		dim.addView(card, android.widget.FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
		d.setContentView(dim)
		d.window?.apply {
			setLayout(MATCH, MATCH)
			setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))
			addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND); setDimAmount(0.35f)
			setWindowAnimations(android.R.style.Animation_InputMethod)   // rises from the bottom
		}
		d.show()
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

	private fun installed(act: Activity) = apps.filter { (_, _, pkg) -> try { act.packageManager.getPackageInfo(pkg, 0); true } catch (e: Exception) { false } }

	fun choices(act: Activity): List<Pair<String, String>> =
		installed(act).map { it.first to it.second } + listOf("web" to L("Google Maps (website)"), "ask" to L("Ask each time"), "app" to L("In the app"))

	/** The app chosen in Me, if still installed; else Google Maps, else the app's own map (as on the iPhone). */
	fun choice(act: Activity): String {
		val here = choices(act).map { it.first }
		val saved = Prefs.p.getString("fg.maps", null)
		return if (saved != null && saved in here) saved else if ("google" in here) "google" else "app"
	}

	fun name(act: Activity): String {
		val k = choice(act)
		return choices(act).firstOrNull { it.first == k }?.second.orEmpty()
	}

	fun open(act: Activity, lat: Double, lon: Double, label: String, with: String? = null) {
		val k = with ?: choice(act)
		if (k == "app") { PlaceActivity.open(act, lat, lon, label); return }
		val geo = Uri.parse("geo:$lat,$lon?q=$lat,$lon(" + Uri.encode(label.ifEmpty { L("Location") }) + ")")
		val intent = when (k) {
			"web" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$lat,$lon"))
			"ask" -> Intent.createChooser(Intent(Intent.ACTION_VIEW, geo), L("Open with"))
			else -> Intent(Intent.ACTION_VIEW, geo).setPackage(apps.firstOrNull { it.first == k }?.third)
		}
		// The app refused (removed, or another format): the app's own map.
		try { act.startActivity(intent) } catch (e: Exception) { PlaceActivity.open(act, lat, lon, label) }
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
