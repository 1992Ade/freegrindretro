package app.freegrindretro

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RoundRectShape
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar

/** Hue, saturation, brightness and opacity, swatches and a hex code, as on the iPhone. */
object ColorPicker {
	private val presets = longArrayOf(0xFFCC01, 0xFF7400, 0xFF3B30, 0xFF2D92, 0xAF52DE, 0x5856D6, 0x007AFF, 0x32ADE6, 0x34C759, 0x00C7BE,
		0x0F131A, 0x1C1C1E, 0x2C2C2E, 0x3A3A3C, 0x8E8E93, 0xD1D1D6, 0xF5F7FA, 0xFFFFFF, 0x1A2A3A, 0x2A1A2E)

	/** Grey and white squares, seen through a transparent colour. */
	private fun checker(a: Activity): ShapeDrawable {
		val n = a.dp(8)
		val bmp = Bitmap.createBitmap(n * 2, n * 2, Bitmap.Config.ARGB_8888)
		Canvas(bmp).apply {
			drawColor(0xFFEBEBEB.toInt())
			val p = Paint().apply { color = 0xFFB3B3B3.toInt() }
			drawRect(0f, 0f, n.toFloat(), n.toFloat(), p); drawRect(n.toFloat(), n.toFloat(), 2f * n, 2f * n, p)
		}
		val r = a.dp(14).toFloat()
		return ShapeDrawable(RoundRectShape(FloatArray(8) { r }, null, null)).apply {
			paint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
		}
	}

	fun show(a: Activity, title: String, start: Int, done: (Int) -> Unit) {
		val hsv = FloatArray(3)
		Color.colorToHSV(start, hsv)
		var alpha = ((start ushr 24) and 0xFF) / 255f
		fun color() = Color.HSVToColor((alpha * 255).toInt(), hsv)

		val column = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(20), a.dp(12), a.dp(20), a.dp(8)) }
		val frame = FrameLayout(a).apply { background = checker(a) }
		val preview = View(a)
		frame.addView(preview, FrameLayout.LayoutParams(MATCH, a.dp(80)))
		frame.clipToOutline = true
		frame.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
		column.addView(frame, LinearLayout.LayoutParams(MATCH, a.dp(80)))

		val bars = ArrayList<SeekBar>(); val values = ArrayList<android.widget.TextView>()
		val hex = EditText(a).apply { setSingleLine(); setTextColor(T.text); typeface = android.graphics.Typeface.MONOSPACE; hint = "#RRGGBB" }
		var typing = false
		// The track of each slider shows its range as a gradient, like the iPhone:
		// rainbow for hue, grey→colour for saturation, black→bright for brightness,
		// clear→opaque for opacity. Saturation/brightness/opacity follow the hue.
		fun gradientFor(i: Int): android.graphics.drawable.Drawable {
			val colors = when (i) {
				0 -> intArrayOf(0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(), 0xFF00FFFF.toInt(), 0xFF0000FF.toInt(), 0xFFFF00FF.toInt(), 0xFFFF0000.toInt())
				1 -> intArrayOf(Color.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2].coerceAtLeast(0.4f))), Color.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2].coerceAtLeast(0.4f))))
				2 -> intArrayOf(0xFF000000.toInt(), Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f)))
				else -> intArrayOf(0x00FFFFFF, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], hsv[2])))
			}
			val g = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, colors).apply { cornerRadius = a.dp(7).toFloat() }
			// A thin rounded track, centred in the bar's height.
			return android.graphics.drawable.InsetDrawable(g, 0, a.dp(13), 0, a.dp(13))
		}
		fun update(hexToo: Boolean) {
			preview.setBackgroundColor(color())
			val v = floatArrayOf(hsv[0] / 360f, hsv[1], hsv[2], alpha)
			for (i in 0 until 4) {
				bars[i].progress = (v[i] * 1000).toInt()
				bars[i].background = gradientFor(i)   // repaint: saturation/brightness tracks follow the hue
				values[i].text = if (i == 0) "%.0f°".format(hsv[0]) else "%.0f %%".format(v[i] * 100)
			}
			if (hexToo) {
				typing = true
				val c = color()
				hex.setText(if (alpha < 0.999f) "#%06X%02X".format(c and 0xFFFFFF, (c ushr 24) and 0xFF) else "#%06X".format(c and 0xFFFFFF))
				typing = false
			}
		}

		val swatches = LinearLayout(a)
		for (p in presets) {
			val sw = View(a).apply {
				clipRounded(a.dp(6).toFloat(), (0xFF000000 or p).toInt())
				setOnClickListener {
					val h = FloatArray(3); Color.colorToHSV((0xFF000000 or p).toInt(), h)
					if (h[1] > 0.01f) hsv[0] = h[0]
					hsv[1] = h[1]; hsv[2] = h[2]
					update(true)
				}
			}
			swatches.addView(sw, LinearLayout.LayoutParams(a.dp(32), a.dp(32)).apply { rightMargin = a.dp(8) })
		}
		column.addView(HorizontalScrollView(a).apply { addView(swatches); setPadding(0, a.dp(12), 0, a.dp(4)) })

		for ((i, name) in listOf("Hue", "Saturation", "Brightness", "Opacity").withIndex()) {
			val head = LinearLayout(a).apply { setPadding(0, a.dp(10), 0, 0) }
			head.addView(a.label(L(name), 15f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
			val value = a.label("", 15f, T.muted)
			head.addView(value)
			column.addView(head)
			val bar = SeekBar(a).apply {
				max = 1000
				// Hide the native grey track; our gradient background is the track.
				progressDrawable = android.graphics.drawable.ColorDrawable(0x00000000)
				splitTrack = false
				setPadding(a.dp(6), 0, a.dp(6), 0)
				setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
					override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
						if (!fromUser) return
						val f = p / 1000f
						when (i) { 0 -> hsv[0] = f * 360f; 1 -> hsv[1] = f; 2 -> hsv[2] = f; else -> alpha = f }
						update(true)
					}
					override fun onStartTrackingTouch(s: SeekBar) {}
					override fun onStopTrackingTouch(s: SeekBar) {}
				})
			}
			column.addView(bar, LinearLayout.LayoutParams(MATCH, a.dp(40)))
			bars.add(bar); values.add(value)
		}
		column.addView(a.label(L("Code (hex)"), 15f, T.text).apply { setPadding(0, a.dp(12), 0, 0) })
		column.addView(hex)
		hex.addTextChangedListener(object : TextWatcher {
			override fun afterTextChanged(e: Editable) {
				if (typing) return
				var t = e.toString().replace("#", "").trim()
				if (t.length == 3) t = t.map { "$it$it" }.joinToString("")
				val v = if (t.length == 6 || t.length == 8) t.toLongOrNull(16) ?: return else return
				var rgb = v
				if (t.length == 8) { alpha = (v and 0xFF) / 255f; rgb = v ushr 8 }
				val h = FloatArray(3); Color.colorToHSV((0xFF000000 or rgb).toInt(), h)
				if (h[1] > 0.01f) hsv[0] = h[0]
				hsv[1] = h[1]; hsv[2] = h[2]
				update(false)
			}
			override fun beforeTextChanged(s: CharSequence, st: Int, c: Int, aft: Int) {}
			override fun onTextChanged(s: CharSequence, st: Int, b: Int, c: Int) {}
		})
		update(true)
		a.dialog().setTitle(title).setView(ScrollView(a).apply { addView(column) })
			.setNegativeButton(L("Cancel"), null)
			.setPositiveButton(L("Done")) { _, _ -> done(color()) }.show()
	}
}
