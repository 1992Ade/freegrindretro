package app.freegrindretro

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject

/** One or several profiles, swiped from one to the next in the order of the grid
 *  (FGProfilePager on iOS). The pages follow the finger and the two neighbours are
 *  ready before the swipe, so that nothing flashes between two profiles. */
class ProfileActivity : Screen() {
	companion object {
		/** The grid's profiles, in its order: the neighbours of the one opened. */
		var order: List<JSONObject> = emptyList()
	}
	private var people: List<JSONObject> = emptyList()
	private lateinit var host: RecyclerView
	private lateinit var menu: ImageView
	private val pages = HashMap<Int, ProfilePage>()
	private var index = 0

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val id = intent.getStringExtra("id") ?: ""
		val grid = order.filter { it.str("profileId").let { p -> p.isNotEmpty() && p != App.me } }
		val at = grid.indexOfFirst { it.str("profileId") == id }
		people = if (at >= 0) grid else listOf(JSONObject().put("profileId", id))
		index = maxOf(0, at)
		menu = barButton(bar(""), "dots", label = L("More")) { page(index).menu() }
		host = RecyclerView(this)
		val lm = object : LinearLayoutManager(this, HORIZONTAL, false) {
			// One page more on each side: laid out, so loaded, before it is seen.
			override fun calculateExtraLayoutSpace(state: RecyclerView.State, extra: IntArray) { extra[0] = host.width; extra[1] = host.width }
		}
		host.layoutManager = lm
		host.itemAnimator = null
		host.setItemViewCacheSize(0)   // a page let go is always bound again
		host.adapter = Pages()
		PagerSnapHelper().attachToRecyclerView(host)
		host.scrollToPosition(index)
		host.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
				// The title is that of the page which takes most of the screen.
				if (rv.width == 0) return
				val first = lm.findFirstVisibleItemPosition()
				val v = lm.findViewByPosition(first) ?: return
				val now = if (-v.left > rv.width / 2) first + 1 else first
				if (now != index && now in people.indices) { index = now; sync(page(now)) }
			}
			override fun onScrollStateChanged(rv: RecyclerView, state: Int) {
				if (state != RecyclerView.SCROLL_STATE_IDLE) return
				page(index).shown()
				pages.keys.filter { Math.abs(it - index) > 2 }.forEach { pages.remove(it) }
			}
		})
		root.addView(host, LinearLayout.LayoutParams(MATCH, 0, 1f))
		page(index).shown()
		sync(page(index))
		// Names of genders, pronouns and tags.
		Net.bg { ProfileFields.prepare(); Net.ui { if (!isFinishing) for (p in pages.values) p.refresh() } }
	}

	fun page(i: Int) = pages.getOrPut(i) { ProfilePage(this, people[i].str("profileId"), people[i], i == index && intent.getBooleanExtra("blocked", false)) }

	/** Whose profile is on screen, and blocked just now from the chat. */
	fun shownProfile() = pages[index]?.profileId
	fun blockedNow() { pages[index]?.showBlocked() }
	fun shows(p: ProfilePage) = pages[index] === p

	/** The title and the menu are those of the page shown. */
	fun sync(p: ProfilePage) {
		if (!shows(p)) return
		nav?.title?.text = p.name
		menu.visibility = if (p.blocked) View.INVISIBLE else View.VISIBLE
	}

	override fun onResume() { super.onResume(); page(index).resumed() }

	private class Frame(v: FrameLayout) : RecyclerView.ViewHolder(v)

	private inner class Pages : RecyclerView.Adapter<Frame>() {
		override fun getItemCount() = people.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Frame(FrameLayout(parent.context).apply { layoutParams = RecyclerView.LayoutParams(MATCH, MATCH) })
		override fun onBindViewHolder(h: Frame, position: Int) {
			val box = h.itemView as FrameLayout
			val p = page(position)
			(p.parent as? ViewGroup)?.removeView(p)
			box.removeAllViews()
			box.addView(p, FrameLayout.LayoutParams(MATCH, MATCH))
		}
		override fun onViewRecycled(h: Frame) { (h.itemView as FrameLayout).removeAllViews() }
	}
}

