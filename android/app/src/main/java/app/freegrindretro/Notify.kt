package app.freegrindretro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject

/** Message notifications: live while the app runs, and a check about every
 *  15 minutes while it is closed (Android decides the exact moment). */
object Notify {
	/** Android fixes the sound of a channel once it exists: one channel per choice. */
	private val CHANNEL get() = "messages" + Sounds.notificationKey().let { if (it == "default") "" else ".$it" }
	private const val JOB = 77
	@Volatile var unread = 0
		private set
	/** The app on screen (set by AppLock, which watches every screen). */
	@Volatile var foreground = false
	private val listeners = ArrayList<(Int) -> Unit>()

	fun onUnread(l: (Int) -> Unit) { listeners.add(l) }
	fun offUnread(l: (Int) -> Unit) { listeners.remove(l) }

	/** conversation → last activity already said (or seen in the app): never said twice. */
	private const val SEEN = "fg.notify.seen"
	private fun seen() = Json.parse(Prefs.p.getString(SEEN, "")) as? JSONObject ?: JSONObject()
	@Synchronized private fun markSeen(all: Map<String, Double>) {
		val o = seen()
		for ((cid, at) in all) if (cid.isNotEmpty() && at > o.optDouble(cid, 0.0)) o.put(cid, at)
		Prefs.p.edit().putString(SEEN, o.toString()).apply()
	}

	fun setUp(ctx: Context) {
		channel(ctx)
		val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
		if (js.allPendingJobs.none { it.id == JOB && it.isPersisted }) {
			js.schedule(JobInfo.Builder(JOB, ComponentName(ctx, NotifyJob::class.java))
				.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
				.setPeriodic(15 * 60 * 1000L)
				.setPersisted(true)   // still there after the phone restarts
				.build())
		}
	}

