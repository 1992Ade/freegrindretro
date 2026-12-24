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
	/** true when the tab used Back itself (a submenu closed). */
	open fun back() = false
}

class SoonTab(act: MainActivity) : Tab(act) {
	override val view: View = act.label(L("Coming in a next test version."), 16f, T.muted).apply {
		gravity = Gravity.CENTER
	}
}

class MainActivity : Screen() {
	private lateinit var content: FrameLayout
	private var navBar: LinearLayout? = null
	private var navBorder: View? = null
	private val tabs = arrayOfNulls<Tab>(5)
	private val cells = ArrayList<LinearLayout>()
	private var current = -1
	private val names = listOf("Explorer", "Right Now", "Interest", "Chats", "Me")
	private val icons = listOf("tab-grid", "tab-splash", "tab-fire", "tab-chat", "tab-user")

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		if (!App.hasSession) {
			startActivity(Intent(this, SignInActivity::class.java))
			finish()
			return
		}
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
			cell.addView(ImageView(this), LinearLayout.LayoutParams(dp(25), dp(25)))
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
		if (!listening) { listening = true; Notify.listen(this) }
		Notify.onUnread { n -> (cells.getOrNull(3)?.getChildAt(1) as? TextView)?.text = if (n > 0) "${L(names[3])} ($n)" else L(names[3]) }
		Notify.countUnread()
		// Real-time notifications: start the ForegroundService if the user opted in.
		if (RealtimeService.isEnabled()) RealtimeService.start(this)
		Fcm.refresh(this)   // re-register the push token if FCM is the chosen method
		show(Prefs.p.getInt("fg.tab", 0).coerceIn(0, 4))
		Crash.pending(this)?.let { showCrashReport(it) }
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
		android.app.AlertDialog.Builder(this)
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
			tabs[i]?.again()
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
			4 -> MeTab(this)
			else -> SoonTab(this)
		}.also { tabs[i] = it }
		content.addView(tab.view, FrameLayout.LayoutParams(MATCH, MATCH))
		for ((n, cell) in cells.withIndex()) {
			val color = if (n == i) T.accent else T.muted
			(cell.getChildAt(0) as ImageView).setImageDrawable(icon(icons[n], color))
			(cell.getChildAt(1) as TextView).setTextColor(color)
		}
		tab.shown()
	}

	override fun onResume() {
		super.onResume()
		shared = this
		if (!App.hasSession) return
		Net.bg { try { Core.setActive(true) } catch (e: Throwable) {} }
		Phrases.syncIfDue()   // phrases added or removed on another device
		Notify.foreground = true
		if (current >= 0) tabs[current]?.shown()
		Notify.countUnread()
	}

	fun reloadGrid() { (tabs[0] as? ExplorerTab)?.reload() }

	/** Hide the bottom tab bar during a selection, so a tab's action bar sits flush at the very bottom (like iOS). */
	fun showBottomBar(show: Boolean) {
		navBar?.visibility = if (show) View.VISIBLE else View.GONE
		navBorder?.visibility = if (show) View.VISIBLE else View.GONE
	}

	companion object {
		private var listening = false
		@Volatile private var shared: MainActivity? = null
		/** Switch to a tab from elsewhere (the Terminal's /screen command). */
		fun go(tab: Int) = shared?.let { m -> m.runOnUiThread { m.show(tab.coerceIn(0, 4)) } }
		/** Reload the grid from elsewhere (after the Terminal changes filters or location). */
		fun reloadGridNow() = shared?.let { m -> m.runOnUiThread { m.reloadGrid() } }
	}

	override fun onPause() {
		super.onPause()
		// Keep the Grindr WebSocket connected in background when the user asked
		// for real-time notifications; otherwise let Core sleep to save battery.
		if (App.hasSession && !RealtimeService.isEnabled()) Net.bg { try { Core.setActive(false) } catch (e: Throwable) {} }
		Notify.foreground = false
	}

	override fun onDestroy() {
		super.onDestroy()
		if (shared === this) shared = null
	}

	@Deprecated("Activity result")
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if ((requestCode == 21 || requestCode == 22) && resultCode == RESULT_OK) {
			Sounds.picked(if (requestCode == 21) "sent" else "received", data)
			(tabs[4] as? MeTab)?.refresh()
		}
	}

	override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
		if (requestCode == 7) (tabs[0] as? ExplorerTab)?.reload()
	}

	@Deprecated("Still the one called before Android 13")
	override fun onBackPressed() {
		if (current >= 0 && tabs[current]?.back() == true) return
		@Suppress("DEPRECATION") super.onBackPressed()
	}
}
