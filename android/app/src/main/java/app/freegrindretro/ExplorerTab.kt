package app.freegrindretro

import android.content.Context
import android.content.Intent
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject

/** Profiles around, in a grid (FGGridViewController on iOS). */
class ExplorerTab(act: MainActivity) : Tab(act) {
	private val profiles = ArrayList<JSONObject>()
	private var nextPage = 1
	private var loading = false
	private var pagesLoaded = 0      // pages in the grid, asked again by a quiet refresh
	private var quiet = false        // a quiet refresh on its way
	private var walked = -1          // Reach.foreign when the pages were last asked from the first one; -1: to ask again
	private var refreshedAt = 0L     // the grid's last full answer
	private var pendingSwap: (() -> Unit)? = null   // a refreshed list waiting for the grid to stop
	private val refresh = SwipeRefreshLayout(act)
	private val grid = RecyclerView(act)
	private val empty = act.label("", 15f, T.muted).apply {
		gravity = Gravity.CENTER
		setPadding(act.dp(30), 0, act.dp(30), 0)
		visibility = View.GONE
	}
	private val noPhoto = Img.noPhoto(act)
	private val chips = LinearLayout(act).apply { gravity = Gravity.CENTER }
	// Four buttons, two on each side: location and back to top, terminal and filters.
	private val pin = side("pin", L("Location")) { act.startActivity(Intent(act, LocationActivity::class.java)) }
	private val up = side("up", L("Back to top")) { again() }
	private val terminal = side("terminal", L("Terminal")) { act.startActivity(Intent(act, TerminalActivity::class.java)) }
	private val sliders = side("sliders", L("Filters")) { act.startActivity(Intent(act, FiltersActivity::class.java)) }
	private var scrolled = false
	private var shownFilters = ""
	private var shownPlace = Geo.manual()
	private var columns = 0
	override val view: View

	private fun side(name: String, label: String, run: () -> Unit) = act.barIcon(name, T.text, label, run).apply { setPadding(act.dp(6), act.dp(12), act.dp(6), act.dp(12)) }