	fun channel(ctx: Context) {
		if (Build.VERSION.SDK_INT < 26) return
		val nm = ctx.getSystemService(NotificationManager::class.java)
		for (id in listOf("messages", "messages.freegrind", "messages.none")) if (id != CHANNEL) nm.deleteNotificationChannel(id)
		if (nm.getNotificationChannel(CHANNEL) != null) return
		nm.createNotificationChannel(NotificationChannel(CHANNEL, L("Messages"), NotificationManager.IMPORTANCE_HIGH).apply {
			setSound(Sounds.notification(ctx), android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT).build())
		})
	}

	/** Live messages from other people, outside the conversation on screen. */
	private var listening = false
	fun listen(ctx: Context) {
		if (listening) return
		listening = true
		val app = ctx.applicationContext
		Events.add { type, payload ->
			if (type == "videocall.v1.incoming_call") { Calls.incoming(app, payload, foreground); return@add }
			if (type.startsWith("chat.") && type != "chat.v1.typing_status") { Net.main.removeCallbacks(count); Net.main.postDelayed(count, 800) }
			if (type != "chat.v1.message_sent") return@add
			val m = Events.message(payload)
			val cid = m.str("conversationId")
			if (m.str("senderId").isEmpty() || m.str("senderId") == App.me || cid.isEmpty() || cid == ChatActivity.open) return@add
			val text = if (m.str("type") == "Text") m.str("body.text") else MessagesTab.typeLabel(m.str("type"))
			// The app is open on another screen: its own sound, and no second one from the notification.
			if (foreground) { Sounds.arrived(app); return@add }
			markSeen(mapOf(cid to maxOf(m.num("timestamp"), System.currentTimeMillis().toDouble())))
			show(app, cid, m.str("senderId"), Prefs.p.getString("fg.name.${m.str("senderId")}", "").orEmpty(), text)
		}
	}

	fun show(ctx: Context, conversation: String, sender: String, name: String, text: String) {
		if (Prefs.p.getBoolean("fg.notify.off", false)) return
		val open = Intent(ctx, ChatActivity::class.java)
			.putExtra("conversation", conversation).putExtra("profile", sender).putExtra("name", name)
			.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
		val tap = PendingIntent.getActivity(ctx, conversation.hashCode(), open, flags)
		@Suppress("DEPRECATION")
		val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL) else Notification.Builder(ctx).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_LIGHTS or Notification.DEFAULT_VIBRATE).setSound(Sounds.notification(ctx))
		b.setSmallIcon(smallIcon(ctx)).setColor(T.accent)
			.setContentTitle(name.ifEmpty { L("New message") })
			.setContentText(text.ifEmpty { L("New message") })
			.setAutoCancel(true)
			.setContentIntent(tap)
		try {
			(ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(conversation.hashCode(), b.build())
		} catch (e: SecurityException) {
			// Notifications refused (Android 13+): nothing to do.
		}
	}

	/** A push came but the inbox could not be read: no name, no text; a tap opens the app. */
	fun something(ctx: Context) {
		if (Prefs.p.getBoolean("fg.notify.off", false)) return
		val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
		val tap = PendingIntent.getActivity(ctx, 2, Intent(ctx, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
		@Suppress("DEPRECATION")
		val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL) else Notification.Builder(ctx).setPriority(Notification.PRIORITY_HIGH)
		b.setSmallIcon(smallIcon(ctx)).setColor(T.accent).setContentTitle(L("New activity")).setAutoCancel(true).setContentIntent(tap)
		try { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(9002, b.build()) } catch (e: SecurityException) {}
	}

	/** The small sign in the status bar and on the notification: the app's mask, in white as Android
	 *  wants it. With a disguised app icon, a plain bubble, so that the mask does not give it away. */
	fun smallIcon(ctx: Context): Int {
		val plain = try { AppIcons.current(ctx) == AppIcons.all.first().first } catch (e: Throwable) { true }
		val name = if (plain) "ic_notify" else "ic_tab_chat"
		return ctx.resources.getIdentifier(name, "drawable", ctx.packageName).takeIf { it != 0 } ?: android.R.drawable.stat_notify_chat
	}

	/** An incoming call while the app is in the background: tapping opens the ringing screen. */
	fun call(ctx: Context, open: Intent, name: String) {
		val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
		val tap = PendingIntent.getActivity(ctx, 9001, open, flags)
		@Suppress("DEPRECATION")
		val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL) else Notification.Builder(ctx).setPriority(Notification.PRIORITY_MAX).setDefaults(Notification.DEFAULT_ALL)
		b.setSmallIcon(smallIcon(ctx)).setColor(T.accent)
			.setContentTitle(name.ifEmpty { L("Someone") })
			.setContentText("📹 " + L("Incoming video call"))
			.setAutoCancel(true)
			.setContentIntent(tap)
		if (Build.VERSION.SDK_INT >= 21) b.setCategory(Notification.CATEGORY_CALL).setFullScreenIntent(tap, true)
		try { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(9001, b.build()) } catch (e: SecurityException) {}
	}

	fun clear(ctx: Context, conversation: String) {
		(ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(conversation.hashCode())
	}

	fun clearAll(ctx: Context) {
		(ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancelAll()
		(ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler).cancel(JOB)
	}

	/** From the first page of the inbox, as Grindr counts them. */
	private val count = Runnable { countUnread() }
	fun countUnread() {
		if (!App.hasSession) return
		Net.req("POST", "/v4/inbox?page=1") { r ->
			if (r.error != null) return@req
			// The app is open: these messages are in front of the person, no notification later.
			if (foreground) markSeen(r.json.objects("entries").associate { it.str("data.conversationId") to it.num("data.lastActivityTimestamp") })
			unread = r.json.objects("entries").sumOf { it.num("data.unreadCount").toInt() }
			for (l in listeners.toList()) l(unread)
		}
	}

	/** In the background: conversations with something new since the last look, one check at a time
	 *  (pushes can come in bursts). false when Grindr could not be asked. */
	fun check(ctx: Context): Boolean = synchronized(checking) { look(ctx) }   // its own lock: the main thread must never wait for the network
	private val checking = Any()
	private fun look(ctx: Context): Boolean {
		if (!App.hasSession) return true
		val raw = try { Core.request("POST", "/v4/inbox?page=1", null) } catch (e: Throwable) { "" }
		val r = Net.finish(raw)
		if (r.error != null) return false
		val seen = seen()
		val next = HashMap<String, Double>()
		for (e in r.json.objects("entries")) {
			val d = e.optJSONObject("data") ?: continue
			val cid = d.str("conversationId")
			val activity = d.num("lastActivityTimestamp")
			if (cid.isEmpty()) continue
			next[cid] = activity
			val other = d.objects("participants").firstOrNull()?.str("profileId").orEmpty()
			if (other.isNotEmpty()) Prefs.p.edit().putString("fg.name.$other", d.str("name")).apply()
			if (d.num("unreadCount") > 0 && !d.flag("muted") && activity > seen.optDouble(cid, 0.0) && seen.length() > 0 && !foreground)
				show(ctx, cid, other, d.str("name"), MessagesTab.preview(d).ifEmpty { L("New message") })
		}
		markSeen(next)
		return true
	}
}

/** The phone has restarted: the real-time connection again, if it was asked for (the periodic
 *  check comes back by itself, and the companion's pushes wake the app up). */
class BootReceiver : android.content.BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		if (intent.action == Intent.ACTION_BOOT_COMPLETED && RealtimeService.isEnabled()) RealtimeService.start(context.applicationContext)
	}
}

class NotifyJob : JobService() {
	override fun onStartJob(params: JobParameters): Boolean {
		Net.bg {
			try { Notify.check(this) } catch (e: Throwable) {}
			try { Updates.auto(this) } catch (e: Throwable) {}   // a new version, at most once a day
			Net.ui { Outbox.resume() }   // messages that waited for the network
			jobFinished(params, false)
		}
		return true
	}

	override fun onStopJob(params: JobParameters) = true
}