/** One profile: photos, state, text, details; favourite, taps and chat fixed at the
 *  bottom (FGProfileViewController). Same information in the same order as on the iPhone.
 *  [seed] is what the grid already knows, shown at once. */
class ProfilePage(private val act: ProfileActivity, private val id: String, private val seed: JSONObject, startBlocked: Boolean = false) : LinearLayout(act) {
	val profileId get() = id
	private val isMe get() = id == App.me
	private val photos = ArrayList<String>()
	private val column = LinearLayout(act).apply { orientation = VERTICAL }
	private val pager = RecyclerView(act)
	private val dots = LinearLayout(act).apply { gravity = Gravity.CENTER }
	private val info = LinearLayout(act).apply { orientation = VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(24)) }
	private val bottom = LinearLayout(act).apply { orientation = VERTICAL; setBackgroundColor(T.surface) }
	private val star = ImageView(act)
	private var favorite = false
	var name = ""; private set
	var blocked = false; private set
	private val tapViews = ArrayList<View>()
	private var rightNowPost: JSONObject? = null
	private var profile: JSONObject? = null
	private var albums: List<JSONObject> = emptyList()
	private var seedPicture: android.graphics.drawable.Drawable? = null
	private var seen = false
	private var failed = false
	private val current get() = act.shows(this)
	// Grindr keeps a private note (free text and a phone number) per favorite.
	private var note: JSONObject? = null

	private fun label(text: CharSequence = "", size: Float = 15f, color: Int = T.text, bold: Boolean = false) = act.label(text, size, color, bold)
	private fun button(text: String, primary: Boolean = true, run: () -> Unit) = act.button(text, primary, run)
	private fun icon(name: String, color: Int) = act.icon(name, color)
	private fun alert(title: String, message: String? = null) = act.alert(title, message)
	private fun toast(text: String) = act.toast(text)

	init {
		orientation = VERTICAL
		setBackgroundColor(T.background)
		addView(ScrollView(act).apply { addView(column); isFillViewport = true }, LayoutParams(MATCH, 0, 1f))
		// Photos, with the page dots at the bottom of the picture.
		val side = resources.displayMetrics.widthPixels
		val frame = FrameLayout(act).apply { setBackgroundColor(T.surface2) }
		pager.layoutManager = LinearLayoutManager(act, LinearLayoutManager.HORIZONTAL, false)
		PagerSnapHelper().attachToRecyclerView(pager)
		pager.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) = paintDots()
		})
		// The photos keep their own swipe; past the last one (or before the first), it goes on to the next profile.
		pager.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
			private var x = 0f; private var y = 0f
			override fun onInterceptTouchEvent(rv: RecyclerView, e: android.view.MotionEvent): Boolean {
				when (e.actionMasked) {
					android.view.MotionEvent.ACTION_DOWN -> { x = e.x; y = e.y; rv.parent.requestDisallowInterceptTouchEvent(photos.size > 1) }
					android.view.MotionEvent.ACTION_MOVE -> {
						val dx = e.x - x; val dy = e.y - y
						val mine = photos.size > 1 && Math.abs(dx) >= Math.abs(dy) && (dx == 0f || rv.canScrollHorizontally(if (dx < 0) 1 else -1))
						rv.parent.requestDisallowInterceptTouchEvent(mine)
					}
				}
				return false
			}
		})
		frame.addView(pager, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(dots, FrameLayout.LayoutParams(MATCH, dp(20), Gravity.BOTTOM).apply { bottomMargin = dp(8) })
		column.addView(frame, LayoutParams(MATCH, side))
		column.addView(info)
		bottom.addView(View(act).apply { setBackgroundColor(T.border) }, LayoutParams(MATCH, 1))
		bottom.addView(if (isMe) mine() else actions(), LayoutParams(MATCH, dp(48)).apply { setMargins(dp(16), dp(8), dp(16), dp(8)) })
		addView(bottom, LayoutParams(MATCH, WRAP))
		showSeed()
		if (startBlocked) { seen = true; showBlocked() }   // no visit recorded; Unblock loads it
		else if (!isMe) load()   // mine: at each return, from editing too
	}

	/** The picture and the name already in the grid, until the profile itself is there. */
	private fun showSeed() {
		name = seed.str("displayName")
		favorite = People.favorite(id) ?: (seed.flag("isFavorite") || seed.flag("favorite"))
		paintStar()
		val hash = seed.str("primaryMediaHash")
		val url = seed.str("primaryImageUrl").ifEmpty { if (hash.isEmpty()) "" else Img.thumb(hash) }
		if (url.isEmpty()) return
		seedPicture = Img.known(url)?.let { android.graphics.drawable.BitmapDrawable(resources, it) }
		photos.add(url)
		pager.adapter = Photos()
		if (name.isNotEmpty()) add(label(name, 24f, T.text, true))
	}

	/** Really looked at: the visit, the post, the albums (a neighbour is only made ready). */
	fun shown() {
		if (failed) { failed = false; load() }
		if (!isMe) paintTaps()
		if (seen || isMe) return
		seen = true
		Net.req("POST", "/v5/views/$id", mapOf("source" to "UNKNOWN", "foundVia" to JSONObject.NULL))
		loadMore()
	}

	fun refresh() { profile?.let { show(it) } }

	fun resumed() {
		if (isMe) load()
		NoteActivity.saved?.let { (who, n) -> if (who == id) { note = n; NoteActivity.saved = null; refresh() } }
	}

	fun menu() = Actions.menu(act, id, name, false) { showBlocked() }

	/** Both names whole on a narrow phone. */
	private fun oneLine(b: TextView) = b.apply {
		setSingleLine()
		val room = (resources.displayMetrics.widthPixels - dp(38)) / 2f - dp(12)
		setPadding(dp(6), 0, dp(6), 0)
		val w = paint.measureText(text.toString())
		if (w > room) setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f * room / w)
	}

	/** My own profile, as others see it: edit instead of chat and taps. */
	private fun mine() = LinearLayout(act).apply {
		addView(oneLine(button(L("Edit profile")) { act.startActivity(Intent(act, ProfileEditActivity::class.java)) }), LinearLayout.LayoutParams(0, MATCH, 1f).apply { rightMargin = dp(8) })
		addView(oneLine(button(L("My photos"), false) { act.startActivity(Intent(act, MyPhotosActivity::class.java)) }), LinearLayout.LayoutParams(0, MATCH, 1f))
	}

	/** Favourite (round) on the left, the three taps in one pill with thin
	 *  separators, Message on the right with the chat's send arrow. */
	private fun actions(): LinearLayout {
		val row = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL }
		star.apply {
			scaleType = ImageView.ScaleType.CENTER_INSIDE
			background = rounded(T.surface2, dp(24).toFloat(), dp(1), T.border)
			contentDescription = L("Favorite")
			setOnClickListener { toggleFavorite() }
		}
		row.addView(star, LinearLayout.LayoutParams(dp(48), dp(48)))
		val pill = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			background = rounded(T.surface2, dp(24).toFloat(), dp(1), T.border)
		}
		val kinds = listOf(L("Friendly"), L("Hot"), L("Looking"))
		for ((i, emoji) in listOf("👋", "🔥", "😈").withIndex()) {
			if (i > 0) pill.addView(View(act).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(1, dp(24)))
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
		row.addView(ImageView(act).apply {
			setImageDrawable(icon("send", T.accentFillText))
			scaleType = ImageView.ScaleType.CENTER_INSIDE
			background = rounded(T.accentFill, dp(24).toFloat())
			contentDescription = L("Message")
			// this@ProfilePage: inside ImageView.apply, a bare "id" is the view's own Int id,
			// so the chat got no profile and could not send.
			setOnClickListener { act.openChat(this@ProfilePage.id, name) }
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
		val whenText = android.text.format.DateUtils.formatDateTime(act, until, flags)
		alert(L("Tap already sent"), Lf("Grindr allows one tap per person every 24 hours. You can tap again from %@.", whenText))
		return true
	}

	/** One of the three taps, sent at once as in Grindr. */
	private fun sendTap(type: Int, v: View) {
		if (explainTapWait()) return
		v.isEnabled = false
		// Too far for a free account: unlocked through the grid, then sent again (Reach).
		Reach.act(id, { cb -> Net.req("POST", "/v2/taps/add", mapOf("recipientId" to (id.toLongOrNull() ?: 0L), "tapType" to type), done = cb) }) { r, far ->
			v.isEnabled = true
			if (far) { alert(L("Tap failed"), Reach.message()); return@act }
			if (r.status == 425) {
				// Sent from elsewhere (Grindr, another device): light it now, then ask Grindr which one.
				SentTaps.sent(type, id)
				paintTaps()
				SentTaps.refresh(true) { paintTaps() }
				explainTapWait()
				return@act
			}
			if (r.error != null) { alert(L("Tap failed"), r.error); return@act }
			SentTaps.sent(type, id)
			paintTaps()
			toast(if (r.json.flag("isMutual")) L("It's mutual!") else L("Tap sent"))
		}
	}

	/** The Right Now post on the profile: its text, whether they can host, how long ago. */
	private fun rightNowCard(post: JSONObject): View {
		val card = LinearLayout(act).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(12), dp(10), dp(12), dp(10))
			background = rounded(T.surface2, dp(12).toFloat(), dp(1), T.accent)
		}
		val meta = arrayListOf(L("Right Now"))
		if (post.flag("hosting")) meta.add(L("Can host"))
		People.ago(post.num("posted")).takeIf { it.isNotEmpty() }?.let { meta.add(it) }
		card.addView(label(meta.joinToString(" · "), 13f, T.accent, true))
		post.str("text").takeIf { it.isNotEmpty() }?.let { card.addView(label(it, 15f, T.text).justified().apply { setPadding(0, dp(4), 0, 0) }) }
		return card
	}

	private fun load() {
		Net.req("GET", "/v7/profiles/$id") { r ->
			if (act.isFinishing) return@req
			val p = r.json.objects("profiles").firstOrNull()
			if ((r.error != null || p == null || p.str("displayName") == "3") && !current) { failed = true; return@req }   // asked again when shown
			if (r.error != null || p == null) { alert(L("Profile unavailable"), r.error); return@req }
			// Open Grind's convention: "4" is someone blocked, "3" a profile that is gone.
			when (p.str("displayName")) {
				"4" -> { showBlocked(); return@req }
				"3" -> { alert(L("Profile unavailable")); return@req }
			}
			favorite = p.flag("isFavorite")
			People.learn(p)
			profile = p
			bottom.visibility = View.VISIBLE
			blocked = false
			act.sync(this)
			if (favorite && !isMe) loadNote()
			show(p)
		}
		if (seen) loadMore()   // again, after an unblock
	}

	private fun loadMore() {
		if (isMe) return
		// Their Right Now post: {post: {...}}, 404 when there is none.
		Net.req("GET", "/v3/rightnow/profiles/$id") { r ->
			rightNowPost = (r.json as? JSONObject)?.optJSONObject("post")?.takeIf { !it.optBoolean("hidden") } ?: return@req
			profile?.let { show(it) }
		}
		Net.req("GET", "/v2/albums/shares/$id") { r ->
			albums = r.json.objects("albums")
			if (albums.isNotEmpty()) profile?.let { show(it) }
		}
	}

	private fun add(v: View, top: Int = 10) = info.addView(v, LinearLayout.LayoutParams(MATCH, WRAP).apply { if (info.childCount > 0) topMargin = dp(top) })

	private fun show(p: JSONObject) {
		name = p.str("displayName")
		act.sync(this)
		paintStar()
		val hashes = p.objects("medias").mapNotNull { it.str("mediaHash").ifEmpty { null } }.map { Img.full(it) }
		if (pager.adapter == null || hashes != photos) {
			photos.clear(); photos.addAll(hashes)
			pager.adapter = Photos()
			dots.removeAllViews()
			if (photos.size > 1) for (i in photos.indices) dots.addView(View(act), LinearLayout.LayoutParams(dp(7), dp(7)).apply { setMargins(dp(4), 0, dp(4), 0) })
			paintDots()
		}
		info.removeAllViews()

		val head = listOf(name, if (p.given("age")) p.str("age") else "").filter { it.isNotEmpty() }.joinToString(", ") + if (isMe) L("  (you)") else ""
		val title = label(head, 24f, T.text, true)
		if (favorite && !isMe) {
			// Favorites have a private note, kept by Grindr: at the right of the name.
			val text = note.str("notes").ifEmpty { note.str("phoneNumber") }.replace('\n', ' ').ifEmpty { L("Note") }
			val row = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL }
			title.apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = ((resources.displayMetrics.widthPixels - dp(32)) * 0.72f).toInt() }
			row.addView(title)
			row.addView(label(Rich(act).icon("note", T.accent).text("  $text").done(), 14f, T.accent).apply {
				setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END
				gravity = Gravity.END or Gravity.CENTER_VERTICAL
				setPadding(dp(12), dp(8), 0, dp(8))
				contentDescription = L("Private note")
				setOnClickListener { act.startActivity(Intent(act, NoteActivity::class.java).putExtra("id", this@ProfilePage.id).putExtra("name", name)) }
			}, LinearLayout.LayoutParams(0, WRAP, 1f))
			add(row)
		} else add(title)

		// Right under the name: Position · Height · Weight, each only when given.
		val cm = p.num("height"); val kg = p.num("weight") / 1000
		listOfNotNull(ProfileFields.text(p.opt("sexualPosition"), "sexualPosition"), if (cm > 0) ProfileFields.height(cm) else null, if (kg > 0) ProfileFields.weight(kg) else null)
			.joinToString(" · ").takeIf { it.isNotEmpty() }?.let { add(label(it, 14f, T.muted)) }

		val state = ArrayList<String>()
		val online = People.isOnline(p)
		// "seen" on a profile, "lastOnline" in the grid: the latest of the two.
		val seen = maxOf(p.num("seen"), p.num("lastOnline"), p.num("lastSeen"))
		if (online) state.add(L("Online")) else if (seen > 0) state.add(Lf("Seen %@ ago", People.ago(seen)))
		if (p.given("distance")) state.add(People.distance(p.num("distance")))
		if (p.flag("isVisiting")) state.add(L("Travelling"))
		if (p.flag("isNew")) state.add(L("Joined recently"))
		if (state.isNotEmpty()) {
			val t = Rich(act)
			if (p.flag("isVisiting")) t.icon("plane", if (online) T.online else T.offline).text(" ")
			add(label(t.text(state.joinToString(" · ")).done(), 14f, T.muted))
		}
		rightNowPost?.let { add(rightNowCard(it)) }
		p.str("aboutMe").takeIf { it.isNotEmpty() }?.let { add(label(it, 15f, T.text).justified()) }
		if (People.rightNowIn(p) == true) add(label(L("Right Now active"), 14f, T.muted))

		var section = ""
		for ((part, field, value) in ProfileFields.linesFor(p)) {
			if (part != section) { section = part; add(label(L(part), 17f, T.text).apply { typeface = RowCell.MEDIUM }, 14) }
			add(label(Rich(act).text(L(field) + "  ", T.muted).text(value, T.text).done(), 14f, T.text).justified())
		}

		if (albums.isNotEmpty()) {
			add(label(L("Albums shared with you"), 17f, T.text).apply { typeface = RowCell.MEDIUM }, 14)
			for (a in albums) {
				val n = a.num("contentCount.imageCount").toInt() + a.num("contentCount.videoCount").toInt()
				add(button(a.str("albumName").ifEmpty { L("Album") } + (if (n > 0) " ($n)" else ""), false) {
					act.startActivity(Intent(act, AlbumActivity::class.java).putExtra("id", a.str("albumId")).putExtra("mine", false).putExtra("title", a.str("albumName")).putExtra("owner", id).putExtra("ownerName", name))
				})
			}
		}
		People.createdEstimate(id)?.let { ms ->
			val l = java.util.Locale.forLanguageTag(Strings.code)
			val month = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(l, "MMMMy"), l).format(java.util.Date(ms))
			add(label(Lf("Account created around %@ (estimate)", month), 13f, T.muted), 14)
		}
	}

	private fun paintDots() {
		val lm = pager.layoutManager as LinearLayoutManager
		val at = lm.findFirstCompletelyVisibleItemPosition().let { if (it < 0) lm.findFirstVisibleItemPosition() else it }.coerceAtLeast(0)
		for (i in 0 until dots.childCount) dots.getChildAt(i).background = rounded(if (i == at) T.accent else 0x80FFFFFF.toInt(), dp(4).toFloat())
	}

	/** Someone I blocked: nothing but the way to unblock. */
	fun showBlocked() {
		photos.clear(); pager.adapter = null; dots.removeAllViews(); info.removeAllViews()
		bottom.visibility = View.GONE
		blocked = true; act.sync(this)
		add(label(L("Blocked"), 22f, T.text, true))
		add(label(L("You won't see each other anymore. Go back to leave, or unblock."), 15f, T.muted).justified())
		add(button(L("Unblock"), false) {
			Net.req("DELETE", "/v3/me/blocks/$id") { r -> if (r.error != null) alert(L("Unblock failed"), r.error) else load() }
		})
	}

	private fun paintStar() = star.setImageDrawable(icon(if (favorite) "star-on" else "star", if (favorite) T.star else T.muted))

	private fun toggleFavorite() {
		val on = !favorite
		Reach.act(id, { cb -> Net.req(if (on) "POST" else "DELETE", "/v3/me/favorites/$id", done = cb) }) { r, far ->
			if (r.error != null) { alert(L("Could not update favorites"), if (far) Reach.message() else r.error); return@act }
			favorite = on
			People.setFavorite(id, on)
			if (!on) note = null
			profile?.let { show(it) }
			if (on) loadNote()
		}
	}

	private fun loadNote() = NoteActivity.read(id) { n, error -> if (error == null && n != null) { note = n; profile?.let { show(it) } } }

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
			Img.load(iv, photos.getOrNull(position), (if (position == 0) seedPicture else null) ?: Img.noPhoto(act), dp(400))
			// Public profile photos: full screen, swiped, saving allowed.
			iv.setOnClickListener {
				if (photos.isNotEmpty()) act.startActivity(Intent(act, PhotoViewerActivity::class.java)
					.putStringArrayListExtra("urls", ArrayList(photos)).putExtra("index", h.adapterPosition).putExtra("save", true))
			}
		}
	}
}

