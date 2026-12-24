package app.freegrindretro

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives the companion's signals. A push is just a "wake up and check" nudge:
 * we re-fetch the inbox and notify for anything new, so the exact FCM payload does
 * not matter. Only broadcasts carrying the nonce from our own token exchange are
 * honoured, so no other app's broadcast can drive us.
 */
class FcmReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		if (!Fcm.isEnabled()) return
		val nonce = intent.getStringExtra(Fcm.EXTRA_NONCE)
		val known = Prefs.p.getString("fg.fcm.nonce", null)
		if (nonce == null || nonce != known) return
		val app = context.applicationContext
		when (intent.action) {
			Fcm.ACTION_NEW_TOKEN -> intent.getStringExtra(Fcm.EXTRA_TOKEN)?.let { Fcm.onNewToken(it) }
			Fcm.ACTION_MESSAGE -> {
				if (Notify.foreground) return   // the app is open: the live connection says it already
				val hold = goAsync()   // else Android may stop the app before the inbox has answered
				Net.bg {
					// No network while the phone sleeps: at least say that something came.
					try { if (!Notify.check(app)) Notify.something(app) } catch (e: Throwable) {}
					try { hold.finish() } catch (e: Throwable) {}
				}
			}
		}
	}
}
