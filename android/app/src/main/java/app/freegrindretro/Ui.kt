package app.freegrindretro

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density + 0.5f).toInt()
fun View.dp(v: Number): Int = context.dp(v)

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
	setColor(color)
	cornerRadius = radius
	if (stroke > 0) setStroke(stroke, strokeColor)
}

/** The iPhone's sizes look large next to Android's own screens: brought to the
 *  usual ones (titles of rows 14-15, texts 13-14); the small ones stay readable. */
fun type(size: Float) = when { size >= 16f -> size * 0.92f; size >= 14f -> size - 0.8f; size > 12f -> size - 0.5f; else -> size }

/** Android measures a one-line text to the pixel, then cuts what the last letter draws past it:
 *  a little room at its right, whenever the text chooses its own width. */
open class Label(ctx: Context) : TextView(ctx) {
	private val spare = dp(2)
	init { paintFlags = paintFlags or android.graphics.Paint.SUBPIXEL_TEXT_FLAG }
	override fun onMeasure(w: Int, h: Int) {
		super.onMeasure(w, h)
		val mode = MeasureSpec.getMode(w)
		if (mode == MeasureSpec.EXACTLY || measuredWidth == 0 || text.isNullOrEmpty()) return
		val most = if (mode == MeasureSpec.AT_MOST) MeasureSpec.getSize(w) else Int.MAX_VALUE
		setMeasuredDimension(minOf(most, measuredWidth + spare), measuredHeight)
	}
}

fun Context.label(text: CharSequence = "", size: Float = 15f, color: Int = T.text, bold: Boolean = false): TextView = Label(this).apply {
	this.text = text
	setTextSize(TypedValue.COMPLEX_UNIT_SP, type(size))
	setTextColor(color)
	if (bold) typeface = Typeface.DEFAULT_BOLD
}

/** Rounded button: accent (primary) or surface with a border. */
fun Context.button(text: String, primary: Boolean = true, onClick: () -> Unit) = label(text, 16f, if (primary) T.accentFillText else T.text, true).apply {
	gravity = Gravity.CENTER
	background = rounded(if (primary) T.accentFill else T.surface2, dp(12).toFloat(), if (primary) 0 else dp(1), T.border)
	setPadding(dp(16), dp(12), dp(16), dp(12))
	setOnClickListener { onClick() }
}

/** Long texts (more than one line): straight on both sides, everywhere in the app. Android 8 and later. */
fun <V : TextView> V.justified(): V {
	if (Build.VERSION.SDK_INT >= 26) @Suppress("WrongConstant") { justificationMode = 1 /* INTER_WORD */ }
	return this
}

/** Where text is typed: a darker rounded box, so that it shows. */
fun Context.field(hint: String = "", text: String = "", lines: Int = 1) = EditText(this).apply {
	this.hint = hint
	setText(text)
	setTextSize(TypedValue.COMPLEX_UNIT_SP, type(16f))
	setTextColor(T.text)
	setHintTextColor(T.muted)
	background = rounded(T.field, dp(12).toFloat(), dp(1), T.border)
	setPadding(dp(14), dp(12), dp(14), dp(12))
	if (lines > 1) { setSingleLine(false); minLines = lines; gravity = Gravity.TOP or Gravity.START } else setSingleLine()
	setSelection(this.text.length)
}

/** Fields inside a dialog, with room around them. */
fun Context.boxed(vararg views: View) = LinearLayout(this).apply {
	orientation = LinearLayout.VERTICAL
	setPadding(dp(20), dp(10), dp(20), dp(4))
	for ((i, v) in views.withIndex()) addView(v, LinearLayout.LayoutParams(MATCH, WRAP).apply { if (i > 0) topMargin = dp(10) })
}

/** A title, an explanation, and OK (FGUtil alert on the iPhone). */
fun Context.alert(title: String, message: String? = null) {
	if (this is Activity && (isFinishing || isDestroyed)) return
	dialog().setTitle(title).setMessage(message).setPositiveButton(L("OK"), null).show()
}

/** The iPhone app's icons (Resources/ic-*), coloured. */
fun Context.icon(name: String, color: Int): Drawable? {
	val id = resources.getIdentifier("ic_" + name.replace('-', '_'), "drawable", packageName)
	if (id == 0) return null
	return getDrawable(id)?.mutate()?.apply { colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) }
}

fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

fun Context.dialog(): AlertDialog.Builder = AppDialog(this)

/** The dialogs in the app's palette, no larger than what they say: card colour,
 *  buttons in the main colour, long texts justified. */
