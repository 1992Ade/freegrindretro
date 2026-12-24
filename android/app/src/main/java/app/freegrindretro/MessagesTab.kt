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
	private val picked = LinkedHashSet<String>()     // conversation or album ids
	private var waiting = false                      // an update that waits for the selection to end
	private val refresh = SwipeRefreshLayout(act)
	private val list = RecyclerView(act)
	private val albumGrid = RecyclerView(act)
	private var albums: List<JSONObject> = emptyList()
	private val count = act.label("", 15f, T.muted)
	private val pickedLabel = act.label("", 15f, T.accent, true)
	private val selectButton = ImageView(act)
	private val doneLabel = act.label(L("Done"), 16f, T.accent, true)
	private val tabMessages = act.label(L("Messages"), 14f, T.text, true)
	private val tabAlbums = act.label(L("Albums"), 14f, T.text, true)
	private val chips = LinearLayout(act)
	private val actionBar = LinearLayout(act)
	private val empty = act.label("", 15f, T.muted).apply { gravity = Gravity.CENTER; visibility = View.GONE }
	private val noPhoto = Img.noPhoto(act)
	private val details = HashMap<String, JSONObject>()   // profiles, for online and position
	private val readByThem = HashMap<String, Boolean>()
	// Declared with the other fields (before init) so paintChips, reached from init, never sees it null.
	private val quick = listOf("unreadOnly", "favoritesOnly", "onlineNowOnly", "rightNowOnly", "readByThem", "sexualPositions", "oldestFirst")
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
	private val live: (String, JSONObject) -> Unit = { type, _ ->
		if (type.startsWith("chat.v1.message") || type.startsWith("chat.v1.conversation")) {
			Net.main.removeCallbacks(soft)
			Net.main.postDelayed(soft, 600)
		}
	}
	private val soft = Runnable { softUpdate() }

	init {
		val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		// Top: "…" (select) and the number ticked; Messages | Albums; arrows and the count at the far right.
		val bar = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(act.dp(6), 0, act.dp(8), 0)
		}
		selectButton.setImageDrawable(act.icon("more", T.accent))
		selectButton.scaleType = ImageView.ScaleType.CENTER_INSIDE
		selectButton.contentDescription = L("Select")
		selectButton.setOnClickListener { toggleSelect() }
		bar.addView(selectButton, LinearLayout.LayoutParams(act.dp(40), act.dp(44)))
		doneLabel.setPadding(act.dp(8), 0, act.dp(4), 0)
		doneLabel.visibility = View.GONE
		doneLabel.setOnClickListener { toggleSelect() }
		bar.addView(doneLabel)
		bar.addView(pickedLabel.apply { setPadding(act.dp(4), 0, 0, 0) })
		val seg = LinearLayout(act).apply { gravity = Gravity.CENTER }
		for ((i, t) in listOf(tabMessages, tabAlbums).withIndex()) {
			t.gravity = Gravity.CENTER
			t.setPadding(act.dp(12), 0, act.dp(12), 0)
			t.setOnClickListener { switchTo(i == 1) }
			seg.addView(t, LinearLayout.LayoutParams(WRAP, act.dp(30)))
		}
		bar.addView(seg, LinearLayout.LayoutParams(0, WRAP, 1f))
		val arrows = LinearLayout(act)
		arrows.addView(ImageView(act).apply {
			setImageDrawable(act.icon("up", T.text)); scaleType = ImageView.ScaleType.CENTER_INSIDE
			contentDescription = L("Back to top")
			setOnClickListener { current().smoothScrollToPosition(0) }
		}, LinearLayout.LayoutParams(act.dp(28), act.dp(40)))
		arrows.addView(ImageView(act).apply {
			setImageDrawable(act.icon("down", T.text)); scaleType = ImageView.ScaleType.CENTER_INSIDE
			contentDescription = L("To the oldest")
			setOnClickListener { val n = current().adapter?.itemCount ?: 0; if (n > 0) current().smoothScrollToPosition(n - 1) }
		}, LinearLayout.LayoutParams(act.dp(28), act.dp(40)))
		bar.addView(arrows)
		bar.addView(count.apply { setPadding(act.dp(6), 0, 0, 0) })
		box.addView(bar, LinearLayout.LayoutParams(MATCH, act.dp(52)))

		chips.gravity = Gravity.CENTER_VERTICAL
		chips.setBackgroundColor(T.surface)
		chips.setPadding(act.dp(6), 0, act.dp(6), act.dp(6))
		box.addView(chips, LinearLayout.LayoutParams(MATCH, WRAP))

		val frame = FrameLayout(act)
		list.layoutManager = LinearLayoutManager(act)
		list.adapter = Adapter()
		swipes()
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

	override fun again() = current().smoothScrollToPosition(0)

	private fun switchTo(albumsTab: Boolean) {
		if (selecting) toggleSelect()
		showAlbums = albumsTab
		for ((t, on) in listOf(tabMessages to !albumsTab, tabAlbums to albumsTab)) {
			t.background = rounded(if (on) T.accent else T.surface2, act.dp(15).toFloat())
			t.setTextColor(if (on) T.accentText else T.text)
		}
		list.visibility = if (albumsTab) View.GONE else View.VISIBLE
		albumGrid.visibility = if (albumsTab) View.VISIBLE else View.GONE
		chips.visibility = if (albumsTab) View.GONE else View.VISIBLE
		if (albumsTab) loadAlbums() else { paintChips(); showCount(); showEmpty() }
	}

	// MARK: Filters (Unread, favourites, Right Now asked to Grindr; online, read, position and the rest applied here)

	private fun paintChips() {
		chips.removeAllViews()
		val f = Filters.get(true)
		val off = T.muted
		fun chip(icon: String, color: Int, on: Boolean, label: String, n: Int, click: () -> Unit) {
			val c = LinearLayout(act).apply {
				gravity = Gravity.CENTER
				background = rounded(T.surface2, act.dp(16).toFloat(), act.dp(1), if (on) T.accent else T.border)
				contentDescription = label
				setOnClickListener { click() }
			}
			if (icon == "dot") c.addView(View(act).apply { background = rounded(color, act.dp(5).toFloat()) }, LinearLayout.LayoutParams(act.dp(10), act.dp(10)))
			else c.addView(ImageView(act).apply { setImageDrawable(act.icon(icon, color)) }, LinearLayout.LayoutParams(act.dp(18), act.dp(18)))
			if (n > 0) c.addView(act.label(n.toString(), 12f, T.accent, true).apply { setPadding(act.dp(3), 0, 0, 0) })
			chips.addView(c, LinearLayout.LayoutParams(0, act.dp(32), 1f).apply { setMargins(act.dp(2), 0, act.dp(2), 0) })
		}
		fun toggle(k: String) { Filters.put(true, k, if (Filters.get(true).optBoolean(k)) null else true); paintChips(); reload() }
		chip("envelope", if (f.optBoolean("unreadOnly")) T.accent else off, f.optBoolean("unreadOnly"), L("Unread"), 0) { toggle("unreadOnly") }
		chip(if (f.optBoolean("favoritesOnly")) "star-on" else "star", if (f.optBoolean("favoritesOnly")) T.star else off, f.optBoolean("favoritesOnly"), L("★ Favorites"), 0) { toggle("favoritesOnly") }
		chip("dot", if (f.optBoolean("onlineNowOnly")) T.online else off, f.optBoolean("onlineNowOnly"), L("Online"), 0) { toggle("onlineNowOnly") }
		chip("splash", if (f.optBoolean("rightNowOnly")) T.rightNow else off, f.optBoolean("rightNowOnly"), L("Right Now"), 0) { toggle("rightNowOnly") }
		chip("checks", if (f.optBoolean("readByThem")) T.read else off, f.optBoolean("readByThem"), L("Read by the other person"), 0) { toggle("readByThem") }
		val roles = Filters.ints(f, "sexualPositions").size
		chip("roles", if (roles > 0) T.accent else off, roles > 0, L("Position"), roles) {
			val (_, title, options) = Filters.lists.first()
			Filters.checklist(act, title, options, Filters.ints(Filters.get(true), "sexualPositions")) { p ->
				Filters.put(true, "sexualPositions", if (p.isEmpty()) null else JSONArray(p)); paintChips(); refilter()
			}
		}
		chip("sort", if (f.optBoolean("oldestFirst")) T.accent else off, f.optBoolean("oldestFirst"), L("Oldest first"), 0) { toggle("oldestFirst") }
		val more = Filters.others(true, quick)
		chip("sliders", if (more > 0) T.accent else off, more > 0, L("Filters"), more) {
			act.startActivity(Intent(act, FiltersActivity::class.java).putExtra("inbox", true))
		}
	}

	private fun askedBody(): Map<String, Any>? {
		val f = Filters.get(true)
		if (!f.optBoolean("unreadOnly") && !f.optBoolean("favoritesOnly") && !f.optBoolean("rightNowOnly")) return null
		return mapOf("unreadOnly" to f.optBoolean("unreadOnly"), "favoritesOnly" to f.optBoolean("favoritesOnly"),
			"rightNowOnly" to f.optBoolean("rightNowOnly"), "onlineNowOnly" to false, "distanceMeters" to JSONObject.NULL, "positions" to JSONArray())
	}

	private fun other(d: JSONObject) = d.objects("participants").firstOrNull().str("profileId")

	private fun keeps(d: JSONObject, f: JSONObject): Boolean {
		val pid = other(d)
		val p = details[pid] ?: d.objects("participants").firstOrNull()
		if (f.optBoolean("onlineNowOnly") && !People.isOnline(p)) return false
		if (f.optBoolean("photoOnly") && d.objects("participants").firstOrNull().str("primaryMediaHash").isEmpty()) return false
		if (f.optBoolean("readByThem") && readByThem[d.str("conversationId")] != true) return false
		val roles = Filters.ints(f, "sexualPositions")
		if (roles.isNotEmpty()) {
			val pos = p?.let { if (it.has("sexualPosition")) it.num("sexualPosition").toInt() else -1 } ?: -1
			if (pos !in roles && !(pos <= 0 && -1 in roles)) return false
		}
		val maxDistance = f.optDouble("distance", 0.0)
		if (maxDistance > 0 && (p == null || !p.has("distance") || p.num("distance") > maxDistance)) return false
		for ((k, base) in listOf("ageMin" to "age", "ageMax" to "age", "heightCmMin" to "height", "heightCmMax" to "height", "weightGramsMin" to "weight", "weightGramsMax" to "weight")) {
			val limit = f.optDouble(k, 0.0)
			if (limit <= 0 || p == null || !p.has(base)) continue
			val v = p.num(base)
			if (k.endsWith("Min") && v < limit) return false
			if (k.endsWith("Max") && v > limit) return false
		}
		return true
	}

	private fun needsDetails(f: JSONObject) = f.optBoolean("onlineNowOnly") || Filters.ints(f, "sexualPositions").isNotEmpty() ||
		f.optDouble("distance", 0.0) > 0 || Filters.ranges.any { f.optDouble(it.first, 0.0) > 0 }

	// MARK: Frozen list
	// Scrolled down, with a filter, the oldest first or a selection: rows keep their
	// place and nothing leaves the list; a row with a new message changes in place.
	// What moved or came in is counted on the banner; a tap (or pulling down) puts it in order.

	private fun oldestFirst() = Filters.get(true).optBoolean("oldestFirst")
	private fun anyFilter(): Boolean {
		val f = Filters.get(true)
		return listOf("unreadOnly", "favoritesOnly", "onlineNowOnly", "rightNowOnly", "readByThem").any { f.optBoolean(it) } ||
			Filters.ints(f, "sexualPositions").isNotEmpty() || Filters.others(true, quick) > 0
	}
	/** Under a filter the list is not frozen: a conversation with something new (from
	 *  them or my answer) goes up in the same filtered list, and none leaves it (see refilter). */
	private fun frozen() = selecting || oldestFirst() || (!anyFilter() && list.canScrollVertically(-1))

	private fun updateBanner() {
		val parts = ArrayList<String>()
		if (untickedByArrival > 0) parts.add(Lf("%ld ticked conversation(s) got a new message and were unticked", untickedByArrival))
		if (pendingMoved.isNotEmpty()) parts.add(Lf("%ld conversation(s) with a new message", pendingMoved.size))
		if (pendingNew.isNotEmpty()) parts.add(Lf("%ld new conversation(s)", pendingNew.size))
		banner.visibility = if (parts.isEmpty() || showAlbums) View.GONE else View.VISIBLE
		var text = "↑ " + parts.joinToString(" · ")
		if (!selecting && (pendingMoved.isNotEmpty() || pendingNew.isNotEmpty())) text += " — " + L("Refresh")
		banner.text = text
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
		if (!force && entries.isNotEmpty() && frozen()) {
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
			if (needsDetails(f)) fetchDetails()
			if (f.optBoolean("readByThem")) fetchReads()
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
		if (needsDetails(f)) fetchDetails()
		if (f.optBoolean("readByThem")) fetchReads()
	}

	private fun fetchDetails() {
		val missing = all.map { other(it) }.filter { it.isNotEmpty() && !details.containsKey(it) }.take(30)
		if (missing.isEmpty()) return
		for (id in missing) details[id] = JSONObject()   // asked once
		Net.req("POST", "/v3/profiles", mapOf("targetProfileIds" to missing.map { it.toLongOrNull() ?: 0L })) { r ->
			for (p in r.json.objects("profiles")) { details[p.str("profileId")] = p; People.learn(p) }
			refilter()
		}
	}

	/** Whether the other person read my last message, asked to each conversation. */
	private fun fetchReads() {
		for (d in all.take(40)) {
			val cid = d.str("conversationId")
			if (readByThem.containsKey(cid)) continue
			readByThem[cid] = false
			if (d.str("preview.senderId") != App.me) continue
			Net.req("GET", "/v5/chat/conversation/$cid/message?profile=false") { r ->
				val read = r.json.num("lastReadTimestamp")
				val last = r.json.objects("messages").maxOfOrNull { it.num("timestamp") } ?: 0.0
				readByThem[cid] = read > 0 && read >= last
				Net.main.removeCallbacks(reFilter)
				Net.main.postDelayed(reFilter, 300)
			}
		}
	}
	private val reFilter = Runnable { refilter() }

	// MARK: Loading

	private fun reload() {
		if (selecting) { refresh.isRefreshing = false; return }
		// Everything again, in order: nothing waits any more.
		pendingNew.clear(); pendingMoved.clear(); untickedByArrival = 0
		updateBanner()
		nextPage = 1
		loadPage(true)
	}

	private fun loadPage(reset: Boolean) {
		if (loading || nextPage <= 0) { refresh.isRefreshing = false; return }
		loading = true
		Net.req("POST", "/v4/inbox?page=$nextPage", askedBody()) { r ->
			loading = false
			refresh.isRefreshing = false
			if (r.error != null) return@req
			if (reset) all.clear()
			val seen = all.map { it.str("conversationId") }.toHashSet()
			for (e in r.json.objects("entries")) {
				val d = e.optJSONObject("data") ?: continue
				if (seen.add(d.str("conversationId"))) all.add(d)
				remember(d)
			}
			nextPage = (r.json.at("nextPage") as? Number)?.toInt() ?: 0
			refilter(reset)
			// Oldest first needs the whole inbox, the oldest being on the last page.
			if (oldestFirst() && nextPage in 1..60) loadPage(false)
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
				if (newer) readByThem.remove(cid)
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
		empty.text = if (showAlbums) L("Nobody has shared an album with you.") else L("No conversations.")
		empty.visibility = if (n == 0 && (showAlbums || !loading)) View.VISIBLE else View.GONE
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
						if (r.error != null) { act.toast(L("Failed") + " (${r.error})"); list.adapter?.notifyItemChanged(pos) } else removeRow(cid)
					}
				} else {
					list.adapter?.notifyItemChanged(pos)   // the row comes back while Grindr answers
					val pinned = d.flag("pinned")
					Net.req("POST", "/v4/chat/conversation/$cid/" + if (pinned) "unpin" else "pin") { r ->
						// Pinned ones go to the top in Grindr's order: reload, like Grindr's app.
						if (r.error != null) act.toast(L("Failed") + " (${r.error})") else reload()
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
		doneLabel.visibility = if (selecting) View.VISIBLE else View.GONE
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
			android.app.AlertDialog.Builder(act).setTitle(Lf("%ld conversation(s) received a message since your selection", fresh.size))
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
				toggleSelect()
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
			for (id in ids) Net.req("PUT", "/v1/albums/$id/shares/remove") { if (--left == 0) { toggleSelect(); loadAlbums() } }
		}
	}

	private class AlbumTile(ctx: Context) : RecyclerView.ViewHolder(Square(ctx)) {
		val box = itemView as Square
		val cover = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val owner = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val name = ctx.label("", 12f, 0xFFFFFFFF.toInt(), true).apply { setSingleLine(); setShadowLayer(4f, 0f, 1f, 0xFF000000.toInt()) }
		val check = ctx.label("✓", 14f, T.accentText, true).apply { gravity = Gravity.CENTER }

		init {
			box.clipRounded(ctx.dp(8).toFloat(), T.surface2)
			box.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.dp(2), ctx.dp(2), ctx.dp(2), ctx.dp(2)) }
			box.addView(cover, FrameLayout.LayoutParams(MATCH, MATCH))
			// Owner's profile photo, centred on the tile (not pinned to a corner), like the iPhone app.
			owner.clipRounded(ctx.dp(10).toFloat(), T.border)
			if (android.os.Build.VERSION.SDK_INT >= 23) owner.foreground = rounded(0, ctx.dp(10).toFloat(), ctx.dp(2), 0xFFFFFFFF.toInt())
			box.addView(owner, FrameLayout.LayoutParams(ctx.dp(60), ctx.dp(60), Gravity.CENTER))
			box.addView(name, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply { setMargins(ctx.dp(6), 0, ctx.dp(6), ctx.dp(5)) })
			check.background = rounded(T.accent, ctx.dp(11).toFloat())
			box.addView(check, FrameLayout.LayoutParams(ctx.dp(22), ctx.dp(22), Gravity.TOP or Gravity.END).apply { setMargins(0, ctx.dp(5), ctx.dp(5), 0) })
		}
	}

	private inner class AlbumAdapter : RecyclerView.Adapter<AlbumTile>() {
		override fun getItemCount() = albums.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = AlbumTile(parent.context)
		override fun onBindViewHolder(t: AlbumTile, position: Int) {
			val a = albums[position]
			val id = a.str("albumId")
			val cover = a.str("coverUrl").ifEmpty { a.str("previewUrl") }.ifEmpty { a.objects("content").firstOrNull().str("thumbUrl") }
			Img.load(t.cover, cover.ifEmpty { null }, null, act.dp(160))
			val face = a.str("profile.profileUrl")
			Img.load(t.owner, face.ifEmpty { null }, noPhoto, act.dp(80))
			t.name.text = a.str("profile.name").ifEmpty { a.str("name") }
			val on = selecting && id in picked
			t.check.visibility = if (on) View.VISIBLE else View.GONE
			t.cover.alpha = if (selecting && !on) 0.5f else 1f
			t.itemView.setOnClickListener {
				if (selecting) { pick(id, t.adapterPosition, albumGrid); return@setOnClickListener }
				act.startActivity(Intent(act, AlbumActivity::class.java).putExtra("id", id).putExtra("mine", false)
					.putExtra("title", a.str("profile.name").ifEmpty { a.str("name") }).putExtra("owner", a.str("profile.profileId")))
			}
			t.itemView.setOnLongClickListener { v -> longPress(id, t.adapterPosition, albumGrid, v); true }
		}
	}

	// MARK: Conversations

	private class Row(ctx: Context) : RecyclerView.ViewHolder(LinearLayout(ctx)) {
		val check = ctx.label("", 16f, T.accentText, true).apply { gravity = Gravity.CENTER }
		val photo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val name = ctx.label("", 16f, T.text).apply { setSingleLine() }
		val preview = ctx.label("", 13f, T.muted).apply { setSingleLine() }
		val time = ctx.label("", 12f, T.muted)
		val badge = ctx.label("", 11f, T.accentText, true).apply { gravity = Gravity.CENTER }
		val star = ImageView(ctx)
		val icons = ctx.label("", 12f, T.muted)

		init {
			val row = itemView as LinearLayout
			row.gravity = Gravity.CENTER_VERTICAL
			row.setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
			row.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
			row.addView(check, LinearLayout.LayoutParams(ctx.dp(24), ctx.dp(24)).apply { rightMargin = ctx.dp(10) })
			val pic = FrameLayout(ctx)
			photo.clipRounded(ctx.dp(6).toFloat(), T.surface2)
			pic.addView(photo, FrameLayout.LayoutParams(ctx.dp(79), ctx.dp(79)))   // +13%, matches the iPhone
			star.setImageDrawable(ctx.icon("star-on", T.star))
			pic.addView(star, FrameLayout.LayoutParams(ctx.dp(15), ctx.dp(15)).apply { setMargins(ctx.dp(2), ctx.dp(2), 0, 0) })
			row.addView(pic)
			val texts = LinearLayout(ctx).apply {
				orientation = LinearLayout.VERTICAL
				setPadding(ctx.dp(12), 0, ctx.dp(8), 0)
			}
			texts.addView(name)
			texts.addView(preview)
			row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
			val right = LinearLayout(ctx).apply {
				orientation = LinearLayout.VERTICAL
				gravity = Gravity.END
			}
			right.addView(time)
			val line = LinearLayout(ctx).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
			line.addView(icons)
			badge.background = rounded(T.accent, ctx.dp(9).toFloat())
			badge.setPadding(ctx.dp(5), 0, ctx.dp(5), 0)
			line.addView(badge, LinearLayout.LayoutParams(WRAP, ctx.dp(18)).apply { leftMargin = ctx.dp(4) })
			right.addView(line, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = ctx.dp(4) })
			row.addView(right)
		}
	}

	private inner class Adapter : RecyclerView.Adapter<Row>() {
		override fun getItemCount() = entries.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(parent.context)
		override fun onBindViewHolder(row: Row, position: Int) {
			val d = entries[position]
			val cid = d.str("conversationId")
			val otherP = d.objects("participants").firstOrNull()
			val hash = otherP.str("primaryMediaHash")
			Img.load(row.photo, if (hash.isNotEmpty()) Img.thumb(hash) else null, noPhoto, act.dp(80))
			val unread = d.num("unreadCount").toInt()
			row.name.text = d.str("name").ifEmpty { L("Someone") }
			row.name.typeface = if (unread > 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
			row.preview.text = preview(d).replace('\n', ' ')
			row.preview.setTextColor(if (unread > 0) T.text else T.muted)
			row.time.text = People.ago(d.num("lastActivityTimestamp"))
			row.badge.text = unread.toString()
			row.badge.visibility = if (unread > 0) View.VISIBLE else View.GONE
			row.icons.text = listOfNotNull(if (d.flag("pinned")) "📌" else null, if (d.flag("muted")) "🔕" else null).joinToString(" ")
			val pid = otherP.str("profileId")
			row.star.visibility = if (People.favorite(pid) ?: d.flag("favorite")) View.VISIBLE else View.GONE
			val on = selecting && cid in picked
			row.check.visibility = if (selecting) View.VISIBLE else View.GONE
			row.check.text = if (on) "✓" else ""
			row.check.background = if (on) rounded(T.accent, act.dp(12).toFloat()) else rounded(0, act.dp(12).toFloat(), act.dp(2), T.border)
			row.itemView.setBackgroundColor(if (on) T.surface2 else 0)
			row.photo.setOnClickListener {
				if (selecting) pick(cid, row.adapterPosition, list)
				else act.startActivity(Intent(act, ProfileActivity::class.java).putExtra("id", pid))
			}
			row.itemView.setOnClickListener {
				if (selecting) { pick(cid, row.adapterPosition, list); return@setOnClickListener }
				act.startActivity(Intent(act, ChatActivity::class.java)
					.putExtra("conversation", cid).putExtra("profile", pid).putExtra("name", d.str("name")))
			}
			row.itemView.setOnLongClickListener { v -> longPress(cid, row.adapterPosition, list, v); true }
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

fun Context.barIcon(name: String, onClick: () -> Unit) = ImageView(this).apply {
	setImageDrawable(icon(name, T.text))
	scaleType = ImageView.ScaleType.CENTER_INSIDE
	setPadding(dp(10), dp(10), dp(10), dp(10))
	layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
	setOnClickListener { onClick() }
}
