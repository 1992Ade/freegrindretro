package app.freegrindretro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Real-time notifications ForegroundService — the Android equivalent of the
 * silent AVAudioSession FGNotifier uses on iOS. While this service is running,
 * the app process is kept alive even when every Activity is paused, so the
 * Grindr WebSocket stays connected and new messages are notified at once
 * through the existing Notify.listen() path.
 *
 * Trade-off: uses noticeably more battery than Slow Mode (JobScheduler every
 * 15 min). Off by default; the user opts in from Me → Notifications and
 * sounds → Real-time notifications, with a warning.
 */
class RealtimeService : Service() {
	companion object {
		const val CHANNEL = "realtime"
		const val NOTIF_ID = 101
		private const val KEY = "fg.notify.realtime"

		fun isEnabled() = Prefs.p.getBoolean(KEY, false)
		fun setEnabled(ctx: Context, on: Boolean) {
			Prefs.p.edit().putBoolean(KEY, on).apply()
			if (on) start(ctx) else stop(ctx)
		}

		fun start(ctx: Context) {
			if (!App.hasSession) return
			val i = Intent(ctx, RealtimeService::class.java)
			// Android can refuse it from the background: the next opening of the app starts it.
			try { if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i) } catch (e: Exception) { Journal.record("realtime", mapOf("error" to e.toString())) }
		}

		fun stop(ctx: Context) {
			ctx.stopService(Intent(ctx, RealtimeService::class.java))
		}
	}

	override fun onCreate() {
		super.onCreate()
		if (Build.VERSION.SDK_INT >= 26) {
			val nm = getSystemService(NotificationManager::class.java)
			if (nm.getNotificationChannel(CHANNEL) == null) {
				val c = NotificationChannel(CHANNEL, L("Real-time notifications"), NotificationManager.IMPORTANCE_MIN)
				c.description = L("Keeps the connection open so messages arrive at once.")
				c.setShowBadge(false)
				nm.createNotificationChannel(c)
			}
		}
		val open = Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
		val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
		val tap = PendingIntent.getActivity(this, 0, open, flags)
		@Suppress("DEPRECATION")
		val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this).setPriority(Notification.PRIORITY_MIN)
		b.setSmallIcon(Notify.smallIcon(this)).setColor(T.accent)
			.setContentTitle(L("Real-time notifications"))
			.setContentText(L("Grindr is kept connected. Tap to open the app."))
			.setOngoing(true)
			.setContentIntent(tap)
		val notif = b.build()
		try {
			if (Build.VERSION.SDK_INT >= 34)
				startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
			else
				startForeground(NOTIF_ID, notif)
		} catch (e: Exception) {
			// Restarted by Android while the app is in the background, and refused (Android 12+).
			Journal.record("realtime", mapOf("error" to e.toString()))
			stopSelf(); return
		}
		if (!App.hasSession) { stopSelf(); return }

		// Restarted without any screen (after a lack of memory, or the phone's start): the live
		// events and what turns them into notifications are started here too.
		Notify.channel(this)
		Notify.listen(this)
		Events.start()
		// Keep the Grindr WebSocket active even when every Activity is paused.
		Net.bg { try { Core.setActive(true) } catch (e: Throwable) {} }
	}

	override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
		// Sticky: Android restarts the service if it was killed for RAM.
		return START_STICKY
	}

	override fun onDestroy() {
		// The service is stopping (toggle off, sign-out, or OS killed it): let
		// Core resume its normal active/pause lifecycle driven by MainActivity.
		super.onDestroy()
	}

	override fun onBind(intent: Intent?): IBinder? = null
}
