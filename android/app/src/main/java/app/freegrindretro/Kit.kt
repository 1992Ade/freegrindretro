package app.freegrindretro

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

// The pieces shared by the screens, with the sizes and colours of the iPhone
// app (App/FGKit.m): title bar, rows with a picture, filter bar, grouped
// lists, range slider.

/** A title bar whose title is centred on the screen when it fits, as UINavigationBar does. */
class NavBar(ctx: Context) : ViewGroup(ctx) {
	val left = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
	val right = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
	val title = ctx.label("", 17f, T.text, true).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER }
	/** Instead of the title: a segmented control, an icon, the quick filters. */
	var middle: View? = null
		set(v) { field?.let { removeView(it) }; field = v; title.visibility = if (v == null) VISIBLE else GONE; if (v != null) addView(v) }

	init {
		setBackgroundColor(T.surface)
		addView(left); addView(right); addView(title)
	}

	override fun onMeasure(widthSpec: Int, heightSpec: Int) {
		val w = MeasureSpec.getSize(widthSpec)
		val h = if (MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED) dp(HEIGHT) else MeasureSpec.getSize(heightSpec)
		val hs = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
		left.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), hs)
		right.measure(MeasureSpec.makeMeasureSpec(maxOf(0, w - left.measuredWidth), MeasureSpec.AT_MOST), hs)
		val room = maxOf(0, w - left.measuredWidth - right.measuredWidth - dp(8))
		(middle ?: title).measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST))
		setMeasuredDimension(w, h)
	}

	override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
		val w = r - l; val h = b - t
		left.layout(0, 0, left.measuredWidth, h)
		right.layout(w - right.measuredWidth, 0, w, h)
		val m = middle ?: title
		// Centred; pushed aside only when a side needs the place.
		val lo = left.measuredWidth + dp(4)
		val hi = w - right.measuredWidth - dp(4) - m.measuredWidth
		val x = ((w - m.measuredWidth) / 2).coerceIn(minOf(lo, hi), maxOf(lo, hi))
		m.layout(x, (h - m.measuredHeight) / 2, x + m.measuredWidth, (h + m.measuredHeight) / 2)
	}

	companion object { const val HEIGHT = 48 }
}

fun Context.backArrow(onClick: () -> Unit) = label("‹", 34f, T.accent).apply {
	gravity = Gravity.CENTER
	includeFontPadding = false
	contentDescription = L("Back")
	setPadding(dp(14), 0, dp(16), dp(5))
	layoutParams = LinearLayout.LayoutParams(WRAP, MATCH)
	setOnClickListener { onClick() }
}

fun Context.barIcon(name: String, color: Int = T.accent, label: String = "", onClick: () -> Unit) = ImageView(this).apply {
	setImageDrawable(icon(name, color))
	scaleType = ImageView.ScaleType.FIT_CENTER
	setPadding(dp(10), dp(13), dp(10), dp(13))
	if (label.isNotEmpty()) contentDescription = label
	setOnClickListener { onClick() }
}

/** Colour of a row, a shade lighter while pressed. */
fun pressable(color: Int): Drawable = StateListDrawable().apply {
	addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(T.surface2))
	addState(intArrayOf(), ColorDrawable(color))
}

/** An icon in the middle of a text, on the height of its capitals (FGIcons text:color:font:). */
class IconSpan(private val d: Drawable, private val scale: Float = 1.1f) : ReplacementSpan() {
	override fun getSize(p: Paint, t: CharSequence, s: Int, e: Int, fm: Paint.FontMetricsInt?) = Math.round(p.textSize * scale)
	override fun draw(c: Canvas, t: CharSequence, s: Int, e: Int, x: Float, top: Int, y: Int, bottom: Int, p: Paint) {
		val side = Math.round(p.textSize * scale)
		val middle = y - p.textSize * 0.36f
		val oy = Math.round(middle - side / 2f)
		d.setBounds(x.toInt(), oy, x.toInt() + side, oy + side)
		d.draw(c)
	}
}

