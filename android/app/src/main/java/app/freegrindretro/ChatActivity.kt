package app.freegrindretro

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID

/** A conversation: messages, live updates, text and photos, replies (FGChatViewController on iOS). */
class ChatActivity : Screen() {
	private var conversation = ""
	private var profile = ""
	private var name = ""
	private val messages = ArrayList<JSONObject>()
	private lateinit var list: RecyclerView
	private lateinit var input: EditText
	private lateinit var replyBar: LinearLayout
	private lateinit var replyLabel: TextView
	private lateinit var star: ImageView
	private var replyingTo: JSONObject? = null
	private var favorite = false
	private val me = App.me
	// messageId → translated text, shown under the original (like iOS).
	private val translations = HashMap<String, String>()
	// Typing indicator, both directions (like iOS).
	private var title: TextView? = null
	private var theyType = false
	private var typingSentAt = 0L
	private val clearTheirTyping = Runnable { setTheyTyping(false) }
	private val clearMyTyping = Runnable { sendTyping(false) }
	private val live: (String, JSONObject) -> Unit = { type, payload -> event(type, payload) }

	companion object {
		/** The conversation on screen: no notification for it. */
		@Volatile var open = ""
		private const val PICK = 41
		private const val ALBUM = 42
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		profile = intent.getStringExtra("profile") ?: ""
		name = intent.getStringExtra("name").orEmpty()
		// A direct conversation is "smaller id:larger id" — but only when we know
		// our own id, like iOS. Without it we would send ":profile" and get a 400.
		conversation = intent.getStringExtra("conversation").orEmpty().ifEmpty {
			if (me.isNotEmpty() && profile.isNotEmpty())
				listOf(me, profile).sortedBy { it.toLongOrNull() ?: 0L }.joinToString(":")
			else ""
		}
		if (profile.isEmpty()) profile = conversation.split(":").firstOrNull { it != me }.orEmpty()
		val bar = bar(name.ifEmpty { L("Chat") })
		title = bar.getChildAt(1) as? TextView
		// The name opens the profile; favourite (filled when on), photos of the conversation, menu.
		bar.getChildAt(1).setOnClickListener { startActivity(Intent(this, ProfileActivity::class.java).putExtra("id", profile)) }
		favorite = People.favorite(profile) ?: false
		star = barButton(bar, if (favorite) "star-on" else "star", if (favorite) T.star else T.text) { toggleFavorite() }
		barButton(bar, "images") { openPhotos(null) }
		barButton(bar, "call") { Calls.call(this, profile, name) }
		barButton(bar, "more") { Actions.menu(this, profile, name, true) { finish() } }

		list = RecyclerView(this)
		list.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
		list.adapter = Adapter()
		ItemTouchHelper(SwipeToReply()).attachToRecyclerView(list)
		root.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))

		// The message being answered, above the field.
		replyBar = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(14), dp(6), dp(4), 0)
			visibility = View.GONE
		}
		replyLabel = label("", 13f, T.muted).apply { maxLines = 2 }
		replyBar.addView(replyLabel, LinearLayout.LayoutParams(0, WRAP, 1f))
		replyBar.addView(label("✕", 18f, T.muted).apply {
			setPadding(dp(12), dp(4), dp(12), dp(4))
			setOnClickListener { cancelReply() }
		})
		root.addView(replyBar, LinearLayout.LayoutParams(MATCH, WRAP))

		// Everything that can be sent, in one row above the text (as on the iPhone).
		val tools = LinearLayout(this).apply { setBackgroundColor(T.surface); setPadding(dp(4), dp(4), dp(4), 0) }
		val toolList = mutableListOf<Triple<String, String, () -> Unit>>(
			Triple("image", L("Photo"), { pickPhotos() }),
			Triple("album", L("Share an album"), { shareAlbum() }),
			Triple("phrases", L("Saved phrases"), { phrases() }),
			Triple("here", L("My location"), { sendLocation() }),
			Triple("mic-line", L("Voice message"), { record() }))
		if (!Prefs.p.getBoolean("fg.giphy.off", false)) toolList.add(2, Triple("gif", L("GIF"), { gif() }))
		toolList.add(if (toolList.size > 3) 3 else toolList.size, Triple("sticker", L("Gaymoji"), { gaymoji() }))
		for ((ic, what, run) in toolList) {
			tools.addView(ImageView(this).apply {
				setImageDrawable(this@ChatActivity.icon(ic, T.muted))
				scaleType = ImageView.ScaleType.CENTER_INSIDE
				contentDescription = what
				setOnClickListener { run() }
			}, LinearLayout.LayoutParams(0, dp(36), 1f))
		}
		root.addView(tools, LinearLayout.LayoutParams(MATCH, WRAP))
		val row = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(8), dp(6), dp(8), dp(6))
		}
		input = EditText(this).apply {
			hint = L("Message")
			setTextColor(T.text)
			setHintTextColor(T.muted)
			maxLines = 10
			background = rounded(T.surface2, dp(18).toFloat())
			setPadding(dp(14), dp(8), dp(14), dp(8))
			// Announce typing to the other person (throttled), unless turned off.
			addTextChangedListener(object : android.text.TextWatcher {
				override fun afterTextChanged(s: android.text.Editable?) {
					if (Prefs.p.getBoolean("fg.typing.off", false)) return
					if ((s?.length ?: 0) > 0) sendTyping(true)
				}
				override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
				override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
			})
		}
		row.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))
		val send = ImageView(this).apply {
			setImageDrawable(icon("send", T.accentText))
			background = rounded(T.accent, dp(20).toFloat())
			setPadding(dp(10), dp(10), dp(10), dp(10))
			setOnClickListener { sendText() }
		}
		row.addView(send, LinearLayout.LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(8) })
		root.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
		Events.add(live)
		load()
	}

	override fun onResume() {
		super.onResume()
		open = conversation
		Notify.clear(this, conversation)
	}

	override fun onPause() {
		super.onPause()
		if (open == conversation) open = ""
	}

	override fun onDestroy() {
		Events.remove(live)
		super.onDestroy()
	}

	private fun load() {
		if (conversation.isEmpty()) return
		Net.req("GET", "/v5/chat/conversation/$conversation/message?profile=true") { r ->
			// Like iOS: a fresh conversation can answer 404/400 with nothing — just
			// show it empty. Only a 403 is worth telling the user about.
			if (r.error != null && r.status != 404) {
				if (r.status == 403) toast(L("Conversation unavailable"))
				return@req
			}
			messages.clear()
			messages.addAll(r.json.objects("messages").sortedBy { it.num("timestamp") })
			list.adapter?.notifyDataSetChanged()
			if (messages.isNotEmpty()) {
				list.scrollToPosition(messages.size - 1)
				markRead(messages.last().str("messageId"))
			}
		}
	}

	private fun markRead(messageId: String) {
		// Read receipts off (Me → Privacy): don't tell Grindr, like iOS.
		if (Prefs.p.getBoolean("fg.reads.off", false)) return
		if (messageId.isNotEmpty()) Net.req("POST", "/v4/chat/conversation/$conversation/read/$messageId") { Notify.countUnread() }
	}

	/** Show "typing…" in the bar while the other person types; clear after 10s if no stop event. */
	private fun setTheyTyping(typing: Boolean) {
		theyType = typing
		Net.main.removeCallbacks(clearTheirTyping)
		if (typing) Net.main.postDelayed(clearTheirTyping, 10_000L)
		title?.text = if (theyType) "${name.ifEmpty { L("Chat") }} · ${L("typing…")}" else name.ifEmpty { L("Chat") }
		title?.setTextColor(if (theyType) T.accent else T.text)
	}

	/** Announce my own typing to Grindr, at most one request every 5 seconds. */
	private fun sendTyping(typing: Boolean) {
		Net.main.removeCallbacks(clearMyTyping)
		if (typing) {
			Net.main.postDelayed(clearMyTyping, 6_000L)
			val now = System.currentTimeMillis()
			if (now - typingSentAt < 5_000L) return
			typingSentAt = now
		} else {
			if (typingSentAt == 0L) return
			typingSentAt = 0L
		}
		Net.req("POST", "/v4/chatstatus/typing", mapOf("conversationId" to conversation, "status" to if (typing) "Typing" else "Cleared"))
	}

	private fun event(type: String, payload: JSONObject) {
		// Typing status from the other person: show "typing…" in the bar for a few seconds.
		if (type == "chat.v1.typing_status") {
			val msg = Events.message(payload)
			if (msg.str("conversationId") != conversation) return
			if (msg.str("profileId") != me) setTheyTyping(msg.str("status") == "Typing")
			return
		}
		if (!type.startsWith("chat.v1.message") || type == "chat.v1.message.send.response") return
		val m = Events.message(payload)
		if (m.str("conversationId") != conversation) return
		val id = m.str("messageId")
		if (id.isEmpty()) return
		// Our own message, shown while it was on its way: replaced by the real one.
		val ref = m.str("ref").ifEmpty { payload.str("ref") }
		val pending = messages.indexOfFirst { it.optBoolean("fgSending") && (it.str("messageId") == ref) }
		if (pending >= 0) {
			messages[pending] = m
			list.adapter?.notifyItemChanged(pending)
			return
		}
		if (messages.any { it.str("messageId") == id }) return
		messages.add(m)
		list.adapter?.notifyItemInserted(messages.size - 1)
		list.scrollToPosition(messages.size - 1)
		if (m.str("senderId") != me) { markRead(id); Sounds.play(this, "received") }
	}

	private fun toggleFavorite() {
		val on = !favorite
		Net.req(if (on) "POST" else "DELETE", "/v3/me/favorites/$profile") { r ->
			if (r.error != null) { toast(L("Could not update favorites")); return@req }
			favorite = on
			People.setFavorite(profile, on)
			star.setImageDrawable(icon(if (on) "star-on" else "star", if (on) T.star else T.text))
		}
	}

	// MARK: Sending

	private fun sendText() {
		val text = input.text.toString().trim()
		if (text.isEmpty() || profile.isEmpty()) return
		input.setText("")
		sendTyping(false)   // the message is on its way: stop announcing typing
		send("Text", mapOf("text" to text), restore = text)
	}

	/** Shown at once, then sent: over the real-time connection when there is a
	 *  quote (only it takes one), otherwise as a normal request. */
	private fun send(type: String, body: Map<String, Any>, restore: String? = null, preview: JSONObject? = null) {
		val ref = UUID.randomUUID().toString()
		val quoted = replyingTo
		cancelReply()
		Sounds.play(this, "sent")
		val shown = JSONObject().put("messageId", ref).put("senderId", me).put("type", type)
			.put("body", preview ?: JSONObject(body)).put("timestamp", System.currentTimeMillis()).put("fgSending", true)
		if (quoted != null) shown.put("replyToMessage", quoted)
		messages.add(shown)
		list.adapter?.notifyItemInserted(messages.size - 1)
		list.scrollToPosition(messages.size - 1)
		val outbound = HashMap<String, Any>(mapOf(
			"type" to type,
			"target" to mapOf("type" to "Direct", "targetId" to (profile.toLongOrNull() ?: 0L)),
			"body" to body,
			"ref" to ref,
		))
		if (quoted != null) {
			outbound["replyToMessageId"] = quoted.str("messageId")
			Net.bg {
				val ok = try { Core.wsSend("chat.v1.message.send", ref, Json.write(outbound)) } catch (e: Throwable) { false }
				Net.ui {
					if (!ok) failed(ref, L("Answering a message needs the real-time connection. Try again in a moment."), restore)
					else Net.main.postDelayed({ if (messages.any { it.str("messageId") == ref }) load() }, 15_000)
				}
			}
			return
		}
		sendOutbound(ref, type, body, outbound, restore)
	}

	private fun sendOutbound(ref: String, type: String, body: Map<String, Any>, outbound: HashMap<String, Any>, restore: String?) {
		Net.req("POST", "/v4/chat/message/send", outbound) { r ->
			if (r.error != null) {
				// 402 on a view-once: Grindr limits them on free accounts since Sep 2026.
				// Offer the Honduras bypass for this send only (mirrors iOS).
				if (r.status == 402 && type == "ExpiringImage") { offerHondurasForViewOnce(ref, type, body, outbound, restore); return@req }
				failed(ref, r.error, restore); return@req
			}
			val sent = r.json as? JSONObject
			val i = messages.indexOfFirst { it.str("messageId") == ref }
			if (sent != null && sent.str("messageId").isNotEmpty() && i >= 0) {
				messages[i] = sent
				list.adapter?.notifyItemChanged(i)
			} else load()
		}
	}

	private fun offerHondurasForViewOnce(ref: String, type: String, body: Map<String, Any>, outbound: HashMap<String, Any>, restore: String?) {
		val alreadyOn = Honduras.enabled
		dialog()
			.setTitle(L("View-once limited"))
			.setMessage(if (alreadyOn) L("Grindr returned 402 even with Honduras on. Retry?")
				else L("Grindr limits view-once photos on free accounts. Turn on \"Unsend for everyone (Honduras)\" for this send and retry? It violates Grindr's Terms of Service; the switch warns about it in Me → Privacy."))
			.setNegativeButton(L("Cancel")) { _, _ -> failed(ref, L("View-once refused by Grindr (free limit)."), restore) }
			.setPositiveButton(if (alreadyOn) L("Retry") else L("Turn on and retry")) { _, _ ->
				if (!alreadyOn) Honduras.enabled = true
				// Re-send wrapped: refresh(Honduras) → send → refresh(nil). Reuse the same ref/row.
				Honduras.wrap({ done ->
					Net.req("POST", "/v4/chat/message/send", outbound) { r ->
						if (r.error != null) failed(ref, r.error, restore)
						else {
							val sent = r.json as? JSONObject
							val i = messages.indexOfFirst { it.str("messageId") == ref }
							if (sent != null && sent.str("messageId").isNotEmpty() && i >= 0) { messages[i] = sent; list.adapter?.notifyItemChanged(i) } else load()
						}
						done()
					}
				}, then = {})
			}
			.show()
	}

	private fun failed(ref: String, why: String, restore: String?) {
		val i = messages.indexOfFirst { it.str("messageId") == ref }
		if (i >= 0) { messages.removeAt(i); list.adapter?.notifyItemRemoved(i) }
		toast(why)
		if (restore != null && input.text.isEmpty()) input.setText(restore)
	}

	// MARK: Photos

	// The attach "Photo" button opens Grindr's saved photos (the drawer), with
	// an Add tile for a new one from the device — like the iPhone app.
	private fun pickPhotos() {
		PrivatePhotosActivity.conversation = conversation
		PrivatePhotosActivity.onResult = { mediaIds, viewOnce, addNew ->
			if (addNew) pickFromDevice()
			else for (id in mediaIds) {
				if (viewOnce) send("ExpiringImage", mapOf("mediaId" to id, "expiring" to true))
				else send("Image", mapOf("mediaId" to id))
			}
		}
		startActivity(Intent(this, PrivatePhotosActivity::class.java))
	}

	private fun pickFromDevice() {
		val pick = Intent(Intent.ACTION_GET_CONTENT).apply {
			type = "image/*"
			addCategory(Intent.CATEGORY_OPENABLE)
			putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
		}
		startActivityForResult(Intent.createChooser(pick, L("Send a photo")), PICK)
	}

	@Deprecated("Activity result")
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (requestCode == ALBUM && resultCode == Activity.RESULT_OK) { shareAlbumPicked(data?.getStringExtra("id").orEmpty()); return }
		if (requestCode != PICK || resultCode != Activity.RESULT_OK || data == null) return
		val uris = ArrayList<Uri>()
		data.clipData?.let { c -> for (i in 0 until c.itemCount) uris.add(c.getItemAt(i).uri) }
		if (uris.isEmpty()) data.data?.let { uris.add(it) }
		val picked = uris.take(10)
		// Ask normal vs view-once, like Grindr.
		dialog()
			.setTitle(if (picked.size > 1) Lf("Send %ld photo(s)", picked.size.toLong()) else L("Send a photo"))
			.setItems(arrayOf(L("Send"), L("Send as view-once"))) { _, which -> uploadNext(picked, 0, which == 1) }
			.setNegativeButton(L("Cancel"), null)
			.show()
	}

	/** One after the other: a JPEG at most 1600 px, uploaded, then sent (normal or view-once). */
	private fun uploadNext(uris: List<Uri>, i: Int, viewOnce: Boolean) {
		if (i >= uris.size) return
		toast(if (uris.size > 1) "${i + 1} / ${uris.size}" else L("Sending…"))
		Net.bg {
			val jpeg = try { jpegOf(uris[i]) } catch (e: Throwable) { null }
			val raw = if (jpeg == null) "" else try {
				Core.upload("POST", "/v5/chat/media/upload?takenOnGrindr=false", "image/jpeg", jpeg, true)
			} catch (e: Throwable) { "" }
			val r = Net.finish(raw)
			val mediaId = r.json.num("mediaId").toLong()
			Net.ui {
				if (r.error != null || mediaId == 0L) toast(L("Upload failed") + (r.error?.let { " ($it)" } ?: ""))
				else if (viewOnce) send("ExpiringImage", mapOf("mediaId" to mediaId, "expiring" to true))
				else send("Image", mapOf("mediaId" to mediaId), preview = JSONObject().put("mediaId", mediaId).put("url", r.json.str("url")))
				uploadNext(uris, i + 1, viewOnce)
			}
		}
	}

	private fun jpegOf(uri: Uri): ByteArray? {
		val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
		contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
		var sample = 1
		while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
		val bmp = contentResolver.openInputStream(uri)?.use {
			BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
		} ?: return null
		val scale = minOf(1f, 1600f / maxOf(bmp.width, bmp.height))
		val sized = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
		val out = ByteArrayOutputStream()
		sized.compress(Bitmap.CompressFormat.JPEG, 85, out)
		return out.toByteArray()
	}

	// MARK: Replies

	/** Picture URL for a bubble, matching the iPhone app's mediaURLForMessage. */
	private fun mediaUrl(m: JSONObject): String {
		if (m.optBoolean("unsent")) return ""
		return when (m.str("type")) {
			"Image" -> m.str("body.url")
			"Giphy" -> m.str("body.stillPath").ifEmpty { m.str("body.urlPath") }
			"Gaymoji" -> {
				val hash = m.str("body.imageHash")
				val gid = if (hash.startsWith("gaymoji/")) hash.substring(8) else hash
				if (gid.isEmpty()) "" else "https://cdns.grindr.com/grindr/chat/gaymoji/$gid"
			}
			else -> ""
		}
	}

	private fun summary(m: JSONObject): String = when (m.str("type")) {
		"Text" -> m.str("body.text")
		"ProfilePhotoReply" -> m.str("body.photoContentReply")
		"AlbumContentReply" -> "🗂 " + m.str("body.albumContentReply")
		else -> MessagesTab.typeLabel(m.str("type"))
	}

	private fun quoteOf(m: JSONObject): String? {
		val q = m.optJSONObject("replyToMessage") ?: return null
		val who = if (q.str("senderId") == me) L("You") else name.ifEmpty { L("Chat") }
		return "$who : ${summary(q)}"
	}

	private fun reply(m: JSONObject) {
		if (m.optBoolean("fgSending") || m.str("type") == "Retract") return
		replyingTo = m
		val who = if (m.str("senderId") == me) L("You") else name.ifEmpty { L("Chat") }
		replyLabel.text = "↩︎ $who : ${summary(m)}"
		replyBar.visibility = View.VISIBLE
		input.requestFocus()
		(getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(input, 0)
	}

	private fun cancelReply() {
		replyingTo = null
		replyBar.visibility = View.GONE
	}

	private fun jumpTo(messageId: String) {
		val i = messages.indexOfFirst { it.str("messageId") == messageId }
		if (i < 0) { toast(L("It is further back in the conversation, or it was deleted. Scroll up to load older messages.")); return }
		list.smoothScrollToPosition(i)
		list.postDelayed({
			list.findViewHolderForAdapterPosition(i)?.itemView?.let { v ->
				v.setBackgroundColor((T.accent and 0x00FFFFFF) or 0x40000000)
				v.animate().setStartDelay(300).setDuration(900).withEndAction { v.setBackgroundColor(0) }.start()
			}
		}, 450)
	}

	private fun menu(m: JSONObject) {
		val items = ArrayList<Pair<String, () -> Unit>>()
		if (!m.optBoolean("fgSending") && m.str("type") != "Retract") items.add(L("Reply") to { reply(m) })
		// React (🔥) on a received message that has no reaction yet — same as iOS.
		val hasReaction = (m.opt("reactions") as? JSONArray)?.length() ?: 0 > 0
		if (m.str("senderId") != me && !m.optBoolean("fgSending") && m.str("type") != "Retract" && !hasReaction) items.add(L("🔥 React") to {
			val mid0 = m.str("messageId")
			if (mid0.isNotEmpty()) Net.req("POST", "/v4/chat/message/reaction",
				mapOf("conversationId" to conversation, "messageId" to mid0, "reactionType" to 1)) { r ->
				if (r.error != null) toast(L("Failed") + " (${r.error})") else load()
			}
		})
		if (m.str("type") == "Text") {
			items.add(L("Copy") to {
				(getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("", m.str("body.text")))
			})
			items.add(L("Save as a phrase") to { Phrases.add(m.str("body.text")); toast(L("Saved")) })
			val mid1 = m.str("messageId")
			if (mid1.isNotEmpty() && !m.optBoolean("fgSending")) items.add(L("Translate") to {
				val lang = Strings.code.substringBefore("-")
				Net.req("POST", "/v5/chat/translate", mapOf("conversationId" to conversation, "messageId" to mid1, "targetLanguageCode" to lang)) { r ->
					val text = (r.json as? JSONObject)?.optString("translatedText").orEmpty()
					if (text.isEmpty()) {
						dialog().setTitle(L("Translation unavailable")).setMessage(
							if (r.status == 402 || r.status == 403) L("Grindr keeps translation for its subscribers.") else (r.error ?: "")
						).setPositiveButton(L("OK"), null).show()
					} else {
						translations[mid1] = text
						list.adapter?.notifyDataSetChanged()
					}
				}
			})
		}
		if (m.str("type") == "Image" && m.str("body.url").isNotEmpty()) items.add(L("Save the photo") to {
			if (Media.canSave(this)) Net.bg { val ok = Media.bytes(m.str("body.url"))?.let { Media.save(this, it, false) } == true; Net.ui { toast(if (ok) L("Saved to Photos") else L("Could not save")) } }
		})
		if (m.str("type") == "Audio" && !m.optBoolean("unsent") && m.str("body.url").isNotEmpty()) items.add(L("Save the voice message") to {
			if (Media.canSave(this)) {
				val who = if (m.str("senderId") == me) L("Me") else name.ifEmpty { L("Someone") }
				val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.US).format(java.util.Date(m.num("timestamp").toLong()))
				val labelName = L("Voice message") + " " + who + " " + stamp
				Net.bg {
					val ok = Media.bytes(m.str("body.url"), true)?.let { Media.saveAudio(this, it, labelName) } == true
					Net.ui { toast(if (ok) L("Saved") else L("Not saved")) }
				}
			}
		})
		val mid = m.str("messageId")
		if (mid.isNotEmpty() && !m.optBoolean("fgSending")) {
			val body = mapOf("conversationId" to conversation, "messageId" to mid)
			if (m.str("senderId") == me && !m.optBoolean("unsent") && m.str("type") != "Retract") items.add(L("Unsend for everyone") to {
				// Confirmation (mirrors Open Grind), sent once the user confirms.
				dialog()
					.setTitle(L("Unsend for everyone?"))
					.setMessage(L("The message is removed from the other person's conversation too. This can't be undone."))
					.setNegativeButton(L("Cancel"), null)
					.setPositiveButton(L("Unsend")) { _, _ ->
						// With Honduras on: refresh(Honduras) → unsend → refresh(nil).
						// With it off: unsend straight, and 402 falls back as before.
						Honduras.wrap({ done ->
							Net.req("POST", "/v4/chat/message/unsend", body) { r ->
								when {
									r.status == 402 -> dialog().setTitle(L("Unsend for everyone")).setMessage(L("Grindr keeps this for its subscribers. You can still delete the message for yourself, or turn on \"Unsend for everyone (Honduras)\" in Me → Privacy.")).setPositiveButton(L("OK"), null).show()
									r.error != null -> toast(L("Failed") + " (${r.error})")
								}
								done()
							}
						}, then = { load() })
					}
					.show()
			})
			items.add(L("Delete for me") to {
				Net.req("POST", "/v4/chat/message/delete", body) { r ->
					if (r.error != null) { toast(L("Failed") + " (${r.error})"); return@req }
					val i = messages.indexOfFirst { it.str("messageId") == mid }
					if (i >= 0) { messages.removeAt(i); list.adapter?.notifyDataSetChanged() }
				}
			})
		}
		if (profile.isNotEmpty()) items.add(L("Report") to { Actions.report(this, profile, name, true) })
		if (items.isEmpty()) return
		dialog().setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }.show()
	}

	/** A message pulled to the right is answered: past 70 dp, a light vibration, then release. */
	private inner class SwipeToReply : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.RIGHT) {
		private var armed = false
		private var target = -1
		override fun onMove(rv: RecyclerView, a: RecyclerView.ViewHolder, b: RecyclerView.ViewHolder) = false
		override fun onSwiped(h: RecyclerView.ViewHolder, direction: Int) {}
		override fun getSwipeThreshold(h: RecyclerView.ViewHolder) = 10f   // never swiped away
		override fun getSwipeEscapeVelocity(defaultValue: Float) = Float.MAX_VALUE
		override fun getSwipeDirs(rv: RecyclerView, h: RecyclerView.ViewHolder): Int {
			val m = messages.getOrNull(h.adapterPosition) ?: return 0
			return if (m.optBoolean("fgSending") || m.str("type") == "Retract") 0 else ItemTouchHelper.RIGHT
		}

		override fun onChildDraw(c: Canvas, rv: RecyclerView, h: RecyclerView.ViewHolder, dX: Float, dY: Float, state: Int, active: Boolean) {
			val limit = dp(70).toFloat()
			val x = if (dX <= limit) dX else limit + (dX - limit) * 0.25f
			h.itemView.translationX = x
			if (active) {
				val now = x >= limit
				if (now && !armed) h.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
				armed = now
				target = h.adapterPosition
			} else if (armed && target >= 0) {
				val m = messages.getOrNull(target)
				armed = false
				target = -1
				if (m != null) rv.post { reply(m) }
			}
		}

		override fun clearView(rv: RecyclerView, h: RecyclerView.ViewHolder) {
			super.clearView(rv, h)
			h.itemView.translationX = 0f
		}
	}

	// MARK: List

	private class Bubble(ctx: Context) : RecyclerView.ViewHolder(FrameLayout(ctx)) {
		val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
		val quote = ctx.label("", 13f, T.muted).apply { maxLines = 2 }
		val photo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val text = ctx.label("", 16f, T.text)
		val time = ctx.label("", 11f, T.muted)

		init {
			val frame = itemView as FrameLayout
			frame.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
			frame.setPadding(ctx.dp(10), ctx.dp(3), ctx.dp(10), ctx.dp(3))
			box.setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(6))
			quote.setPadding(ctx.dp(8), 0, 0, ctx.dp(4))
			box.addView(quote)
			box.addView(photo, LinearLayout.LayoutParams(ctx.dp(200), ctx.dp(200)).apply { bottomMargin = ctx.dp(4) })
			box.addView(text)
			box.addView(time)
			frame.addView(box, FrameLayout.LayoutParams(WRAP, WRAP))
		}
	}

	private inner class Adapter : RecyclerView.Adapter<Bubble>() {
		override fun getItemCount() = messages.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Bubble(parent.context)
		override fun onBindViewHolder(b: Bubble, position: Int) {
			val m = messages[position]
			val mine = m.str("senderId") == me
			val type = m.str("type")
			val lp = b.box.layoutParams as FrameLayout.LayoutParams
			lp.gravity = if (mine) Gravity.END else Gravity.START
			b.box.layoutParams = lp
			b.box.background = rounded(if (mine) T.accent else T.received, dp(16).toFloat())
			b.box.alpha = if (m.optBoolean("fgSending")) 0.6f else 1f
			val textColor = if (mine) T.accentText else T.receivedText
			b.text.setTextColor(textColor)
			b.time.setTextColor(if (mine) (T.accentText and 0x00FFFFFF) or 0xAA000000.toInt() else T.muted)
			b.text.maxWidth = (resources.displayMetrics.widthPixels * 0.72).toInt()
			val quote = quoteOf(m)
			b.quote.visibility = if (quote == null) View.GONE else View.VISIBLE
			if (quote != null) {
				b.quote.text = "▍$quote"
				b.quote.setTextColor((textColor and 0x00FFFFFF) or 0xB3000000.toInt())
				b.quote.maxWidth = b.text.maxWidth
				val qid = m.optJSONObject("replyToMessage")?.str("messageId").orEmpty()
				b.quote.setOnClickListener { jumpTo(qid) }
			}
			val url = mediaUrl(m)
			val isPhoto = url.isNotEmpty() && (type == "Image" || type == "Giphy" || type == "Gaymoji")
			b.photo.visibility = if (isPhoto) View.VISIBLE else View.GONE
			if (isPhoto) {
				b.photo.clipRounded(dp(10).toFloat(), T.surface)
				Img.load(b.photo, url, null, dp(240))
			}
			val translated = translations[m.str("messageId")]
			b.text.text = when {
				type == "Text" && translated != null -> m.str("body.text") + "\n\n" + translated + "  🌐"
				type == "Text" -> m.str("body.text")
				isPhoto -> ""
				else -> summary(m)
			}
			b.text.visibility = if (b.text.text.isEmpty()) View.GONE else View.VISIBLE
			val reacted = ((m.opt("reactions") as? JSONArray)?.length() ?: 0) > 0
			b.time.text = (if (m.optBoolean("fgSending")) L("Sending…") else People.ago(m.num("timestamp"))) + (if (reacted) "  🔥" else "")
			b.box.setOnLongClickListener { menu(m); true }
			b.box.setOnClickListener { tapped(m) }
			if (type == "Audio") b.text.text = (if (playing == m.str("messageId")) "⏸ " else "▶ ") + L("Voice message")
		}
	}

	// MARK: Opening what was sent

	private var player: android.media.MediaPlayer? = null
	private var playing = ""

	override fun onStop() {
		super.onStop()
		player?.release(); player = null; playing = ""
		recorder?.let { try { it.stop() } catch (e: Exception) {}; it.release() }; recorder = null
	}

	private fun tapped(m: JSONObject) {
		if (m.optBoolean("fgSending")) return
		val mine = m.str("senderId") == me
		when (val type = m.str("type")) {
			"Image" -> openPhotos(m.str("messageId"))
			"ExpiringImage" -> openOnce(m)   // own view-once photos reopen too, like Grindr's own app
			"Location" -> {
				val lat = m.num("body.lat"); val lon = m.num("body.lon")
				if (lat != 0.0 || lon != 0.0) Maps.open(this, lat, lon, name)
			}
			"Audio" -> toggleVoice(m)
			"Video", "NonExpiringVideo" -> m.str("body.url").takeIf { it.isNotEmpty() }?.let {
				startActivity(Intent(this, VideoActivity::class.java).putExtra("url", it).putExtra("save", true))
			}
			else -> if ((type.startsWith("Album") || type.startsWith("ExpiringAlbum")) && !type.startsWith("AlbumContent")) {
				val albumId = m.str("body.albumId")
				if (albumId.isNotEmpty()) startActivity(Intent(this, AlbumActivity::class.java).putExtra("id", albumId).putExtra("mine", mine)
					.putExtra("title", if (mine) L("Album") else name).putExtra("owner", if (mine) "" else profile))
			}
		}
	}

	/** Every ordinary photo of the conversation, swiped from one to the next; saving allowed. */
	private fun openPhotos(from: String?) {
		val photos = messages.filter { it.str("type") == "Image" && it.str("body.url").isNotEmpty() }
		if (photos.isEmpty()) { toast(L("No photos in this conversation yet.")); return }
		val index = if (from == null) photos.size - 1 else photos.indexOfFirst { it.str("messageId") == from }.coerceAtLeast(0)
		startActivity(Intent(this, PhotoViewerActivity::class.java).putStringArrayListExtra("urls", ArrayList(photos.map { it.str("body.url") }))
			.putExtra("index", index).putExtra("save", true))
	}

	// Own view-once photos stay re-viewable (no server-side view count for the
	// sender), same as Grindr's official app and the iOS client. The address is
	// kept so re-tapping shows it again — Img caches the bytes by URL, so no
	// re-fetch is needed even if the one-shot address has since expired.
	private val openedOnce = HashMap<String, String>()

	private fun showOnce(url: String) {
		startActivity(Intent(this, PhotoViewerActivity::class.java).putStringArrayListExtra("urls", arrayListOf(url)).putExtra("save", false).putExtra("secure", true))
	}

	/** A view-once photo: its single-use address asked for, shown once, never saved. */
	private fun openOnce(m: JSONObject) {
		val mid = m.str("messageId")
		openedOnce[mid]?.let { showOnce(it); return }
		toast(L("Loading…"))
		Net.req("GET", "/v4/chat/conversation/$conversation/message/$mid") { r ->
			val url = r.json.str("message.body.url").ifEmpty { r.json.str("body.url") }
			if (r.error != null || url.isEmpty()) { toast(r.error ?: L("It was already opened.")); return@req }
			if (m.str("senderId") == me) openedOnce[mid] = url
			showOnce(url)
		}
	}

	private fun toggleVoice(m: JSONObject) {
		val id = m.str("messageId")
		player?.release(); player = null
		if (playing == id) { playing = ""; list.adapter?.notifyDataSetChanged(); return }
		val url = m.str("body.url")
		if (url.isEmpty()) return
		playing = id
		list.adapter?.notifyDataSetChanged()
		Net.bg {
			val data = Media.bytes(url, true)
			val f = data?.let { java.io.File(cacheDir, "voice-$id.aac").apply { writeBytes(it) } }
			Net.ui {
				if (f == null || playing != id) { if (f == null) toast(L("Could not load the voice message")); playing = ""; list.adapter?.notifyDataSetChanged(); return@ui }
				try {
					player = android.media.MediaPlayer().apply {
						setDataSource(f.absolutePath)
						setOnCompletionListener { playing = ""; list.adapter?.notifyDataSetChanged() }
						prepare(); start()
					}
				} catch (e: Exception) { toast(L("Could not play the voice message")); playing = "" }
			}
		}
	}

	// MARK: Location, albums, phrases, voice

	private fun sendLocation() {
		confirm(L("Send your exact location?"), L("Send")) {
			Geo.locate(this) { hash ->
				if (hash == null) { toast(L("Location unavailable. Allow location or set one in Me → Location.")); return@locate }
				val (lat, lon) = Geo.decode(hash)
				send("Location", mapOf("lat" to lat, "lon" to lon))
			}
		}
	}

	private fun shareAlbum() = startActivityForResult(Intent(this, MyAlbumsActivity::class.java).putExtra("pick", true), ALBUM)

	private fun shareAlbumPicked(albumId: String) {
		if (albumId.isEmpty()) return
		val durations = listOf("INDEFINITE" to L("Until I stop sharing"), "ONCE" to L("One view"), "TEN_MINUTES" to L("10 minutes"), "ONE_HOUR" to L("1 hour"), "ONE_DAY" to L("24 hours"))
		dialog().setTitle(L("Share for how long?")).setItems(durations.map { it.second }.toTypedArray()) { _, i ->
			Net.req("POST", "/v4/albums/$albumId/shares", mapOf("profiles" to listOf(mapOf("profileId" to (profile.toLongOrNull() ?: 0L), "expirationType" to durations[i].first)))) { r ->
				if (r.error != null) toast(L("Not shared") + " (${r.error})") else { toast(L("Shared")); Net.main.postDelayed({ load() }, 1500) }
			}
		}.show()
	}

	/** Saved phrases in a sheet from the bottom; the phrase goes where the cursor is, never in place of the text. */
	private fun phrases() {
		val all = Phrases.sorted()
		if (all.isEmpty()) { startActivity(Intent(this, PhrasesActivity::class.java)); return }
		dialog().setTitle(L("Saved phrases"))
			.setItems(all.toTypedArray()) { _, i ->
				val p = all[i]
				Phrases.used(p)
				// The phrase replaces what was being written, ready to send.
				input.setText(p)
				input.setSelection(p.length)
				input.requestFocus()
			}
			.setNeutralButton(L("Edit")) { _, _ -> startActivity(Intent(this, PhrasesActivity::class.java)) }
			.setNegativeButton(L("Cancel"), null)
			.show()
	}

	/** Gaymoji picker; the chosen sticker is sent as a Gaymoji message. */
	private fun gaymoji() {
		GaymojiPickerActivity.done = { hash -> send("Gaymoji", mapOf("imageHash" to hash)) }
		startActivity(Intent(this, GaymojiPickerActivity::class.java))
	}

	/** GIPHY picker; the chosen GIF is sent as a Giphy message, like the iPhone app. */
	private fun gif() {
		GifPickerActivity.done = { body ->
			val map = HashMap<String, Any>()
			val keys = body.keys()
			while (keys.hasNext()) { val k = keys.next(); map[k] = body.get(k) }
			send("Giphy", map)
		}
		startActivity(Intent(this, GifPickerActivity::class.java))
	}

	private var recorder: android.media.MediaRecorder? = null
	private var recordFile: java.io.File? = null
	private var recordStart = 0L

	/** A voice message: recorded with a running counter, then sent or dropped. */
	private fun record() {
		if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
			requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 12)
			return
		}
		val f = java.io.File(cacheDir, "record-${UUID.randomUUID()}.aac")
		val r = try {
			@Suppress("DEPRECATION")
			android.media.MediaRecorder().apply {
				setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
				setOutputFormat(android.media.MediaRecorder.OutputFormat.AAC_ADTS)
				setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
				setAudioSamplingRate(44100)
				setAudioEncodingBitRate(64000)
				setOutputFile(f.absolutePath)
				prepare(); start()
			}
		} catch (e: Exception) { toast(L("Could not record")); return }
		recorder = r; recordFile = f; recordStart = System.currentTimeMillis()
		val counter = label("0:00", 28f, T.text, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(16)) }
		val tick = object : Runnable {
			override fun run() {
				if (recorder == null) return
				val s = (System.currentTimeMillis() - recordStart) / 1000
				counter.text = "%d:%02d".format(s / 60, s % 60)
				Net.main.postDelayed(this, 250)
			}
		}
		tick.run()
		dialog().setTitle(L("Voice message")).setView(counter).setCancelable(false)
			.setNegativeButton(L("Cancel")) { _, _ -> stopRecording(false) }
			.setPositiveButton(L("Send")) { _, _ -> stopRecording(true) }
			.show()
	}

	private fun stopRecording(sendIt: Boolean) {
		val r = recorder ?: return
		recorder = null
		val length = System.currentTimeMillis() - recordStart
		try { r.stop() } catch (e: Exception) {}
		r.release()
		val f = recordFile ?: return
		if (!sendIt || length < 700) { f.delete(); return }
		toast(L("Uploading…"))
		Net.bg {
			val raw = try { Core.upload("POST", "/v5/chat/media/upload?length=$length&takenOnGrindr=false", "audio/aac", f.readBytes(), false) } catch (e: Throwable) { "" }
			f.delete()
			val res = Net.finish(raw)
			val mediaId = res.json.num("mediaId").toLong()
			Net.ui {
				if (res.error != null || mediaId == 0L) toast(L("Upload failed") + (res.error?.let { " ($it)" } ?: ""))
				else send("Audio", mapOf("mediaId" to mediaId), preview = JSONObject().put("mediaId", mediaId).put("length", length))
			}
		}
	}

	override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
		if (requestCode == 12 && grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) record()
	}
}
