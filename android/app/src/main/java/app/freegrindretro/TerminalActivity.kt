package app.freegrindretro

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Command center, the same commands as Open Grind / the iPhone app (FGTerminal):
 *   #12345           open a profile by its ID
 *   ?online=true&…   filter the grid (values by number or by name)
 *   /messages        go to a screen
 *   @u09tvw          move to a geohash
 */
class TerminalActivity : Screen() {

	private data class Line(val title: String, val detail: String, val run: (() -> Unit)?)

	private var rows: List<Line> = emptyList()
	private lateinit var command: EditText
	private lateinit var table: RecyclerView

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		bar(L("Terminal"))
		command = EditText(this).apply {
			hint = L("Type a command…")
			setHintTextColor(T.muted); setTextColor(T.text)
			typeface = Typeface.MONOSPACE
			setSingleLine()
			inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
			imeOptions = EditorInfo.IME_ACTION_GO
			background = rounded(T.surface2, dp(10).toFloat(), dp(1), T.border)
			setPadding(dp(14), dp(10), dp(14), dp(10))
			addTextChangedListener(object : TextWatcher {
				override fun afterTextChanged(s: Editable?) = changed()
				override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
				override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
			})
			setOnEditorActionListener { _, _, _ -> rows.firstOrNull { it.run != null }?.run?.invoke(); true }
		}
		root.addView(LinearLayout(this).apply {
			setBackgroundColor(T.surface); setPadding(dp(10), dp(10), dp(10), dp(8))
			addView(command, LinearLayout.LayoutParams(MATCH, WRAP))
		}, LinearLayout.LayoutParams(MATCH, WRAP))
		table = RecyclerView(this).apply {
			layoutManager = LinearLayoutManager(this@TerminalActivity)
			adapter = Rows()
		}
		root.addView(table, LinearLayout.LayoutParams(MATCH, 0, 1f))
		changed()
		command.requestFocus()
	}

	private fun fill(text: String) {
		command.setText(text); command.setSelection(text.length); command.requestFocus()
	}

	private fun changed() {
		val q = command.text?.toString()?.trim().orEmpty()
		rows = if (q.isEmpty()) {
			listOf(
				Line("#   " + L("Open a profile by its ID"), "#123456789") { fill("#") },
				Line("?   " + L("Filter the grid"), "?online=true&age=25-40&position=top") { fill("?") },
				Line("/   " + L("Go to a screen"), "/messages") { fill("/") },
				Line("@   " + L("Move to a geohash"), "@u09tvw") { fill("@") },
			)
		} else {
			val arg = q.substring(1)
			when (q[0]) {
				'#' -> profileRows(arg)
				'?' -> filterRows(arg)
				'/' -> screenRows(arg)
				'@' -> placeRows(arg)
				else -> if (q.all { it.isDigit() }) profileRows(q)
					else listOf(Line(L("Unknown command"), "#  ?  /  @", null))
			}
		}
		table.adapter?.notifyDataSetChanged()
	}

	private fun profileRows(arg: String): List<Line> {
		if (arg.isEmpty()) return listOf(Line(L("Type the ID of the profile"), "#123456789", null))
		if (!arg.all { it.isDigit() }) return listOf(Line(L("An ID only has digits"), "", null))
		return listOf(Line(Lf("Open profile %@", arg), "", {
			startActivity(Intent(this, ProfileActivity::class.java).putExtra("id", arg)); finish()
		}))
	}

	private fun screenRows(arg: String): List<Line> {
		val screens = listOf("explorer" to "Explorer", "right-now" to "Right Now", "interest" to "Interest", "messages" to "Chats", "me" to "Me")
		val indices = listOf(0, 1, 2, 3, 4)   // tab order in MainActivity
		val a = arg.lowercase()
		val out = ArrayList<Line>()
		screens.forEachIndexed { i, (slug, title) ->
			if (a.isNotEmpty() && !slug.startsWith(a) && !L(title).lowercase().startsWith(a)) return@forEachIndexed
			out.add(Line(L(title), "/$slug") { MainActivity.go(indices[i]); finish() })
		}
		return out.ifEmpty { listOf(Line(L("Unknown screen"), "", null)) }
	}

	private fun placeRows(arg: String): List<Line> {
		val out = ArrayList<Line>()
		val hash = arg.lowercase()
		val valid = hash.isNotEmpty() && hash.length <= 12 && hash.all { it in "0123456789bcdefghjkmnpqrstuvwxyz" }
		if (valid) {
			val (lat, lon) = try { Geo.decode(hash) } catch (e: Throwable) { 0.0 to 0.0 }
			out.add(Line(Lf("Move to %@", hash), "%.4f, %.4f".format(lat, lon)) {
				Geo.setManual(lat, lon, hash); MainActivity.reloadGridNow(); finish()
			})
		} else if (hash.isNotEmpty()) {
			out.add(Line(L("Not a valid geohash"), "", null))
		}
		Geo.hash()?.takeIf { it.isNotEmpty() }?.let { now ->
			out.add(Line(L("Copy my current position"), now) {
				(getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
					.setPrimaryClip(android.content.ClipData.newPlainText("geohash", now))
				toast(L("Copied") + ": " + now)
			})
		}
		return out
	}

	// MARK: filters

	private val booleanKeys = mapOf(
		"onlineonly" to "onlineOnly", "online" to "onlineOnly", "favorites" to "favorites", "favorite" to "favorites", "fav" to "favorites",
		"rightnow" to "rightNow", "right-now" to "rightNow", "rn" to "rightNow", "fresh" to "fresh",
		"notrecentlychatted" to "notRecentlyChatted", "haventchattedtoday" to "notRecentlyChatted",
		"photoonly" to "photoOnly", "hasphotos" to "photoOnly", "faceonly" to "faceOnly", "facepics" to "faceOnly", "face" to "faceOnly",
		"hasalbum" to "hasAlbum", "hasalbums" to "hasAlbum", "album" to "hasAlbum", "albums" to "hasAlbum")

	private val listKeys = mapOf(
		"sexualpositions" to "sexualPositions", "positions" to "sexualPositions", "position" to "sexualPositions",
		"tribes" to "tribes", "tribe" to "tribes", "bodytypes" to "bodyTypes", "bodytype" to "bodyTypes", "body" to "bodyTypes",
		"relationshipstatuses" to "relationshipStatuses", "relationshipstatus" to "relationshipStatuses", "relationship" to "relationshipStatuses",
		"nsfwpics" to "nsfwPics", "nsfw" to "nsfwPics", "lookingfor" to "lookingFor", "looking" to "lookingFor",
		"meetat" to "meetAt", "meet" to "meetAt", "sexualhealth" to "sexualHealth", "health" to "sexualHealth")

	// name -> (minKey, maxKey, lo, hi, multiplier)
	private val rangeKeys = mapOf(
		"age" to Quint("ageMin", "ageMax", 18.0, 99.0, 1.0),
		"height" to Quint("heightCmMin", "heightCmMax", 121.0, 241.0, 1.0),
		"weight" to Quint("weightGramsMin", "weightGramsMax", 41.0, 272.0, 1000.0))

	private data class Quint(val lo: String, val hi: String, val min: Double, val max: Double, val mult: Double)

	private fun filterRows(arg: String): List<Line> {
		if (arg.isEmpty()) return listOf(
			Line(L("Type a query"), "?online=true&age=25-40&position=top,versatile", null),
			Line(L("Remove all filters"), "") { Filters.set(false, JSONObject()); MainActivity.reloadGridNow(); finish() })
		val draft = JSONObject()
		val out = ArrayList<Line>()
		var valid = 0; var invalid = 0
		for (part in arg.split("&")) {
			if (part.isEmpty()) continue
			val eq = part.indexOf('=')
			val key = if (eq < 0) part else part.substring(0, eq)
			var value = if (eq < 0) "" else part.substring(eq + 1)
			value = try { java.net.URLDecoder.decode(value, "UTF-8") } catch (e: Throwable) { value }
			val problem = apply(key.lowercase(), value, draft)
			if (problem == null) valid++ else invalid++
			out.add(Line("${if (problem == null) "✓" else "✗"} $key = $value", problem ?: "", null))
		}
		if (valid > 0 && invalid == 0) {
			out.add(0, Line(Lf("Apply %ld filter(s)", valid.toLong()), "") { Filters.set(false, draft); MainActivity.reloadGridNow(); finish() })
		} else if (invalid > 0) {
			out.add(0, Line(L("Fix the filters marked ✗ to apply"), "", null))
		}
		return out
	}

	/** Writes one key=value into [draft]; returns an error string, or null when applied. */
	private fun apply(key: String, value: String, draft: JSONObject): String? {
		val v = value.trim().lowercase()
		booleanKeys[key]?.let { stored ->
			when (v) {
				"true", "1" -> draft.put(stored, true)
				"false", "0" -> {}
				else -> return L("Expected true or false")
			}
			return null
		}
		rangeKeys.forEach { (name, r) ->
			val ends: List<String>? = when (key) {
				name -> value.split("-").also { if (it.size != 2) return L("Use min-max, e.g. 25-40") }
				r.lo.lowercase() -> listOf(value, "")
				r.hi.lowercase() -> listOf("", value)
				else -> null
			}
			if (ends != null) {
				val raw = key != name && r.mult > 1   // weightGramsMin takes grams directly
				var any = false
				val keys = listOf(r.lo, r.hi)
				for (i in 0..1) {
					val e = ends[i].trim()
					if (e.isEmpty()) continue
					if (!e.all { it.isDigit() }) return L("Not a number")
					val n = e.toDouble() / (if (raw) r.mult else 1.0)
					if (n < r.min || n > r.max) return Lf("Between %.0f and %.0f", r.min * (if (raw) r.mult else 1.0), r.max * (if (raw) r.mult else 1.0))
					draft.put(keys[i], Math.round(n * r.mult))
					any = true
				}
				return if (any) null else L("No value")
			}
		}
		val parts = value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
		listKeys[key]?.let { listKey ->
			val options = Filters.lists.firstOrNull { it.first == listKey }?.third ?: emptyList()
			val ids = JSONArray()
			for (t in parts) {
				val tl = t.lowercase()
				val found = options.firstOrNull { it.first.toString() == tl || it.second.lowercase() == tl || L(it.second).lowercase() == tl }
					?: return Lf("Unknown value: %@", t)
				ids.put(found.first)
			}
			if (ids.length() == 0) return L("No value")
			draft.put(listKey, ids)
			return null
		}
		if (key == "genders" || key == "gender") {
			val ids = JSONArray()
			for (t in parts) { if (!t.all { it.isDigit() }) return L("Genders take numbers"); ids.put(t.toInt()) }
			if (ids.length() == 0) return L("No value")
			draft.put("genders", ids); return null
		}
		if (key == "tags" || key == "tag") {
			if (parts.isEmpty()) return L("No value")
			draft.put("tags", JSONArray(parts)); return null
		}
		return L("Unknown filter")
	}

	private inner class Holder(val box: LinearLayout) : RecyclerView.ViewHolder(box) {
		val title = TextView(box.context)
		val detail = TextView(box.context).apply { typeface = Typeface.MONOSPACE; textSize = 12f; setTextColor(T.muted) }
		init {
			box.orientation = LinearLayout.VERTICAL
			box.setPadding(dp(16), dp(12), dp(16), dp(12))
			title.textSize = 15f
			box.addView(title); box.addView(detail)
		}
	}

	private inner class Rows : RecyclerView.Adapter<Holder>() {
		override fun getItemCount() = rows.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
			Holder(LinearLayout(parent.context).apply { layoutParams = RecyclerView.LayoutParams(MATCH, WRAP) })
		override fun onBindViewHolder(h: Holder, position: Int) {
			val r = rows[position]
			h.title.text = r.title
			h.title.setTextColor(if (r.run != null) T.text else T.muted)
			h.detail.text = r.detail
			h.detail.visibility = if (r.detail.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
			h.box.isClickable = r.run != null
			h.box.setOnClickListener { r.run?.invoke() }
		}
	}
}