/** Text made of coloured parts and icons. */
class Rich(private val ctx: Context) {
	private val b = SpannableStringBuilder()
	fun icon(name: String, color: Int): Rich {
		val d = (if (name == "dot") android.graphics.drawable.InsetDrawable(rounded(color, 999f), ctx.dp(3)) else ctx.icon(name, color)) ?: return this
		b.append(" "); b.setSpan(IconSpan(d), b.length - 1, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
		return this
	}
	fun text(t: String, color: Int? = null, sp: Float? = null, bold: Boolean = false): Rich {
		val s = b.length
		b.append(t)
		if (color != null) b.setSpan(ForegroundColorSpan(color), s, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
		if (sp != null) b.setSpan(AbsoluteSizeSpan(Math.round(type(sp) * ctx.resources.displayMetrics.scaledDensity)), s, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
		if (bold) b.setSpan(StyleSpan(android.graphics.Typeface.BOLD), s, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
		return this
	}
	fun done(): CharSequence = b
}

/** Row with a square picture (81), title, detail, unread badge and an optional
 *  photo on the right (FGRowCell). The picture has its own tap. */
class RowCell(ctx: Context) : ViewGroup(ctx) {
	val picture = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipRounded(dp(6).toFloat(), T.surface2) }
	val title = ctx.label("", 16f, T.text).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END; typeface = MEDIUM }
	val detail = ctx.label("", 13f, T.muted).justified()
	val badge = ctx.label("", 12f, T.accentText, true).apply { gravity = Gravity.CENTER; background = rounded(T.accent, dp(11).toFloat()); setPadding(dp(6), 0, dp(6), 0); includeFontPadding = false; visibility = GONE }
	val media = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipRounded(dp(8).toFloat(), T.surface2); visibility = GONE }
	val check = ctx.label("", 15f, T.accentText, true).apply { gravity = Gravity.CENTER; visibility = GONE; includeFontPadding = false }
	private val online = View(ctx).apply { background = rounded(T.online, dp(7).toFloat(), dp(2), T.surface) }
	private val plane = ImageView(ctx).apply { background = rounded(T.surface, dp(10).toFloat()); setPadding(dp(3), dp(3), dp(3), dp(3)) }
	private val star = ImageView(ctx).apply { setImageDrawable(ctx.shadowIcon("star-on", T.star)) }
	private val splash = ImageView(ctx).apply { setImageDrawable(ctx.shadowIcon("splash", T.rightNow)) }
	private val line = View(ctx).apply { setBackgroundColor(T.border) }
	var favorite = false
		set(v) { field = v; star.visibility = if (v) VISIBLE else GONE }
	var rightNow = false
		set(v) { field = v; splash.visibility = if (v) VISIBLE else GONE }
	/** Several lines of text (Right Now): the row grows; otherwise 96. */
	var grows = false

	init {
		layoutParams = androidx.recyclerview.widget.RecyclerView.LayoutParams(MATCH, WRAP)
		background = pressable(T.surface)
		for (v in listOf(picture, online, plane, star, splash, title, detail, badge, media, check, line)) addView(v)
		favorite = false; rightNow = false
		showOnline(false, false)
	}

	/** Green dot, or a plane when travelling (grey when offline). */
	fun showOnline(on: Boolean, visiting: Boolean) {
		online.visibility = if (on && !visiting) VISIBLE else GONE
		plane.visibility = if (visiting) VISIBLE else GONE
		if (visiting) plane.setImageDrawable(context.icon("plane", if (on) T.online else T.offline))
	}

	fun showBadge(n: Int) { badge.text = if (n > 0) n.toString() else ""; badge.visibility = if (n > 0) VISIBLE else GONE }

	private fun exact(v: View, w: Int, h: Int) = v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
	private fun shift() = if (check.visibility == VISIBLE) dp(34) else 0

	override fun onMeasure(widthSpec: Int, heightSpec: Int) {
		val w = MeasureSpec.getSize(widthSpec)
		val side = dp(SIDE)
		exact(picture, side, side); exact(online, dp(14), dp(14)); exact(plane, dp(20), dp(20)); exact(star, dp(19), dp(19)); exact(splash, dp(19), dp(19)); exact(check, dp(24), dp(24))
		var room = w - shift() - dp(12) - side - dp(12) - dp(10)
		if (media.visibility == VISIBLE) room -= dp(74)
		badge.measure(MeasureSpec.makeMeasureSpec(dp(80), MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(22), MeasureSpec.EXACTLY))
		val bw = maxOf(dp(22), badge.measuredWidth)
		if (badge.visibility == VISIBLE) { exact(badge, bw, dp(22)); room -= bw + dp(8) }
		title.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
		detail.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
		val texts = title.measuredHeight + dp(2) + detail.measuredHeight + dp(20)
		val h = maxOf(dp(if (media.visibility == VISIBLE) 108 else 96), if (grows) texts else minOf(texts, dp(130)))
		exact(media, dp(64), minOf(h - dp(24), dp(84)))
		exact(line, w - dp(96), 1)
		setMeasuredDimension(w, h)
	}

	override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
		val w = r - l; val h = b - t; val side = dp(SIDE)
		fun put(v: View, x: Int, y: Int) = v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
		val x = dp(12) + shift()
		val top = minOf((h - side) / 2, dp(12))
		put(check, dp(11), (h - dp(24)) / 2)
		put(picture, x, top)
		put(online, x + side - dp(10), top + side - dp(10))
		put(plane, x + side - dp(14), top + side - dp(14))
		put(star, x + dp(2), top + dp(2))
		put(splash, x + side - dp(21), top + dp(2))
		var right = w - dp(10)
		if (media.visibility == VISIBLE) { put(media, right - dp(64), dp(12)); right -= dp(74) }
		if (badge.visibility == VISIBLE) put(badge, right - badge.measuredWidth, (h - dp(22)) / 2)
		val tx = x + side + dp(12)
		val th = title.measuredHeight + dp(2) + detail.measuredHeight
		val y = maxOf(dp(6), (h - th) / 2)
		put(title, tx, y)
		put(detail, tx, y + title.measuredHeight + dp(2))
		put(line, dp(96), h - 1)
	}

