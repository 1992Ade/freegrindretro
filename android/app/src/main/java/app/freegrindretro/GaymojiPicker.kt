package app.freegrindretro

import android.content.Context
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject

/**
 * Gaymoji picker, reading Grindr's own manifest off its CDN exactly like
 * the iPhone app (FGGaymojiPicker). On tap it sends a Gaymoji message
 * whose imageHash points back at the CDN.
 */
class GaymojiPickerActivity : Screen() {
	companion object {
		var done: ((String) -> Unit)? = null
		private const val BASE = "https://cdns.grindr.com/grindr/chat/gaymoji"
	}

	private var items: List<JSONObject> = emptyList()
	private lateinit var grid: RecyclerView

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		bar(L("Gaymoji"))
		grid = RecyclerView(this).apply {
			layoutManager = GridLayoutManager(this@GaymojiPickerActivity, 5)
			adapter = Adapter()
		}
		root.addView(grid, LinearLayout.LayoutParams(MATCH, 0, 1f))
		load()
	}

	private fun load() {
		Net.bg {
			val bytes = try { Core.fetchMedia(BASE, false) } catch (e: Throwable) { null }
			val json = (Json.parse(bytes?.toString(Charsets.UTF_8)) as? JSONObject)
			val arr = json?.optJSONArray("gaymoji")
			val now = System.currentTimeMillis().toDouble()
			val list = ArrayList<JSONObject>()
			if (arr != null) for (i in 0 until arr.length()) {
				val g = arr.optJSONObject(i) ?: continue
				if (g.optString("id").isEmpty()) continue
				val exp = g.optDouble("expiredTime", 0.0)
				if (exp > 0 && exp < now) continue
				list.add(g)
			}
			Net.ui {
				items = list
				grid.adapter?.notifyDataSetChanged()
				if (list.isEmpty()) toast(L("Gaymoji unavailable"))
			}
		}
	}

	private fun urlFor(g: JSONObject) = "$BASE/${g.optString("id")}"

	private class Cell(ctx: Context) : RecyclerView.ViewHolder(ImageView(ctx).apply {
		scaleType = ImageView.ScaleType.FIT_CENTER
	})

	private inner class Adapter : RecyclerView.Adapter<Cell>() {
		override fun getItemCount() = items.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
			val side = resources.displayMetrics.widthPixels / 5
			val pad = this@GaymojiPickerActivity.dp(6)
			return Cell(parent.context).also {
				it.itemView.layoutParams = RecyclerView.LayoutParams(side, side)
				it.itemView.setPadding(pad, pad, pad, pad)
			}
		}
		override fun onBindViewHolder(c: Cell, position: Int) {
			val g = items[position]
			Img.load(c.itemView as ImageView, urlFor(g), null, this@GaymojiPickerActivity.dp(80))
			c.itemView.setOnClickListener {
				done?.invoke("gaymoji/${g.optString("id")}")
				done = null
				finish()
			}
		}
	}
}
