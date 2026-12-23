package app.freegrindretro

import android.content.Intent
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject

/** Interest: who tapped me and who viewed me (FGInterestViewController on iOS). */
class InterestTab(act: MainActivity) : Tab(act) {
	private var showViews = false
	private var taps: List<JSONObject> = emptyList()
	private var views: List<JSONObject> = emptyList()
	private var viewsNote: String? = null
	private val refresh = SwipeRefreshLayout(act)
	private val list = RecyclerView(act)
	private val empty = act.label("", 15f, T.muted).apply { gravity = Gravity.CENTER; setPadding(act.dp(24), 0, act.dp(24), 0) }
	private val tapsButton = chip(L("Taps")) { pick(false) }
	private val viewsButton = chip(L("Views")) { pick(true) }
	private val noPhoto = Img.noPhoto(act)

	override val view: View

	init {
		val column = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		val bar = LinearLayout(act).apply {
			gravity = Gravity.CENTER
			setBackgroundColor(T.surface)
			setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(8))
		}
		bar.addView(tapsButton, LinearLayout.LayoutParams(0, act.dp(36), 1f).apply { rightMargin = act.dp(8) })
		bar.addView(viewsButton, LinearLayout.LayoutParams(0, act.dp(36), 1f))
		column.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
		list.layoutManager = LinearLayoutManager(act)
		list.adapter = Adapter()
		val frame = FrameLayout(act)
		frame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
		refresh.addView(frame)
		refresh.setColorSchemeColors(T.accent)
		refresh.setProgressBackgroundColorSchemeColor(T.surface)
		refresh.setOnRefreshListener { load() }
		column.addView(refresh, LinearLayout.LayoutParams(MATCH, 0, 1f))
		view = column
		paint()
		// Someone viewed my profile: the "Viewed me" list again (viewed_me.v1.new_view_received).
		Events.add { type, _ -> if (type == "viewed_me.v1.new_view_received") Net.ui { load() } }
	}

	private fun chip(text: String, onClick: () -> Unit) = act.label(text, 15f, T.text, true).apply {
		gravity = Gravity.CENTER
		setOnClickListener { onClick() }
	}

	private fun pick(views: Boolean) {
		showViews = views
		paint()
	}

	private fun paint() {
		for ((b, on) in listOf(tapsButton to !showViews, viewsButton to showViews)) {
			b.background = rounded(if (on) T.accent else T.surface2, act.dp(18).toFloat())
			b.setTextColor(if (on) T.accentText else T.text)
		}
		list.adapter?.notifyDataSetChanged()
		val rows = if (showViews) views else taps
		empty.text = if (showViews) viewsNote ?: L("Nobody has viewed you yet.") else L("No taps yet.")
		empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
	}

	override fun shown() = load()
	override fun again() { list.smoothScrollToPosition(0) }

	private fun load() {
		refresh.isRefreshing = true
		Net.req("GET", "/v2/taps/received") { r ->
			refresh.isRefreshing = false
			if (r.error == null) taps = r.json.objects("profiles")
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

	private class Row(ctx: android.content.Context) : RecyclerView.ViewHolder(LinearLayout(ctx)) {
		val photo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val name = ctx.label("", 16f, T.text, true).apply { setSingleLine() }
		val what = ctx.label("", 13f, T.muted).apply { setSingleLine() }
		val time = ctx.label("", 12f, T.muted)

		init {
			val row = itemView as LinearLayout
			row.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
			row.gravity = Gravity.CENTER_VERTICAL
			row.setBackgroundColor(T.surface)
			row.setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(14), ctx.dp(10))
			photo.clipRounded(ctx.dp(8).toFloat(), T.surface2)
			row.addView(photo, LinearLayout.LayoutParams(ctx.dp(81), ctx.dp(81)))   // +13%, matches the iPhone (was 72 after the earlier "a third larger" bump)
			val text = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(12), 0, ctx.dp(8), 0) }
			text.addView(name)
			text.addView(what)
			row.addView(text, LinearLayout.LayoutParams(0, WRAP, 1f))
			row.addView(time)
		}
	}

	private inner class Adapter : RecyclerView.Adapter<Row>() {
		override fun getItemCount() = if (showViews) views.size else taps.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(parent.context).also {
			(it.itemView.layoutParams as RecyclerView.LayoutParams).bottomMargin = 1
		}

		override fun onBindViewHolder(row: Row, position: Int) {
			val p = (if (showViews) views else taps)[position]
			val name = p.str("displayName").ifEmpty { L("Someone") }
			val hash = p.str("profileImageMediaHash").ifEmpty { p.objects("medias").firstOrNull().str("mediaHash") }
			Img.load(row.photo, if (hash.isNotEmpty()) Img.thumb(hash) else null, noPhoto, act.dp(80))
			if (showViews) {
				row.name.text = name
				val n = p.num("viewedCount.totalCount").toLong().let { if (it == 0L) p.num("viewedCount").toLong() else it }
				row.what.text = if (n > 1) Lf("Viewed you %lld times", n) else L("Viewed you")
				row.time.text = People.ago(p.num("seen").let { if (it == 0.0) p.num("timestamp") else it })
			} else {
				// Tap types: 0 friendly, 1 hot, 2 looking.
				val t = if (p.has("tapType")) p.num("tapType").toInt() else -1
				val emoji = listOf("👋", "🔥", "😈").getOrNull(t)
				row.name.text = if (emoji != null) "$emoji $name" else name
				val kinds = listOf(L("Friendly"), L("Hot"), L("Looking"))
				row.what.text = listOfNotNull(kinds.getOrNull(t) ?: L("Tap"), if (p.flag("isMutual")) L("mutual") else null).joinToString(" · ")
				row.time.text = People.ago(p.num("timestamp"))
			}
			row.name.typeface = Typeface.DEFAULT_BOLD
			row.itemView.setOnClickListener {
				act.startActivity(Intent(act, ProfileActivity::class.java).putExtra("id", p.str("profileId")))
			}
		}
	}
}