	companion object {
		const val SIDE = 81
		val MEDIUM: android.graphics.Typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
	}
}

/** The same icon with a dark halo: readable on a light photo. */
fun Context.shadowIcon(name: String, color: Int): Drawable? {
	val shape = icon(name, color) ?: return null
	val dark = icon(name, 0x99000000.toInt()) ?: return shape
	val d = dp(1)
	return android.graphics.drawable.LayerDrawable(arrayOf(dark, dark.constantState!!.newDrawable().mutate().apply { colorFilter = dark.colorFilter }, shape)).apply {
		setLayerInset(0, 0, 0, d * 2, d * 2); setLayerInset(1, d * 2, d * 2, 0, 0); setLayerInset(2, d, d, d, d)
	}
}

/** One filter of a bar: an icon and / or a title. icon "dot" is the green dot. */
class Chip(val icon: String?, val color: Int, val title: String, val on: Boolean, val label: String = title, val tap: () -> Unit)

fun Context.chipView(c: Chip, height: Int, filled: Boolean): View = LinearLayout(this).apply {
	gravity = Gravity.CENTER
	contentDescription = c.label
	isSelected = c.on
	background = rounded(if (c.on || filled) T.surface2 else 0, dp(height / 2f).toFloat(), dp(1), if (c.on) T.accent else T.border)
	if (c.icon == "dot") addView(View(context).apply { background = rounded(c.color, dp(6).toFloat()) }, LinearLayout.LayoutParams(dp(12), dp(12)))
	else if (c.icon != null) addView(ImageView(context).apply { setImageDrawable(icon(c.icon, c.color)) }, LinearLayout.LayoutParams(dp(21), dp(21)))
	if (c.title.isNotEmpty()) addView(label(c.title, 14f, if (c.on) T.text else T.muted).apply {
		typeface = RowCell.MEDIUM; setSingleLine(); includeFontPadding = false
		if (c.icon != null) setPadding(dp(5), 0, 0, 0)
	})
	setOnClickListener { Popup.anchor = it; c.tap() }
}

/** Horizontal bar of filters, 48 high, that scrolls when they do not all fit (FGChipBar). */
class ChipBar(ctx: Context) : HorizontalScrollView(ctx) {
	private val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), 0, dp(3), 0) }
	init {
		setBackgroundColor(T.background)
		isHorizontalScrollBarEnabled = false
		isFillViewport = true
		addView(row, FrameLayout.LayoutParams(WRAP, dp(48)))
	}
	fun show(chips: List<Chip>) {
		row.removeAllViews()
		for (c in chips) {
			val v = context.chipView(c, 34, false)
			if (c.title.isNotEmpty()) v.setPadding(dp(12), 0, dp(12), 0)
			row.addView(v, LinearLayout.LayoutParams(if (c.title.isEmpty()) dp(44) else WRAP, dp(34)).apply { rightMargin = dp(7) })
		}
	}
}

