package app.freegrindretro

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** App lock: the phone's own fingerprint, PIN, pattern or password screen when the app
 *  comes back from the background (FGAppLock on iOS). Android's confirm-credential
 *  screen works from Android 5.0 and offers the fingerprint where the phone has one. */
object AppLock {
	private const val KEY = "fg.lock"
	private var started = 0
	private var leftAt = 0L
	private var unlocked = false

	fun enabled() = Prefs.p.getBoolean(KEY, false)

	/** false when the phone has no screen lock to ask for. */
	fun canLock(ctx: Context) = (ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardSecure

	fun setEnabled(on: Boolean) {
		Prefs.p.edit().putBoolean(KEY, on).apply()
		unlocked = on   // turning it on is not a reason to ask at once
	}

	fun watch(app: Application) {
		app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
			override fun onActivityStarted(a: Activity) {
				started++
				if (started == 1 && enabled() && a !is LockActivity && (!unlocked || System.currentTimeMillis() - leftAt > 5_000)) {
					unlocked = false
					a.startActivity(Intent(a, LockActivity::class.java))
				}
			}
			override fun onActivityStopped(a: Activity) {
				started--
				if (started == 0) leftAt = System.currentTimeMillis()
			}
			override fun onActivityCreated(a: Activity, b: Bundle?) {}
			override fun onActivityResumed(a: Activity) {}
			override fun onActivityPaused(a: Activity) {}
			override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
			override fun onActivityDestroyed(a: Activity) {}
		})
	}

	fun unlocked() { unlocked = true }
}

/** Asks for the phone's lock; closes the app when it is not given. */
class LockActivity : Activity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
		@Suppress("DEPRECATION")
		val ask = km.createConfirmDeviceCredentialIntent("Free Grind Retro", L("Unlock to open the app"))
		if (ask == null) { AppLock.unlocked(); finish(); return }   // no screen lock on the phone any more
		@Suppress("DEPRECATION") startActivityForResult(ask, 1)
	}

	@Deprecated("Still the simplest way back from the lock screen")
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		@Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
		if (resultCode == RESULT_OK) { AppLock.unlocked(); finish() } else finishAffinity()
	}

	@Deprecated("Back leaves the app while it is locked")
	override fun onBackPressed() { finishAffinity() }
}
