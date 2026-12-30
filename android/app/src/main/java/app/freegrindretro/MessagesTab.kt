package app.freegrindretro

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject

/** Messages and received albums (FGMessagesViewController on iOS): filters,
 *  counts, arrows, selection by long press, a list that stays where it is. */
class MessagesTab(act: MainActivity) : Tab(act) {
	private val all = ArrayList<JSONObject>()        // as Grindr gives them
	private val entries = ArrayList<JSONObject>()    // after the filters applied here
	private var nextPage = 1
	private var loading = false
	private var showAlbums = false
	private var selecting = false

	/** Back while selecting ends the selection, like Done. */
	override fun back(): Boolean { if (!selecting) return false; toggleSelect(); return true }
	private val picked = LinkedHashSet<String>()     // conversation or album ids
	private var waiting = false                      // an update that waits for the selection to end
	private val refresh = SwipeRefreshLayout(act)
	private val list = RecyclerView(act)
	private val albumGrid = RecyclerView(act)
	private var albums: List<JSONObject> = emptyList()
	private val count = act.label("", 15f, T.muted)
	private val pickedLabel = act.label("", 15f, T.accent, true)
	private val selectButton = ImageView(act)
	private val doneZone = LinearLayout(act)
	private val doneLabel = act.label(L("Done"), 16f, T.accent, true)
	private val segment = Segment(act, listOf(L("Messages"), L("Albums"))) { switchTo(it == 1) }
	private val chips = ChipBar(act)
	private val actionBar = LinearLayout(act)
	private val empty = act.label("", 15f, T.muted).apply { gravity = Gravity.CENTER; visibility = View.GONE; setPadding(act.dp(24), 0, act.dp(24), 0) }
	private val noPhoto = Img.noPhoto(act)
	private val details = ProfileDetails(act.cacheDir) { later() }
	private val reads = ReadStates { later() }
	private val reFilter = Runnable { refilter() }
	private fun later() { Net.main.removeCallbacks(reFilter); Net.main.postDelayed(reFilter, 300) }
	private var pages = 0
	private var again = false
	// Declared with the other fields (before init) so paintChips, reached from init, never sees it null.
	private val quick = listOf("unreadOnly", "favoritesOnly", "onlineNowOnly", "rightNowOnly", "readByThem", "sexualPositions", "oldestFirst", "byDistance")
	// While the list is frozen (scrolled down, a filter, the oldest first or a selection), what came in waits here.
	private val pendingNew = ArrayList<JSONObject>()          // conversations not in the list yet
	private val pendingMoved = HashSet<String>()              // in the list, with a new message
	private var untickedByArrival = 0                         // ticked, then a message came: unticked
	private val tickedAt = HashMap<String, Double>()          // conversationId → lastActivityTimestamp when ticked
	private val banner = act.label("", 13f, T.accentFillText, true).apply {
		gravity = Gravity.CENTER
		background = rounded(T.accentFill, act.dp(16).toFloat())
		setPadding(act.dp(14), act.dp(6), act.dp(14), act.dp(6))
		elevation = act.dp(4).toFloat()
		visibility = View.GONE
		setOnClickListener { applyPending() }
	}
	private val applyLater = Runnable { applyPending() }
	private var filtersShown = ""                             // the filters the rows were chosen with
	private val justMoved = HashSet<String>()                 // went up in this update: never the anchor
	override val view: View
	private val live: (String, JSONObject) -> Unit = { type, payload ->
		if (type == "chat.v1.conversation_read") {
			// The other person has read up to there: the ticks turn blue at once.
			val p = payload.optJSONObject("payload") ?: payload
			if (p.str("profileId") != App.me) reads.markRead(p.str("conversationId"), p.num("timestamp"))
		} else if (type == "chat.v1.refresh_dynamic") { if (showAlbums) loadAlbums() }
		else if (type.startsWith("chat.v1.message") || type.startsWith("chat.v1.conversation")) {
			Net.main.removeCallbacks(soft)
			Net.main.postDelayed(soft, 600)
		}
	}
	private val soft = Runnable { softUpdate() }