class AppDialog(private val ctx: Context) : AlertDialog.Builder(ctx, if (T.light) R.style.FGDialogLight else R.style.FGDialog) {
	/** The choices as the app writes them; the one in use is ticked. */
	private inner class Rows(private val items: List<CharSequence>, private val on: Int) : android.widget.BaseAdapter() {
		override fun getCount() = items.size
		override fun getItem(i: Int): Any = items[i]
		override fun getItemId(i: Int) = i.toLong()
		override fun getView(i: Int, old: View?, parent: ViewGroup): View = LinearLayout(ctx).apply {
			gravity = Gravity.CENTER_VERTICAL
			minimumHeight = ctx.dp(42)
			setPadding(ctx.dp(20), ctx.dp(7), ctx.dp(16), ctx.dp(7))
			addView(ctx.label(items[i], 15f, if (i == on) T.accent else T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
			if (i == on) addView(ctx.label("✓", 16f, T.accent, true).apply { includeFontPadding = false; setPadding(ctx.dp(8), 0, 0, 0) })
		}
	}

	override fun setTitle(title: CharSequence?): AlertDialog.Builder =
		if (title.isNullOrEmpty()) this else setCustomTitle(ctx.label(title, 17f, T.text, true).apply { setPadding(ctx.dp(20), ctx.dp(16), ctx.dp(20), ctx.dp(8)) })
	override fun setItems(items: Array<out CharSequence>, run: android.content.DialogInterface.OnClickListener?): AlertDialog.Builder = setAdapter(Rows(items.toList(), -1), run)
	override fun setSingleChoiceItems(items: Array<out CharSequence>, on: Int, run: android.content.DialogInterface.OnClickListener?): AlertDialog.Builder = setAdapter(Rows(items.toList(), on), run)

	override fun show(): AlertDialog {
		// An answer that comes after the screen was closed: nothing to show it on, and Android would stop the app.
		val act = ctx as? Activity
		return if (act != null && (act.isFinishing || act.isDestroyed)) create() else dressed()
	}

	private fun dressed(): AlertDialog = super.show().apply {
		window?.setBackgroundDrawable(android.graphics.drawable.InsetDrawable(rounded(T.surface, ctx.dp(16).toFloat()), ctx.dp(16)))
		window?.setLayout(minOf(ctx.dp(344), ctx.resources.displayMetrics.widthPixels - ctx.dp(8)), WRAP)
		listView?.apply { divider = null; setPadding(0, ctx.dp(6), 0, ctx.dp(6)); clipToPadding = false }
		for (which in listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) getButton(which)?.apply {
			setTextColor(T.accent); isAllCaps = false; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
		}
		findViewById<TextView>(android.R.id.message)?.let { it.setTextColor(T.muted); it.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); it.justified() }
	}
}

/** A small card under the button that opens it, as large as what it holds: the quick
 *  filters. What was chosen is applied when it closes (a tap beside it, or Back). */
object Popup {
	/** The last filter touched (see chipView). */
	var anchor: View? = null

	fun show(act: Activity, content: View, width: Int, closed: () -> Unit) {
		val from = anchor
		anchor = null
		val card = LinearLayout(act).apply {
			orientation = LinearLayout.VERTICAL
			background = rounded(T.surface2, act.dp(14).toFloat(), act.dp(1), T.border)
			setPadding(act.dp(4), act.dp(6), act.dp(4), act.dp(6))
			addView(content, LinearLayout.LayoutParams(MATCH, WRAP))
		}
		val w = minOf(act.dp(width), act.resources.displayMetrics.widthPixels - act.dp(16))
		val p = android.widget.PopupWindow(card, w, WRAP, true)
		p.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))   // else a tap beside does not close it on Android 5
		p.isOutsideTouchable = true
		p.elevation = act.dp(12).toFloat()
		p.setOnDismissListener { closed() }
		val at = IntArray(2)
		from?.getLocationInWindow(at)
		val middle = at[0] + (from?.width ?: act.resources.displayMetrics.widthPixels) / 2
		val x = (middle - w / 2).coerceIn(act.dp(8), maxOf(act.dp(8), act.resources.displayMetrics.widthPixels - w - act.dp(8)))
		p.showAtLocation(act.window.decorView, Gravity.TOP or Gravity.START, x, if (from == null) act.dp(90) else at[1] + from.height + act.dp(6))
	}

	/** Several choices to tick; "Clear" when there are some. */
	fun choices(act: Activity, title: String, options: List<Pair<Any, String>>, chosen: List<Any>, done: (List<Any>) -> Unit) {
		val before = chosen.map { it.toString() }.toSet()
		val picked = LinkedHashSet(before)
		val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		val head = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(act.dp(12), act.dp(4), act.dp(6), act.dp(2)) }
		head.addView(act.label(title, 13f, T.muted), LinearLayout.LayoutParams(0, WRAP, 1f))
		val clear = act.label(L("Clear"), 13f, T.accent).apply { setPadding(act.dp(8), act.dp(5), act.dp(8), act.dp(5)) }
		head.addView(clear)
		box.addView(head)
		val ticks = ArrayList<Pair<String, TextView>>()
		fun paint() { for ((k, t) in ticks) t.text = if (k in picked) "✓" else ""; clear.visibility = if (picked.isEmpty()) View.INVISIBLE else View.VISIBLE }
		for ((v, name) in options) {
			val k = v.toString()
			val tick = act.label("", 15f, T.accent, true).apply { includeFontPadding = false }
			ticks.add(k to tick)
			box.addView(LinearLayout(act).apply {
				gravity = Gravity.CENTER_VERTICAL
				background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(T.border), null, rounded(-1, act.dp(8).toFloat()))
				setPadding(act.dp(12), 0, act.dp(12), 0)
				addView(act.label(L(name), 15f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
				addView(tick)
				setOnClickListener { if (!picked.remove(k)) picked.add(k); paint() }
			}, LinearLayout.LayoutParams(MATCH, act.dp(36)))
		}
		clear.setOnClickListener { picked.clear(); paint() }
		paint()
		show(act, box, 210) { if (picked != before) done(options.filter { it.first.toString() in picked }.map { it.first }) }
	}
}

