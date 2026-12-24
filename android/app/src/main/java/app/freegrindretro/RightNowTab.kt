package app.freegrindretro

import android.content.Intent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject

/** Right Now: the posts around, with Activate/Stop/Resume for my own post and the role filter (FGRightNowViewController on iOS). */
class RightNowTab(act: MainActivity) : Tab(act) {
	private var posts: List<JSONObject> = emptyList()
	private val refresh = SwipeRefreshLayout(act)
	private val list = RecyclerView(act)
	private val chips = ChipBar(act)
	private var asked = ""
	private val empty = act.label("", 15f, T.muted).apply { gravity = Gravity.CENTER; setPadding(act.dp(24), 0, act.dp(24), 0) }
	private val noPhoto = Img.noPhoto(act)
	// My own post (if any) and how many free sessions Grindr grants.
	private var mine: JSONObject? = null
	private var freeLeft: String? = null
	private val activeButton = act.label(L("Activate"), 16f, T.accent).apply {
		typeface = RowCell.MEDIUM
		gravity = Gravity.CENTER
		setPadding(act.dp(14), 0, act.dp(4), 0)
		setOnClickListener { activateOrStop() }
	}
	private val activeInfo = act.label("", 13f, T.muted).apply { gravity = Gravity.CENTER; setPadding(act.dp(4), 0, act.dp(8), 0) }
	private val tick = Runnable { updateMine() }
	override val view: View