/** Two or three choices in pills: the one shown is filled with the main colour. */
class Segment(ctx: Context, names: List<String>, private val picked: (Int) -> Unit) : LinearLayout(ctx) {
	private val items = names.mapIndexed { i, n -> ctx.label(n, 14f, T.text).apply {
		typeface = RowCell.MEDIUM; gravity = Gravity.CENTER; setSingleLine(); includeFontPadding = false
		setPadding(dp(14), 0, dp(14), 0)
		setOnClickListener { if (selected != i) { selected = i; picked(i) } }
	} }
	var selected = 0
		set(v) { field = v; paint() }
	init {
		background = rounded(T.surface2, dp(17).toFloat())
		setPadding(dp(2), dp(2), dp(2), dp(2))
		for (t in items) addView(t, LayoutParams(WRAP, dp(30)))
		paint()
	}
	/** The part under [x] (in this view's coordinates), the nearest one outside it. */
	fun pickAt(x: Float) {
		val i = items.indexOfFirst { x < it.right }.let { if (it < 0) items.size - 1 else it }
		if (selected != i) { selected = i; picked(i) }
	}

	private fun paint() {
		for ((i, t) in items.withIndex()) {
			t.background = if (i == selected) rounded(T.accent, dp(15).toFloat()) else null
			t.setTextColor(if (i == selected) T.accentText else T.text)
			t.isSelected = i == selected
		}
	}
}

/** A Segment in a bar, drawn the same but touched over the whole height of the bar and a little
 *  on each side: a quick touch just beside the pill still picks the nearest part. */
fun Context.roomy(seg: Segment): View = object : FrameLayout(this) {
	init {
		setPadding(dp(14), 0, dp(14), 0)
		addView(seg, LayoutParams(WRAP, dp(34), Gravity.CENTER))
	}
	override fun onMeasure(widthSpec: Int, heightSpec: Int) {
		super.onMeasure(widthSpec, heightSpec)
		val h = MeasureSpec.getSize(heightSpec)
		if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED && h > measuredHeight) setMeasuredDimension(measuredWidth, h)
	}
	override fun onInterceptTouchEvent(e: android.view.MotionEvent) = true
	@android.annotation.SuppressLint("ClickableViewAccessibility")
	override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
		if (e.action == android.view.MotionEvent.ACTION_UP) seg.pickAt(e.x - seg.left)
		return true
	}
}

/** A grouped list like the iPhone's settings: headers in small capitals, rows
 *  between thin lines, explanations under the groups. */
class Form(private val ctx: Context, val column: LinearLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }) {
	val scroll = ScrollView(ctx).apply { addView(column); isFillViewport = false }
	private var inGroup = false

	fun clear() { column.removeAllViews(); inGroup = false }

	private fun line(inset: Int) = column.addView(View(ctx).apply { setBackgroundColor(T.border) },
		LinearLayout.LayoutParams(MATCH, 1).apply { leftMargin = 0 }.also { if (inset > 0) it.leftMargin = ctx.dp(inset) })

	fun end() { if (inGroup) { line(0); inGroup = false } }

	fun header(text: String) {
		end()
		column.addView(ctx.label(text.uppercase(Locale.getDefault()), 13f, T.muted).apply { setPadding(ctx.dp(16), ctx.dp(22), ctx.dp(16), ctx.dp(7)) })
	}

	/** A header kept as written (a sentence, a name). */
	fun title(text: String) {
		end()
		column.addView(ctx.label(text, 14f, T.muted).apply { setPadding(ctx.dp(16), ctx.dp(20), ctx.dp(16), ctx.dp(7)) })
	}

	fun footer(text: String) {
		end()
		column.addView(ctx.label(text, 13f, T.muted).justified().apply { setPadding(ctx.dp(16), ctx.dp(7), ctx.dp(16), ctx.dp(4)) })
	}

	fun gap() { end(); column.addView(View(ctx), LinearLayout.LayoutParams(MATCH, ctx.dp(28))) }

