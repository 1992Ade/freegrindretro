package app.freegrindretro

import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject

/** Profiles around, in a grid (FGGridViewController on iOS). */
class ExplorerTab(act: MainActivity) : Tab(act) {
	private val profiles = ArrayList<JSONObject>()
	private var nextPage = 1
	private var loading = false
	private val refresh = SwipeRefreshLayout(act)
	private val grid = RecyclerView(act)
	private val empty = act.label("", 15f, T.muted).apply {
		gravity = Gravity.CENTER
		setPadding(act.dp(30), 0, act.dp(30), 0)
		visibility = View.GONE
	}
	private val noPhoto = Img.noPhoto(act)
	override val view: View

	init {
		val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		val frame = FrameLayout(act)
		refresh.addView(grid)
		refresh.setColorSchemeColors(T.accent)
		refresh.setProgressBackgroundColorSchemeColor(T.surface)
		refresh.setOnRefreshListener { reload() }
		frame.addView(refresh, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(empty, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
		box.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))
		view = box
		val columns = maxOf(3, Prefs.p.getInt("fg.grid.columns", 3))
		grid.layoutManager = GridLayoutManager(act, columns)
		grid.setPadding(act.dp(2), act.dp(2), act.dp(2), act.dp(2))
		grid.clipToPadding = false
		grid.adapter = Adapter()
		grid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
				val lm = rv.layoutManager as GridLayoutManager
				if (!loading && nextPage > 0 && lm.findLastVisibleItemPosition() > profiles.size - 10) load(false)
			}
		})
	}

	override fun shown() {
		if (profiles.isEmpty() && !loading) reload() else grid.adapter?.notifyDataSetChanged()
	}

	override fun again() = grid.smoothScrollToPosition(0)

	fun reload() {
		refresh.isRefreshing = true
		Geo.locate(act) { load(true) }
	}

	private fun load(reset: Boolean) {
		val hash = Geo.hash()
		if (hash == null) {
			refresh.isRefreshing = false
			empty.text = L("Location unavailable. Allow location or set one in Me → Location.")
			empty.visibility = View.VISIBLE
			return
		}
		if (reset) nextPage = 1
		if (nextPage <= 0) return
		loading = true
		Net.req("GET", "/v4/cascade?nearbyGeoHash=${Geo.coarse(hash)}&pageNumber=$nextPage") { r ->
			loading = false
			refresh.isRefreshing = false
			if (r.error != null) {
				if (reset) {
					empty.text = r.error
					empty.visibility = View.VISIBLE
				}
				return@req
			}
			if (reset) profiles.clear()
			for (item in r.json.objects("items")) {
				var data = item.optJSONObject("data") ?: continue
				if (item.optString("type") == "sponsored_profile_v1") data = data.optJSONObject("alternativeProfile") ?: continue
				if (data.str("profileId").isEmpty()) continue
				profiles.add(data)
				People.learn(data)
			}
			nextPage = (r.json.at("nextPage") as? Number)?.toInt() ?: 0
			empty.text = L("Nobody around with these filters.")
			empty.visibility = if (profiles.isEmpty()) View.VISIBLE else View.GONE
			grid.adapter?.notifyDataSetChanged()
		}
	}

	private class Tile(ctx: Context) : RecyclerView.ViewHolder(Square(ctx)) {
		val box = itemView as Square
		val photo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val shade = View(ctx).apply {
			background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0xCC000000.toInt()))
		}
		val name = ctx.label("", 12f, 0xFFFFFFFF.toInt(), true).apply { setSingleLine() }
		val meta = ctx.label("", 11f, 0xD9FFFFFF.toInt()).apply { setSingleLine() }
		val dot = View(ctx)
		val star = ImageView(ctx)
		val jet = ImageView(ctx)

		init {
			box.clipRounded(ctx.dp(6).toFloat(), T.surface2)
			box.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.dp(2), ctx.dp(2), ctx.dp(2), ctx.dp(2)) }
			box.addView(photo, FrameLayout.LayoutParams(MATCH, MATCH))
			box.addView(shade, FrameLayout.LayoutParams(MATCH, MATCH).apply { topMargin = ctx.dp(40) })
			val bottom = LinearLayout(ctx).apply {
				orientation = LinearLayout.VERTICAL
				setPadding(ctx.dp(6), 0, ctx.dp(6), ctx.dp(4))
			}
			val line = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
			dot.background = rounded(T.online, ctx.dp(4).toFloat())
			line.addView(dot, LinearLayout.LayoutParams(ctx.dp(8), ctx.dp(8)).apply { rightMargin = ctx.dp(4) })
			line.addView(meta)
			bottom.addView(line)
			bottom.addView(name)
			box.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
			val top = LinearLayout(ctx).apply { setPadding(ctx.dp(4), ctx.dp(4), 0, 0) }
			star.setImageDrawable(ctx.icon("star-on", T.accent))
			jet.setImageDrawable(ctx.icon("splash", T.rightNow))
			top.addView(star, LinearLayout.LayoutParams(ctx.dp(16), ctx.dp(16)).apply { rightMargin = ctx.dp(2) })
			top.addView(jet, LinearLayout.LayoutParams(ctx.dp(16), ctx.dp(16)))
			box.addView(top, FrameLayout.LayoutParams(WRAP, WRAP))
		}
	}

	private inner class Adapter : RecyclerView.Adapter<Tile>() {
		override fun getItemCount() = profiles.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Tile(parent.context)
		override fun onBindViewHolder(t: Tile, position: Int) {
			val p = profiles[position]
			val hash = p.str("primaryMediaHash")
			val url = p.str("primaryImageUrl").ifEmpty { if (hash.isNotEmpty()) Img.thumb(hash) else "" }
			Img.load(t.photo, url, if (url.isEmpty()) noPhoto else null, act.dp(160))
			t.name.text = p.str("displayName")
			val distance = if (p.has("distanceMeters")) People.distance(p.num("distanceMeters")) else ""
			t.meta.text = distance.ifEmpty { if (People.isOnline(p)) "" else People.ago(p.num("lastOnline")) }
			t.dot.visibility = if (People.isOnline(p)) View.VISIBLE else View.GONE
			val id = p.str("profileId")
			val fav = People.favorite(id) ?: (p.flag("isFavorite") || p.flag("favorite"))
			t.star.visibility = if (fav) View.VISIBLE else View.GONE
			t.jet.visibility = if (People.rightNowIn(p) == true) View.VISIBLE else View.GONE
			t.itemView.setOnClickListener { act.startActivity(Intent(act, ProfileActivity::class.java).putExtra("id", id)) }
		}
	}
}
