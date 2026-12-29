package app.freegrindretro

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject

/**
 * The Grindr chat-media drawer ("private photos"), like the iPhone app
 * (FGPrivatePhotosViewController): a grid of photos already saved on Grindr,
 * with an Add tile for a new one from the device, multi-select and a
 * view-once switch. It returns the chosen media ids (or an Add request) to the
 * chat, which sends them without re-uploading.
 */
class PrivatePhotosActivity : Screen() {
	companion object {
		// mediaIds chosen (empty when the user asked to add a new one), viewOnce, addNew.
		var onResult: ((List<String>, Boolean, Boolean) -> Unit)? = null
		var conversation: String = ""
	}

	private var media: List<JSONObject> = emptyList()
	private val picked = ArrayList<String>()
	private var viewOnce = false
	/** From a chat: photos are chosen to be sent. From Me: seen, added, deleted. */
	private val picking = onResult != null
	private lateinit var grid: RecyclerView
	private lateinit var sendButton: TextView

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(if (picking) L("Send a photo") else L("Private photos"))
		if (picking) nav?.middle = roomy(Segment(this, listOf(L("Photo"), L("View once"))) { viewOnce = it == 1 })
		sendButton = barText(bar, "", true) {
			if (picked.isNotEmpty()) { onResult?.invoke(picked.toList(), viewOnce, false); onResult = null; finish() }
		}
		grid = RecyclerView(this).apply {
			layoutManager = GridLayoutManager(this@PrivatePhotosActivity, 3)
			setPadding(dp(2), dp(2), dp(2), dp(2))
			clipToPadding = false
			adapter = Grid()
		}
		root.addView(grid, LinearLayout.LayoutParams(MATCH, 0, 1f))
		updateSend()
		load()
	}

	private fun updateSend() {
		sendButton.text = Lf("Send (%lu)", picked.size)
		sendButton.visibility = if (picked.isEmpty()) View.GONE else View.VISIBLE
	}

	private fun load() {
		// The whole drawer knows nothing of conversations: from a chat, its own list.
		val path = if (picking && conversation.isNotEmpty()) "/v4/chat/media/drawer/$conversation" else "/v4/chat/media/drawer"
		Net.req("GET", path) { r ->
			media = r.json.objects("media").ifEmpty { r.json.objects() }.filter { !it.str("contentType").startsWith("video") }
			grid.adapter?.notifyDataSetChanged()
			if (r.error != null && media.isEmpty()) alert(L("Could not load your photos"), r.error)
		}
	}

	private fun manage(m: JSONObject) {
		dialog().setItems(arrayOf(L("View"), L("Delete"))) { _, i ->
			if (i == 0) startActivity(android.content.Intent(this, PhotoViewerActivity::class.java).putStringArrayListExtra("urls", arrayListOf(m.str("url"))).putExtra("save", true))
			else confirm(L("Delete this photo?"), L("Delete")) { Net.req("DELETE", "/v4/chat/media/drawer/${idOf(m)}") { r -> if (r.error != null) alert(L("Not deleted"), r.error); load() } }
		}.show()
	}

	@Deprecated("Activity result")
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (requestCode != 31 || resultCode != RESULT_OK) return
		val uris = Media.uris(data)
		// One after the other, so the photos keep their order.
		Net.bg {
			var error: String? = null
			for ((i, u) in uris.withIndex()) {
				Net.ui { nav?.title?.text = Lf("Uploading… %lu left", uris.size - i) }
				val jpeg = Media.jpegOf(this, u) ?: continue
				val r = Net.finish(try { Core.upload("POST", "/v5/chat/media/upload?takenOnGrindr=false", "image/jpeg", jpeg, true) } catch (e: Throwable) { "" })
				val id = r.json.str("mediaId")
				if (r.error != null || id.isEmpty()) { error = r.error ?: ""; break }
				try { Core.request("PUT", "/v4/chat/media/drawer/$id", null) } catch (e: Throwable) {}
			}
			Net.ui { nav?.title?.text = L("Private photos"); if (error != null) alert(L("Upload failed"), error); load() }
		}
	}

	private fun idOf(m: JSONObject) = m.num("id").toLong().toString().let { if (it == "0") m.str("id") else it }

	private class Cell(ctx: Context) : RecyclerView.ViewHolder(FrameLayout(ctx)) {
		val box = itemView as FrameLayout
		val image = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val plus = TextView(ctx).apply { text = L("＋\nAdd"); gravity = Gravity.CENTER; textSize = 15f; typeface = RowCell.MEDIUM; setTextColor(T.accent) }
		val mark = TextView(ctx).apply {
			gravity = Gravity.CENTER; textSize = 12f; setTextColor(T.accentText)
			background = rounded(T.accent, 999f); visibility = View.GONE
		}
		val sent = ctx.label(L("Sent"), 13f, 0xFFFFFFFF.toInt(), true).apply { gravity = Gravity.CENTER; background = rounded(0x80000000.toInt(), dp(8).toFloat()) }
		init {
			box.addView(image, FrameLayout.LayoutParams(MATCH, MATCH))
			box.addView(sent, FrameLayout.LayoutParams(MATCH, MATCH))
			box.addView(plus, FrameLayout.LayoutParams(MATCH, MATCH))
		}
	}

	private inner class Grid : RecyclerView.Adapter<Cell>() {
		override fun getItemCount() = media.size + 1   // item 0 is the Add tile
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
			val act = this@PrivatePhotosActivity
			val side = (resources.displayMetrics.widthPixels - act.dp(4)) / 3 - act.dp(4)
			val c = Cell(parent.context)
			c.box.layoutParams = RecyclerView.LayoutParams(side, side).apply { setMargins(act.dp(2), act.dp(2), act.dp(2), act.dp(2)) }
			c.image.clipRounded(act.dp(8).toFloat(), T.surface2)
			val m = act.dp(6)
			c.box.addView(c.mark, FrameLayout.LayoutParams(act.dp(24), act.dp(24), Gravity.TOP or Gravity.END).apply { setMargins(0, m, m, 0) })
			return c
		}
		override fun onBindViewHolder(c: Cell, position: Int) {
			if (position == 0) {
				c.image.setImageDrawable(null); c.image.setBackgroundColor(T.surface2)
				c.plus.visibility = View.VISIBLE; c.mark.visibility = View.GONE; c.sent.visibility = View.GONE
				c.box.setOnClickListener {
					if (picking) { onResult?.invoke(emptyList(), viewOnce, true); onResult = null; finish() }
					else startActivityForResult(Media.pickIntent(), 31)
				}
				return
			}
			val m = media[position - 1]
			c.plus.visibility = View.GONE
			Img.load(c.image, m.str("url").ifEmpty { null }, null, this@PrivatePhotosActivity.dp(160))
			val id = idOf(m)
			val rank = picked.indexOf(id)
			c.mark.visibility = if (rank >= 0) View.VISIBLE else View.GONE
			c.mark.text = if (rank >= 0) (rank + 1).toString() else ""
			c.sent.visibility = if (m.flag("used") && picking) View.VISIBLE else View.GONE
			c.box.setOnClickListener {
				if (!picking) { manage(m); return@setOnClickListener }
				if (rank >= 0) picked.remove(id) else picked.add(id)
				notifyDataSetChanged(); updateSend()
			}
		}
	}
}