	fun view(v: View) {
		if (inGroup) line(16) else { line(0); inGroup = true }
		column.addView(v, LinearLayout.LayoutParams(MATCH, WRAP))
	}

	/** Outside any group: a button, a picture. */
	fun free(v: View, params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(MATCH, WRAP)) { end(); column.addView(v, params) }

	/** big: the detail under the title, on as many lines as needed. */
	fun row(title: CharSequence, detail: CharSequence = "", color: Int = T.text, chevron: Boolean = true, big: Boolean = false,
		accessory: View? = null, icon: Drawable? = null, onClick: (() -> Unit)? = null): LinearLayout {
		val r = LinearLayout(ctx).apply {
			gravity = Gravity.CENTER_VERTICAL
			minimumHeight = ctx.dp(46)
			background = if (onClick != null) pressable(T.surface) else ColorDrawable(T.surface)
			setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(if (chevron && accessory == null) 12 else 16), ctx.dp(8))
			if (onClick != null) setOnClickListener { onClick() }
		}
		if (icon != null) r.addView(ImageView(ctx).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(ctx.dp(22), ctx.dp(22)).apply { rightMargin = ctx.dp(12) })
		val t = ctx.label(title, 16f, color)
		val d = ctx.label(detail, if (big) 13f else 16f, T.muted)
		if (big) {
			val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
			texts.addView(t)
			if (detail.isNotEmpty()) texts.addView(d.apply { setPadding(0, ctx.dp(2), 0, 0) })
			r.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
		} else {
			r.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
			if (detail.isNotEmpty()) r.addView(d.apply {
				setSingleLine(); ellipsize = TextUtils.TruncateAt.END; maxWidth = ctx.resources.displayMetrics.widthPixels / 2
				setPadding(ctx.dp(8), 0, 0, 0)
			})
		}
		if (accessory != null) r.addView(accessory, (accessory.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(WRAP, WRAP)).apply { leftMargin = ctx.dp(8) })
		else if (chevron && onClick != null) r.addView(ctx.label("›", 22f, T.border).apply { setTextColor(T.muted); alpha = 0.6f; includeFontPadding = false; setPadding(ctx.dp(8), 0, ctx.dp(2), ctx.dp(2)) })
		view(r)
		return r
	}

	/** A choice, ticked or not. */
	fun check(title: CharSequence, detail: CharSequence = "", on: Boolean, onClick: () -> Unit) =
		row(title, detail, chevron = false, big = true, accessory = ctx.label(if (on) "✓" else "", 18f, T.accent, true).apply { includeFontPadding = false }, onClick = onClick)

	fun toggle(title: CharSequence, detail: CharSequence = "", on: Boolean, icon: Drawable? = null, changed: (Boolean) -> Unit): Switch {
		val s = ctx.toggle(on, changed)
		row(title, detail, chevron = false, big = true, accessory = s, icon = icon)
		return s
	}
}

/** The switch in the main colour of the app. */
fun Context.toggle(on: Boolean, changed: (Boolean) -> Unit) = Switch(this).apply {
	isChecked = on
	val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
	val track = android.content.res.ColorStateList(states, intArrayOf(T.accent, T.muted))
	val thumb = android.content.res.ColorStateList(states, intArrayOf(if (T.light) 0xFFFFFFFF.toInt() else 0xFFF3F5F8.toInt(), 0xFFE0E0E0.toInt()))
	if (android.os.Build.VERSION.SDK_INT >= 23) { trackTintList = track; thumbTintList = thumb }
	else { trackDrawable = trackDrawable?.mutate()?.apply { setTintList(track) }; thumbDrawable = thumbDrawable?.mutate()?.apply { setTintList(thumb) } }
	setOnCheckedChangeListener { _, v -> changed(v) }
}

/** Two thumbs on one line: from and to. At both ends of the line, no limit. */
class RangeSlider(ctx: Context, private val min: Int, private val max: Int, from: Int, to: Int, private val changed: (Int, Int, Boolean) -> Unit) : View(ctx) {
	var from = from.coerceIn(min, max); private set
	var to = to.coerceIn(min, max); private set
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private var holding = 0   // 1: from, 2: to
	private val r = dp(13).toFloat()

	init { minimumHeight = dp(40); setLayerType(LAYER_TYPE_SOFTWARE, null); isFocusable = true }

