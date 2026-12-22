package app.freegrindretro

import android.content.Context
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

/** The inbox (FGInboxViewController on iOS). */
class MessagesTab(act: MainActivity) : Tab(act) {
	private val entries = ArrayList<JSONObject>()
	private var nextPage = 1
	private var loading = false
	private val refresh = SwipeRefreshLayout(act)
	private val list = RecyclerView(act)
	private val count = act.label("", 15f, T.muted)
	private val empty = act.label("", 15f, T.muted).apply { gravity = Gravity.CENTER; visibility = View.GONE }
	private val noPhoto = Img.noPhoto(act)
	override val view: View
	private val live: (String, JSONObject) -> Unit = { type, _ -> if (type.startsWith("chat.v1.message") || type.startsWith("chat.v1.conversation")) load(true) }

	init {
		val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		val bar = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(act.dp(14), 0, act.dp(6), 0)
		}
		bar.addView(act.label(L("Messages"), 18f, T.text, true))
		bar.addView(count.apply { setPadding(act.dp(10), 0, 0, 0) }, LinearLayout.LayoutParams(0, WRAP, 1f))
		bar.addView(act.barIcon("up") { list.smoothScrollToPosition(0) })
		bar.addView(act.barIcon("down") { if (entries.isNotEmpty()) list.smoothScrollToPosition(entries.size - 1) })
		box.addView(bar, LinearLayout.LayoutParams(MATCH, act.dp(52)))
		val frame = FrameLayout(act)
		refresh.addView(list)
		refresh.setColorSchemeColors(T.accent)
		refresh.setProgressBackgroundColorSchemeColor(T.surface)
		refresh.setOnRefreshListener { load(true) }
		frame.addView(refresh, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(empty, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
		box.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))
		view = box
		list.layoutManager = LinearLayoutManager(act)
		list.adapter = Adapter()
		list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
				val lm = rv.layoutManager as LinearLayoutManager
				if (!loading && nextPage > 0 && lm.findLastVisibleItemPosition() > entries.size - 5) load(false)
			}
		})
		Events.add(live)
	}

	override fun shown() = load(true)
	override fun again() = list.smoothScrollToPosition(0)

	private fun load(reset: Boolean) {
		if (loading) return
		if (reset) nextPage = 1
		if (nextPage <= 0) return
		loading = true
		Net.req("POST", "/v4/inbox?page=$nextPage") { r ->
			loading = false
			refresh.isRefreshing = false
			if (r.error != null) return@req
			if (reset) entries.clear()
			val seen = entries.map { it.str("conversationId") }.toHashSet()
			for (e in r.json.objects("entries")) {
				val d = e.optJSONObject("data") ?: continue
				if (seen.add(d.str("conversationId"))) entries.add(d)
			}
			nextPage = (r.json.at("nextPage") as? Number)?.toInt() ?: 0
			count.text = if (nextPage > 0) "${entries.size}+" else "${entries.size}"
			empty.text = L("No conversations.")
			empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
			list.adapter?.notifyDataSetChanged()
		}
	}

	private class Row(ctx: Context) : RecyclerView.ViewHolder(LinearLayout(ctx)) {
		val photo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val name = ctx.label("", 16f, T.text).apply { setSingleLine() }
		val preview = ctx.label("", 13f, T.muted).apply { setSingleLine() }
		val time = ctx.label("", 12f, T.muted)
		val badge = ctx.label("", 11f, T.accentText, true).apply { gravity = Gravity.CENTER }
		val star = ImageView(ctx)

		init {
			val row = itemView as LinearLayout
			row.gravity = Gravity.CENTER_VERTICAL
			row.setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
			row.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
			val pic = FrameLayout(ctx)
			photo.clipRounded(ctx.dp(6).toFloat(), T.surface2)
			pic.addView(photo, FrameLayout.LayoutParams(ctx.dp(54), ctx.dp(54)))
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
			badge.background = rounded(T.accent, ctx.dp(9).toFloat())
			badge.setPadding(ctx.dp(5), 0, ctx.dp(5), 0)
			right.addView(badge, LinearLayout.LayoutParams(WRAP, ctx.dp(18)).apply { topMargin = ctx.dp(4); gravity = Gravity.END })
			row.addView(right)
		}
	}

	private inner class Adapter : RecyclerView.Adapter<Row>() {
		override fun getItemCount() = entries.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(parent.context)
		override fun onBindViewHolder(row: Row, position: Int) {
			val d = entries[position]
			val other = d.objects("participants").firstOrNull()
			val hash = other.str("primaryMediaHash")
			Img.load(row.photo, if (hash.isNotEmpty()) Img.thumb(hash) else null, noPhoto, act.dp(64))
			val unread = d.num("unreadCount").toInt()
			row.name.text = d.str("name").ifEmpty { L("Someone") }
			if (other.str("profileId").isNotEmpty()) Prefs.p.edit().putString("fg.name.${other.str("profileId")}", d.str("name")).apply()   // for notifications
			row.name.typeface = if (unread > 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
			row.preview.text = preview(d).replace('\n', ' ')
			row.preview.setTextColor(if (unread > 0) T.text else T.muted)
			row.time.text = People.ago(d.num("lastActivityTimestamp"))
			row.badge.text = unread.toString()
			row.badge.visibility = if (unread > 0) View.VISIBLE else View.GONE
			row.star.visibility = if (d.flag("favorite")) View.VISIBLE else View.GONE
			val pid = other.str("profileId")
			row.photo.setOnClickListener { act.startActivity(Intent(act, ProfileActivity::class.java).putExtra("id", pid)) }
			row.itemView.setOnClickListener {
				act.startActivity(Intent(act, ChatActivity::class.java)
					.putExtra("conversation", d.str("conversationId")).putExtra("profile", pid).putExtra("name", d.str("name")))
			}
		}
	}

	companion object {
		private val labels = mapOf("Image" to "📷 Photo", "ExpiringImage" to "📷 View-once photo", "Album" to "🗂 Album",
			"ExpiringAlbum" to "🗂 Album", "ExpiringAlbumV2" to "🗂 Album", "Audio" to "🎤 Voice message", "Video" to "🎬 Video",
			"PrivateVideo" to "🎬 Private video", "NonExpiringVideo" to "🎬 Video", "VideoCall" to "📹 Video call",
			"ProfileLink" to "👤 Shared profile", "Location" to "📍 Location", "Giphy" to "GIF", "Gaymoji" to "Gaymoji",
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
