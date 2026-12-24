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

fun Context.label(text: CharSequence = "", size: Float = 15f, color: Int = T.text, bold: Boolean = false) = TextView(this).apply {
	this.text = text
	setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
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
	setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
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

/** The dialogs in the app's palette: card colour, buttons in the main colour, long texts justified. */
class AppDialog(private val ctx: Context) : AlertDialog.Builder(ctx, if (T.light) R.style.FGDialogLight else R.style.FGDialog) {
	override fun show(): AlertDialog = super.show().apply {
		window?.setBackgroundDrawable(android.graphics.drawable.InsetDrawable(rounded(T.surface, ctx.dp(18).toFloat()), ctx.dp(20)))
		for (which in listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) getButton(which)?.setTextColor(T.accent)
		findViewById<TextView>(android.R.id.message)?.let { it.setTextColor(T.muted); it.justified() }
	}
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