/** A page in the phone's browser. */
fun Context.browse(address: String) {
	try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(address)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
	catch (e: Exception) { toast(L("No browser on this phone.")) }
}

fun Context.confirm(title: String, button: String, message: String? = null, action: () -> Unit) {
	dialog().setTitle(title).setMessage(message).setNegativeButton(L("Cancel"), null).setPositiveButton(button) { _, _ -> action() }.show()
}

fun View.clipRounded(radius: Float, color: Int) {
	background = rounded(color, radius)
	outlineProvider = ViewOutlineProvider.BACKGROUND
	clipToOutline = true
}

/** A square view: height follows width (grid tiles, photos). */
class Square(ctx: Context) : FrameLayout(ctx) {
	override fun onMeasure(widthSpec: Int, heightSpec: Int) = super.onMeasure(widthSpec, widthSpec)
}

/** Base of every screen: palette, status bar, a column to fill. */
open class Screen : Activity() {
	lateinit var root: LinearLayout
	/** The bar made by bar(): its title is centred, as on the iPhone. */
	var nav: NavBar? = null

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		window.statusBarColor = if (Build.VERSION.SDK_INT < 23 && T.light) 0xFF14161B.toInt() else T.surface
		window.navigationBarColor = if (Build.VERSION.SDK_INT < 26 && T.light) 0xFF14161B.toInt() else T.surface
		if (Build.VERSION.SDK_INT >= 23) {
			var flags = if (T.light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0
			if (T.light && Build.VERSION.SDK_INT >= 26) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
			@Suppress("DEPRECATION") window.decorView.systemUiVisibility = flags
		}
		window.decorView.setBackgroundColor(T.background)
		root = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setBackgroundColor(T.background)
		}
		setContentView(root)
	}

	private val look = App.look
	override fun onResume() {
		super.onResume()
		if (look != App.look) recreate()   // theme or language changed on another screen
	}

	/** Top bar: back arrow, title in the middle; what is returned is its right side, for buttons. */
	fun bar(title: String, back: Boolean = true): LinearLayout {
		val bar = NavBar(this)
		nav = bar
		if (back) bar.left.addView(backArrow { onBackPressed() })
		bar.title.text = title
		root.addView(bar, LinearLayout.LayoutParams(MATCH, dp(NavBar.HEIGHT)))
		root.addView(View(this).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1))
		return bar.right
	}

	fun barButton(bar: LinearLayout, iconName: String, color: Int = T.accent, label: String = "", onClick: () -> Unit): ImageView {
		val b = barIcon(iconName, color, label, onClick)
		bar.addView(b, LinearLayout.LayoutParams(dp(42), dp(NavBar.HEIGHT)))
		return b
	}

	/** A text button of the bar ("Save", "Reset"…). */
	fun barText(bar: LinearLayout, text: String, bold: Boolean = false, onClick: () -> Unit): TextView {
		val b = label(text, 16f, T.accent, bold).apply {
			gravity = Gravity.CENTER
			setSingleLine()
			setPadding(dp(10), 0, dp(10), 0)
			setOnClickListener { onClick() }
		}
		bar.addView(b, LinearLayout.LayoutParams(WRAP, dp(NavBar.HEIGHT)))
		return b
	}

	/** The page under the bar: a scrolled column of rows. */
	fun page(): Form {
		val form = Form(this)
		root.addView(form.scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
		return form
	}
}