	init {
		val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		// Top: the three dots (select) and the number ticked; Messages | Albums; arrows and the count at the far right.
		// The selector is in the middle of the screen; against the arrows when "Done" takes the room.
		val bar = NavBar(act)
		selectButton.setImageDrawable(act.icon("dots-v", T.accent))
		selectButton.scaleType = ImageView.ScaleType.CENTER_INSIDE
		selectButton.contentDescription = L("Select")
		selectButton.setOnClickListener { toggleSelect() }
		bar.left.addView(selectButton, LinearLayout.LayoutParams(act.dp(40), MATCH).apply { leftMargin = act.dp(6) })
		// "Done" and the number ticked: one target, from the edge and as high as the bar.
		doneZone.gravity = Gravity.CENTER_VERTICAL
		doneZone.setPadding(act.dp(12), 0, act.dp(8), 0)
		doneZone.minimumWidth = act.dp(80)
		doneZone.background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(T.border), null, rounded(-1, act.dp(10).toFloat()))
		doneZone.addView(doneLabel)
		doneZone.addView(pickedLabel.apply { setPadding(act.dp(6), 0, 0, 0) })
		doneZone.visibility = View.GONE
		doneZone.setOnClickListener { toggleSelect() }
		bar.left.addView(doneZone, LinearLayout.LayoutParams(WRAP, MATCH))
		bar.middle = act.roomy(segment)   // touched over the whole height of the bar
		val arrows = LinearLayout(act)
		arrows.addView(act.barIcon("up", T.accent, L("Back to top")) { current().smoothScrollToPosition(0) }.apply { setPadding(act.dp(2), act.dp(13), act.dp(2), act.dp(13)) }, LinearLayout.LayoutParams(act.dp(28), MATCH))
		arrows.addView(act.barIcon("down", T.accent, L("To the oldest")) { val n = current().adapter?.itemCount ?: 0; if (n > 0) current().smoothScrollToPosition(n - 1) }.apply { setPadding(act.dp(2), act.dp(13), act.dp(2), act.dp(13)) },
			LinearLayout.LayoutParams(act.dp(28), MATCH).apply { leftMargin = act.dp(2) })
		bar.right.addView(arrows, LinearLayout.LayoutParams(WRAP, MATCH))
		bar.right.addView(count.apply { setPadding(act.dp(6), 0, act.dp(8), 0) })
		box.addView(bar, LinearLayout.LayoutParams(MATCH, act.dp(NavBar.HEIGHT)))
		box.addView(View(act).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1))

		box.addView(chips, LinearLayout.LayoutParams(MATCH, WRAP))

		val frame = FrameLayout(act)
		list.layoutManager = LinearLayoutManager(act)
		list.adapter = Adapter()
		swipes()
		swipeAwayBanner()
		albumGrid.layoutManager = GridLayoutManager(act, 3)
		albumGrid.adapter = AlbumAdapter()
		albumGrid.setPadding(act.dp(2), act.dp(2), act.dp(2), act.dp(2))
		val lists = FrameLayout(act)
		lists.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
		lists.addView(albumGrid, FrameLayout.LayoutParams(MATCH, MATCH))
		refresh.addView(lists)
		refresh.setColorSchemeColors(T.accent)
		refresh.setProgressBackgroundColorSchemeColor(T.surface)
		refresh.setOnRefreshListener { if (showAlbums) loadAlbums() else if (selecting) refresh.isRefreshing = false else reload() }
		frame.addView(refresh, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(empty, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
		frame.addView(banner, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { setMargins(act.dp(12), act.dp(6), act.dp(12), 0) })
		box.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))

		// Actions on the ticked ones, at the bottom while selecting.
		actionBar.setBackgroundColor(T.surface)
		actionBar.gravity = Gravity.CENTER_VERTICAL
		actionBar.visibility = View.GONE
		box.addView(actionBar, LinearLayout.LayoutParams(MATCH, act.dp(50)))
		view = box

		list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
				val lm = rv.layoutManager as LinearLayoutManager
				if (!loading && nextPage > 0 && lm.findLastVisibleItemPosition() > entries.size - 5) loadPage(false)
				// Back at the very top, without a filter or a selection: the list is live again.
				if (!frozen() && (pendingNew.isNotEmpty() || pendingMoved.isNotEmpty())) { Net.main.removeCallbacks(applyLater); Net.main.postDelayed(applyLater, 300) }
			}
		})
		Events.add(live)
		switchTo(false)
	}

	private fun current() = if (showAlbums) albumGrid else list

	override fun shown() {
		paintChips()
		act.showBottomBar(!selecting)   // keep the nav state in step when coming back to this tab
		if (showAlbums) loadAlbums() else if (all.isEmpty()) reload() else softUpdate()
	}

	override fun closed() { Events.remove(live); for (r in listOf(soft, applyLater)) Net.main.removeCallbacks(r) }
	override fun again() = current().smoothScrollToPosition(0)

	private fun switchTo(albumsTab: Boolean) {
		if (selecting) toggleSelect()
		showAlbums = albumsTab
		segment.selected = if (albumsTab) 1 else 0
		list.visibility = if (albumsTab) View.GONE else View.VISIBLE
		albumGrid.visibility = if (albumsTab) View.VISIBLE else View.GONE
		chips.visibility = if (albumsTab) View.GONE else View.VISIBLE
		if (albumsTab) loadAlbums() else { paintChips(); showCount(); showEmpty() }
	}

	// MARK: Filters (Unread, favourites, Right Now asked to Grindr; online, read, position and the rest applied here)

	private fun paintChips() {
		val f = Filters.get(true)
		fun on(k: String) = f.optBoolean(k)
		fun toggle(k: String) { Filters.put(true, k, if (Filters.get(true).optBoolean(k)) null else true); paintChips(); reload() }
		val roles = Filters.ints(f, "sexualPositions")
		val more = Filters.others(true, quick)
		chips.show(listOf(
			Chip("envelope", if (on("unreadOnly")) T.accent else T.muted, "", on("unreadOnly"), L("Unread")) { toggle("unreadOnly") },
			Chip(if (on("favoritesOnly")) "star-on" else "star", if (on("favoritesOnly")) T.star else T.muted, "", on("favoritesOnly"), L("Favorites")) { toggle("favoritesOnly") },
			Chip("dot", if (on("onlineNowOnly")) T.online else T.muted, "", on("onlineNowOnly"), L("Online")) { toggle("onlineNowOnly") },
			Chip("splash", if (on("rightNowOnly")) T.rightNow else T.muted, "", on("rightNowOnly"), L("Right Now")) { toggle("rightNowOnly") },
			Chip("checks", if (on("readByThem")) T.read else T.muted, "", on("readByThem"), L("Read by the other person")) { toggle("readByThem") },
			Chip("roles", if (roles.isNotEmpty()) T.accent else T.muted, if (roles.isNotEmpty()) "${roles.size}" else "", roles.isNotEmpty(), L("Position")) {
				Filters.positions(act, roles) { p -> Filters.put(true, "sexualPositions", if (p.isEmpty()) null else JSONArray(p)); paintChips(); reload() }
			},
			Chip("sort", if (on("oldestFirst")) T.accent else T.muted, "", on("oldestFirst"), L("Oldest first")) { Filters.put(true, "byDistance", null); toggle("oldestFirst") },
			// Nearest first: the conversations sorted by distance (the location icon of the chat).
			Chip("here", if (on("byDistance")) T.accent else T.muted, "", on("byDistance"), L("Nearest first")) { Filters.put(true, "oldestFirst", null); toggle("byDistance") },
			Chip("sliders", if (more > 0) T.accent else T.muted, if (more > 0) "$more" else "", more > 0, L("Filters")) {
				act.startActivity(Intent(act, FiltersActivity::class.java).putExtra("inbox", true))
			}))
	}

	private fun askedBody(): Map<String, Any>? {
		val f = Filters.get(true)
		if (!f.optBoolean("unreadOnly") && !f.optBoolean("favoritesOnly") && !f.optBoolean("rightNowOnly")) return null
		return mapOf("unreadOnly" to f.optBoolean("unreadOnly"), "favoritesOnly" to f.optBoolean("favoritesOnly"),
			"rightNowOnly" to f.optBoolean("rightNowOnly"), "onlineNowOnly" to false, "distanceMeters" to JSONObject.NULL, "positions" to JSONArray())
	}

	private fun other(d: JSONObject) = d.objects("participants").firstOrNull().str("profileId")

	/** Same rules as on the iPhone: online, photo, distance and position come with the inbox;
	 *  the rest is read once a day on each profile, and "read" in each conversation. */
	private fun keeps(d: JSONObject, f: JSONObject): Boolean {
		val o = d.objects("participants").firstOrNull()
		if (f.optBoolean("onlineNowOnly") && !People.isOnline(o)) return false
		if (f.optBoolean("photoOnly") && o.str("primaryMediaHash").isEmpty()) return false
		val max = f.optDouble("distance", 0.0)
		if (max > 0) { val m = metres(o); if (m == null || m > max) return false }
		if (!matches(o.at("position"), Filters.strings(f, "sexualPositions"))) return false
		// Details last: they cost a request.
		if (needsDetails(f)) {
			val p = details.of(other(d)) ?: return false   // being read; the list is filtered again afterwards
			for ((k, field) in detailLists) if (!matches(p.at(field), Filters.strings(f, k))) return false
			if (!within(p.num("age"), f, "ageMin", "ageMax") || !within(p.num("height"), f, "heightCmMin", "heightCmMax") || !within(p.num("weight"), f, "weightGramsMin", "weightGramsMax")) return false
		}
		if (f.optBoolean("readByThem") && reads.read(d) != true) return false
		return true
	}

	private val detailLists = mapOf("genders" to "genders", "tags" to "profileTags", "tribes" to "grindrTribes", "bodyTypes" to "bodyType", "lookingFor" to "lookingFor", "meetAt" to "meetAt",
		"nsfwPics" to "nsfw", "relationshipStatuses" to "relationshipStatus", "sexualHealth" to "sexualHealth")

	private fun metres(o: JSONObject?): Double? = listOf("distanceMetres", "distanceMeters").firstOrNull { o.given(it) }?.let { o.num(it) }

	/** value: a number, a text or a list of them; an empty choice keeps everyone. */
	private fun matches(value: Any?, chosen: List<String>): Boolean {
		if (chosen.isEmpty()) return true
		val values = if (value is JSONArray) value.values() else listOfNotNull(value)
		if (values.isEmpty()) return "-1" in chosen   // "not specified"
		return values.any { it.str() in chosen }
	}

	private fun within(v: Double, f: JSONObject, lo: String, hi: String): Boolean {
		val a = f.optDouble(lo, 0.0); val b = f.optDouble(hi, 0.0)
		if (a <= 0 && b <= 0) return true
		return v > 0 && v >= a && (b <= 0 || v <= b)
	}

	private fun needsDetails(f: JSONObject) = detailLists.keys.any { Filters.strings(f, it).isNotEmpty() } ||
		Filters.ranges.any { f.optDouble(it.lo, 0.0) > 0 || f.optDouble(it.hi, 0.0) > 0 }

	private fun filtersHere(f: JSONObject) = f.optBoolean("onlineNowOnly") || f.optBoolean("readByThem") || Filters.others(true, quick) > 0 || Filters.ints(f, "sexualPositions").isNotEmpty()

	// MARK: Frozen list
	// Scrolled down, with a filter, the oldest first or a selection: rows keep their
	// place and nothing leaves the list; a row with a new message changes in place.
	// What moved or came in is counted on the banner; a tap (or pulling down) puts it in order.

	private fun oldestFirst() = Filters.get(true).optBoolean("oldestFirst")
	private fun byDistance() = Filters.get(true).optBoolean("byDistance")
	/** A sort of its own (oldest or nearest first): always sorted again as a whole, never frozen in place. */
	private fun sorted() = oldestFirst() || byDistance()
	private fun anyFilter(): Boolean {
		val f = Filters.get(true)
		return listOf("unreadOnly", "favoritesOnly", "onlineNowOnly", "rightNowOnly", "readByThem").any { f.optBoolean(it) } ||
			Filters.ints(f, "sexualPositions").isNotEmpty() || Filters.others(true, quick) > 0
	}
	/** Under a filter the list is not frozen: a conversation with something new (from
	 *  them or my answer) goes up in the same filtered list, and none leaves it (see refilter). */
	private fun frozen() = selecting || (!sorted() && !anyFilter() && list.canScrollVertically(-1))

	private fun updateBanner() {
		val parts = ArrayList<String>()
		if (untickedByArrival > 0) parts.add(Lf("%ld ticked conversation(s) got a new message and were unticked", untickedByArrival))
		if (pendingMoved.isNotEmpty()) parts.add(Lf("%ld conversation(s) with a new message", pendingMoved.size))
		if (pendingNew.isNotEmpty()) parts.add(Lf("%ld new conversation(s)", pendingNew.size))
		var text = "↑ " + parts.joinToString(" · ")
		if (!selecting && (pendingMoved.isNotEmpty() || pendingNew.isNotEmpty())) text += " — " + L("Refresh")
		banner.text = text
		// Swiped away: it comes back only when something new is added to it.
		banner.visibility = if (parts.isEmpty() || showAlbums || text == dismissedBanner) View.GONE else View.VISIBLE
		if (banner.visibility == View.VISIBLE) { banner.translationY = 0f; banner.alpha = 1f }
	}

	private var dismissedBanner = ""

	/** A tap on the banner refreshes; a swipe up puts it away, like a notification. */
	@android.annotation.SuppressLint("ClickableViewAccessibility")
	private fun swipeAwayBanner() {
		var downY = 0f
		banner.setOnTouchListener { v, e ->
			when (e.actionMasked) {
				android.view.MotionEvent.ACTION_DOWN -> { downY = e.rawY; true }
				android.view.MotionEvent.ACTION_MOVE -> { v.translationY = minOf(0f, e.rawY - downY); true }
				android.view.MotionEvent.ACTION_UP -> {
					val dy = e.rawY - downY
					if (dy < -act.dp(18)) {
						dismissedBanner = banner.text.toString()
						v.animate().translationY(-v.height.toFloat() * 2).alpha(0f).setDuration(150).withEndAction { v.visibility = View.GONE; v.translationY = 0f; v.alpha = 1f }.start()
					} else {
						v.animate().translationY(0f).setDuration(120).start()
						if (kotlin.math.abs(dy) < act.dp(8)) v.performClick()
					}
					true
				}
				android.view.MotionEvent.ACTION_CANCEL -> { v.animate().translationY(0f).setDuration(120).start(); true }
				else -> false
			}
		}
	}

	/** Banner or pull down: what waited goes in, in order, and the list goes back to the top. */
	private fun applyPending() {
		if (selecting) { untickedByArrival = 0; updateBanner(); return }   // order waits for the end of the selection
		if (pendingNew.isEmpty() && pendingMoved.isEmpty()) { updateBanner(); return }
		val moved = ArrayList<JSONObject>(all.filter { it.str("conversationId") in pendingMoved })
		all.removeAll(moved.toSet())
		moved.addAll(pendingNew)
		moved.sortByDescending { it.num("lastActivityTimestamp") }
		all.addAll(0, moved)
		pendingNew.clear(); pendingMoved.clear(); untickedByArrival = 0
		refilter(true)
		list.scrollToPosition(0)
		updateBanner()
	}

	/** The conversation at the top of the screen stays at the same height,
	 *  even when new ones come in above it. At the very top, the new ones show. */
	private fun refilter(force: Boolean = false) {
		val f = Filters.get(true)
		// Filters changed (here or in the Filters screen): chosen again, that is what was asked.
		val force = force || f.toString() != filtersShown
		filtersShown = f.toString()
		// Under a filter, a row already shown stays even when it stops matching (answered:
		// no longer unread), until the filters change or the list is reloaded.
		val shownNow = if (!force && anyFilter()) entries.map { it.str("conversationId") }.toHashSet() else emptySet<String>()
		var kept = all.filter { keeps(it, f) || it.str("conversationId") in shownNow }
		// Oldest first: to answer the old ones in their order.
		if (oldestFirst()) kept = kept.sortedBy { it.num("lastActivityTimestamp") }
		// Nearest first; those without a distance at the end, newest first among equals.
		if (byDistance()) kept = kept.sortedWith(compareBy<JSONObject> { metres(it.objects("participants").firstOrNull()) ?: Double.MAX_VALUE }.thenByDescending { it.num("lastActivityTimestamp") })
		// A sort of its own is kept whole: the pages still loading take their place in it, not the end.
		if (!force && entries.isNotEmpty() && frozen() && !sorted()) {
			// Frozen: the rows shown stay, in their order, with what is new in them;
			// a page loaded further down adds its rows at the end.
			val byId = all.associateBy { it.str("conversationId") }
			val waiting = pendingNew.map { it.str("conversationId") }.toHashSet()
			val rows = entries.map { byId[it.str("conversationId")] ?: it }.toMutableList()
			val shown = rows.map { it.str("conversationId") }.toHashSet()
			for (d in kept) { val cid = d.str("conversationId"); if (cid !in shown && cid !in waiting && cid !in pendingMoved) rows.add(d) }
			entries.clear(); entries.addAll(rows)
			list.adapter?.notifyDataSetChanged()
			showCount(); showEmpty(); updateBanner()
			return
		}
		if (selecting) return   // rows must not move under the selection
		val lm = list.layoutManager as LinearLayoutManager
		// The anchor is the first row on screen that did not just go up: the one I
		// answered leaves for the top, the screen stays where I was.
		val top = lm.findFirstVisibleItemPosition()
		val scrolled = top > 0 || (top == 0 && (list.getChildAt(0)?.top ?: 0) < 0)
		var first = top
		while (first >= 0 && first <= lm.findLastVisibleItemPosition() && entries.getOrNull(first)?.str("conversationId") in justMoved) first++
		val anchor = if (scrolled && first >= 0) entries.getOrNull(first)?.str("conversationId") else null
		val offset = lm.findViewByPosition(first)?.top ?: 0
		entries.clear()
		entries.addAll(kept)
		list.adapter?.notifyDataSetChanged()
		if (anchor != null) {
			val i = entries.indexOfFirst { it.str("conversationId") == anchor }
			if (i >= 0) lm.scrollToPositionWithOffset(i, offset)
		}
		showCount()
		showEmpty()
	}

	// MARK: Loading

	private fun reload() {
		if (selecting) { refresh.isRefreshing = false; return }
		if (loading) { again = true; return }
		// Everything again, in order: nothing waits any more.
		pendingNew.clear(); pendingMoved.clear(); untickedByArrival = 0
		updateBanner()
		if (Filters.others(true, quick) == 0) details.forgetWaiting()
		nextPage = 1
		pages = 0
		loadPage(true)
	}

	private fun loadPage(reset: Boolean) {
		if (loading || nextPage <= 0) { refresh.isRefreshing = false; return }
		loading = true
		Net.req("POST", "/v4/inbox?page=$nextPage", askedBody()) { r ->
			loading = false
			refresh.isRefreshing = false
			if (again) { again = false; reload(); return@req }
			if (r.error != null) { if (all.isEmpty()) { empty.text = r.error; empty.visibility = View.VISIBLE }; return@req }
			if (reset) all.clear()
			pages++
			val seen = all.map { it.str("conversationId") }.toHashSet()
			for (e in r.json.objects("entries")) {
				val d = e.optJSONObject("data") ?: continue
				if (seen.add(d.str("conversationId"))) all.add(d)
				remember(d)
			}
			nextPage = (r.json.at("nextPage") as? Number)?.toInt() ?: 0
			refilter(reset)
			// Oldest or nearest first needs the whole inbox (the oldest are on the last page).
			if (sorted() && nextPage > 0 && pages < 60) { loadPage(false); return@req }
			// A filter applied here can empty a page: look further, within reason.
			if (filtersHere(Filters.get(true)) && entries.size < 12 && nextPage > 0 && pages < 10) loadPage(false)
		}
	}

	/** First page again, merged into the list as it is: a conversation with
	 *  something new goes to the top, the others keep their place. */
	private fun softUpdate() {
		if (all.isEmpty()) { reload(); return }
		if (loading) { waiting = true; return }
		val asked = askedBody()
		Net.req("POST", "/v4/inbox?page=1", asked) { r ->
			if (r.error != null) return@req
			val frozen = frozen()
			val moved = ArrayList<JSONObject>()
			for (e in r.json.objects("entries")) {
				val d = e.optJSONObject("data") ?: continue
				remember(d)
				val cid = d.str("conversationId")
				val i = all.indexOfFirst { it.str("conversationId") == cid }
				if (i < 0) {
					if (!frozen) { moved.add(d); continue }
					val w = pendingNew.indexOfFirst { it.str("conversationId") == cid }
					if (w < 0) pendingNew.add(d) else pendingNew[w] = d
					continue
				}
				val newer = d.num("lastActivityTimestamp") > all[i].num("lastActivityTimestamp")
				// My own answer is not news: the row is brought up to date where it is.
				val fromThem = newer && d.str("preview.senderId") != App.me
				val ticked = tickedAt[cid]
				if (fromThem && ticked != null && d.num("lastActivityTimestamp") > ticked) {
					// Ticked, then a message came: unticked, so that it cannot be deleted unseen.
					tickedAt.remove(cid); picked.remove(cid); untickedByArrival++; showPicked()
				}
				if (newer && !frozen) { all.removeAt(i); moved.add(d); justMoved.add(cid) }
				else { if (fromThem) pendingMoved.add(cid); all[i] = d }   // frozen, or read, renamed…: same place
			}
			all.addAll(0, moved)
			refilter()
			if (asked == null) justMoved.clear()
			// With a filter asked to Grindr, a row can stop matching (answered: no longer
			// unread) and so be missing from the answer: the plain first page updates it in place.
			if (asked != null) Net.req("POST", "/v4/inbox?page=1", null) { r2 ->
				if (r2.error != null) return@req
				var any = false
				for (e in r2.json.objects("entries")) {
					val d = e.optJSONObject("data") ?: continue
					val i = all.indexOfFirst { it.str("conversationId") == d.str("conversationId") }
					if (i < 0 || d.num("lastActivityTimestamp") < all[i].num("lastActivityTimestamp")) continue
					if (d.toString() == all[i].toString()) continue
					any = true
					if (d.num("lastActivityTimestamp") > all[i].num("lastActivityTimestamp") && !frozen()) { all.removeAt(i); all.add(0, d); justMoved.add(d.str("conversationId")) }   // answered: up in the same list
					else all[i] = d
				}
				if (any) refilter()
				justMoved.clear()
			}
		}
	}

	private fun remember(d: JSONObject) {
		val pid = other(d)
		if (pid.isNotEmpty()) Prefs.p.edit().putString("fg.name.$pid", d.str("name")).apply()   // for notifications
	}

	private fun showCount() {
		count.text = if (showAlbums) "${albums.size}" else if (nextPage > 0) "${entries.size}+" else "${entries.size}"
	}

	private fun showEmpty() {
		val n = if (showAlbums) albums.size else entries.size
		empty.text = when {
			showAlbums -> L("Nobody has shared an album with you.")
			loading || reads.busy || details.busy -> L("Loading…")
			all.isNotEmpty() || Filters.active(Filters.get(true)).length() > 0 -> L("No conversation matches these filters.")
			else -> L("No conversations.")
		}
		empty.visibility = if (n == 0) View.VISIBLE else View.GONE
	}

	/** Swipe left: Delete at once (a full swipe already says it, no question).
	 *  Swipe right: Pin or Unpin. Not while selecting. */
	private fun swipes() {
		val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
		val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = act.dp(15).toFloat(); isFakeBoldText = true }
		androidx.recyclerview.widget.ItemTouchHelper(object : androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(0,
			androidx.recyclerview.widget.ItemTouchHelper.LEFT or androidx.recyclerview.widget.ItemTouchHelper.RIGHT) {
			override fun onMove(rv: RecyclerView, a: RecyclerView.ViewHolder, b: RecyclerView.ViewHolder) = false
			override fun getSwipeDirs(rv: RecyclerView, h: RecyclerView.ViewHolder) = if (selecting) 0 else super.getSwipeDirs(rv, h)
			override fun getSwipeThreshold(h: RecyclerView.ViewHolder) = 0.5f
			override fun onSwiped(h: RecyclerView.ViewHolder, dir: Int) {
				val pos = h.adapterPosition
				val d = entries.getOrNull(pos) ?: return
				val cid = d.str("conversationId")
				if (dir == androidx.recyclerview.widget.ItemTouchHelper.LEFT) {
					Net.req("DELETE", "/v4/chat/conversation/$cid") { r ->
						if (r.error != null) { act.alert(L("Failed"), r.error); list.adapter?.notifyDataSetChanged() } else removeRow(cid)
					}
				} else {
					list.adapter?.notifyItemChanged(pos)   // the row comes back while Grindr answers
					val pinned = d.flag("pinned")
					Net.req("POST", "/v4/chat/conversation/$cid/" + if (pinned) "unpin" else "pin") { r ->
						// Pinned ones go to the top in Grindr's order: reload, like Grindr's app.
						if (r.error != null) act.alert(L("Failed"), r.error) else reload()
					}
				}
			}
			override fun onChildDraw(c: android.graphics.Canvas, rv: RecyclerView, h: RecyclerView.ViewHolder, dX: Float, dY: Float, state: Int, active: Boolean) {
				val v = h.itemView
				if (dX != 0f) {
					val left = dX < 0
					val pinned = entries.getOrNull(h.adapterPosition)?.flag("pinned") == true
					paint.color = if (left) T.danger else 0xFF34C759.toInt()   // pin: green, as in iOS
					val r = if (left) android.graphics.RectF(v.right + dX, v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat())
						else android.graphics.RectF(v.left.toFloat(), v.top.toFloat(), v.left + dX, v.bottom.toFloat())
					c.drawRect(r, paint)
					text.color = 0xFFFFFFFF.toInt()
					val label = if (left) L("Delete") else if (pinned) L("Unpin") else L("Pin")
					val y = v.top + v.height / 2f + text.textSize / 3
					if (left) c.drawText(label, v.right - act.dp(16) - text.measureText(label), y, text) else c.drawText(label, v.left + act.dp(16).toFloat(), y, text)
				}
				super.onChildDraw(c, rv, h, dX, dY, state, active)
			}
		}).attachToRecyclerView(list)
	}

	// MARK: Selection

	private fun toggleSelect() {
		selecting = !selecting
		picked.clear()
		tickedAt.clear()
		untickedByArrival = 0
		updateBanner()
		selectButton.visibility = if (selecting) View.GONE else View.VISIBLE
		doneZone.visibility = if (selecting) View.VISIBLE else View.GONE
		count.visibility = if (selecting) View.GONE else View.VISIBLE   // its place goes to "Done"
		showPicked()
		actionBar.removeAllViews()
		actionBar.visibility = if (selecting) View.VISIBLE else View.GONE
		act.showBottomBar(!selecting)   // the action bar takes the very bottom, like iOS
		if (selecting) {
			fun action(icon: String, label: String, color: Int = T.text, run: () -> Unit) {
				actionBar.addView(ImageView(act).apply {
					setImageDrawable(act.icon(icon, color)); scaleType = ImageView.ScaleType.CENTER_INSIDE
					contentDescription = label
					setOnClickListener { if (picked.isNotEmpty()) run() }
				}, LinearLayout.LayoutParams(0, MATCH, 1f))
			}
			if (showAlbums) action("trash", L("Remove"), T.danger) { removeAlbums() }
			else {
				action("pushpin", L("Pin")) { bulk { cid, done -> Net.req("POST", "/v4/chat/conversation/$cid/pin") { done(it.error) } } }
				action("pushpin-off", L("Unpin")) { bulk { cid, done -> Net.req("POST", "/v4/chat/conversation/$cid/unpin") { done(it.error) } } }
				action("bell-off", L("Mute")) { bulk { cid, done -> Net.req("POST", "/v1/push/conversation/$cid/mute") { done(it.error) } } }
				action("bell", L("Unmute")) { bulk { cid, done -> Net.req("POST", "/v1/push/conversation/$cid/unmute") { done(it.error) } } }
				action("checks", L("Mark as read"), T.read) { bulk { cid, done -> Net.req("POST", "/v4/chat/conversation/$cid/read/0:00000000-0000-0000-0000-000000000000") { done(null) } } }
				action("trash", L("Delete"), T.danger) {
					act.confirm(Lf("Delete %lu conversation(s)?", picked.size), L("Delete")) { deleteCheckingArrivals() }
				}
			}
		}
		list.adapter?.notifyDataSetChanged()
		albumGrid.adapter?.notifyDataSetChanged()
		if (!selecting && (waiting || true)) { waiting = false; if (showAlbums) loadAlbums() else softUpdate() }
	}

	/** Each conversation leaves the list as soon as Grindr confirms it, the others stay put. */
	private fun removeRow(cid: String) {
		all.removeAll { it.str("conversationId") == cid }
		tickedAt.remove(cid); picked.remove(cid); showPicked()
		val row = entries.indexOfFirst { it.str("conversationId") == cid }
		if (row < 0) return
		entries.removeAt(row)
		list.adapter?.notifyItemRemoved(row)
		showCount(); showEmpty()
	}

	private fun deleteProgressively(ids: List<String>) {
		var left = ids.size
		var failures = 0
		for (cid in ids) Net.req("DELETE", "/v4/chat/conversation/$cid") { r ->
			if (r.error != null) failures++ else removeRow(cid)
			if (--left == 0) {
				if (failures > 0) act.toast(Lf("%ld failed", failures))
				if (selecting) toggleSelect()
			}
		}
	}

	/** Last look before deleting: a conversation that got a message since it was ticked
	 *  is kept unless asked otherwise. The newest conversations are on the first page. */
	private fun deleteCheckingArrivals() {
		val ids = picked.toList()
		Net.req("POST", "/v4/inbox?page=1", null) { r ->
			// Not known whether something came in: nothing is deleted.
			if (r.error != null) { act.alert(L("Could not check"), r.error); return@req }
			val fresh = r.json.objects("entries").mapNotNull { it.optJSONObject("data") }.filter { d ->
				val cid = d.str("conversationId")
				val at = tickedAt[cid]
				cid in ids && at != null && d.num("lastActivityTimestamp") > at
			}.map { it.str("conversationId") }
			fun remove(list: List<String>) {
				if (list.isEmpty()) { if (selecting) toggleSelect(); return }
				picked.retainAll(list.toSet())
				deleteProgressively(list)
			}
			if (fresh.isEmpty()) { remove(ids); return@req }
			act.dialog().setTitle(Lf("%ld conversation(s) received a message since your selection", fresh.size))
				.setPositiveButton(L("Keep them")) { _, _ -> remove(ids - fresh.toSet()) }
				.setNeutralButton(L("Delete anyway")) { _, _ -> remove(ids) }
				.setNegativeButton(L("Cancel"), null).show()
		}
	}

	private fun showPicked() { pickedLabel.text = if (selecting) picked.size.toString() else "" }

	private fun pick(id: String, position: Int, rv: RecyclerView) {
		if (!picked.add(id)) { picked.remove(id); tickedAt.remove(id) }
		else entries.firstOrNull { it.str("conversationId") == id }?.let { tickedAt[id] = it.num("lastActivityTimestamp") }
		showPicked()
		rv.adapter?.notifyItemChanged(position)
	}

	private fun longPress(id: String, position: Int, rv: RecyclerView, v: View) {
		v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
		if (!selecting) toggleSelect()
		if (!picked.contains(id)) pick(id, position, rv)
	}

	private fun bulk(action: (String, (String?) -> Unit) -> Unit) {
		val ids = picked.toList()
		var left = ids.size
		var failures = 0
		for (cid in ids) action(cid) { err ->
			if (err != null) failures++
			if (--left == 0) {
				if (failures > 0) act.toast(Lf("%ld failed", failures))
				if (selecting) toggleSelect()
				reload()
			}
		}
	}

	// MARK: Received albums

	private fun loadAlbums() {
		refresh.isRefreshing = true
		Net.req("POST", "/v3/pressie-albums/feed", mapOf<String, Any>()) { r ->
			refresh.isRefreshing = false
			if (r.error != null) { if (albums.isEmpty()) { empty.text = r.error; empty.visibility = View.VISIBLE }; return@req }
			val now = System.currentTimeMillis().toDouble()
			albums = r.json.objects("sharedAlbums").filter { a ->
				val end = a.num("expiresAt").let { if (it == 0.0) a.num("shareExpiresAt") else it }
				end <= 0 || end > now
			}
			albumGrid.adapter?.notifyDataSetChanged()
			showCount()
			showEmpty()
		}
	}

	private fun removeAlbums() {
		val ids = picked.toList()
		act.confirm(Lf("Remove %lu album(s)?", ids.size), L("Remove")) {
			var left = ids.size
			for (id in ids) Net.req("PUT", "/v1/albums/$id/shares/remove") { if (--left == 0) { if (selecting) toggleSelect(); loadAlbums() } }
		}
	}

	/** Cover, the owner's face in the middle, name and time left at the bottom, photos and
	 *  videos at the top left, NEW at the top right, a lock at the bottom right (FGAlbumTile). */
	private class AlbumTile(ctx: Context) : RecyclerView.ViewHolder(Ratio(ctx, 1.25f)) {
		val box = itemView as Ratio
		val cover = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val owner = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val name = ctx.label("", 12f, 0xFFFFFFFF.toInt()).apply { setSingleLine(); typeface = RowCell.MEDIUM; includeFontPadding = false; ellipsize = android.text.TextUtils.TruncateAt.END }
		val left = ctx.label("", 11f, 0xD9FFFFFF.toInt()).apply { setSingleLine(); includeFontPadding = false }
		val count = pill(ctx)
		val flag = pill(ctx)
		val check = ctx.label("✓", 15f, T.accentText, true).apply { gravity = Gravity.CENTER; includeFontPadding = false }

		private fun pill(ctx: Context) = ctx.label("", 11f, 0xFFFFFFFF.toInt(), true).apply {
			gravity = Gravity.CENTER; includeFontPadding = false; setSingleLine()
			background = rounded(0x99000000.toInt(), ctx.dp(9).toFloat())
			setPadding(ctx.dp(6), 0, ctx.dp(6), 0)
		}

		init {
			box.clipRounded(ctx.dp(8).toFloat(), T.surface2)
			box.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.dp(2), ctx.dp(2), ctx.dp(2), ctx.dp(2)) }
			box.addView(cover, FrameLayout.LayoutParams(MATCH, MATCH))
			box.addView(HalfShade(ctx), FrameLayout.LayoutParams(MATCH, MATCH))
			val ring = FrameLayout(ctx).apply { background = rounded(0xFFFFFFFF.toInt(), ctx.dp(10).toFloat()); setPadding(ctx.dp(2), ctx.dp(2), ctx.dp(2), ctx.dp(2)) }
			owner.clipRounded(ctx.dp(8).toFloat(), T.surface2)
			ring.addView(owner, FrameLayout.LayoutParams(MATCH, MATCH))
			box.addView(ring, FrameLayout.LayoutParams(ctx.dp(60), ctx.dp(60), Gravity.CENTER))
			val bottom = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(6), 0, ctx.dp(6), ctx.dp(5)) }
			bottom.addView(name)
			bottom.addView(left, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(2) })
			box.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
			box.addView(count, FrameLayout.LayoutParams(WRAP, ctx.dp(18), Gravity.TOP or Gravity.START).apply { setMargins(ctx.dp(5), ctx.dp(5), 0, 0) })
			box.addView(flag, FrameLayout.LayoutParams(WRAP, ctx.dp(18), Gravity.TOP or Gravity.END).apply { setMargins(0, ctx.dp(5), ctx.dp(5), 0) })
			box.addView(check, FrameLayout.LayoutParams(ctx.dp(24), ctx.dp(24), Gravity.TOP or Gravity.END).apply { setMargins(0, ctx.dp(5), ctx.dp(5), 0) })
		}
	}

	private fun ownerOf(a: JSONObject) = a.str("ownerProfileId").ifEmpty { a.str("profile.profileId") }

	private inner class AlbumAdapter : RecyclerView.Adapter<AlbumTile>() {
		override fun getItemCount() = albums.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = AlbumTile(parent.context)
		override fun onBindViewHolder(t: AlbumTile, position: Int) {
			val a = albums[position]
			val id = a.str("albumId")
			val face = a.str("profile.profileUrl")
			val name = a.str("profile.name").ifEmpty { a.str("name") }
			Img.load(t.cover, listOf(a.str("coverContent.location"), a.str("coverContent.thumbUrl"), a.str("coverUrl"), face).firstOrNull { it.isNotEmpty() }, null, act.dp(180))
			Img.load(t.owner, face.ifEmpty { null }, noPhoto, act.dp(80))
			t.name.text = name.ifEmpty { L("Someone") }
			val end = a.num("expiresAt").let { if (it > 0) it else a.num("expiresat") }
			val rest = end - System.currentTimeMillis()
			t.left.text = if (rest <= 0) "" else "⏳ " + if (rest < 3600e3) Lf("%.0f min", Math.ceil(rest / 60e3)) else if (rest < 86400e3) Lf("%.0f h", rest / 3600e3) else Lf("%.0f d", rest / 86400e3)
			t.left.visibility = if (t.left.text.isEmpty()) View.GONE else View.VISIBLE
			val photos = a.num("imageCount").toInt().let { if (it > 0) it else a.num("contentCount.imageCount").toInt() }
			val videos = a.num("videoCount").toInt().let { if (it > 0) it else a.num("contentCount.videoCount").toInt() }
			t.count.text = listOfNotNull(if (photos > 0) "📷 $photos" else null, if (videos > 0) "🎬 $videos" else null).joinToString("  ")
			t.count.visibility = if (t.count.text.isEmpty()) View.GONE else View.VISIBLE
			val locked = a.given("albumViewable") && !a.flag("albumViewable")
			val fresh = a.flag("hasUnseenContent")
			t.flag.text = if (locked) "🔒" else L("NEW")
			t.flag.background = rounded(if (locked) 0x99000000.toInt() else T.accent, act.dp(9).toFloat())
			t.flag.setTextColor(if (locked) 0xFFFFFFFF.toInt() else T.accentText)
			t.flag.visibility = if (!selecting && (locked || fresh)) View.VISIBLE else View.GONE
			// NEW at the top, the lock at the bottom right.
			(t.flag.layoutParams as FrameLayout.LayoutParams).let { p ->
				p.gravity = (if (locked) Gravity.BOTTOM else Gravity.TOP) or Gravity.END
				p.bottomMargin = if (locked) act.dp(5) else 0
				t.flag.layoutParams = p
			}
			val on = selecting && id in picked
			t.check.visibility = if (selecting) View.VISIBLE else View.GONE
			t.check.text = if (on) "✓" else ""
			t.check.background = if (on) rounded(T.accent, act.dp(12).toFloat()) else rounded(0x66000000, act.dp(12).toFloat(), act.dp(2), 0xFFFFFFFF.toInt())
			t.cover.alpha = if (locked) 0.35f else 1f
			t.itemView.contentDescription = "${t.name.text}, ${t.count.text}"
			t.owner.setOnClickListener { if (selecting) pick(id, t.adapterPosition, albumGrid) else act.openProfile(ownerOf(a)) }
			t.itemView.setOnClickListener {
				if (selecting) { pick(id, t.adapterPosition, albumGrid); return@setOnClickListener }
				val end = a.num("expiresAt").let { if (it > 0) it else a.num("shareExpiresAt") }.toLong()
				act.startActivity(Intent(act, AlbumActivity::class.java).putExtra("id", id).putExtra("mine", false).putExtra("title", name).putExtra("owner", ownerOf(a)).putExtra("ownerName", name)
					.putExtra("ephemeral", end > 0).putExtra("expires", end))
			}
			t.itemView.setOnLongClickListener { v -> longPress(id, t.adapterPosition, albumGrid, v); true }
		}
	}

	// MARK: Conversations

	private class Row(ctx: Context) : RecyclerView.ViewHolder(RowCell(ctx)) { val cell = itemView as RowCell }

	private inner class Adapter : RecyclerView.Adapter<Row>() {
		override fun getItemCount() = entries.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(parent.context)
		override fun onBindViewHolder(row: Row, position: Int) {
			val d = entries[position]
			val c = row.cell
			val cid = d.str("conversationId")
			val o = d.objects("participants").firstOrNull()
			val pid = o.str("profileId")
			val hash = o.str("primaryMediaHash")
			Img.load(c.picture, if (hash.isNotEmpty()) Img.thumb(hash) else null, noPhoto, act.dp(RowCell.SIDE))
			val unread = d.num("unreadCount").toInt()
			val title = Rich(act)
			if (d.flag("pinned")) title.icon("pushpin-on", T.accent).text(" ")
			title.text(d.str("name").ifEmpty { L("Someone") })
			if (d.flag("muted")) title.text(" ").icon("bell-off", T.muted)
			c.title.text = title.done()
			c.title.typeface = if (unread > 0) Typeface.DEFAULT_BOLD else RowCell.MEDIUM
			c.showOnline(People.isOnline(o), People.visiting(pid))
			c.favorite = People.favorite(pid) ?: d.flag("favorite")
			c.rightNow = People.rightNowIn(d) ?: People.rightNow(pid)
			val detail = Rich(act)
			// My message was the last: one grey tick, two blue ones once read.
			if (reads.lastIsMine(d)) {
				val read = reads.read(d) == true
				detail.icon(if (read) "checks" else "check", if (read) T.read else T.muted).text(" ")
			}
			var text = preview(d).replace('\n', ' ')
			if (text.length > 70) text = text.substring(0, text.offsetByCodePoints(0, minOf(69, text.codePointCount(0, text.length)))) + "…"
			detail.text(text, if (unread > 0) T.text else T.muted)
			val meta = listOf(People.ago(d.num("lastActivityTimestamp")), People.distance(metres(o))).filter { it.isNotEmpty() }.joinToString(" · ")
			detail.text("\n" + meta, T.muted, 12f)
			c.detail.text = detail.done()
			c.showBadge(unread)
			val on = selecting && cid in picked
			c.check.visibility = if (selecting) View.VISIBLE else View.GONE
			c.check.text = if (on) "✓" else ""
			c.check.background = if (on) rounded(T.accent, act.dp(12).toFloat()) else rounded(0, act.dp(12).toFloat(), act.dp(2), T.border)
			c.background = pressable(if (on) T.surface2 else T.surface)
			c.picture.setOnClickListener { if (selecting) pick(cid, row.adapterPosition, list) else act.openProfile(pid) }
			c.setOnClickListener {
				if (selecting) { pick(cid, row.adapterPosition, list); return@setOnClickListener }
				act.openChat(pid, d.str("name"), cid)
			}
			c.setOnLongClickListener { v -> longPress(cid, row.adapterPosition, list, v); true }
			c.requestLayout()
		}
	}

	companion object {
		private val labels = mapOf("Image" to "📷 Photo", "ExpiringImage" to "📷 View-once photo", "Album" to "🗂 Album",
			"ExpiringAlbum" to "🗂 Album", "ExpiringAlbumV2" to "🗂 Album", "Audio" to "🎤 Voice message", "Video" to "🎬 Video",
			"PrivateVideo" to "🎬 Private video", "NonExpiringVideo" to "🎬 Video", "VideoCall" to "📹 Video call",
			"ProfileLink" to "👤 Shared profile", "Location" to "📍 Location", "Giphy" to "GIF", "Gaymoji" to "Gaymoji",
			"AlbumContentReaction" to "🔥 Reacted to an album photo", "StoryReaction" to "Reacted to a story",
			"Retract" to "Message unsent")

		fun preview(d: JSONObject): String {
			val p = d.optJSONObject("preview") ?: return ""
			val text = p.str("text").ifEmpty { p.str("albumContentReply") }.ifEmpty { p.str("photoContentReply") }
			if (text.isNotEmpty()) return text
			return labels[p.str("type")]?.let { L(it) } ?: L("Message not supported yet")
		}

		fun typeLabel(type: String): String = labels[type]?.let { L(it) } ?: L("Message not supported yet")
	}
}

