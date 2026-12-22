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

/** The iPhone app's icons (Resources/ic-*), coloured. */
fun Context.icon(name: String, color: Int): Drawable? {
	val id = resources.getIdentifier("ic_" + name.replace('-', '_'), "drawable", packageName)
	if (id == 0) return null
	return getDrawable(id)?.mutate()?.apply { colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) }
}

fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

fun Context.dialog(): AlertDialog.Builder =
	AlertDialog.Builder(this, if (T.light) android.R.style.Theme_Material_Light_Dialog_Alert else android.R.style.Theme_Material_Dialog_Alert)

fun Context.confirm(title: String, button: String, action: () -> Unit) {
	dialog().setTitle(title).setNegativeButton(L("Cancel"), null).setPositiveButton(button) { _, _ -> action() }.show()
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

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		window.statusBarColor = T.surface
		window.navigationBarColor = T.surface
		if (Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = if (T.light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0
		window.decorView.setBackgroundColor(T.background)
		root = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setBackgroundColor(T.background)
		}
		setContentView(root)
	}

	/** Top bar: back arrow, title, room for buttons on the right. */
	fun bar(title: String, back: Boolean = true): LinearLayout {
		val bar = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(4), 0, dp(8), 0)
		}
		if (back) bar.addView(label("‹", 32f, T.accent).apply {
			setPadding(dp(12), 0, dp(14), dp(4))
			setOnClickListener { finish() }
		})
		bar.addView(label(title, 18f, T.text, true).apply {
			setSingleLine()
			ellipsize = TextUtils.TruncateAt.END
			setPadding(if (back) 0 else dp(12), 0, 0, 0)
		}, LinearLayout.LayoutParams(0, WRAP, 1f))
		root.addView(bar, LinearLayout.LayoutParams(MATCH, dp(52)))
		return bar
	}

	fun barButton(bar: LinearLayout, iconName: String, color: Int = T.text, onClick: () -> Unit): ImageView {
		val b = ImageView(this).apply {
			setImageDrawable(icon(iconName, color))
			scaleType = ImageView.ScaleType.CENTER_INSIDE
			setPadding(dp(8), dp(8), dp(8), dp(8))
			setOnClickListener { onClick() }
		}
		bar.addView(b, LinearLayout.LayoutParams(dp(44), dp(44)))
		return b
	}
}
