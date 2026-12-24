package app.freegrindretro

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator

/** Sounds for sending, receiving and calls: none, Free Grind's own, or one of the phone's (FGSounds on iOS). */
object Sounds {
	/** role, title of its row */
	val roles = listOf("sent" to "Sound when sending", "received" to "Sound when receiving", "ring" to "Call ringtone")

	private fun ours(ctx: Context): Uri = Uri.parse("android.resource://${ctx.packageName}/${R.raw.free_grind_message}")

	/** Kept: "" none, "freegrind", "default", or the address of one of the phone's sounds. */
	fun key(role: String): String = Prefs.p.getString("fg.sound.$role", null)?.let { if (it.isEmpty()) "none" else it } ?: when (role) { "ring" -> "freegrind"; "received" -> "default"; else -> "none" }

	fun uri(ctx: Context, role: String): Uri? = uriOf(ctx, key(role), role == "ring")

	private fun uriOf(ctx: Context, key: String, ring: Boolean): Uri? = when (key) {
		"none", "" -> null
		"freegrind" -> ours(ctx)
		"default" -> RingtoneManager.getDefaultUri(if (ring) RingtoneManager.TYPE_RINGTONE else RingtoneManager.TYPE_NOTIFICATION)
		else -> Uri.parse(key)
	}

	fun name(ctx: Context, role: String): String = when (val k = key(role)) {
		"none" -> L("None")
		"freegrind" -> "Free Grind"
		"default" -> L("Phone's sound")
		else -> try { RingtoneManager.getRingtone(ctx, Uri.parse(k))?.getTitle(ctx) } catch (e: Exception) { null } ?: L("Phone's sound")
	}

	/** For the notifications: "", "freegrind" or "none" in "fg.sound". */
	fun notificationKey() = Prefs.p.getString("fg.sound", "").let { if (it.isNullOrEmpty()) "default" else it }
	fun notification(ctx: Context): Uri? = uriOf(ctx, notificationKey(), false)

	/** None, Free Grind, the phone's usual one, then all the phone's (ringtones for calls). */
	fun choices(ctx: Context, role: String): List<Pair<String, String>> {
		val list = arrayListOf("none" to L("None"), "freegrind" to "Free Grind", "default" to L("Phone's sound"))
		try {
			val m = RingtoneManager(ctx).apply { setType(if (role == "ring") RingtoneManager.TYPE_RINGTONE else RingtoneManager.TYPE_NOTIFICATION) }
			val c = m.cursor
			while (c.moveToNext()) list.add(m.getRingtoneUri(c.position).toString() to c.getString(RingtoneManager.TITLE_COLUMN_INDEX))
		} catch (e: Exception) {}
		return list
	}

	private var player: MediaPlayer? = null

	private fun start(ctx: Context, u: Uri, loop: Boolean = false, usage: Int = AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT) {
		stop()
		try {
			player = MediaPlayer().apply {
				setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
				setDataSource(ctx.applicationContext, u)
				isLooping = loop
				setOnPreparedListener { it.start() }
				setOnCompletionListener { p -> if (player === p) player = null; p.release() }
				prepareAsync()
			}
		} catch (e: Exception) { player = null }
	}

	fun stop() { try { player?.release() } catch (e: Exception) {}; player = null }

	/** In the picker: one sound at a time, stopped by the next one or by leaving. */
	fun preview(ctx: Context, key: String, ring: Boolean = false) { val u = uriOf(ctx, key, ring); if (u == null) stop() else start(ctx, u) }

	fun play(ctx: Context, role: String) {
		if (Prefs.p.getBoolean("fg.inapp.sound.off", false)) return
		uri(ctx, role)?.let { start(ctx, it) }
	}

	/** The ringtone of a call, again and again until stop(). */
	fun ring(ctx: Context) { uri(ctx, "ring")?.let { start(ctx, it, true, AudioAttributes.USAGE_NOTIFICATION_RINGTONE) } }

	/** A message from someone while the app is open: its sound and a short vibration. */
	fun arrived(ctx: Context) {
		play(ctx, "received")
		if (Prefs.p.getBoolean("fg.inapp.vibration.off", false)) return
		try {
			@Suppress("DEPRECATION") val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
			if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE)) else @Suppress("DEPRECATION") v.vibrate(60)
		} catch (e: Exception) {}
	}
}

/** The sounds of one role ("role" extra), each heard when tapped (FGSoundPickerViewController). */
class SoundPickerActivity : Screen() {
	private lateinit var form: Form
	private var choices: List<Pair<String, String>> = emptyList()
	private var role = ""

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		role = intent.getStringExtra("role").orEmpty()
		bar(L(Sounds.roles.firstOrNull { it.first == role }?.second ?: "Sound"))
		form = page()
		choices = Sounds.choices(this, role)
		build()
	}

	private fun build() {
		val y = form.scroll.scrollY
		form.clear()
		form.gap()
		val now = Sounds.key(role)
		for ((key, name) in choices) form.check(name, on = key == now) {
			Prefs.p.edit().putString("fg.sound.$role", key).apply()
			Sounds.preview(this, key, role == "ring")
			build()
		}
		form.footer(L("Tap to hear a sound. They are the phone's own sounds and Free Grind's."))
		form.gap()
		form.scroll.post { form.scroll.scrollTo(0, y) }
	}

	override fun onPause() { super.onPause(); Sounds.stop() }
}