/** The private note of a favorite, on its own page (FGNoteViewController). */
class NoteActivity : Screen() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val id = intent.getStringExtra("id").orEmpty()
		val bar = bar(intent.getStringExtra("name").orEmpty().ifEmpty { L("Private note") })
		val text = field(lines = 6).apply {
			inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
			minLines = 6
		}
		val phone = field(L("Phone number")).apply { inputType = android.text.InputType.TYPE_CLASS_PHONE }
		root.addView(boxed(text, phone, label(L("Only you can see it. Grindr keeps it with your favorites: you find it on your other devices."), 13f, T.muted).justified()).apply { setPadding(dp(14), dp(14), dp(14), dp(14)) })
		// Nothing can be saved before the current note is known: it would be lost.
		text.isEnabled = false; phone.isEnabled = false
		read(id) { note, error ->
			if (isFinishing) return@read
			if (error != null) { alert(L("Could not load the note"), error); return@read }
			text.setText(note.str("notes")); phone.setText(note.str("phoneNumber"))
			text.isEnabled = true; phone.isEnabled = true
			text.requestFocus(); text.setSelection(text.text.length)
			barText(bar, L("Save"), true) {
				val t = text.text.toString().trim(); val p = phone.text.toString().trim()
				val empty = t.isEmpty() && p.isEmpty()
				Net.req(if (empty) "DELETE" else "PUT", "/v1/favorites/notes/$id", if (empty) null else mapOf("notes" to t, "phoneNumber" to p)) { r ->
					if (r.error != null) { alert(L("Could not save the note"), r.error); return@req }
					saved = id to JSONObject().put("notes", t).put("phoneNumber", p)
					finish()
				}
			}
		}
	}

	companion object {
		var saved: Pair<String, JSONObject>? = null
		/** Grindr withdrew the single-note address: the whole list is read, as on the iPhone. */
		fun read(id: String, done: (JSONObject?, String?) -> Unit) = Net.req("GET", "/v1/favorites/notes") { r ->
			val list = r.json.objects("notes").ifEmpty { r.json.objects() }
			done(list.firstOrNull { it.str("counterpartyId") == id }, r.error)
		}
	}
}