	fun set(a: Int, b: Int) { from = a.coerceIn(min, max); to = b.coerceIn(min, max); invalidate() }

	override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), dp(40))
	private fun x(v: Int) = r + dp(2) + (width - 2 * (r + dp(2))) * (v - min) / (max - min).toFloat()

	override fun onDraw(c: Canvas) {
		val y = height / 2f; val t = dp(2).toFloat()
		paint.clearShadowLayer()
		paint.color = T.border
		c.drawRoundRect(RectF(r, y - t, width - r, y + t), t, t, paint)
		paint.color = T.accent
		c.drawRect(x(from), y - t, x(to), y + t, paint)
		for (v in listOf(from, to)) {
			paint.color = 0xFFFFFFFF.toInt()
			paint.setShadowLayer(dp(3).toFloat(), 0f, dp(1).toFloat(), 0x66000000)
			c.drawCircle(x(v), y, r, paint)
			paint.clearShadowLayer()
			paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2).toFloat(); paint.color = T.accent
			c.drawCircle(x(v), y, r - dp(1), paint)
			paint.style = Paint.Style.FILL
		}
	}

	@Suppress("ClickableViewAccessibility")
	override fun onTouchEvent(e: MotionEvent): Boolean {
		val v = (min + (e.x - r - dp(2)) / (width - 2 * (r + dp(2))) * (max - min)).let { Math.round(it) }.coerceIn(min, max)
		when (e.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				parent?.requestDisallowInterceptTouchEvent(true)
				val a = Math.abs(e.x - x(from)); val b = Math.abs(e.x - x(to))
				// On top of each other: the one that can still move that way.
				holding = if (a == b) (if (v < from || from == max) 1 else 2) else if (a < b) 1 else 2
			}
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { parent?.requestDisallowInterceptTouchEvent(false); changed(from, to, true); holding = 0; return true }
		}
		if (holding == 1) from = minOf(v, to) else if (holding == 2) to = maxOf(v, from)
		invalidate()
		changed(from, to, false)
		return true
	}
}

/** The slider with its name, the values chosen and the two ends of the line. */
fun Context.rangeRow(title: String, min: Int, max: Int, from: Int, to: Int, show: (Int) -> String, plain: Boolean = false, clear: Boolean = false, done: (Int?, Int?) -> Unit): View {
	val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; if (plain) setPadding(dp(12), dp(6), dp(12), dp(4)) else { setBackgroundColor(T.surface); setPadding(dp(16), dp(12), dp(16), dp(10)) } }
	val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
	val value = label("", 16f, T.muted)
	val wipe = label(L("Clear"), 13f, T.accent).apply { setPadding(dp(12), dp(6), 0, dp(6)); visibility = View.GONE }
	fun say(a: Int, b: Int) {
		val any = a == min && b == max
		value.text = if (any) L("Any") else "${show(a)} – ${show(b)}"
		value.setTextColor(if (any) T.muted else T.accent)
		if (clear) wipe.visibility = if (any) View.INVISIBLE else View.VISIBLE   // the place is kept: nothing moves
	}
	head.addView(label(title, 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
	head.addView(value)
	if (clear) head.addView(wipe)
	box.addView(head)
	val slider = RangeSlider(this, min, max, from, to) { a, b, end ->
		say(a, b)
		if (end) { if (a == min && b == max) done(null, null) else done(a, b) }
	}
	slider.contentDescription = title
	wipe.setOnClickListener { slider.set(min, max); say(min, max); done(null, null) }
	box.addView(slider, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(2) })
	val ends = LinearLayout(this)
	ends.addView(label(show(min), 12f, T.muted), LinearLayout.LayoutParams(0, WRAP, 1f))
	ends.addView(label(show(max), 12f, T.muted))
	box.addView(ends)
	say(slider.from, slider.to)
	return box
}

/** A list of choices on its own page, with a search when it is long (FGChecklistViewController). */
class ChecklistActivity : Screen() {
	class Ask(val title: String, val options: List<Pair<Any, String>>, val chosen: List<Any>, val limit: Int = 0, val note: String? = null, val done: (List<Any>) -> Unit)

	private var ask: Ask? = null
	private val picked = LinkedHashMap<String, Any>()
	private lateinit var form: Form
	private var query = ""

