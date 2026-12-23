package app.freegrindretro

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject

/** One profile: photos, text, details; chat and favorite. */
class ProfileActivity : Screen() {
	private lateinit var id: String
	private val photos = ArrayList<String>()
	private lateinit var column: LinearLayout
	private lateinit var star: ImageView
	private var favorite = false
	private var name = ""
	private val tapViews = ArrayList<View>()
	private var rightNowPost: JSONObject? = null
	private var lastProfile: JSONObject? = null

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		id = intent.getStringExtra("id") ?: ""
		val bar = bar("")
		// Hide, block, report (not on my own profile).
		if (id != App.me) barButton(bar, "more") { Actions.menu(this, id, name, false) { finish() } }
		column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		root.addView(ScrollView(this).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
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
		info.addView(label(if (age > 0 && p.flag("showAge")) "$name, $age" else name, 22f, T.text, true))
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
		}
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
