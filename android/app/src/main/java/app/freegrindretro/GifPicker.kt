package app.freegrindretro

import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * GIPHY picker, same key and rating as Open Grind / the iPhone app
 * (FGGifPicker). Searches api.giphy.com, shows a 3-column grid of stills,
 * and on tap returns a Giphy message body to the chat.
 */
class GifPickerActivity : Screen() {
	companion object {
		var done: ((JSONObject) -> Unit)? = null
		private const val KEY = "zf7gBZ531pHaTJN3ne0jDdAepsNreB2X"
	}

	private var gifs: List<JSONObject> = emptyList()
	private lateinit var grid: RecyclerView

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		bar(L("GIF"))
		val search = EditText(this).apply {
			hint = L("Search GIPHY")
			setHintTextColor(T.muted); setTextColor(T.text)
			setSingleLine()
			imeOptions = EditorInfo.IME_ACTION_SEARCH
			background = rounded(T.surface2, dp(10).toFloat(), dp(1), T.border)
			setPadding(dp(14), dp(10), dp(14), dp(10))
			setOnEditorActionListener { _, _, _ -> load(text?.toString().orEmpty().trim()); true }
		}
		root.addView(LinearLayout(this).apply {
			setBackgroundColor(T.surface); setPadding(dp(10), dp(8), dp(10), dp(8))
			addView(search, LinearLayout.LayoutParams(MATCH, WRAP))
		}, LinearLayout.LayoutParams(MATCH, WRAP))
		grid = RecyclerView(this).apply {
			layoutManager = GridLayoutManager(this@GifPickerActivity, 3)
			adapter = Adapter()
		}
		root.addView(grid, LinearLayout.LayoutParams(MATCH, 0, 1f))
		load("")
	}

	private fun load(query: String) {
		Net.bg {
			val url = if (query.isNotEmpty())
				"https://api.giphy.com/v1/gifs/search?limit=50&rating=r&q=${URLEncoder.encode(query, "UTF-8")}&api_key=$KEY"
			else "https://api.giphy.com/v1/gifs/trending?limit=50&rating=r&api_key=$KEY"
			val text = try {
				(URL(url).openConnection() as HttpURLConnection).run {
					connectTimeout = 10000; readTimeout = 10000
					(if (responseCode in 200..299) inputStream else errorStream).bufferedReader().readText()
				}
			} catch (e: Throwable) { "" }
			val arr = (Json.parse(text) as? JSONObject)?.optJSONArray("data")
			val list = ArrayList<JSONObject>()
			if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { list.add(it) }
			Net.ui { gifs = list; grid.adapter?.notifyDataSetChanged() }
		}
	}

	private class Cell(ctx: Context) : RecyclerView.ViewHolder(ImageView(ctx).apply {
		scaleType = ImageView.ScaleType.CENTER_CROP
		setBackgroundColor(T.surface2)
	})

	private inner class Adapter : RecyclerView.Adapter<Cell>() {
		override fun getItemCount() = gifs.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
			val one = this@GifPickerActivity.dp(1)
			val side = resources.displayMetrics.widthPixels / 3 - this@GifPickerActivity.dp(2)
			return Cell(parent.context).also { it.itemView.layoutParams = RecyclerView.LayoutParams(side, side).apply { setMargins(one, one, one, one) } }
		}
		override fun onBindViewHolder(c: Cell, position: Int) {
			val g = gifs[position]
			val still = g.optJSONObject("images")?.optJSONObject("fixed_width_still")?.optString("url").orEmpty()
			Img.load(c.itemView as ImageView, still.ifEmpty { null }, null, this@GifPickerActivity.dp(160))
			c.itemView.setOnClickListener {
				val orig = g.optJSONObject("images")?.optJSONObject("original")
				val gifId = g.optString("id")
				val u = orig?.optString("url").orEmpty()
				val stillUrl = g.optJSONObject("images")?.optJSONObject("original_still")?.optString("url").orEmpty()
				if (gifId.isEmpty() || u.isEmpty()) return@setOnClickListener
				val body = JSONObject()
					.put("id", gifId).put("urlPath", u).put("previewPath", u)
					.put("stillPath", stillUrl.ifEmpty { u })
					.put("width", orig?.optInt("width") ?: 0).put("height", orig?.optInt("height") ?: 0)
					.put("imageHash", "giphy/$gifId")
				done?.invoke(body)
				done = null
				finish()
			}
		}
	}
}
