package app.freegrindretro

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RoundRectShape
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** A spectrum; hue, saturation, intensity and opacity, ready-made colours and a hex code (FGColorPickerViewController). */
class ColorActivity : Screen() {
	companion object {
		private val presets = longArrayOf(0xFFCC01, 0xFF7400, 0xFF3B30, 0xFF2D92, 0xAF52DE, 0x5856D6, 0x007AFF, 0x32ADE6, 0x34C759, 0x00C7BE,
			0x0F131A, 0x1C1C1E, 0x2C2C2E, 0x3A3A3C, 0x8E8E93, 0xD1D1D6, 0xF5F7FA, 0xFFFFFF, 0x1A2A3A, 0x2A1A2E)
		private var pending: Triple<String, Int, (Int) -> Unit>? = null

		fun open(a: Activity, title: String, start: Int, done: (Int) -> Unit) {
			pending = Triple(title, start, done)
			a.startActivity(Intent(a, ColorActivity::class.java))
		}

		/** Grey and white squares, seen through a transparent colour. */
		fun checker(a: Context, radius: Float): ShapeDrawable {
			val n = a.dp(6)
			val bmp = Bitmap.createBitmap(n * 2, n * 2, Bitmap.Config.ARGB_8888)
			Canvas(bmp).apply {
				drawColor(0xFFEBEBEB.toInt())
				val p = Paint().apply { color = 0xFFB3B3B3.toInt() }
				drawRect(0f, 0f, n.toFloat(), n.toFloat(), p); drawRect(n.toFloat(), n.toFloat(), 2f * n, 2f * n, p)
			}
			val r = radius * a.resources.displayMetrics.density
			return ShapeDrawable(RoundRectShape(FloatArray(8) { r }, null, null)).apply {
				paint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
			}
		}
	}

	private val hsv = FloatArray(3)
	private var opacity = 1f
	private fun color() = Color.HSVToColor(Math.round(opacity * 255), hsv)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val (title, start, done) = pending ?: run { finish(); return }
		Color.colorToHSV(start, hsv)
		opacity = ((start ushr 24) and 0xFF) / 255f
		barText(bar(title), L("Done"), true) { val c = color(); finish(); done(c) }
		val a = this
		val column = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(24)) }
		root.addView(ScrollView(a).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
		val preview = View(a)
		column.addView(preview, LinearLayout.LayoutParams(MATCH, dp(90)))

		val bars = ArrayList<GradientBar>(); val values = ArrayList<TextView>()
		val hex = field("#RRGGBB").apply { typeface = android.graphics.Typeface.MONOSPACE; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
		var typing = false
		var marks: Spectrum? = null
		fun update(hexToo: Boolean) {
			preview.background = android.graphics.drawable.LayerDrawable(arrayOf(checker(a, 14f), rounded(color(), dp(14).toFloat(), dp(1), T.border)))
			val v = floatArrayOf(hsv[0] / 360f, hsv[1], hsv[2], opacity)
			val full = { h: Float, s: Float, b: Float -> Color.HSVToColor(floatArrayOf(h, s, b)) }
			val tracks = listOf(
				IntArray(7) { full(it * 60f % 360f, maxOf(hsv[1], 0.6f), maxOf(hsv[2], 0.6f)) },
				intArrayOf(full(hsv[0], 0f, hsv[2]), full(hsv[0], 1f, hsv[2])),
				intArrayOf(0xFF000000.toInt(), full(hsv[0], hsv[1], 1f)),
				intArrayOf(full(hsv[0], hsv[1], hsv[2]) and 0xFFFFFF, full(hsv[0], hsv[1], hsv[2])))
			marks?.show(hsv)
			for (i in 0 until 4) {
				bars[i].show(v[i], tracks[i])
				values[i].text = if (i == 0) "%.0f°".format(hsv[0]) else "%.0f %%".format(v[i] * 100)
			}
			if (hexToo) {
				typing = true
				val c = color()
				hex.setText(if (opacity < 0.999f) "#%06X%02X".format(c and 0xFFFFFF, (c ushr 24) and 0xFF) else "#%06X".format(c and 0xFFFFFF))
				typing = false
			}
		}
		/** A grey keeps the hue the sliders had. */
		fun take(rgb: Long) {
			val h = FloatArray(3); Color.colorToHSV((0xFF000000 or rgb).toInt(), h)
			if (h[1] > 0.01f) hsv[0] = h[0]
			hsv[1] = h[1]; hsv[2] = h[2]
		}

		// The spectrum: any colour under the finger, then refined with the sliders.
		val spectrum = Spectrum(a) { h, sat, v -> if (sat > 0.01f) hsv[0] = h; hsv[1] = sat; hsv[2] = v; update(true) }
		spectrum.contentDescription = L("Spectrum")
		column.addView(spectrum, LinearLayout.LayoutParams(MATCH, dp(170)).apply { topMargin = dp(14) })
		marks = spectrum
		for (line in 0 until presets.size / 10) {
			val row = LinearLayout(a)
			for (i in 0 until 10) {
				val p = presets[line * 10 + i]
				row.addView(Square(a).apply { background = rounded((0xFF000000 or p).toInt(), dp(6).toFloat(), dp(1), T.border); contentDescription = "#%06X".format(p); setOnClickListener { take(p); update(true) } },
					LinearLayout.LayoutParams(0, WRAP, 1f).apply { if (i > 0) leftMargin = dp(8) })
			}
			column.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(if (line == 0) 14 else 10) })
		}
		for ((i, name) in listOf("Hue", "Saturation", "Intensity", "Opacity").withIndex()) {
			val head = LinearLayout(a)
			head.addView(label(L(name), 15f, T.text).apply { typeface = RowCell.MEDIUM }, LinearLayout.LayoutParams(0, WRAP, 1f))
			val value = label("", 15f, T.muted)
			head.addView(value)
			column.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(14) })
			val bar = GradientBar(a) { f ->
				when (i) { 0 -> hsv[0] = (f * 360f).coerceAtMost(359.9f); 1 -> hsv[1] = f; 2 -> hsv[2] = f; else -> opacity = f }
				update(true)
			}
			bar.contentDescription = L(name)
			column.addView(bar, LinearLayout.LayoutParams(MATCH, dp(36)))
			bars.add(bar); values.add(value)
		}
		column.addView(label(L("Code (hex)"), 15f, T.text).apply { typeface = RowCell.MEDIUM }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(14); bottomMargin = dp(6) })
		column.addView(hex)
		column.addView(label(L("Intensity goes from black to the full colour. Opacity is how much the colour covers what is behind it: for a background, black; lower, it gets darker."), 13f, T.muted).justified(),
			LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(14) })
		// #RGB, #RRGGBB or #RRGGBBAA.
		hex.addTextChangedListener(typed {
			if (typing) return@typed
			var t = it.replace("#", "").trim()
			if (t.length == 3) t = t.map { c -> "$c$c" }.joinToString("")
			if (t.length != 6 && t.length != 8) return@typed
			val v = t.toLongOrNull(16) ?: return@typed
			if (t.length == 8) opacity = (v and 0xFF) / 255f
			take(if (t.length == 8) v ushr 8 else v)
			update(false)
		})
		update(true)
	}

	override fun onDestroy() { super.onDestroy(); if (isFinishing) pending = null }
}