	init {
		val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		val bar = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(act.dp(6), 0, act.dp(6), 0)
		}
		fun put(v: View) = bar.addView(v, LinearLayout.LayoutParams(act.dp(38), MATCH))
		put(pin); put(up)
		bar.addView(chips, LinearLayout.LayoutParams(0, MATCH, 1f))
		put(terminal); put(sliders)
		// The outer icons against the margins, the four of the sides close to each other.
		pin.setPadding(act.dp(4), act.dp(12), act.dp(8), act.dp(12)); sliders.setPadding(act.dp(8), act.dp(12), act.dp(4), act.dp(12))
		box.addView(bar, LinearLayout.LayoutParams(MATCH, act.dp(NavBar.HEIGHT)))
		box.addView(View(act).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1))
		val frame = FrameLayout(act)
		refresh.addView(grid)
		refresh.setColorSchemeColors(T.accent)
		refresh.setProgressBackgroundColorSchemeColor(T.surface)
		refresh.setOnRefreshListener { reload() }
		frame.addView(refresh, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(empty, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
		box.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))
		view = box
		grid.setPadding(act.dp(1), act.dp(1), act.dp(1), act.dp(1))
		grid.clipToPadding = false
		grid.adapter = Adapter().apply { setHasStableIds(true) }   // rows found again by profile, not by place
		setColumns()
		grid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
				val lm = rv.layoutManager as GridLayoutManager
				if (!loading && !quiet && nextPage > 0 && lm.findLastVisibleItemPosition() > profiles.size - 10) more()
				val down = rv.computeVerticalScrollOffset() > rv.height * 0.8
				if (down != scrolled) { scrolled = down; paintSides() }
			}
			override fun onScrollStateChanged(rv: RecyclerView, state: Int) {
				if (state == RecyclerView.SCROLL_STATE_IDLE) pendingSwap?.let { pendingSwap = null; it() }
			}
		})
		paint()
		restore()
	}

	private val saved get() = java.io.File(act.filesDir, "explorer.json")

	/** The list, the next page and the place in it, kept for when Android closes the app in the background. */
	fun save() {
		val lm = grid.layoutManager as? GridLayoutManager ?: return
		if (profiles.isEmpty() || loading) return
		val first = maxOf(0, lm.findFirstVisibleItemPosition())
		val state = JSONObject().put("at", System.currentTimeMillis()).put("filters", shownFilters).put("place", shownPlace ?: "")
			.put("nextPage", nextPage).put("pages", pagesLoaded).put("first", first).put("top", lm.findViewByPosition(first)?.top ?: 0)
			.put("profiles", JSONArray(profiles)).toString()
		Net.bg { saved.writeText(state) }
	}

	/** Back where it was if the same filters and place, and less than 2 hours ago. */
	private fun restore() {
		val s = try { JSONObject(saved.readText()) } catch (e: Exception) { return }
		if (System.currentTimeMillis() - s.optLong("at") > 2 * 3600_000L) return
		if (s.optString("filters") != Filters.cascadeQuery() || s.optString("place") != (Geo.manual() ?: "")) return
		val list = s.optJSONArray("profiles") ?: return
		for (i in 0 until list.length()) list.optJSONObject(i)?.let { profiles.add(it) }
		if (profiles.isEmpty()) return
		shownFilters = s.optString("filters")
		nextPage = s.optInt("nextPage")
		pagesLoaded = s.optInt("pages", 1)
		walked = -1   // pages of an older grid: asked again from the first one before the next batch
		refreshedAt = s.optLong("at")   // the next batch loaded brings it up to date if it is old
		setColumns()
		grid.adapter?.notifyDataSetChanged()
		(grid.layoutManager as GridLayoutManager).scrollToPositionWithOffset(s.optInt("first"), s.optInt("top"))
	}

	private fun setColumns() {
		val n = maxOf(3, Prefs.p.getInt("fg.grid.columns", 3))
		if (n == columns) return
		columns = n
		grid.layoutManager = GridLayoutManager(act, n)
	}

	override fun shown() {
		setColumns()
		paint()
		if ((profiles.isEmpty() && !loading) || Filters.cascadeQuery() != shownFilters || Geo.manual() != shownPlace) { reload(); return }
		keepingPlace { grid.adapter?.notifyDataSetChanged() }   // stars changed on a profile
	}

	/** Runs [change] and puts back on screen the profile that was at the top, at the same height. */
	private fun keepingPlace(change: () -> Unit) {
		val lm = grid.layoutManager as? GridLayoutManager ?: return change()
		val first = lm.findFirstVisibleItemPosition()
		val id = profiles.getOrNull(first)?.str("profileId")
		val top = lm.findViewByPosition(first)?.top ?: 0
		change()
		if (first < 0 || id == null) return
		val at = profiles.indexOfFirst { it.str("profileId") == id }.let { if (it >= 0) it else minOf(first, profiles.size - 1) }
		if (at >= 0) lm.scrollToPositionWithOffset(at, top)
	}

	/** Called when scrolling down has loaded a new batch, at most every 2 minutes: the pages already
	 *  in the grid are asked again in the background, then the list is swapped under the same profile
	 *  at the top of the screen, once the grid stands still. Online dots, distances and newcomers
	 *  stay current without the grid going back to the top. */
	/** The next batch. If another grid query came in between (a distant profile being unlocked) or the
	 *  list comes back from a saved state, the pages already shown are first asked again from the first
	 *  one, then the next batch follows, so it continues this grid and not another one. */
	private fun more() {
		if (walked == Reach.foreign) { load(false); return }
		quietRefresh(resync = true)
	}

	private fun nearBottom(): Boolean {
		val lm = grid.layoutManager as? GridLayoutManager ?: return false
		return lm.findLastVisibleItemPosition() > profiles.size - 10
	}

	private fun quietRefresh(resync: Boolean = false) {
		if (loading || quiet || profiles.isEmpty()) return
		val hash = Geo.hash() ?: return
		val filters = Filters.cascadeQuery()
		if (filters != shownFilters || Geo.manual() != shownPlace) return
		val pages = maxOf(1, pagesLoaded)
		val asked = round
		val before = profiles.size
		val fresh = ArrayList<JSONObject>()
		val seen = HashSet<String>()
		quiet = true
		val stamp = Reach.foreign
		// Could not be asked again: the grid carries on as it is rather than asking forever.
		fun giveUp() { quiet = false; if (resync) walked = stamp }
		fun page(n: Int) {
			Net.req("GET", "/v4/cascade?nearbyGeoHash=${Geo.coarse(hash)}&pageNumber=$n" + (if (filters.isNotEmpty()) "&$filters" else "")) { r ->
				// A reload, more pages or an error meanwhile: this refresh is dropped, the grid stays as it is.
				if (asked != round || loading || profiles.size != before || r.error != null) { giveUp(); return@req }
				addItems(r.json, fresh, seen)
				val next = (r.json.at("nextPage") as? Number)?.toInt() ?: 0
				if (n < pages && next > 0) { page(n + 1); return@req }
				if (fresh.isEmpty()) { giveUp(); return@req }
				quiet = false
				walked = stamp
				refreshedAt = System.currentTimeMillis()
				val swap = {
					// Still the same grid (no reload, no new batch meanwhile): swapped in place.
					if (asked == round && !loading && profiles.size == before) keepingPlace {
						profiles.clear(); profiles.addAll(fresh)
						nextPage = next; pagesLoaded = n
						grid.adapter?.notifyDataSetChanged()
					}
					// Asked again on the way to the next batch: it follows now.
					if (resync && asked == round && !loading && nextPage > 0 && nearBottom()) load(false)
				}
				if (grid.scrollState == RecyclerView.SCROLL_STATE_IDLE) swap() else pendingSwap = swap
			}
		}
		page(1)
	}

	/** The profiles of one answer, nobody twice (people move between two pages). */
	private fun addItems(json: Any?, into: MutableList<JSONObject>, there: MutableSet<String>) {
		val batch = ArrayList<JSONObject>()
		for (item in json.objects("items")) {
			var data = item.optJSONObject("data") ?: continue
			if (item.optString("type") == "sponsored_profile_v1") data = data.optJSONObject("alternativeProfile") ?: continue
			if (data.str("profileId").isEmpty() || !there.add(data.str("profileId"))) continue
			batch.add(data)
			People.learn(data)
		}
		into.addAll(sortByDistance(batch))
	}

	/** Each loaded batch ordered nearest first, like Open Grind: the already-shown profiles above
	 *  are left alone (no jump), and a profile that hides its distance keeps the place Grindr gave
	 *  it — it takes the distance of the nearest profile after it, so it does not rise to the top. */
	private fun sortByDistance(batch: List<JSONObject>): List<JSONObject> {
		var nearestAfter = Double.MAX_VALUE
		val withD = DoubleArray(batch.size)
		for (i in batch.indices.reversed()) {
			val d = if (batch[i].given("distanceMeters")) batch[i].num("distanceMeters") else nearestAfter
			nearestAfter = minOf(nearestAfter, d)
			withD[i] = d
		}
		return batch.indices.sortedBy { withD[it] }.map { batch[it] }
	}

	/** Grey when it would do nothing, in the main colour when it is of use. The terminal always is. */
	private fun paintSides() {
		pin.setImageDrawable(act.icon("pin", if (Geo.manual() != null) T.accent else T.text))
		up.setImageDrawable(act.icon("up", if (scrolled) T.accent else T.muted))
		up.alpha = if (scrolled) 1f else 0.6f
		up.isEnabled = scrolled
		terminal.setImageDrawable(act.icon("terminal", T.accent))
		val more = Filters.others(false, QUICK)
		sliders.setImageDrawable(act.icon("sliders", if (more > 0) T.accent else T.muted))
	}

	private fun paint() {
		paintSides()
		chips.removeAllViews()
		val f = Filters.get(false)
		fun toggle(k: String) { Filters.put(false, k, if (Filters.get(false).optBoolean(k)) null else true); paint(); reload() }
		val roles = Filters.ints(f, "sexualPositions")
		val fav = f.optBoolean("favorites"); val online = f.optBoolean("onlineOnly"); val rn = f.optBoolean("rightNow")
		val list = listOf(
			Chip(if (fav) "star-on" else "star", if (fav) T.star else T.muted, "", fav, L("Favorites")) { toggle("favorites") },
			Chip("dot", if (online) T.online else T.muted, "", online, L("Online now")) { toggle("onlineOnly") },
			Chip("splash", if (rn) T.rightNow else T.muted, "", rn, L("Right Now")) { toggle("rightNow") },
			Chip("roles", if (roles.isNotEmpty()) T.accent else T.muted, "", roles.isNotEmpty(), L("Position")) {
				Filters.positions(act, roles) { Filters.put(false, "sexualPositions", if (it.isEmpty()) null else JSONArray(it)); paint(); reload() }
			})
		// The same widths as on the iPhone; a little less on a narrow phone.
		val room = act.resources.displayMetrics.widthPixels - act.dp(12 + 4 * 38 + 8)
		val w = minOf(act.dp(42), (room - 4 * act.dp(6)) / 4)   // each cell takes its chip and one 6 dp gap
		// Drawn 30 high, but touched over the whole height of the bar and up to the middle of
		// the gaps: a cell around each chip passes the tap on (Popup still opens under the chip).
		for (c in list) {
			val chip = act.chipView(c, 30, true)
			val cell = FrameLayout(act).apply {
				setOnClickListener { chip.performClick() }
				contentDescription = c.label
				addView(chip, FrameLayout.LayoutParams(w, act.dp(30), Gravity.CENTER))
			}
			chip.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
			chips.addView(cell, LinearLayout.LayoutParams(w + act.dp(6), MATCH))
		}
	}

	override fun again() {
		val lm = grid.layoutManager as GridLayoutManager
		if (lm.findFirstVisibleItemPosition() > 60) grid.scrollToPosition(30)
		grid.smoothScrollToPosition(0)
	}

	fun reload() {
		refresh.isRefreshing = true
		shownPlace = Geo.manual()
		Geo.locate(act) { load(true) }
	}

	private var round = 0   // goes up at each reload: a page asked before it is dropped
	private fun load(reset: Boolean) {
		val hash = Geo.hash()
		if (hash == null) {
			refresh.isRefreshing = false
			empty.text = L("Location unavailable. Allow it, or choose a place with the pin at the top left.")
			empty.visibility = View.VISIBLE
			return
		}
		if (reset) nextPage = 1
		if (nextPage <= 0) return
		loading = true
		if (reset) { round++; walked = Reach.foreign }
		val pageAsked = nextPage
		val asked = round
		val filters = Filters.cascadeQuery()
		shownFilters = filters
		Net.req("GET", "/v4/cascade?nearbyGeoHash=${Geo.coarse(hash)}&pageNumber=$nextPage" + (if (filters.isNotEmpty()) "&$filters" else "")) { r ->
			if (asked != round) return@req
			loading = false
			refresh.isRefreshing = false
			if (r.error != null) {
				if (reset && profiles.isEmpty()) {
					empty.text = r.error
					empty.visibility = View.VISIBLE
				} else if (reset) act.toast(r.error)
				return@req
			}
			if (reset) { profiles.clear(); pagesLoaded = 0 }
			// People move between two pages: nobody twice in the grid.
			addItems(r.json, profiles, profiles.map { it.str("profileId") }.toHashSet())
			pagesLoaded++
			if (reset) { refreshedAt = System.currentTimeMillis(); pendingSwap = null }
			nextPage = (r.json.at("nextPage") as? Number)?.toInt() ?: 0
			// In the journal, so that a grid ending early can be told apart: where it ended and with how many.
			if (nextPage <= 0 && pageAsked > 1) Journal.record("explorer.end", mapOf("page" to pageAsked, "items" to r.json.objects("items").size, "profiles" to profiles.size))
			empty.text = L("Nobody around with these filters.")
			empty.visibility = if (profiles.isEmpty()) View.VISIBLE else View.GONE
			grid.adapter?.notifyDataSetChanged()
			if (reset) grid.scrollToPosition(0)
			// A new batch reached by scrolling down: the grid is brought up to date, at most every 2 minutes.
			else if (System.currentTimeMillis() - refreshedAt > 120_000L) quietRefresh()
		}
	}

	/** Photo; top left the star and the splash, top right the unread messages;
	 *  at the bottom the green dot or the plane, last seen and distance, then the name. */
	private class Tile(ctx: Context) : RecyclerView.ViewHolder(Square(ctx)) {
		val box = itemView as Square
		val photo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val name = ctx.label("", 12f, 0xFFFFFFFF.toInt()).apply { setSingleLine(); typeface = RowCell.MEDIUM; includeFontPadding = false; ellipsize = android.text.TextUtils.TruncateAt.END }
		val meta = ctx.label("", 11f, 0xD9FFFFFF.toInt()).apply { setSingleLine(); includeFontPadding = false; ellipsize = android.text.TextUtils.TruncateAt.END }
		val dot = View(ctx).apply { background = rounded(T.online, dp(4).toFloat()) }
		val plane = ImageView(ctx)
		val star = ImageView(ctx).apply { setImageDrawable(ctx.shadowIcon("star-on", T.star)) }
		val jet = ImageView(ctx).apply { setImageDrawable(ctx.shadowIcon("splash", T.rightNow)) }
		val badge = ctx.label("", 11f, T.accentText, true).apply {
			gravity = Gravity.CENTER; includeFontPadding = false; minWidth = dp(18)
			background = rounded(T.accent, dp(9).toFloat()); setPadding(dp(4), 0, dp(4), 0)
		}

		init {
			box.clipRounded(ctx.dp(6).toFloat(), T.surface2)
			box.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.dp(1), ctx.dp(1), ctx.dp(1), ctx.dp(1)) }
			box.addView(photo, FrameLayout.LayoutParams(MATCH, MATCH))
			box.addView(HalfShade(ctx), FrameLayout.LayoutParams(MATCH, MATCH))
			val bottom = LinearLayout(ctx).apply {
				orientation = LinearLayout.VERTICAL
				setPadding(ctx.dp(6), 0, ctx.dp(6), ctx.dp(5))
			}
			val line = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
			line.addView(dot, LinearLayout.LayoutParams(ctx.dp(8), ctx.dp(8)).apply { rightMargin = ctx.dp(3) })
			line.addView(plane, LinearLayout.LayoutParams(ctx.dp(12), ctx.dp(12)).apply { rightMargin = ctx.dp(2) })
			line.addView(meta)
			bottom.addView(line)
			bottom.addView(name, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(2) })
			box.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
			val top = LinearLayout(ctx).apply { setPadding(ctx.dp(3), ctx.dp(3), 0, 0) }
			top.addView(star, LinearLayout.LayoutParams(ctx.dp(20), ctx.dp(20)))
			top.addView(jet, LinearLayout.LayoutParams(ctx.dp(20), ctx.dp(20)))
			box.addView(top, FrameLayout.LayoutParams(WRAP, WRAP))
			box.addView(badge, FrameLayout.LayoutParams(WRAP, ctx.dp(18), Gravity.TOP or Gravity.END).apply { setMargins(0, ctx.dp(4), ctx.dp(4), 0) })
		}
	}

	private inner class Adapter : RecyclerView.Adapter<Tile>() {
		override fun getItemCount() = profiles.size
		override fun getItemId(position: Int) = profiles[position].str("profileId").toLongOrNull() ?: position.toLong()
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Tile {
			val t = Tile(parent.context)
			// One tap opens the profile, two taps the conversation.
			val taps = GestureDetector(act, object : GestureDetector.SimpleOnGestureListener() {
				override fun onDown(e: MotionEvent) = true
				override fun onSingleTapConfirmed(e: MotionEvent): Boolean { open(t.adapterPosition, false); return true }
				override fun onDoubleTap(e: MotionEvent): Boolean { open(t.adapterPosition, true); return true }
			})
			@Suppress("ClickableViewAccessibility")
			t.itemView.setOnTouchListener { _, e -> taps.onTouchEvent(e) }
			t.itemView.setOnClickListener { open(t.adapterPosition, false) }   // keyboard, TalkBack
			return t
		}
		override fun onBindViewHolder(t: Tile, position: Int) {
			val p = profiles[position]
			val hash = p.str("primaryMediaHash")
			val url = p.str("primaryImageUrl").ifEmpty { if (hash.isNotEmpty()) Img.thumb(hash) else "" }
			Img.load(t.photo, url, if (url.isEmpty()) noPhoto else null, act.dp(160))
			t.name.text = p.str("displayName")
			t.name.visibility = if (t.name.text.isEmpty()) View.GONE else View.VISIBLE
			val online = People.isOnline(p)
			val visiting = p.flag("isVisiting")
			t.dot.visibility = if (online && !visiting) View.VISIBLE else View.GONE
			t.plane.visibility = if (visiting) View.VISIBLE else View.GONE
			if (visiting) t.plane.setImageDrawable(act.icon("plane", if (online) T.online else T.offline))
			val meta = ArrayList<String>()
			if (!online && p.num("lastOnline") > 0) meta.add(People.ago(p.num("lastOnline")))
			if (p.given("distanceMeters")) meta.add(People.distance(p.num("distanceMeters")))
			t.meta.text = meta.joinToString(" · ")
			val small = columns > 4
			t.name.textSize = if (small) 10f else 12f
			t.meta.textSize = if (small) 9f else 11f
			// The grid says it ("isFavorite", older "favorite"); a star set since then counts too.
			val fav = People.favorite(p.str("profileId")) ?: (p.flag("isFavorite") || p.flag("favorite"))
			t.star.visibility = if (fav) View.VISIBLE else View.GONE
			t.jet.visibility = if (People.rightNowIn(p) == true) View.VISIBLE else View.GONE
			val unread = p.num("unreadCount").toInt()
			t.badge.visibility = if (unread > 0) View.VISIBLE else View.GONE
			t.badge.text = unread.toString()
			t.itemView.contentDescription = listOf(t.name.text, t.meta.text).filter { it.isNotEmpty() }.joinToString(", ")
		}
	}

	private fun open(position: Int, chat: Boolean) {
		val p = profiles.getOrNull(position) ?: return
		if (chat) { act.openChat(p.str("profileId"), p.str("displayName")); return }
		// The order of the grid, so that a swipe on the profile goes to the neighbours.
		act.openProfile(p.str("profileId"), ArrayList(profiles))
	}

	companion object { val QUICK = listOf("favorites", "onlineOnly", "rightNow", "sexualPositions") }
}

/** Dark towards the bottom, on the lower half of a tile. */
class HalfShade(ctx: Context) : View(ctx) {
	private val d = shade()
	override fun onDraw(c: android.graphics.Canvas) { d.setBounds(0, height / 2, width, height); d.draw(c) }
}

fun android.app.Activity.openProfile(id: String, order: List<JSONObject> = emptyList()) {
	if (id.isEmpty()) return
	ProfileActivity.order = order
	startActivity(Intent(this, ProfileActivity::class.java).putExtra("id", id))
}

fun android.app.Activity.openChat(id: String, name: String, conversation: String = "") {
	if (id.isEmpty()) return
	// Already open further down (chat → profile → Message): back to it, like FGActions on the iPhone.
	if (Screens.backTo { it is ChatActivity && it.profileId == id } != null) return
	startActivity(Intent(this, ChatActivity::class.java).putExtra("profile", id).putExtra("name", name).putExtra("conversation", conversation))
}
