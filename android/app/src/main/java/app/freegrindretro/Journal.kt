package app.freegrindretro

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The app's event journal — the Android twin of iOS FGJournal.
 *
 * It records only what is worth a look later: what Grindr refused, crashes,
 * failed requests, sign-in and call errors. Routine live events (the ones in
 * `known`, and anything the app itself tags with "fg.") are ignored, so the
 * journal stays short and readable. The last 100 lines are kept in a file on
 * this device until the user copies or clears them; nothing is sent anywhere.
 */
object Journal {
	private var app: Context? = null
	fun init(ctx: Context) { app = ctx.applicationContext }
	private fun file() = app?.let { File(it.filesDir, "events.txt") }

	// Routine websocket/event types that are never worth journaling.
	private val known = setOf(
		"chat.v1.message_sent", "chat.v1.message_deleted", "chat.v1.refresh_dynamic", "chat.v1.conversation.delete",
		"chat.v1.conversation.update", "chat.v1.conversation_read", "chat.v1.typing_status", "chat.v1.message.send.response",
		"chat.v1.cache_bomb.inbox", "rightnow.v1.request", "tap.v1.tap_sent",
		"ws.connection.established", "videocall.v1.incoming_call", "videocall.v1.call_ended", "rating.v1.banner", "viewed_me.v1.new_view_received")

	private fun knows(type: String) = type.isEmpty() || type.startsWith("fg.") || type in known

	/** A new version starts with an empty journal: what it holds is about this one. */
	fun startOver() {
		val ctx = app ?: return
		val build = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString() } catch (e: Throwable) { return }
		if (Prefs.p.getString("fg.journal.build", "") == build) return
		Prefs.p.edit().putString("fg.journal.build", build).apply()
		clear()
	}

	/** Answers that are no trouble: kept by Grindr for its subscribers (the app says so where it
	 *  matters), a conversation or an album that the other person closed. */
	private fun expected(status: Int, path: String) =
		status == 402 || (status == 403 && (path.startsWith("/v5/chat/conversation/") || "/albums/" in path))

	@Synchronized fun record(type: String, payload: Any? = null) {
		if (knows(type)) return
		val f = file() ?: return
		try {
			val lines = lines().toMutableList()
			val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
			var json = when (payload) {
				null -> ""
				is JSONObject -> payload.toString()
				is Map<*, *> -> JSONObject(payload).toString()
				else -> payload.toString()
			}
			if (json.length > 800) json = json.substring(0, 800)
			// The same thing again: one line, with the number of times.
			var what = "$type  $json".replace('\n', ' ')
			val last = lines.lastOrNull()?.drop(21).orEmpty()
			val before = last.replace(Regex("  ×[0-9]+$"), "")
			if (before == what) {
				val times = (Regex("  ×([0-9]+)$").find(last)?.groupValues?.get(1)?.toIntOrNull() ?: 1) + 1
				lines.removeAt(lines.size - 1)
				what += "  ×$times"
			}
			lines.add("$stamp  $what")
			while (lines.size > 100) lines.removeAt(0)
			f.writeText(lines.joinToString("\n"))
		} catch (e: Throwable) {
		}
	}

	fun lines(): List<String> = try {
		val f = file()
		if (f != null && f.exists()) f.readText().takeIf { it.isNotEmpty() }?.split("\n") ?: emptyList() else emptyList()
	} catch (e: Throwable) { emptyList() }

	/** A full, copyable report: versions and device, then every line. */
	fun report(): String {
		val ctx = app ?: return lines().joinToString("\n")
		val version = try {
			val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
			val code = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()
			"${p.versionName} ($code)"
		} catch (e: Throwable) { "?" }
		val head = "Free Grind Retro $version, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}"
		return head + "\n" + lines().joinToString("\n")
	}

	fun clear() { try { file()?.delete() } catch (e: Throwable) {} }

	/** Note a refused request — the address without its query or its IDs, like iOS. */
	fun http(method: String, path: String, status: Int, answer: String) {
		if (status < 400 || status == 404 || expected(status, path)) return
		val p = path.substringBefore('?').replace(Regex("[0-9]{4,}"), "#")
		record("http", mapOf("status" to status, "request" to "$method $p", "answer" to answer))
	}
}

/** Me › Journal: shows what the journal holds, newest first, with Copy and Clear. */
class JournalActivity : Screen() {
	private lateinit var list: Form

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(L("Journal"))
		barText(bar, L("Copy")) { copyAll() }
		barText(bar, L("Clear")) { Journal.clear(); fill() }
		list = page()
		fill()
	}

	private fun copyAll() {
		val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
		cm.setPrimaryClip(android.content.ClipData.newPlainText("journal", Journal.report()))
		toast(L("Copied") + " — " + L("Read it first: it can hold profile numbers."))
	}

	private fun fill() {
		list.clear()
		list.footer(L("What Grindr refused, crashes and pages that failed. It stays on this phone until you copy it."))
		val lines = Journal.lines()
		if (lines.isEmpty()) { list.footer(L("Nothing to report.")); return }
		list.gap()
		for (line in lines.asReversed()) list.view(TextView(this).apply {
			text = line
			typeface = Typeface.MONOSPACE
			textSize = 11f
			setTextColor(T.text)
			setBackgroundColor(T.surface)
			setPadding(dp(16), dp(10), dp(16), dp(10))
			setTextIsSelectable(true)
		})
	}
}
