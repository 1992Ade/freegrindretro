package app.freegrindretro

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject

/** One profile: photos, text, details; chat and favorite. */
class ProfileActivity : Screen() {
	private lateinit var id: String
	private val photos = ArrayList<String>()
	private lateinit var column: LinearLayout
	private lateinit var star: ImageView
	private var favorite = false
	private var name = ""

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		id = intent.getStringExtra("id") ?: ""
		val bar = bar("")
		star = barButton(bar, "star") { toggleFavorite() }
		star.visibility = if (id == App.me) View.GONE else View.VISIBLE
		column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		root.addView(ScrollView(this).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
		if (id != App.me) root.addView(button(L("Chat")) {
			startActivity(Intent(this, ChatActivity::class.java).putExtra("profile", id).putExtra("name", name))
		}, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(16), dp(8), dp(16), dp(12)) })
		load()
	}

	private fun load() {
		Net.req("GET", "/v7/profiles/$id") { r ->
			val p = r.json.objects("profiles").firstOrNull()
			if (p == null) {
				toast(r.error ?: L("Could not load the profile"))
				return@req
			}
			People.learn(p)
			if (id != App.me) Net.req("POST", "/v5/views/$id", mapOf("source" to "UNKNOWN", "foundVia" to JSONObject.NULL))
			show(p)
		}
	}

	private fun show(p: JSONObject) {
		column.removeAllViews()
		name = p.str("displayName")
		(root.getChildAt(0) as LinearLayout).getChildAt(1).let { (it as android.widget.TextView).text = name }
		favorite = People.favorite(id) ?: p.flag("isFavorite")
		paintStar()
		photos.clear()
		for (m in p.objects("medias")) m.str("mediaHash").takeIf { it.isNotEmpty() }?.let { photos.add(Img.full(it)) }
		val pager = RecyclerView(this)
		pager.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
		PagerSnapHelper().attachToRecyclerView(pager)
		pager.adapter = Photos()
		val side = resources.displayMetrics.widthPixels
		column.addView(pager, LinearLayout.LayoutParams(MATCH, side))

		val info = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(16), dp(12), dp(16), dp(16))
		}
		val age = p.num("age").toInt()
		info.addView(label(if (age > 0 && p.flag("showAge")) "$name, $age" else name, 22f, T.text, true))
		val facts = ArrayList<String>()
		val seen = maxOf(p.num("seen"), p.num("lastOnline"))
		if (People.isOnline(p)) facts.add(L("Online")) else if (seen > 0) facts.add(Lf("Seen %@ ago", People.ago(seen)))
		if (p.has("distance")) facts.add(People.distance(p.num("distance")))
		if (People.rightNowIn(p) == true) facts.add(L("Right Now active"))
		if (p.flag("isNew")) facts.add(L("Joined recently"))
		if (facts.isNotEmpty()) info.addView(label(facts.joinToString(" · "), 14f, T.muted).apply { setPadding(0, dp(4), 0, 0) })
		val about = p.str("aboutMe")
		if (about.isNotEmpty()) info.addView(label(about, 15f, T.text).apply { setPadding(0, dp(12), 0, 0) })
		for ((field, value) in Fields.lines(p)) {
			val line = LinearLayout(this).apply { setPadding(0, dp(8), 0, 0) }
			line.addView(label(field, 14f, T.muted), LinearLayout.LayoutParams(dp(130), WRAP))
			line.addView(label(value, 14f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
			info.addView(line)
		}
		People.createdEstimate(id)?.let { ms ->
			val month = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale(Strings.code), "MMMMy"), java.util.Locale(Strings.code)).format(java.util.Date(ms))
			info.addView(label(Lf("Account created around %@ (estimate)", month), 13f, T.muted).apply { setPadding(0, dp(14), 0, 0) })
		}
		column.addView(info)
	}

	private fun paintStar() = star.setImageDrawable(icon(if (favorite) "star-on" else "star", if (favorite) T.accent else T.text))

	private fun toggleFavorite() {
		val on = !favorite
		Net.req(if (on) "POST" else "DELETE", "/v3/me/favorites/$id") { r ->
			if (r.error != null) {
				toast(r.error)
				return@req
			}
			favorite = on
			People.setFavorite(id, on)
			paintStar()
		}
	}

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
			Img.load(iv, photos.getOrNull(position), Img.noPhoto(this@ProfileActivity), dp(400))
		}
	}
}
