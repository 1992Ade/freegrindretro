package app.freegrindretro

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject

// In every list: the picture opens the profile, the text opens the conversation.

/** Interest: who tapped me and who viewed me (FGInterestViewController on iOS). */
class InterestTab(act: MainActivity) : Tab(act) {
	private var showViews = false
	private var taps: List<JSONObject> = emptyList()
	private var views: List<JSONObject> = emptyList()
	private var viewsNote: String? = null
	private var loaded = false
	private val refresh = SwipeRefreshLayout(act)
	private val list = RecyclerView(act)
	private val empty = act.label("", 15f, T.muted).apply { gravity = Gravity.CENTER; setPadding(act.dp(24), 0, act.dp(24), 0) }
	private val noPhoto = Img.noPhoto(act)
	private val reload = Runnable { load() }
	private val live: (String, org.json.JSONObject) -> Unit = { type, _ ->
		if (type == "viewed_me.v1.new_view_received") { Net.main.removeCallbacks(reload); Net.main.postDelayed(reload, 1000) }
	}
	override val view: View

	init {
		val column = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		val bar = NavBar(act)
		bar.middle = act.roomy(Segment(act, listOf(L("Taps"), L("Viewed me"))) { showViews = it == 1; paint() })
		column.addView(bar, LinearLayout.LayoutParams(MATCH, act.dp(NavBar.HEIGHT)))
		column.addView(View(act).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1))
		list.layoutManager = LinearLayoutManager(act)
		list.adapter = Adapter()
		val frame = FrameLayout(act)
		refresh.addView(list)
		refresh.setColorSchemeColors(T.accent)
		refresh.setProgressBackgroundColorSchemeColor(T.surface)
		refresh.setOnRefreshListener { load() }
		frame.addView(refresh, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(empty, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
		column.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))
		view = column
		paint()
		// Someone viewed my profile: the "Viewed me" list again (viewed_me.v1.new_view_received).
		Events.add(live)
	}

	override fun closed() { Events.remove(live); Net.main.removeCallbacks(reload) }

	private fun rows() = if (showViews) views else taps

	private fun paint() {
		list.adapter?.notifyDataSetChanged()
		empty.text = if (!loaded) L("Loading…") else if (showViews) viewsNote ?: L("No views yet.") else L("No taps yet.")
		empty.visibility = if (rows().isEmpty()) View.VISIBLE else View.GONE
	}

	override fun shown() = load()
	override fun again() { list.smoothScrollToPosition(0) }

	private fun load() {
		Net.req("GET", "/v2/taps/received") { r ->
			refresh.isRefreshing = false
			loaded = true
			if (r.error == null) taps = r.json.objects("profiles") else if (taps.isEmpty()) act.toast(r.error)
			paint()
		}
		Net.req("GET", "/v7/views/list") { r ->
			if (r.error != null) return@req
			views = r.json.objects("profiles")
			val previews = r.json.objects("previews").size
			viewsNote = if (previews > 0 && views.isEmpty()) Lf("%lu people viewed you. Grindr only shows who with a subscription.", previews) else null
			paint()
		}
	}

	private class Row(ctx: android.content.Context) : RecyclerView.ViewHolder(RowCell(ctx)) { val cell = itemView as RowCell }

	private inner class Adapter : RecyclerView.Adapter<Row>() {
		override fun getItemCount() = rows().size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(parent.context)
		override fun onBindViewHolder(row: Row, position: Int) {
			val p = rows()[position]
			val c = row.cell
			val pid = p.str("profileId")
			val hash = p.str("profileImageMediaHash")
			Img.load(c.picture, if (hash.isNotEmpty()) Img.thumb(hash) else null, noPhoto, act.dp(RowCell.SIDE))
			c.showOnline(People.isOnline(p), if (p.given("isVisiting")) p.flag("isVisiting") else People.visiting(pid))
			c.favorite = People.favorite(pid) ?: p.flag("isFavorite")
			c.rightNow = People.rightNowIn(p) ?: People.rightNow(pid)
			val name = p.str("displayName").ifEmpty { L("Someone") }
			val what = ArrayList<String>()
			val time: Double
			if (!showViews) {
				// Tap types: 0 friendly, 1 hot, 2 looking (3 = none).
				val t = if (p.given("tapType")) p.num("tapType").toInt() else -1
				val emoji = listOf("👋", "🔥", "😈").getOrNull(t)
				c.title.text = if (emoji != null) "$emoji $name" else name
				what.add(listOf(L("Friendly"), L("Hot"), L("Looking")).getOrNull(t) ?: L("Tap"))
				if (p.flag("isMutual")) what.add(L("mutual"))
				time = p.num("timestamp")
			} else {
				c.title.text = name
				// viewedCount is {totalCount, maxDisplayCount}.
				val n = (if (p.at("viewedCount") is JSONObject) p.num("viewedCount.totalCount") else p.num("viewedCount")).toLong()
				what.add(if (n > 1) Lf("Viewed you %lld times", n) else L("Viewed you"))
				time = p.num("lastViewed")
			}
			val meta = listOf(People.ago(time), if (p.given("distance")) People.distance(p.num("distance")) else "").filter { it.isNotEmpty() }
			c.detail.text = what.joinToString(" · ") + "\n" + meta.joinToString(" · ")
			c.showBadge(p.num("unreadMessageCount").toInt())
			c.picture.setOnClickListener { act.openProfile(pid) }
			c.setOnClickListener { act.openChat(pid, p.str("displayName")) }
			c.requestLayout()
		}
	}
}