/** Has the other person read my last message? The inbox does not say it, the conversation
 *  does (lastReadTimestamp): asked once per conversation whose last message is mine, two at
 *  a time, and kept until that conversation changes (FGReadStates). */
class ReadStates(private val changed: () -> Unit) {
	private class Known(val activity: Double, val read: Boolean, val at: Long, val closed: Boolean = false)   // closed: refused (403), not asked again
	private val known = HashMap<String, Known>()
	private val queue = ArrayList<Pair<String, Double>>()
	private val running = HashSet<String>()
	val busy get() = queue.isNotEmpty() || running.isNotEmpty()

	fun lastIsMine(d: JSONObject) = d.str("preview.senderId").let { it.isNotEmpty() && it == App.me }

	/** true, false, or null when not known yet (a check is then queued). */
	fun read(d: JSONObject): Boolean? {
		if (!lastIsMine(d)) return false
		val cid = d.str("conversationId")
		val activity = d.num("lastActivityTimestamp")
		val k = known[cid]
		if (k != null && k.activity == activity && (k.read || k.closed || System.currentTimeMillis() - k.at < 120000)) return k.read
		if (cid !in running && queue.none { it.first == cid }) { queue.add(cid to activity); next() }
		return if (k?.activity == activity) k.read else null
	}

