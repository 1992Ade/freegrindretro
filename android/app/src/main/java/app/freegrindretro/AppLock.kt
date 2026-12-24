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
				if (started == 1) present(true)
				if (started == 1 && enabled() && a !is LockActivity && (!unlocked || System.currentTimeMillis() - leftAt > 5_000)) {
					unlocked = false
					a.startActivity(Intent(a, LockActivity::class.java))
				}
			}
			override fun onActivityStopped(a: Activity) {
				started--
				if (started == 0) { leftAt = System.currentTimeMillis(); present(false) }
			}
			override fun onActivityCreated(a: Activity, b: Bundle?) {}
			override fun onActivityResumed(a: Activity) {}
			override fun onActivityPaused(a: Activity) {}
			override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
			override fun onActivityDestroyed(a: Activity) {}
		})
	}

	fun unlocked() { unlocked = true }

	/** The whole app on screen or not, whichever the screen: live messages keep coming in a
	 *  conversation too; in the background only when real-time notifications were asked for. */
	private fun present(on: Boolean) {
		Notify.foreground = on
		if (App.hasSession && (on || !RealtimeService.isEnabled())) Net.bg { try { Core.setActive(on) } catch (e: Throwable) {} }
	}
}

/** Asks for the phone's lock; closes the app when it is not given. Whatever goes wrong with
 *  the biometric sheet, the phone's own lock screen is asked instead: the app must always
 *  be able to open again. */
class LockActivity : Activity() {
	private var asked = false

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		window.decorView.setBackgroundColor(T.background)
		window.statusBarColor = T.background
		// Android 10 and later: the system's biometric sheet, which takes the face too where the
		// phone offers it to apps, with the PIN, pattern or password as the way round.
		if (android.os.Build.VERSION.SDK_INT >= 29) try { biometric(); return } catch (e: Throwable) { Journal.record("lock", mapOf("error" to e.toString())) }
		credential()
	}

	/** The phone's own PIN, pattern or password screen (fingerprint included where it has one). */
	private fun credential() {
		if (asked) return
		asked = true
		try {
			val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
			@Suppress("DEPRECATION")
			val ask = km.createConfirmDeviceCredentialIntent("Free Grind Retro", L("Unlock to open the app"))
			if (ask == null) { open(); return }   // no screen lock on the phone any more
			@Suppress("DEPRECATION") startActivityForResult(ask, 1)
		} catch (e: Throwable) {
			// This phone cannot ask at all: the lock is turned off rather than closing the app for good.
			Journal.record("lock", mapOf("error" to e.toString()))
			AppLock.setEnabled(false)
			open()
		}
	}

	private fun open() { AppLock.unlocked(); finish() }

	@android.annotation.TargetApi(29)
	private fun biometric() {
		val b = android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle("Free Grind Retro").setSubtitle(L("Unlock to open the app"))
		if (android.os.Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(
			android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
		else @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
		b.build().authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
			override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) = open()
			override fun onAuthenticationError(code: Int, msg: CharSequence) {
				// Refused by the person (10: cancelled, 13: negative button) or by the system (5): out. Anything else: the other way.
				if (code == 10 || code == 13 || code == 5) finishAffinity() else credential()
			}
		})
	}

	@Deprecated("Still the simplest way back from the lock screen")
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		@Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
		if (resultCode == RESULT_OK) open() else finishAffinity()
	}

	@Deprecated("Back leaves the app while it is locked")
	override fun onBackPressed() { finishAffinity() }
}
