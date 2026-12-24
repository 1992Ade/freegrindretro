package app.freegrindretro

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import java.util.UUID

/**
 * Optional instant push through the separate **Free Grind Retro FCM** companion app,
 * which keeps Google Play Services / microG out of this app. The companion receives
 * Grindr's push over Firebase and signals us; we then fetch and notify. The push
 * token is registered with **Grindr's own** servers (`/v3/gcm-push-tokens`) — nothing
 * is ever sent to any third-party server. Needs Google Play Services or microG, and
 * the companion app installed.
 */
object Fcm {
	const val SERVICE_PACKAGE = "app.freegrindretro.fcm"
	private const val ACTION_BIND = "org.opengrind.fcm.action.BIND"
	const val ACTION_MESSAGE = "org.opengrind.fcm.action.MESSAGE"
	const val ACTION_NEW_TOKEN = "org.opengrind.fcm.action.NEW_TOKEN"
	const val EXTRA_TOKEN = "org.opengrind.fcm.extra.TOKEN"
	const val EXTRA_NONCE = "org.opengrind.fcm.extra.NONCE"
	private const val MSG_GET_TOKEN = 1
	private const val MSG_DELETE_TOKEN = 2
	private const val MSG_TOKEN = 101
	private const val MSG_ERROR = 103
	private const val EXTRA_ERROR = "org.opengrind.fcm.extra.ERROR"

	fun isEnabled() = Prefs.p.getString("fg.notify.method", "periodic") == "fcm"

	/** Where the registration stands, shown under the delivery method: "asking", "ready", "error:…". */
	var state: String
		get() = Prefs.p.getString("fg.fcm.state", "").orEmpty()
		private set(v) { Prefs.p.edit().putString("fg.fcm.state", v).apply(); Net.ui { changed?.invoke() } }
	var changed: (() -> Unit)? = null

	/** The companion app is installed, so FCM can actually be offered/used. */
	fun companionInstalled(ctx: Context): Boolean = try {
		ctx.packageManager.getPackageInfo(SERVICE_PACKAGE, 0); true
	} catch (e: Throwable) { false }

	fun enable(ctx: Context) {
		Prefs.p.edit().putString("fg.notify.method", "fcm").remove("fg.fcm.token").apply()   // registered again, whatever was before
		state = "asking"
		bindAndSend(ctx.applicationContext, MSG_GET_TOKEN)
	}

	/** Turn FCM off: drop the token on Grindr and tell the companion to forget it. */
	fun disable(ctx: Context) {
		Prefs.p.edit().putString("fg.notify.method", "periodic").apply()
		Prefs.p.getString("fg.fcm.token", null)?.let { token ->
			Net.bg { try { Core.request("DELETE", "/v3/push-tokens/${Uri.encode(token)}", null) } catch (e: Throwable) {} }
			Prefs.p.edit().remove("fg.fcm.token").apply()
		}
		bindAndSend(ctx.applicationContext, MSG_DELETE_TOKEN)
	}

	/** Signing out: Grindr forgets this phone before the session closes (not on the UI thread). The delivery
	 *  method stays, and the next account registers by itself. */
	fun signOut() {
		val token = Prefs.p.getString("fg.fcm.token", null) ?: return
		try { Core.request("DELETE", "/v3/push-tokens/${Uri.encode(token)}", null) } catch (e: Throwable) {}
		Prefs.p.edit().remove("fg.fcm.token").remove("fg.fcm.account").apply()
	}

	/** Re-register at sign-in / app start when FCM is the chosen method. */
	fun refresh(ctx: Context) {
		if (isEnabled() && companionInstalled(ctx) && App.hasSession) bindAndSend(ctx.applicationContext, MSG_GET_TOKEN)
	}

	/** A new token pushed by the companion (ACTION_NEW_TOKEN). */
	fun onNewToken(token: String) {
		if (isEnabled()) registerWithGrindr(token)
	}

	private fun registerWithGrindr(token: String) {
		if (token.isEmpty()) return
		// Already given to Grindr for this account.
		if (token == Prefs.p.getString("fg.fcm.token", null) && App.me == Prefs.p.getString("fg.fcm.account", null)) { state = "ready"; return }
		val vendorId = Prefs.p.getString("fg.fcm.vendor", null) ?: UUID.randomUUID().toString().also {
			Prefs.p.edit().putString("fg.fcm.vendor", it).apply()
		}
		val body = org.json.JSONObject().put("vendorProvidedIdentifier", vendorId).put("token", token)
		Net.bg {
			val r = Net.finish(try { Core.request("POST", "/v3/gcm-push-tokens", body.toString()) } catch (e: Throwable) { "" })
			if (r.error == null) { Prefs.p.edit().putString("fg.fcm.token", token).putString("fg.fcm.account", App.me).apply(); state = "ready" }
			else { state = "error:Grindr ${r.status}"; Journal.record("fcm", mapOf("grindr" to r.error)) }
		}
	}

	/** Bind the companion's control service, send one message, then unbind. */
	private fun bindAndSend(ctx: Context, what: Int) {
		if (!companionInstalled(ctx)) { if (what == MSG_GET_TOKEN) state = "error:companion"; return }
		val intent = Intent(ACTION_BIND).setPackage(SERVICE_PACKAGE)
		val conn = object : ServiceConnection {
			override fun onServiceConnected(name: ComponentName, binder: IBinder) {
				val service = Messenger(binder)
				val reply = Messenger(Handler(Looper.getMainLooper()) { msg ->
					if (msg.what == MSG_TOKEN) {
						msg.data?.getString(EXTRA_NONCE)?.let { Prefs.p.edit().putString("fg.fcm.nonce", it).apply() }
						msg.data?.getString(EXTRA_TOKEN)?.let { registerWithGrindr(it) }
					} else if (msg.what == MSG_ERROR && what == MSG_GET_TOKEN) {
						val why = msg.data?.getString(EXTRA_ERROR).orEmpty()
						state = "error:$why"
						Journal.record("fcm", mapOf("companion" to why))
					}
					try { ctx.unbindService(this) } catch (e: Throwable) {}
					true
				})
				try {
					service.send(Message.obtain(null, what).apply { replyTo = reply })
				} catch (e: Throwable) {
					try { ctx.unbindService(this) } catch (ignored: Throwable) {}
				}
				if (what == MSG_DELETE_TOKEN) try { ctx.unbindService(this) } catch (e: Throwable) {}
			}
			override fun onServiceDisconnected(name: ComponentName) {}
		}
		val bound = try { ctx.bindService(intent, conn, Context.BIND_AUTO_CREATE) } catch (e: Throwable) { false }
		if (!bound && what == MSG_GET_TOKEN) state = "error:companion"
	}
}
