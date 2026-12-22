package app.freegrindretro

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri

/** Sounds for sending and receiving, chosen among the phone's own (FGSounds on iOS). */
object Sounds {
	/** "sent" or "received"; null: no sound. Default: the phone's notification sound when receiving, none when sending. */
	fun uri(role: String): Uri? {
		val v = Prefs.p.getString("fg.sound.$role", null)
		return when {
			v == null -> if (role == "received") RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) else null
			v.isEmpty() -> null
			else -> Uri.parse(v)
		}
	}

	fun name(ctx: Context, role: String): String {
		val u = uri(role) ?: return L("None")
		return try { RingtoneManager.getRingtone(ctx, u)?.getTitle(ctx) ?: L("Default") } catch (e: Exception) { L("Default") }
	}

	fun play(ctx: Context, role: String) {
		if (Prefs.p.getBoolean("fg.inapp.sound.off", false)) return
		val u = uri(role) ?: return
		try { RingtoneManager.getRingtone(ctx.applicationContext, u)?.play() } catch (e: Exception) {}
	}

	/** The phone's sound picker, with "None"; the answer comes back in onActivityResult. */
	fun pick(act: Activity, role: String, request: Int) {
		act.startActivityForResult(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
			.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
			.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
			.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
			.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, uri(role))
			.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, if (role == "sent") L("Sound when sending") else L("Sound when receiving")), request)
	}

	fun picked(role: String, data: Intent?) {
		@Suppress("DEPRECATION")
		val u = data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
		Prefs.p.edit().putString("fg.sound.$role", u?.toString() ?: "").apply()
	}
}
