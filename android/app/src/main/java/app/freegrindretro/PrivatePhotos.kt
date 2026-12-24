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
	private lateinit var grid: RecyclerView
	private lateinit var sendButton: TextView

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		bar(L("Photos"))
		grid = RecyclerView(this).apply {
			layoutManager = GridLayoutManager(this@PrivatePhotosActivity, 3)
			adapter = Grid()
		}
		root.addView(grid, LinearLayout.LayoutParams(MATCH, 0, 1f))

		// Bottom bar: a view-once switch and a Send button, like the iPhone picker.
		val bottom = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(16), dp(10), dp(12), dp(10))
		}
		val onceRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
		val once = android.widget.Switch(this)
		once.setOnCheckedChangeListener { _, b -> viewOnce = b }
		onceRow.addView(label(L("View once"), 15f, T.text).apply { setPadding(0, 0, dp(8), 0) })
		onceRow.addView(once)
		bottom.addView(onceRow, LinearLayout.LayoutParams(0, WRAP, 1f))
		sendButton = label(L("Send"), 16f, T.accentText, true).apply {
			gravity = Gravity.CENTER
			background = rounded(T.accent, dp(20).toFloat())
			setPadding(dp(22), dp(10), dp(22), dp(10))
			setOnClickListener {
				if (picked.isEmpty()) return@setOnClickListener
				onResult?.invoke(picked.toList(), viewOnce, false); onResult = null; finish()
			}
		}
		bottom.addView(sendButton)
		root.addView(bottom, LinearLayout.LayoutParams(MATCH, WRAP))
		updateSend()
		load()
	}

	private fun updateSend() {
		sendButton.text = if (picked.isEmpty()) L("Send") else Lf("Send %ld", picked.size.toLong())
		sendButton.alpha = if (picked.isEmpty()) 0.4f else 1f
	}

	private fun load() {
		val path = if (conversation.isNotEmpty()) "/v4/chat/media/drawer/$conversation" else "/v4/chat/media/drawer"
		Net.req("GET", path) { r ->
			val raw = (r.json as? JSONObject)?.objects("media") ?: (r.json as? org.json.JSONArray)?.let { arr ->
				(0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
			} ?: emptyList()
			media = raw.filter { !it.str("contentType").startsWith("video") }
			grid.adapter?.notifyDataSetChanged()
			if (r.error != null && media.isEmpty()) toast(L("Could not load your photos"))
		}
	}

	private fun idOf(m: JSONObject) = m.num("id").toLong().toString().let { if (it == "0") m.str("id") else it }

	private class Cell(ctx: Context) : RecyclerView.ViewHolder(FrameLayout(ctx)) {
		val box = itemView as FrameLayout
		val image = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val plus = TextView(ctx).apply { text = "＋"; gravity = Gravity.CENTER; textSize = 26f; setTextColor(T.accent) }
		val mark = TextView(ctx).apply {
			gravity = Gravity.CENTER; textSize = 12f; setTextColor(T.accentText)
			background = rounded(T.accent, 999f); visibility = View.GONE
		}
		init {
			box.addView(image, FrameLayout.LayoutParams(MATCH, MATCH))
			box.addView(plus, FrameLayout.LayoutParams(MATCH, MATCH))
		}
	}

	private inner class Grid : RecyclerView.Adapter<Cell>() {
		override fun getItemCount() = media.size + 1   // item 0 is the Add tile
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
			val act = this@PrivatePhotosActivity
			val side = resources.displayMetrics.widthPixels / 3 - act.dp(4)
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
				c.plus.visibility = View.VISIBLE; c.mark.visibility = View.GONE
				c.box.setOnClickListener { onResult?.invoke(emptyList(), viewOnce, true); onResult = null; finish() }
				return
			}
			val m = media[position - 1]
			c.plus.visibility = View.GONE
			Img.load(c.image, m.str("url").ifEmpty { null }, null, this@PrivatePhotosActivity.dp(160))
			val id = idOf(m)
			val rank = picked.indexOf(id)
			c.mark.visibility = if (rank >= 0) View.VISIBLE else View.GONE
			c.mark.text = if (rank >= 0) (rank + 1).toString() else ""
			c.box.setOnClickListener {
				if (rank >= 0) picked.remove(id) else picked.add(id)
				notifyDataSetChanged(); updateSend()
			}
		}
	}
}