	init {
		val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		// Left: the button, and beside it how many free posts Grindr leaves, or the time
		// left in the session that is running. Middle: the Right Now splash. Right: my post.
		val bar = NavBar(act)
		bar.left.addView(activeButton, LinearLayout.LayoutParams(WRAP, MATCH))
		bar.left.addView(activeInfo, LinearLayout.LayoutParams(WRAP, MATCH))
		bar.middle = ImageView(act).apply { setImageDrawable(act.icon("splash", T.rightNow)); contentDescription = L("Right Now"); layoutParams = ViewGroup.LayoutParams(act.dp(26), act.dp(26)); minimumWidth = act.dp(26); minimumHeight = act.dp(26) }
		bar.right.addView(act.label(L("My post"), 16f, T.accent).apply {
			gravity = Gravity.CENTER
			setPadding(act.dp(8), 0, act.dp(14), 0)
			setOnClickListener { composeMyPost() }
		}, LinearLayout.LayoutParams(WRAP, MATCH))
		box.addView(bar, LinearLayout.LayoutParams(MATCH, act.dp(NavBar.HEIGHT)))
		box.addView(View(act).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1))
		box.addView(chips, LinearLayout.LayoutParams(MATCH, WRAP))
		list.layoutManager = LinearLayoutManager(act)
		list.adapter = Adapter()
		val frame = FrameLayout(act)
		refresh.addView(list)
		frame.addView(refresh, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(empty, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
		refresh.setColorSchemeColors(T.accent)
		refresh.setProgressBackgroundColorSchemeColor(T.surface)
		refresh.setOnRefreshListener { load(); loadMine() }
		box.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))
		view = box
	}

	override fun shown() { paintChips(); load(); loadMine() }
	override fun closed() { Net.main.removeCallbacks(tick) }
	override fun again() { list.smoothScrollToPosition(0) }

	private fun loadMine() {
		if (!App.hasSession) return
		Net.req("GET", "/v3/rightnow/active-post") { r ->
			val post = (r.json as? JSONObject)?.optJSONObject("post")
			val status = post?.optString("postStatus").orEmpty()
			val exp = post?.optDouble("expiration", 0.0) ?: 0.0
			mine = if (post != null && status != "EXPIRED" && (exp <= 0 || exp > System.currentTimeMillis())) post else null
			updateMine()
		}
		Net.req("GET", "/v1/rightnow/entitlements/posts") { r ->
			val type = (r.json as? JSONObject)?.optString("type").orEmpty()
			val count = (r.json as? JSONObject)?.optInt("count", 0) ?: 0
			freeLeft = when (type) { "UNLIMITED" -> "∞"; "GRANTED" -> count.coerceAtLeast(0).toString(); else -> null }
			updateMine()
		}
	}

	private fun updateMine() {
		Net.main.removeCallbacks(tick)
		val m = mine
		if (m == null) {
			activeButton.text = L("Activate")
			activeButton.setTextColor(T.accent)
			activeInfo.setTextColor(T.muted)
			activeInfo.text = freeLeft?.let { Lf("%@ left", it) } ?: ""
			return
		}
		val hidden = m.optString("postStatus") == "HIDDEN"
		activeButton.text = L(if (hidden) "Resume" else "Stop")
		activeButton.setTextColor(if (hidden) T.accent else T.rightNow)
		activeInfo.setTextColor(if (hidden) T.muted else T.rightNow)
		val end = m.optDouble("expiration", 0.0)
		if (end > 0) {
			val left = ((end - System.currentTimeMillis()) / 1000).toLong()
			if (left <= 0) { loadMine(); return }
			activeInfo.text = "%d:%02d".format(left / 60, left % 60)
			if (view.isAttachedToWindow) Net.main.postDelayed(tick, 1000L)   // on another tab: started again by shown()
		} else activeInfo.text = ""
	}

	private fun activateOrStop() {
		val m = mine
		if (m != null) {
			// Already running: Stop hides, Resume shows it again — same endpoint, flipped flag.
			val postId = m.optString("id").ifEmpty { m.optString("postId") }
			val hidden = m.optString("postStatus") == "HIDDEN"
			activeButton.isEnabled = false
			Net.req("PATCH", "/v1/rightnow/posts/$postId/settings", mapOf("hidden" to !hidden)) { r ->
				activeButton.isEnabled = true
				if (r.error != null) act.alert(L("Failed"), r.error)
				loadMine(); load()
			}
			return
		}
		act.dialog()
			.setTitle(L("Right Now"))
			.setMessage(L("You appear in Right Now for an hour. Grindr limits the free posts."))
			.setPositiveButton(L("Activate now")) { _, _ ->
				Net.req("POST", "/v3/rightnow/posts", mapOf(
					"shareLocation" to "DISTANCE_ONLY",
					"hosting" to false,
					"media" to emptyList<Any>(),
				)) { r ->
					if (r.error != null) {
						act.alert(L("Failed"), r.error)
					} else if ((r.json as? JSONObject)?.optJSONObject("post")?.optString("postStatus") == "AWAITING_PAYMENT") {
						act.alert(L("No free post left"), L("Grindr limits free Right Now posts."))
					}
					loadMine(); load()
				}
			}
			.setNeutralButton(L("Add a text or a photo")) { _, _ -> composeMyPost() }
			.setNegativeButton(L("Cancel"), null)
			.show()
	}

	/** Full composer (text, host, location sharing, photo), like iOS FGRightNowComposer. */
	private fun composeMyPost() {
		act.startActivity(Intent(act, RightNowComposerActivity::class.java))
	}

	// MARK: Filters (sort, age, position, hosting, as in Open Grind)

	private fun filters(): JSONObject = Json.parse(Prefs.p.getString("fg.rn.filters", "")) as? JSONObject ?: JSONObject()
	private fun keep(change: JSONObject.() -> Unit) = Prefs.p.edit().putString("fg.rn.filters", filters().apply(change).toString()).apply()
	private fun set(change: JSONObject.() -> Unit) { keep(change); paintChips(); load() }

	private fun paintChips() {
		val f = filters()
		val near = f.optString("sort") == "DISTANCE"
		val lo = f.optInt("ageMin"); val hi = f.optInt("ageMax")
		val roles = Filters.ints(f, "positions")
		val hosting = f.opt("hosting") as? Boolean
		chips.show(listOf(
			Chip(null, 0, if (near) L("Nearest") else L("Newest"), true) { set { put("sort", if (near) "NEWEST" else "DISTANCE") } },
			Chip(null, 0, if (lo > 0 || hi > 0) "${if (lo > 0) lo else 18}–${if (hi > 0) hi else 99}" else L("Age"), lo > 0 || hi > 0) { pickAge(lo, hi) },
			Chip(null, 0, if (roles.isEmpty()) L("Position") else "${L("Position")} (${roles.size})", roles.isNotEmpty()) {
				Filters.positions(act, roles) { p -> set { if (p.isEmpty()) remove("positions") else put("positions", JSONArray(p)) } }
			},
			Chip("house", if (hosting != null) T.accent else T.muted, if (hosting == null) L("Hosting") else if (hosting) L("Can host") else L("Can't host"), hosting != null) {
				set { if (hosting == null) put("hosting", true) else if (hosting) put("hosting", false) else remove("hosting") }
			}))
	}

	/** The same double slider as in the filters, in a small card under the filter. */
	private fun pickAge(lo: Int, hi: Int) {
		var a: Int? = lo.takeIf { it > 0 }; var b: Int? = hi.takeIf { it > 0 }
		val row = act.rangeRow(L("Age"), 18, 99, a ?: 18, b ?: 99, { "$it" }, plain = true, clear = true) { x, y -> a = x; b = y }
		Popup.show(act, row, 270) {
			if ((a ?: 0) != lo || (b ?: 0) != hi) set { if (a == null) remove("ageMin") else put("ageMin", a); if (b == null) remove("ageMax") else put("ageMax", b) }
		}
	}

	private fun query(): String {
		val f = filters()
		val q = arrayListOf("sort=" + if (f.optString("sort") == "DISTANCE") "DISTANCE" else "NEWEST")
		(f.opt("hosting") as? Boolean)?.let { q.add("hosting=$it") }
		if (f.given("ageMin") || f.given("ageMax")) { q.add("ageMin=${f.optInt("ageMin", 18)}"); q.add("ageMax=${f.optInt("ageMax", 99)}") }
		Filters.ints(f, "positions").takeIf { it.isNotEmpty() }?.let { q.add("sexualPositions=" + it.joinToString(",")) }
		return q.joinToString("&")
	}

	private fun load() {
		val q = query()
		asked = q
		if (posts.isEmpty()) { empty.text = L("Loading…"); empty.visibility = View.VISIBLE }
		Net.req("GET", "/v4/rightnow/feed?$q") { r ->
			refresh.isRefreshing = false
			if (asked != q) return@req   // answer to older filters
			posts = r.json.objects("items").filter { val t = it.optString("type"); t.contains("post") && !t.contains("locked") }.mapNotNull { it.optJSONObject("data") }
			empty.text = r.error ?: L("No Right Now posts with these filters.")
			empty.visibility = if (posts.isEmpty()) View.VISIBLE else View.GONE
			list.adapter?.notifyDataSetChanged()
			// The posts do not say who is a favorite.
			val ids = posts.mapNotNull { profileOf(it).str("profileId").toLongOrNull() }.distinct().take(30)
			if (ids.isNotEmpty()) Net.req("POST", "/v3/profiles", mapOf("targetProfileIds" to ids)) { p ->
				for (x in p.json.objects("profiles")) People.learn(x)
				list.adapter?.notifyDataSetChanged()
			}
		}
	}

	private fun profileOf(post: JSONObject) = post.optJSONObject("profile") ?: post

	private class Row(ctx: android.content.Context) : RecyclerView.ViewHolder(RowCell(ctx).apply { grows = true }) { val cell = itemView as RowCell }

	private inner class Adapter : RecyclerView.Adapter<Row>() {
		override fun getItemCount() = posts.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(parent.context)
		override fun onBindViewHolder(r: Row, position: Int) {
			val post = posts[position]
			val p = profileOf(post)
			val c = r.cell
			val pid = p.str("profileId")
			val hash = p.str("mediaHash")
			Img.load(c.picture, if (hash.isNotEmpty()) Img.thumb(hash) else null, noPhoto, act.dp(RowCell.SIDE))
			c.title.text = p.str("displayName").ifEmpty { L("Someone") } + if (p.num("age") > 0) ", " + p.str("age") else ""
			c.showOnline(People.isOnline(post), People.visiting(pid))
			c.favorite = People.favorite(pid) == true
			c.rightNow = true
			val far = if (post.given("distance")) post.num("distance") else if (p.given("distance")) p.num("distance") else null
			val meta = listOf(People.distance(far), if (post.flag("hosting")) L("Can host") else "", People.ago(post.num("posted"))).filter { it.isNotEmpty() }.joinToString(" · ")
			c.detail.text = listOf(post.str("text"), meta).filter { it.isNotEmpty() }.joinToString("\n")
			var media = post.objects("media").firstOrNull()
			media?.optJSONObject("data")?.let { media = it }
			val full = media.str("fullImageUrl").ifEmpty { media.str("thumbnailUrl") }
			val thumb = media.str("thumbnailUrl").ifEmpty { full }
			c.media.visibility = if (thumb.isEmpty()) View.GONE else View.VISIBLE
			if (thumb.isNotEmpty()) {
				// Photos Grindr marks as explicit are only shown once tapped.
				if (media.flag("shouldBlur")) { c.media.scaleType = ImageView.ScaleType.CENTER_INSIDE; Img.load(c.media, null, act.icon("hidden", T.muted)) }
				else { c.media.scaleType = ImageView.ScaleType.CENTER_CROP; Img.load(c.media, thumb, null, act.dp(84)) }
				c.media.setOnClickListener { act.startActivity(Intent(act, PhotoViewerActivity::class.java).putStringArrayListExtra("urls", arrayListOf(full)).putExtra("save", false)) }
			}
			c.picture.setOnClickListener { act.openProfile(pid) }
			c.setOnClickListener { act.openChat(pid, p.str("displayName")) }
			c.requestLayout()
		}
	}
}