	override fun onCreate(savedInstanceState: android.os.Bundle?) {
		super.onCreate(savedInstanceState)
		val a = pending
		if (a == null) { finish(); return }   // Android closed the app meanwhile
		ask = a
		for (v in a.chosen) a.options.firstOrNull { it.first.toString() == v.toString() }?.let { picked[it.first.toString()] = it.first }
		barText(bar(a.title), L("Clear")) { picked.clear(); a.done(emptyList()); fill() }
		if (a.options.size > 25) {
			val search = field(L("Search"))
			search.addTextChangedListener(typed { query = it; fill() })
			root.addView(boxed(search).apply { setPadding(dp(12), dp(8), dp(12), dp(8)) })
		}
		form = page()
		fill()
	}

	private fun fill() {
		val a = ask ?: return
		form.clear()
		form.gap()
		for ((v, name) in a.options) {
			val text = L(name)
			if (query.isNotEmpty() && !text.contains(query, true)) continue
			form.check(text, on = picked.containsKey(v.toString())) {
				val k = v.toString()
				if (picked.remove(k) == null) {
					if (a.limit == 1) picked.clear()
					if (a.limit > 1 && picked.size >= a.limit) return@check
					picked[k] = v
				}
				a.done(picked.values.toList())
				fill()
			}
		}
		form.footer(a.note ?: L("Nothing selected = no filter."))
	}

	override fun onDestroy() { super.onDestroy(); if (isFinishing) pending = null }

	companion object {
		private var pending: Ask? = null
		fun open(act: android.app.Activity, ask: Ask) {
			pending = ask
			act.startActivity(android.content.Intent(act, ChecklistActivity::class.java))
		}
	}
}

fun typed(changed: (String) -> Unit) = object : android.text.TextWatcher {
	override fun afterTextChanged(e: android.text.Editable) = changed(e.toString())
	override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
	override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
}

/** The gradient under the texts of a tile. */
fun shade() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0xCC000000.toInt()))

/** Swipe a row to the left to remove it, as on the iPhone: the word on red follows the finger. */
fun swipeAway(rv: androidx.recyclerview.widget.RecyclerView, word: String, color: Int, drag: ((Int, Int) -> Unit)? = null, away: (Int) -> Unit): androidx.recyclerview.widget.ItemTouchHelper {
	val back = Paint().apply { this.color = color }
	val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = rv.dp(14).toFloat(); isFakeBoldText = true; this.color = 0xFFFFFFFF.toInt() }
	val helper = androidx.recyclerview.widget.ItemTouchHelper(object : androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(
		if (drag != null) androidx.recyclerview.widget.ItemTouchHelper.UP or androidx.recyclerview.widget.ItemTouchHelper.DOWN else 0, androidx.recyclerview.widget.ItemTouchHelper.LEFT) {
		override fun isLongPressDragEnabled() = false   // by the handle only
		override fun onMove(r: androidx.recyclerview.widget.RecyclerView, a: androidx.recyclerview.widget.RecyclerView.ViewHolder, b: androidx.recyclerview.widget.RecyclerView.ViewHolder): Boolean {
			val from = a.adapterPosition; val to = b.adapterPosition
			if (drag == null || from < 0 || to < 0) return false
			drag(from, to)
			r.adapter?.notifyItemMoved(from, to)
			return true
		}
		override fun onSwiped(h: androidx.recyclerview.widget.RecyclerView.ViewHolder, dir: Int) { if (h.adapterPosition >= 0) away(h.adapterPosition) }
		override fun onChildDraw(c: Canvas, r: androidx.recyclerview.widget.RecyclerView, h: androidx.recyclerview.widget.RecyclerView.ViewHolder, dX: Float, dY: Float, state: Int, active: Boolean) {
			val v = h.itemView
			if (dX < 0) {
				c.drawRect(v.right + dX, v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat(), back)
				c.save()
				c.clipRect(v.right + dX, v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat())
				c.drawText(word, v.right - r.dp(16) - text.measureText(word), v.top + v.height / 2f + text.textSize / 3, text)
				c.restore()
			}
			super.onChildDraw(c, r, h, dX, dY, state, active)
		}
	})
	helper.attachToRecyclerView(rv)
	return helper
}