	private fun next() {
		while (running.size < 2 && queue.isNotEmpty()) {
			val (cid, activity) = queue.removeAt(0)
			running.add(cid)
			Net.req("GET", "/v5/chat/conversation/$cid/message?profile=true") { r ->
				running.remove(cid)
				known[cid] = Known(activity, r.error == null && r.json.num("lastReadTimestamp") >= activity, System.currentTimeMillis(), r.status == 403)
				changed()
				next()
			}
		}
	}

	fun markRead(cid: String, upTo: Double) {
		val k = known[cid] ?: return
		if (k.activity > upTo) return
		known[cid] = Known(k.activity, true, System.currentTimeMillis())
		changed()
	}
}

/** For the filters on age, body, tribes…: the inbox does not carry them. One request
 *  per profile, three at a time, kept for a day (FGProfileDetails). */
class ProfileDetails(cache: java.io.File, private val changed: () -> Unit) {
	private val keys = listOf("age", "height", "weight", "genders", "profileTags", "grindrTribes", "bodyType", "lookingFor", "meetAt", "nsfw", "relationshipStatus", "sexualHealth", "sexualPosition")
	private val file = java.io.File(cache, "fg-profiles.json")
	private val known = HashMap<String, JSONObject>()
	private val waiting = ArrayList<String>()
	private val running = HashSet<String>()
	val busy get() = waiting.isNotEmpty() || running.isNotEmpty()
	private val save = Runnable {
		val text = JSONObject(known as Map<*, *>).toString()
		Net.bg { try { file.writeText(text) } catch (e: Exception) {} }
	}