/** All the colours in one picture, as in iOS's picker: the hue from left to right; from
 *  white at the top, through the full colour in the middle, to black at the bottom. */
class Spectrum(ctx: Context, private val picked: (Float, Float, Float) -> Unit) : View(ctx) {
	private var hue = 0f; private var sat = 0f; private var value = 0f
	private var picture: Bitmap? = null
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	init { clipRounded(dp(12).toFloat(), T.surface2) }

	fun show(hsv: FloatArray) { hue = hsv[0]; sat = hsv[1]; value = hsv[2]; invalidate() }

	override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
		if (w <= 0 || h <= 0) return
		// Two gradients one over the other: no calculation pixel by pixel.
		val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
		val c = Canvas(b)
		val p = Paint()
		p.shader = android.graphics.LinearGradient(0f, 0f, w.toFloat(), 0f, IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f % 360f, 1f, 1f)) }, null, Shader.TileMode.CLAMP)
		c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
		p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(-1, 0x00FFFFFF, 0x00000000, 0xFF000000.toInt()), floatArrayOf(0f, 0.5f, 0.5f, 1f), Shader.TileMode.CLAMP)
		c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
		picture = b
	}

	override fun onDraw(c: Canvas) {
		picture?.let { c.drawBitmap(it, 0f, 0f, null) }
		// Where the colour is: exact on the edges of the colour solid, the nearest otherwise.
		val y = if (value >= 0.999f) sat * 0.5f else 0.5f + (1 - value) * 0.5f
		val px = (hue / 360f * width).coerceIn(dp(9).toFloat(), width - dp(9).toFloat()); val py = (y * height).coerceIn(dp(9).toFloat(), height - dp(9).toFloat())
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = dp(4).toFloat(); paint.color = 0x66000000; c.drawCircle(px, py, dp(8).toFloat(), paint)
		paint.strokeWidth = dp(2).toFloat(); paint.color = -1; c.drawCircle(px, py, dp(8).toFloat(), paint)
	}

	@Suppress("ClickableViewAccessibility")
	override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
		if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
		if (e.actionMasked == android.view.MotionEvent.ACTION_CANCEL) return true
		val h = (e.x / width).coerceIn(0f, 1f) * 359.9f; val y = (e.y / height).coerceIn(0f, 1f)
		if (y < 0.5f) picked(h, y * 2, 1f) else picked(h, 1f, 1 - (y - 0.5f) * 2)
		return true
	}
}

/** A slider whose track shows the colours it goes through. */
class GradientBar(ctx: Context, private val moved: (Float) -> Unit) : View(ctx) {
	private var value = 0f
	private var colors = intArrayOf(0, 0)
	private val track = checkerPaint(ctx)
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val r = dp(13).toFloat()

	init { setLayerType(LAYER_TYPE_SOFTWARE, null) }
	private fun checkerPaint(ctx: Context) = ColorActivity.checker(ctx, 3f)

	fun show(v: Float, c: IntArray) { value = v.coerceIn(0f, 1f); colors = c; invalidate() }

	override fun onDraw(c: Canvas) {
		val y = height / 2; val h = dp(3)
		track.setBounds(r.toInt(), y - h, (width - r).toInt(), y + h); track.draw(c)
		android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, colors).apply { cornerRadius = h.toFloat(); setBounds(track.bounds); draw(c) }
		paint.color = 0xFFFFFFFF.toInt()
		paint.setShadowLayer(dp(3).toFloat(), 0f, dp(1).toFloat(), 0x66000000)
		c.drawCircle(r + (width - 2 * r) * value, y.toFloat(), r - dp(1), paint)
	}

	@Suppress("ClickableViewAccessibility")
	override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
		if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
		if (e.actionMasked != android.view.MotionEvent.ACTION_CANCEL) moved(((e.x - r) / (width - 2 * r)).coerceIn(0f, 1f))
		return true
	}
}
