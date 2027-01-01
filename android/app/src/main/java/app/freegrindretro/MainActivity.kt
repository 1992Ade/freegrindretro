package app.freegrindretro

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** A tab of the main screen. */
abstract class Tab(val act: MainActivity) {
	abstract val view: View
	open fun shown() {}
	open fun again() {}
	/** The screen is gone: what the tab listened to is let go, or it would go on working unseen. */
	open fun closed() {}
	/** true when the tab used Back itself (a submenu closed). */
	open fun back() = false
}

/** What the manifest opens: ".MainActivity" is the name of the launcher icon (see AppIcons). */
class HomeActivity : MainActivity()

open class MainActivity : Screen() {
	private lateinit var content: FrameLayout
	private var navBar: LinearLayout? = null
	private var navBorder: View? = null
	private val tabs = arrayOfNulls<Tab>(5)
	private val cells = ArrayList<LinearLayout>()
	private var current = -1
	private val unread: (Int) -> Unit = { n -> badge(3, n) }
	private val names = listOf("Explorer", "Right Now", "Interest", "Chats", "Me")
	private val icons = listOf("tab-grid", "tab-splash", "tab-fire", "tab-chat", "tab-user")

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		if (!App.hasSession) {
			startActivity(Intent(this, SignInActivity::class.java))
			finish()
			return
		}
		Updates.opened(this, intent)   // the notification of a new version
		content = FrameLayout(this)
		root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
		navBorder = View(this).apply { setBackgroundColor(T.border) }
		root.addView(navBorder, LinearLayout.LayoutParams(MATCH, 1))
		val bar = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			setBackgroundColor(T.surface)
		}
		navBar = bar
		for (i in names.indices) {
			val cell = LinearLayout(this).apply {
				orientation = LinearLayout.VERTICAL
				gravity = Gravity.CENTER
				setPadding(0, dp(6), 0, dp(5))
				setOnClickListener { show(i) }
			}
			val picture = FrameLayout(this)
			picture.addView(ImageView(this), FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
			// The number of unread messages, as on the iPhone's tabs.
			picture.addView(label("", 11f, 0xFFFFFFFF.toInt(), true).apply {
				gravity = Gravity.CENTER; includeFontPadding = false; minWidth = dp(17); setPadding(dp(4), 0, dp(4), 0)
				background = rounded(0xFFFF3B30.toInt(), dp(9).toFloat()); visibility = View.GONE
			}, FrameLayout.LayoutParams(WRAP, dp(17), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { leftMargin = dp(20) })
			cell.addView(picture, LinearLayout.LayoutParams(dp(64), dp(27)))
			cell.addView(label(L(names[i]), 11f, T.muted).apply { gravity = Gravity.CENTER; setSingleLine() })
			bar.addView(cell, LinearLayout.LayoutParams(0, WRAP, 1f))
			cells.add(cell)
		}
		root.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
		Events.start()
		// Notifications: asked once on Android 13+, live while open, checked about every 15 minutes when closed.
		if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
			requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 8)
		Notify.setUp(this)
		Notify.listen(this)
		Notify.onUnread(unread)
		Notify.countUnread()
		// Real-time notifications: start the ForegroundService if the user opted in.
		if (RealtimeService.isEnabled()) RealtimeService.start(this)
		Fcm.refresh(this)   // re-register the push token if FCM is the chosen method
		show(Prefs.p.getInt("fg.tab", 0).coerceIn(0, 4))
		Crash.pending(this)?.let { showCrashReport(it) }
	}

	private fun badge(tab: Int, n: Int) {
		val b = (cells.getOrNull(tab)?.getChildAt(0) as? FrameLayout)?.getChildAt(1) as? TextView ?: return
		b.text = "$n"
		b.visibility = if (n > 0) View.VISIBLE else View.GONE
	}

	// Shows the last saved crash so it can be copied or shared for a diagnosis.
	private fun showCrashReport(trace: String) {
		val scroll = android.widget.ScrollView(this)
		val text = android.widget.TextView(this).apply {
			setText(trace); setTextIsSelectable(true)
			typeface = android.graphics.Typeface.MONOSPACE; textSize = 11f
			setTextColor(T.text); setPadding(dp(16), dp(12), dp(16), dp(12))
		}
		scroll.addView(text)
		dialog()
			.setTitle(L("The app closed unexpectedly"))
			.setView(scroll)
			.setPositiveButton(L("Copy")) { _, _ ->
				(getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
					.setPrimaryClip(android.content.ClipData.newPlainText("crash", trace))
				toast(L("Copied")); Crash.clear(this)
			}
			.setNeutralButton(L("Share")) { _, _ ->
				startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
					.putExtra(Intent.EXTRA_TEXT, trace), L("Share")))
				Crash.clear(this)
			}
			.setNegativeButton(L("Dismiss")) { _, _ -> Crash.clear(this) }
			.show()
	}

	fun show(i: Int) {
		if (i == current) {
			// The Explorer stays where it is: the arrow at its top goes back up.
			if (i != 0) tabs[i]?.again()
			return
		}
		current = i
		Prefs.p.edit().putInt("fg.tab", i).apply()
		showBottomBar(true)   // a selection in the tab we're leaving must not keep the nav hidden
		content.removeAllViews()
		val tab = tabs[i] ?: when (i) {
			0 -> ExplorerTab(this)
			3 -> MessagesTab(this)
			1 -> RightNowTab(this)
			2 -> InterestTab(this)
			else -> MeTab(this)
		}.also { tabs[i] = it }
		content.addView(tab.view, FrameLayout.LayoutParams(MATCH, MATCH))
		for ((n, cell) in cells.withIndex()) {
			val color = if (n == i) T.accent else T.muted
			((cell.getChildAt(0) as FrameLayout).getChildAt(0) as ImageView).setImageDrawable(icon(icons[n], color))
			(cell.getChildAt(1) as TextView).setTextColor(color)
		}
		tab.shown()
	}

	override fun onResume() {
		super.onResume()
		shared = this
		if (!App.hasSession) return
		Net.bg { try { Core.setActive(true) } catch (e: Throwable) {} }   // just signed in: nothing said so before
		Phrases.syncIfDue()   // phrases added or removed on another device
		Outbox.resume()   // messages that waited for the network
		Net.bg { Updates.auto(this) }   // a new version on GitHub: at most once a day
		if (current >= 0) tabs[current]?.shown()
		Notify.countUnread()
	}

	fun reloadGrid() { (tabs[0] as? ExplorerTab)?.reload() }

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		Updates.opened(this, intent)
	}

	override fun onPause() {
		super.onPause()
		(tabs[0] as? ExplorerTab)?.save()   // found again where it was, even if Android closes the app meanwhile
	}

	/** Hide the bottom tab bar during a selection, so a tab's action bar sits flush at the very bottom (like iOS). */
	fun showBottomBar(show: Boolean) {
		navBar?.visibility = if (show) View.VISIBLE else View.GONE
		navBorder?.visibility = if (show) View.VISIBLE else View.GONE
	}

	companion object {
		@Volatile private var shared: MainActivity? = null
		/** Switch to a tab from elsewhere (the Terminal's /screen command). */
		fun go(tab: Int) = shared?.let { m -> m.runOnUiThread { m.show(tab.coerceIn(0, 4)) } }
		/** Reload the grid from elsewhere (after the Terminal changes filters or location). */
		fun reloadGridNow() = shared?.let { m -> m.runOnUiThread { m.reloadGrid() } }
	}

	override fun onDestroy() {
		super.onDestroy()
		Notify.offUnread(unread)
		for (t in tabs) t?.closed()
		if (shared === this) shared = null
	}

	override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
		if (requestCode == 7) (tabs[0] as? ExplorerTab)?.reload()
	}

	@Deprecated("Still the one called before Android 13")
	override fun onBackPressed() {
		if (current >= 0 && tabs[current]?.back() == true) return
		// Back leads to the Explorer, and never out of the app: only Home leaves it.
		if (current != 0) show(0)
	}
}