	init {
		val limit = System.currentTimeMillis() / 1000.0 - 86400
		(try { Json.parse(file.readText()) } catch (e: Exception) { null } as? JSONObject)?.let { o ->
			for (k in o.keys()) o.optJSONObject(k)?.takeIf { it.optDouble("at", 0.0) > limit && it.given("v2") }?.let { known[k] = it }
		}
	}

	fun of(id: String): JSONObject? {
		if (id.isEmpty()) return null
		known[id]?.let { return it }
		if (id !in waiting && id !in running) { waiting.add(id); next() }
		return null
	}

	fun forgetWaiting() = waiting.clear()

	private fun next() {
		while (running.size < 3 && waiting.isNotEmpty()) {
			val id = waiting.removeAt(0)
			running.add(id)
			Net.req("GET", "/v7/profiles/$id") { r ->
				running.remove(id)
				val p = r.json.objects("profiles").firstOrNull()
				// A profile that can't be read is not asked again and again.
				// Without an answer at all (no network), it is asked again at the next start.
				known[id] = JSONObject().put("at", System.currentTimeMillis() / 1000.0).put("v2", if (r.status > 0) true else JSONObject.NULL).apply { for (k in keys) p.at(k)?.let { put(k, it) } }
				changed()
				Net.main.removeCallbacks(save); Net.main.postDelayed(save, 3000)
				next()
			}
		}
	}
}

/** As wide as its column, "ratio" times as high. */
class Ratio(ctx: Context, private val ratio: Float) : FrameLayout(ctx) {
	override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec((MeasureSpec.getSize(w) * ratio).toInt(), MeasureSpec.EXACTLY))
}
