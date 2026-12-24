package app.freegrindretro

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject

/** One profile: photos, text, details; chat and favorite. */
class ProfileActivity : Screen() {
	companion object {
		// The grid's profile order, so a horizontal swipe can page to the next/previous
		// profile — the neighbours are the grid rows, like Open Grind's ProfilePager.
		var order: List<String> = emptyList()
	}
	private lateinit var id: String
	private val photos = ArrayList<String>()
	private lateinit var column: LinearLayout
	private lateinit var star: ImageView
	private var favorite = false
	private var name = ""
	private val tapViews = ArrayList<View>()
	private var rightNowPost: JSONObject? = null
	private var lastProfile: JSONObject? = null
	// Grindr keeps a private note (free text + a phone-number field) per favorite.
	// null = not loaded, empty JSONObject = loaded but nothing to show.
	private var note: JSONObject? = null

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		id = intent.getStringExtra("id") ?: ""
		val bar = bar("")
		// Hide, block, report (not on my own profile); plus Private note when the profile is favorited.
		if (id != App.me) barButton(bar, "more") {
			Actions.menu(this, id, name, false, onNote = if (favorite) { -> editNote() } else null) { finish() }
		}
		column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		val scroller = ScrollView(this).apply { addView(column) }
		// A firm horizontal swipe on the profile body pages to the neighbouring
		// profile in the grid order (the photo carousel keeps its own swipes).
		val swipe = android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
			override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, vx: Float, vy: Float): Boolean {
				if (e1 == null) return false
				val dx = e2.x - e1.x; val dy = e2.y - e1.y
				if (Math.abs(dx) < dp(72) || Math.abs(dx) < Math.abs(dy) * 1.6f || Math.abs(vx) < 400) return false
				go(if (dx < 0) 1 else -1)   // swipe left → next, swipe right → previous
				return true
			}
		})
		scroller.setOnTouchListener { _, e -> swipe.onTouchEvent(e); false }
		root.addView(scroller, LinearLayout.LayoutParams(MATCH, 0, 1f))
		star = ImageView(this)
		if (id != App.me) root.addView(actions(), LinearLayout.LayoutParams(MATCH, dp(48)).apply { setMargins(dp(16), dp(8), dp(16), dp(12)) })
		else {
			// My own profile, as others see it: edit instead of chat and taps.
			val row = LinearLayout(this)
			row.addView(button(L("Edit profile")) { startActivity(Intent(this, ProfileEditActivity::class.java)) }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(8) })
			row.addView(button(L("My photos"), false) { startActivity(Intent(this, MyPhotosActivity::class.java)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
			root.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(16), dp(8), dp(16), dp(12)) })
		}
		load()
	}

	/** Favourite (round) on the left, the three taps in one pill with thin
	 *  separators, Message on the right with the chat's send arrow. */
	private fun actions(): LinearLayout {
		val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
		star.apply {
			scaleType = ImageView.ScaleType.CENTER_INSIDE
			background = rounded(T.surface2, dp(24).toFloat(), dp(1), T.border)
			contentDescription = L("Favorite")
			setOnClickListener { toggleFavorite() }
		}
		row.addView(star, LinearLayout.LayoutParams(dp(48), dp(48)))
		val pill = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			background = rounded(T.surface2, dp(24).toFloat(), dp(1), T.border)
		}
		val kinds = listOf(L("Friendly"), L("Hot"), L("Looking"))
		for ((i, emoji) in listOf("👋", "🔥", "😈").withIndex()) {
			if (i > 0) pill.addView(View(this).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(1, dp(24)))
			val b = label(emoji, 22f).apply {
				gravity = Gravity.CENTER
				contentDescription = "${L("Tap")} : ${kinds[i]}"
				setOnClickListener { v -> sendTap(i, v) }
			}
			tapViews.add(b)
			pill.addView(b, LinearLayout.LayoutParams(0, MATCH, 1f))
		}
		paintTaps()
		SentTaps.refresh { paintTaps() }
		row.addView(pill, LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(10); rightMargin = dp(10) })
		row.addView(ImageView(this).apply {
			setImageDrawable(icon("send", T.accentFillText))
			scaleType = ImageView.ScaleType.CENTER_INSIDE
			background = rounded(T.accentFill, dp(24).toFloat())
			contentDescription = L("Message")
			setOnClickListener { startActivity(Intent(this@ProfileActivity, ChatActivity::class.java).putExtra("profile", id).putExtra("name", name)) }
		}, LinearLayout.LayoutParams(dp(84), dp(48)))
		return row
	}

	/** The tap I sent stays lit until Grindr lets me tap again (24 hours), as in Grindr. */
	private fun paintTaps() {
		val sent = SentTaps.typeTo(id)
		for ((i, v) in tapViews.withIndex()) {
			val lit = sent == i
			v.background = if (lit) rounded((T.accent and 0x00ffffff) or 0x59000000, dp(24).toFloat()) else null
			v.alpha = if (sent < 0 || lit) 1f else 0.4f
			v.isSelected = lit
		}
	}

	/** Grindr answers 425 while the last tap is less than 24 hours old: say when, no error. */
	private fun explainTapWait(): Boolean {
		val until = SentTaps.expiryTo(id) ?: return false
		val today = android.text.format.DateUtils.isToday(until)
		val flags = android.text.format.DateUtils.FORMAT_SHOW_TIME or (if (today) 0 else android.text.format.DateUtils.FORMAT_SHOW_DATE)
		val whenText = android.text.format.DateUtils.formatDateTime(this, until, flags)
		android.app.AlertDialog.Builder(this).setTitle(L("Tap already sent"))
			.setMessage(Lf("Grindr allows one tap per person every 24 hours. You can tap again from %@.", whenText))
			.setPositiveButton(L("OK"), null).show()
		return true
	}

	/** One of the three taps, sent at once as in Grindr. */
	private fun sendTap(type: Int, v: View) {
		if (explainTapWait()) return
		v.isEnabled = false
		Net.req("POST", "/v2/taps/add", mapOf("recipientId" to (id.toLongOrNull() ?: 0L), "tapType" to type)) { r ->
			v.isEnabled = true
			if (r.status == 425) {
				// Sent from elsewhere (Grindr, another device): light it now, then ask Grindr which one.
				SentTaps.sent(type, id)
				paintTaps()
				SentTaps.refresh { paintTaps() }
				explainTapWait()
				return@req
			}
			if (r.error != null) { toast(L("Tap failed") + " (${r.error})"); return@req }
			SentTaps.sent(type, id)
			paintTaps()
			toast(if (r.json.flag("isMutual")) L("It's mutual!") else L("Tap sent"))
		}
	}

	/** The Right Now post on the profile: its text, whether they can host, how long ago. */
	private fun rightNowCard(post: JSONObject): View {
		val card = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(12), dp(10), dp(12), dp(10))
			background = rounded(T.surface2, dp(12).toFloat(), dp(1), T.accent)
		}
		val meta = arrayListOf(L("Right Now"))
		if (post.flag("hosting")) meta.add(L("Can host"))
		People.ago(post.num("posted")).takeIf { it.isNotEmpty() }?.let { meta.add(it) }
		card.addView(label(meta.joinToString(" · "), 13f, T.accent, true))
		post.str("text").takeIf { it.isNotEmpty() }?.let { card.addView(label(it, 15f, T.text).apply { setPadding(0, dp(4), 0, 0) }) }
		return card
	}

	/** Open the profile [delta] steps away in the grid order, if there is one. */
	private fun go(delta: Int) {
		val i = order.indexOf(id)
		if (i < 0) return
		val target = order.getOrNull(i + delta) ?: return
		if (target == id || target == App.me) return
		startActivity(Intent(this, ProfileActivity::class.java).putExtra("id", target))
		finish()
		overridePendingTransition(0, 0)
	}

	private fun load() {
		Net.req("GET", "/v7/profiles/$id") { r ->
			val p = r.json.objects("profiles").firstOrNull()
			if (p == null) {
				toast(r.error ?: L("Could not load the profile"))
				return@req
			}
			People.learn(p)
			if (id != App.me) Net.req("POST", "/v5/views/$id", mapOf("source" to "UNKNOWN", "foundVia" to JSONObject.NULL))
			lastProfile = p
			show(p)
		}
		// Their Right Now post: {post: {...}}, 404 when there is none.
		if (id != App.me) Net.req("GET", "/v3/rightnow/profiles/$id") { r ->
			val post = (r.json as? JSONObject)?.optJSONObject("post")?.takeIf { !it.optBoolean("hidden") } ?: return@req
			rightNowPost = post
			lastProfile?.let { show(it) }
		}
	}

	private fun show(p: JSONObject) {
		column.removeAllViews()
		name = p.str("displayName")
		(root.getChildAt(0) as LinearLayout).getChildAt(1).let { (it as android.widget.TextView).text = name }
		favorite = People.favorite(id) ?: p.flag("isFavorite")
		paintStar()
		// Private note: Grindr keeps one per favorite. Fetch on first show if still unknown.
		if (favorite && note == null && id != App.me) loadNote()
		photos.clear()
		for (m in p.objects("medias")) m.str("mediaHash").takeIf { it.isNotEmpty() }?.let { photos.add(Img.full(it)) }
		val pager = RecyclerView(this)
		pager.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
		PagerSnapHelper().attachToRecyclerView(pager)
		pager.adapter = Photos()
		val side = resources.displayMetrics.widthPixels
		column.addView(pager, LinearLayout.LayoutParams(MATCH, side))

		val info = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(16), dp(12), dp(16), dp(16))
		}
		val age = p.num("age").toInt()
		val nameAndAge = if (age > 0 && p.flag("showAge")) "$name, $age" else name
		val nameRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
		nameRow.addView(label(nameAndAge, 22f, T.text, true), LinearLayout.LayoutParams(0, WRAP, 1f))
		// Private note: shown next to the name for favorites, like iOS. Tap to edit.
		if (favorite && id != App.me) {
			val n = note
			val text = n?.optString("notes")?.takeIf { it.isNotEmpty() }
				?: n?.optString("phoneNumber")?.takeIf { it.isNotEmpty() }
				?: L("Note")
			val noteBtn = label("✎ $text", 13f, T.accent).apply {
				setSingleLine()
				ellipsize = android.text.TextUtils.TruncateAt.END
				setPadding(dp(8), dp(4), dp(8), dp(4))
				background = rounded(T.surface2, dp(10).toFloat(), dp(1), T.border)
				contentDescription = L("Private note")
				setOnClickListener { editNote() }
			}
			nameRow.addView(noteBtn, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8) })
		}
		info.addView(nameRow, LinearLayout.LayoutParams(MATCH, WRAP))
		// Right under the name, the physical summary Grindr's official app also
		// shows: Position · Height · Weight. Each is omitted if the profile has
		// no value for it. Mirrors the summary line added to FGBrowse on iOS.
		val stats = ArrayList<String>()
		Fields.text(p, "sexualPosition").takeIf { it.isNotEmpty() }?.let { stats.add(it) }
		val imperial = Prefs.p.getBoolean("fg.imperial", false)
		val cm = p.num("height")
		val kg = p.num("weight") / 1000
		if (cm > 0) stats.add(if (imperial) { val inches = Math.round(cm / 2.54).toInt(); "${inches / 12}'${inches % 12}\"" } else "%.0f cm".format(cm))
		if (kg > 0) stats.add(if (imperial) "%.0f lb".format(kg * 2.20462) else "%.0f kg".format(kg))
		if (stats.isNotEmpty()) info.addView(label(stats.joinToString(" · "), 14f, T.muted).apply { setPadding(0, dp(4), 0, 0) })
		val facts = ArrayList<String>()
		val seen = maxOf(p.num("seen"), p.num("lastOnline"))
		if (People.isOnline(p)) facts.add(L("Online")) else if (seen > 0) facts.add(Lf("Seen %@ ago", People.ago(seen)))
		if (p.has("distance")) facts.add(People.distance(p.num("distance")))
		if (People.rightNowIn(p) == true) facts.add(L("Right Now active"))
		if (p.flag("isNew")) facts.add(L("Joined recently"))
		if (facts.isNotEmpty()) info.addView(label(facts.joinToString(" · "), 14f, T.muted).apply { setPadding(0, dp(4), 0, 0) })
		rightNowPost?.let { info.addView(rightNowCard(it), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) }) }
		val about = p.str("aboutMe")
		if (about.isNotEmpty()) info.addView(label(about, 15f, T.text).apply { setPadding(0, dp(12), 0, 0) })
		for ((field, value) in Fields.lines(p)) {
			val line = LinearLayout(this).apply { setPadding(0, dp(8), 0, 0) }
			line.addView(label(field, 14f, T.muted), LinearLayout.LayoutParams(dp(130), WRAP))
			line.addView(label(value, 14f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
			info.addView(line)
		}
		// Albums this person shared with me.
		if (id != App.me) {
			val albumsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
			info.addView(albumsBox)
			Net.req("GET", "/v2/albums/shares/$id") { r ->
				val albums = r.json.objects("albums")
				if (albums.isEmpty()) return@req
				albumsBox.addView(label(L("Albums shared with you"), 17f, T.text, true).apply { setPadding(0, dp(16), 0, dp(6)) })
				for (a in albums) {
					val aid = a.str("albumId")
					val n = a.num("contentCount.imageCount").toInt() + a.num("contentCount.videoCount").toInt()
					albumsBox.addView(button(a.str("albumName").ifEmpty { L("Album") } + (if (n > 0) " ($n)" else ""), false) {
						startActivity(Intent(this, AlbumActivity::class.java).putExtra("id", aid).putExtra("mine", false).putExtra("title", name).putExtra("owner", id))
					}, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
				}
			}
		}
		People.createdEstimate(id)?.let { ms ->
			val month = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale(Strings.code), "MMMMy"), java.util.Locale(Strings.code)).format(java.util.Date(ms))
			info.addView(label(Lf("Account created around %@ (estimate)", month), 13f, T.muted).apply { setPadding(0, dp(14), 0, 0) })
		}
		column.addView(info)
	}

	private fun paintStar() = star.setImageDrawable(icon(if (favorite) "star-on" else "star", if (favorite) T.star else T.muted))

	private fun toggleFavorite() {
		val on = !favorite
		Net.req(if (on) "POST" else "DELETE", "/v3/me/favorites/$id") { r ->
			if (r.error != null) {
				toast(r.error)
				return@req
			}
			favorite = on
			People.setFavorite(id, on)
			paintStar()
			if (on) loadNote() else { note = null; lastProfile?.let { show(it) } }
		}
	}

	/** Grindr withdrew the single-note endpoint; the whole list is read, like iOS does. */
	private fun loadNote() {
		if (!favorite || id == App.me) return
		Net.req("GET", "/v1/favorites/notes") { r ->
			val list = (r.json as? JSONObject)?.optJSONArray("notes") ?: (r.json as? org.json.JSONArray)
			if (list == null) return@req
			var found: JSONObject? = null
			for (i in 0 until list.length()) {
				val n = list.optJSONObject(i) ?: continue
				if (n.optString("counterpartyId") == id) { found = n; break }
			}
			note = found ?: JSONObject()
			lastProfile?.let { show(it) }
		}
	}

	/** Edit dialog with a note field and a phone-number field, mirroring iOS. */
	private fun editNote() {
		val current = note
		val notes = EditText(this).apply {
			hint = L("Note")
			setText(current?.optString("notes").orEmpty())
			setSingleLine(false)
			minLines = 3
			inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
			setTextColor(T.text); setHintTextColor(T.muted)
		}
		val phone = EditText(this).apply {
			hint = L("Phone number")
			setText(current?.optString("phoneNumber").orEmpty())
			setSingleLine()
			inputType = android.text.InputType.TYPE_CLASS_PHONE
			setTextColor(T.text); setHintTextColor(T.muted)
		}
		val wrap = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(20), dp(8), dp(20), 0)
			addView(notes, LinearLayout.LayoutParams(MATCH, WRAP))
			addView(phone, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) })
		}
		dialog()
			.setTitle(L("Private note"))
			.setView(wrap)
			.setPositiveButton(L("Save")) { _, _ ->
				val t = notes.text.toString()
				val p = phone.text.toString()
				val path = "/v1/favorites/notes/$id"
				val body: Map<String, Any>? = if (t.isEmpty() && p.isEmpty()) null else mapOf("notes" to t, "phoneNumber" to p)
				Net.req(if (body == null) "DELETE" else "PUT", path, body) { r ->
					if (r.error != null) { toast(L("Not saved") + " (${r.error})"); return@req }
					note = if (body == null) JSONObject() else JSONObject().put("notes", t).put("phoneNumber", p).put("counterpartyId", id)
					lastProfile?.let { show(it) }
				}
			}
			.setNegativeButton(L("Cancel"), null)
			.show()
	}

	private class Holder(v: ImageView) : RecyclerView.ViewHolder(v)

	private inner class Photos : RecyclerView.Adapter<Holder>() {
		override fun getItemCount() = maxOf(1, photos.size)
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
			val iv = ImageView(parent.context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
			val side = parent.resources.displayMetrics.widthPixels
			iv.layoutParams = RecyclerView.LayoutParams(side, side)
			return Holder(iv)
		}
		override fun onBindViewHolder(h: Holder, position: Int) {
			val iv = h.itemView as ImageView
			Img.load(iv, photos.getOrNull(position), Img.noPhoto(this@ProfileActivity), dp(400))
			// Public profile photos: full screen, swiped, saving allowed.
			iv.setOnClickListener {
				if (photos.isNotEmpty()) startActivity(Intent(this@ProfileActivity, PhotoViewerActivity::class.java)
					.putStringArrayListExtra("urls", ArrayList(photos)).putExtra("index", h.adapterPosition).putExtra("save", true))
			}
		}
	}
}
