package app.freegrindretro

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/**
 * Messages on their way, kept on the phone until Grindr has them. Sending goes on after the
 * conversation is closed; a message that could not leave because the phone was offline (or Grindr
 * did not answer) waits and leaves by itself when it can: at the next opening, when the network or
 * the real-time connection comes back, and with the periodic check. A message that Grindr refused
 * (too far, a limit of free accounts…) waits for the user, with the way to send it again.
 *
 * Each one: ref, conversation, profile, type, body, preview?, quoted?, timestamp,
 * state (sending, waiting, failed), why?, status?
 */
object Outbox {
	private const val KEY = "fg.outbox"
	private val items = ArrayList<JSONObject>()
	private var loaded = false
	/** A conversation's messages on their way changed; [stored] is what Grindr kept when one left. */
	private val listeners = ArrayList<(conversation: String, ref: String, stored: JSONObject?) -> Unit>()
	/** Sent over the real-time connection, until it is answered. */
	private val overLive = HashMap<String, JSONObject>()
	private var watching = false

	fun add(listener: (String, String, JSONObject?) -> Unit) = listeners.add(listener)
	fun remove(listener: (String, String, JSONObject?) -> Unit) = listeners.remove(listener)

	private fun load() {
		if (loaded) return
		loaded = true
		val a = Json.parse(Prefs.p.getString(KEY, null)) as? JSONArray ?: return
		for (i in 0 until a.length()) a.optJSONObject(i)?.let { items.add(it) }
	}

	private fun save() {
		val a = JSONArray()
		for (m in items) a.put(m)
		Prefs.p.edit().putString(KEY, a.toString()).apply()
	}

	private fun find(ref: String) = items.firstOrNull { it.optString("ref") == ref }

	private fun changed(m: JSONObject, stored: JSONObject? = null) {
		save()
		val c = m.optString("conversation"); val ref = m.optString("ref")
		for (l in listeners.toList()) l(c, ref, stored)
	}

	/** This conversation's messages on their way, oldest first. */
	fun of(conversation: String): List<JSONObject> { load(); return items.filter { it.optString("conversation") == conversation } }

