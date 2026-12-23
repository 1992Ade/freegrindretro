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

/** Right Now: the posts around, with the role filter (FGRightNowViewController). */
class RightNowTab(act: MainActivity) : Tab(act) {
	private var posts: List<JSONObject> = emptyList()
	private val refresh = SwipeRefreshLayout(act)
	private val list = RecyclerView(act)
	private val chips = LinearLayout(act)
	private val empty = act.label("", 15f, T.muted).apply { gravity = Gravity.CENTER; setPadding(act.dp(24), 0, act.dp(24), 0) }
	private val noPhoto = Img.noPhoto(act)
	override val view: View

	init {
		val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		chips.setBackgroundColor(T.surface)
		chips.gravity = Gravity.CENTER_VERTICAL
		chips.setPadding(act.dp(8), act.dp(6), act.dp(8), act.dp(6))
		box.addView(chips, LinearLayout.LayoutParams(MATCH, WRAP))
		list.layoutManager = LinearLayoutManager(act)
		list.adapter = Adapter()
		val frame = FrameLayout(act)
		frame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
		refresh.addView(frame)
		refresh.setColorSchemeColors(T.accent)
		refresh.setProgressBackgroundColorSchemeColor(T.surface)
		refresh.setOnRefreshListener { load() }
		box.addView(refresh, LinearLayout.LayoutParams(MATCH, 0, 1f))
		view = box
	}

	override fun shown() { paintChips(); load() }
	override fun again() { list.smoothScrollToPosition(0) }

	private fun filters(): JSONObject = Json.parse(Prefs.p.getString("fg.rightnow.filters", "")) as? JSONObject ?: JSONObject()

	private fun paintChips() {
		chips.removeAllViews()
		val f = filters()
		val roles = Filters.ints(f, "sexualPositions")
		chips.addView(act.label(L("Right Now"), 17f, T.text, true), LinearLayout.LayoutParams(0, WRAP, 1f))
		val c = LinearLayout(act).apply {
			gravity = Gravity.CENTER
			background = rounded(if (roles.isNotEmpty()) T.surface2 else T.surface, act.dp(16).toFloat(), act.dp(1), if (roles.isNotEmpty()) T.accent else T.border)
			setPadding(act.dp(12), 0, act.dp(12), 0)
			setOnClickListener {
				val (_, title, options) = Filters.lists.first()
				Filters.checklist(act, title, options, roles) { p ->
					Prefs.p.edit().putString("fg.rightnow.filters", JSONObject().apply { if (p.isNotEmpty()) put("sexualPositions", JSONArray(p)) }.toString()).apply()
					paintChips(); load()
				}
			}
		}
		c.addView(ImageView(act).apply { setImageDrawable(act.icon("roles", if (roles.isNotEmpty()) T.accent else T.muted)) }, LinearLayout.LayoutParams(act.dp(18), act.dp(18)))
		c.addView(act.label(if (roles.isEmpty()) L("Position") else roles.size.toString(), 13f, if (roles.isEmpty()) T.text else T.accent, true).apply { setPadding(act.dp(6), 0, 0, 0) })
		chips.addView(c, LinearLayout.LayoutParams(WRAP, act.dp(32)))
	}

	private fun load() {
		val hash = Geo.hash()
		if (hash == null) { empty.text = L("Location unavailable. Allow location or set one in Me → Location."); empty.visibility = View.VISIBLE; return }
		refresh.isRefreshing = true
		val roles = Filters.ints(filters(), "sexualPositions")
		val q = "nearbyGeoHash=${Geo.coarse(hash)}" + (if (roles.isNotEmpty()) "&sexualPositions=" + roles.joinToString(",") else "")
		Net.req("GET", "/v4/rightnow/feed?$q") { r ->
			refresh.isRefreshing = false
			posts = r.json.objects("items").filter { val t = it.optString("type"); t.contains("post") && !t.contains("locked") }.mapNotNull { it.optJSONObject("data") }
			empty.text = r.error ?: L("No Right Now posts with these filters.")
			empty.visibility = if (posts.isEmpty()) View.VISIBLE else View.GONE
			list.adapter?.notifyDataSetChanged()
		}
	}

	private fun profileOf(post: JSONObject) = post.optJSONObject("profile") ?: post

	private class Row(ctx: android.content.Context) : RecyclerView.ViewHolder(LinearLayout(ctx)) {
		val photo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val name = ctx.label("", 16f, T.text, true).apply { setSingleLine() }
		val text = ctx.label("", 14f, T.text)
		val meta = ctx.label("", 12f, T.muted)
		val picture = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }

		init {
			val row = itemView as LinearLayout
			row.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 }
			row.setBackgroundColor(T.surface)
			row.setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(14), ctx.dp(10))
			photo.clipRounded(ctx.dp(8).toFloat(), T.surface2)
			row.addView(photo, LinearLayout.LayoutParams(ctx.dp(81), ctx.dp(81)))   // +13%, matches the iPhone
			val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(12), 0, 0, 0) }
			col.addView(name)
			col.addView(text)
			col.addView(meta)
			picture.clipRounded(ctx.dp(8).toFloat(), T.surface2)
			col.addView(picture, LinearLayout.LayoutParams(ctx.dp(158), ctx.dp(158)).apply { topMargin = ctx.dp(6) })   // +13%
			row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
		}
	}

	private inner class Adapter : RecyclerView.Adapter<Row>() {
		override fun getItemCount() = posts.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(parent.context)
		override fun onBindViewHolder(r: Row, position: Int) {
			val post = posts[position]
			val p = profileOf(post)
			val hash = p.str("profileImageMediaHash").ifEmpty { p.str("primaryMediaHash") }
			Img.load(r.photo, if (hash.isNotEmpty()) Img.thumb(hash) else null, noPhoto, act.dp(80))
			r.name.text = p.str("displayName").ifEmpty { L("Someone") }
			r.text.text = post.str("text")
			r.text.visibility = if (r.text.text.isEmpty()) View.GONE else View.VISIBLE
			val dist = if (post.has("distance")) People.distance(post.num("distance")) else if (p.has("distance")) People.distance(p.num("distance")) else ""
			r.meta.text = listOf(dist, People.ago(post.num("createdAt").let { if (it == 0.0) post.num("created") else it })).filter { it.isNotEmpty() }.joinToString(" · ")
			var media = post.objects("media").firstOrNull()
			media?.optJSONObject("data")?.let { media = it }
			val thumb = media.str("thumbnailUrl").ifEmpty { media.str("fullImageUrl") }
			r.picture.visibility = if (thumb.isEmpty()) View.GONE else View.VISIBLE
			if (thumb.isNotEmpty()) {
				Img.load(r.picture, thumb, null, act.dp(160))
				val full = media.str("fullImageUrl").ifEmpty { thumb }
				r.picture.setOnClickListener { act.startActivity(Intent(act, PhotoViewerActivity::class.java).putStringArrayListExtra("urls", arrayListOf(full)).putExtra("save", false)) }
			}
			val pid = p.str("profileId")
			r.itemView.setOnClickListener { if (pid.isNotEmpty()) act.startActivity(Intent(act, ProfileActivity::class.java).putExtra("id", pid)) }
		}
	}
}