	/** Called once from App: the network and the real-time connection coming back send what waits. */
	fun watch(ctx: Context) {
		if (watching) return
		watching = true
		load()
		Events.add { type, payload ->
			when (type) {
				"chat.v1.message.send.response" -> answered(payload)
				"fg.ws_state" -> if (payload.optBoolean("connected")) resume()
			}
		}
		if (Build.VERSION.SDK_INT >= 24) try {
			(ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
				override fun onAvailable(network: Network) { Net.ui { Net.main.postDelayed({ resume() }, 2000) } }
			})
		} catch (e: Throwable) {}
		// Left "sending" when the app was closed: it waits, and leaves now if it can.
		for (m in items) if (m.optString("state") == "sending") m.put("state", "waiting")
		save()
		resume()
	}

	/** A new message: kept, then sent. */
	fun send(m: JSONObject) {
		load()
		m.put("state", "sending")
		items.add(m)
		changed(m)
		attempt(m)
	}

	/** Everything that waits for the network, oldest first (never what Grindr refused). */
	fun resume() {
		if (!App.hasSession) return
		load()
		for (m in items.toList()) if (m.optString("state") == "waiting") { m.put("state", "sending"); changed(m); attempt(m) }
	}

	/** Sent again by hand (also after a refusal). [then] once it is answered. */
	fun retry(ref: String, then: (() -> Unit)? = null) {
		val m = find(ref) ?: return
		m.put("state", "sending"); m.remove("why"); m.remove("status")
		changed(m)
		attempt(m, then)
	}

	fun delete(ref: String) {
		val m = find(ref) ?: return
		dropFile(m)
		items.remove(m)
		changed(m)
	}

	private fun outbound(m: JSONObject): JSONObject {
		val o = JSONObject()
			.put("type", m.optString("type"))
			.put("target", JSONObject().put("type", "Direct").put("targetId", m.optString("profile").toLongOrNull() ?: 0L))
			.put("body", m.optJSONObject("body") ?: JSONObject())
			.put("ref", m.optString("ref"))
		m.optJSONObject("quoted")?.let { o.put("replyToMessageId", it.optString("messageId")) }
		return o
	}

	/** A photo still on the phone: uploaded first (its file kept until Grindr has the message),
	 *  then sent like any other. */
	private fun upload(m: JSONObject, then: (() -> Unit)?) {
		val path = m.optString("file")
		Net.bg {
			val bytes = try { java.io.File(path).readBytes() } catch (e: Throwable) { null }
			val raw = if (bytes == null) "" else try { Core.upload("POST", "/v5/chat/media/upload?takenOnGrindr=false", "image/jpeg", bytes, true) } catch (e: Throwable) { "" }
			val r = Net.finish(raw)
			val mediaId = r.json.num("mediaId").toLong()
			Net.ui {
				when {
					bytes == null -> refused(m, L("The photo is no longer on the phone."), 0)
					mediaId != 0L -> {
						val body = JSONObject().put("mediaId", mediaId)
						if (m.optString("type") == "ExpiringImage") body.put("expiring", true)
						m.put("body", body)
						if (m.optString("type") == "Image") m.put("preview", JSONObject().put("mediaId", mediaId).put("url", r.json.str("url")))
						m.put("uploaded", true)
						save()
						attempt(m, then)
					}
					r.status == 0 || r.status >= 500 || r.status == 429 -> { wait(m, r.error); then?.invoke() }
					else -> { refused(m, r.error ?: L("Upload failed"), r.status); then?.invoke() }
				}
			}
		}
	}

	private fun dropFile(m: JSONObject) { m.optString("file").takeIf { it.isNotEmpty() }?.let { try { java.io.File(it).delete() } catch (e: Exception) {} } }

	/** Over the real-time connection while it is up (the only way that takes a quote), otherwise as a normal request. */
	private fun attempt(m: JSONObject, then: (() -> Unit)? = null) {
		if (m.has("file") && !m.optBoolean("uploaded")) { upload(m, then); return }
		val ref = m.optString("ref")
		val quoted = m.optJSONObject("quoted") != null
		val out = outbound(m)
		// Not over the live connection during a Honduras session: it keeps the entitlements of the
		// session it was opened with, so a view-once would still be refused (Open Grind rc.3 fix).
		if (Events.connected && !(Honduras.active && !quoted)) {
			overLive[ref] = m
			Net.bg {
				val ok = try { Core.wsSend("chat.v1.message.send", ref, out.toString()) } catch (e: Throwable) { false }
				Net.ui {
					when {
						ok -> Net.main.postDelayed({ if (overLive.remove(ref) != null) unanswered(m) }, 15_000)
						quoted -> { overLive.remove(ref); wait(m) }
						else -> { overLive.remove(ref); post(m, out, then) }
					}
					if (ok) then?.let { Net.main.postDelayed(it, 1000) }
				}
			}
			return
		}
		if (quoted) { wait(m); then?.invoke(); return }
		post(m, out, then)
	}

	private fun post(m: JSONObject, out: JSONObject, then: (() -> Unit)?) {
		Reach.act(m.optString("profile"), { cb -> Net.req("POST", "/v4/chat/message/send", out, done = cb) }) { r, far ->
			when {
				far -> refused(m, Reach.message(), 403)
				// No answer at all, or Grindr unavailable for a moment: it waits and leaves by itself.
				r.status == 0 || r.status >= 500 || r.status == 429 -> wait(m, r.error)
				r.error != null -> refused(m, r.error, r.status)
				else -> delivered(m, r.json as? JSONObject)
			}
			then?.invoke()
		}
	}

	/** Answer to a message sent over the real-time connection. */
	private fun answered(answer: JSONObject) {
		val ref = answer.optString("ref")
		val m = overLive.remove(ref) ?: return
		val status = answer.optInt("status")
		if (status >= 400) {
			val payload = answer.optJSONObject("payload")
			// Too far for a free account: unlocked through the grid, then sent again as a normal request.
			if (status == 403 && (payload == null || payload.length() == 0 || payload.optString("type").endsWith("unauthorized_action"))) {
				Reach.unlock(m.optString("profile")) { ok -> if (ok) post(m, outbound(m), null) else refused(m, Reach.message(), 403) }
				return
			}
			if (status >= 500 || status == 429) { wait(m); return }
			refused(m, payload?.optString("message").orEmpty().ifEmpty { "HTTP $status" }, status)
			return
		}
		delivered(m, answer.optJSONObject("payload"))
	}

	/** No answer after 15 seconds (the live connection can look up while it is dead): the
	 *  conversation says whether it arrived; otherwise it goes at once as a normal request
	 *  (a quote, which only the live connection takes, waits for it). */
	private fun unanswered(m: JSONObject) {
		Net.req("GET", "/v5/chat/conversation/${m.optString("conversation")}/message?profile=true") { r ->
			val me = App.me
			val text = m.optJSONObject("body")?.optString("text").orEmpty()
			val found = r.json.objects("messages").firstOrNull {
				it.str("senderId") == me && it.str("type") == m.optString("type") && it.num("timestamp") >= m.optLong("timestamp") - 60_000 &&
					(text.isEmpty() || it.str("body.text") == text)
			}
			when {
				found != null -> delivered(m, found)
				r.error == null && m.optJSONObject("quoted") == null -> post(m, outbound(m), null)
				else -> wait(m)
			}
		}
	}

	private fun delivered(m: JSONObject, stored: JSONObject?) {
		if (!items.remove(m)) return
		dropFile(m)
		changed(m, stored ?: JSONObject())
		Notify.countUnread()
	}

	private fun wait(m: JSONObject, why: String? = null) {
		if (find(m.optString("ref")) == null) return
		m.put("state", "waiting")
		if (!why.isNullOrEmpty()) m.put("why", why)
		changed(m)
	}

	private fun refused(m: JSONObject, why: String?, status: Int) {
		if (find(m.optString("ref")) == null) return
		m.put("state", "failed").put("status", status)
		if (!why.isNullOrEmpty()) m.put("why", why)
		changed(m)
	}
}
