package app.freegrindretro

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A conversation: messages by day, older ones on the way up, read state, replies,
 *  everything that can be sent (FGChatViewController on iOS). */
class ChatActivity : Screen() {
	private var conversation = ""
	/** Whose conversation this is: an open chat is found again instead of opened twice. */
	val profileId: String get() = profile
	private var profile = ""
	private var name = ""
	/** Oldest first. A message on its way carries "fgState" (sending, failed). */
	private val messages = ArrayList<JSONObject>()
	private lateinit var list: RecyclerView
	private lateinit var input: EditText
	private lateinit var sendButton: ImageView
	private lateinit var replyBar: LinearLayout
	private lateinit var replyLabel: TextView
	private lateinit var star: ImageView
	private var replyingTo: JSONObject? = null
	private var favorite = false
	private val me = App.me
	// messageId → translated text, shown under the original (like iOS).
	private val translations = HashMap<String, String>()
	// The bar: picture, name, state.
	private lateinit var headPicture: ImageView
	private lateinit var headDot: View
	private lateinit var headPlane: ImageView
	private lateinit var headTitle: TextView
	private lateinit var headState: TextView
	private var person: JSONObject? = null     // profile summary sent with the messages
	private var busy: String? = null
	// Older messages.
	private var pageKey = ""
	private var loadingOlder = false
	private var noMore = false
	private var lastRead = 0.0                 // the other person read up to here (ms)
	// Typing indicator, both directions (like iOS).
	private var theyType = false
	private val clearTheirTyping = Runnable { setTheyTyping(false) }
	private val live: (String, JSONObject) -> Unit = { type, payload -> event(type, payload) }
	/** A message of this conversation on its way changed in the outbox, or left (stored: what Grindr kept). */
	private val outbox: (String, String, JSONObject?) -> Unit = { c, ref, stored -> if (c == conversation) fromOutbox(ref, stored) }
	/** Messages on their way already replaced by what Grindr kept (it can arrive before the answer). */
	private val settled = HashSet<String>()
	// Grindr announces "read" only to its subscribers; asked again, the conversation always says it.
	private val askRead = object : Runnable {
		override fun run() {
			val last = newestStored()
			if (last != null && last.str("senderId") == me && last.num("timestamp") > lastRead)
				Net.req("GET", "/v5/chat/conversation/$conversation/message?profile=true") { r ->
					val read = r.json.num("lastReadTimestamp")
					if (r.error == null && read > lastRead) { lastRead = read; list.adapter?.notifyDataSetChanged() }
				}
			Net.main.postDelayed(this, 8000)
		}
	}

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
		head()

		list = RecyclerView(this)
		list.background = T.chatBackground(this)   // textured, in the background's colour (Me › Theme)
		list.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
		list.adapter = Adapter()
		list.itemAnimator = null
		list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
				if ((rv.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() in 0..2) loadOlder()
			}
		})
		// The keyboard opens: the last message stays in sight.
		list.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom -> if (oldBottom > oldTop && bottom < oldBottom && messages.isNotEmpty()) list.post { list.scrollToPosition(messages.size - 1) } }
		ItemTouchHelper(SwipeToReply()).attachToRecyclerView(list)
		root.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
		composer()
		Events.add(live)
		Outbox.add(outbox)
		showOutbox()
		load()
	}

	/** Right against the back arrow: picture, name and state; a tap opens the profile.
	 *  Then favourite, photos and albums, call, menu. */
	private fun head() {
		val bar = NavBar(this)
		nav = bar
		bar.left.addView(backArrow { finish() }.apply { setPadding(dp(12), 0, dp(10), dp(5)) })
		val picture = FrameLayout(this)
		headPicture = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipRounded(dp(6).toFloat(), T.surface2) }
		picture.addView(headPicture, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER_VERTICAL))
		headDot = View(this).apply { background = rounded(T.online, dp(5).toFloat()) }
		picture.addView(headDot, FrameLayout.LayoutParams(dp(10), dp(10), Gravity.CENTER_VERTICAL).apply { leftMargin = dp(25); topMargin = dp(12) })
		headPlane = ImageView(this)
		picture.addView(headPlane, FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER_VERTICAL).apply { leftMargin = dp(22); topMargin = dp(12) })
		bar.left.addView(picture, LinearLayout.LayoutParams(dp(42), MATCH))
		val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
		headTitle = label("", 16f, T.text).apply { typeface = RowCell.MEDIUM; setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; includeFontPadding = false }
		headState = label("", 12f, T.muted).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; includeFontPadding = false; setPadding(0, dp(2), 0, 0) }
		texts.addView(headTitle); texts.addView(headState)
		bar.left.addView(texts, LinearLayout.LayoutParams(resources.displayMetrics.widthPixels - dp(42 + 40 + 4 * 36), MATCH))
		for (v in listOf(picture, texts)) v.setOnClickListener { openProfile(profile) }
		favorite = People.favorite(profile) ?: false
		fun put(name: String, label: String, color: Int = T.accent, run: () -> Unit) = barIcon(name, color, label, run).also {
			it.setPadding(dp(6), dp(12), dp(6), dp(12)); bar.right.addView(it, LinearLayout.LayoutParams(dp(36), MATCH))
		}
		star = put("star", L("Favorite")) { toggleFavorite() }
		put("images", L("Photos and albums")) { startActivity(Intent(this, ReceivedPhotosActivity::class.java).putExtra("conversation", conversation).putExtra("profile", profile).putExtra("name", name)) }
		put("call", L("Video call")) { Calls.call(this, profile, name) }
		put("dots", L("More")) { menu() }
		root.addView(bar, LinearLayout.LayoutParams(MATCH, dp(NavBar.HEIGHT)))
		root.addView(View(this).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1))
		paintStar()
		paintHead()
	}

	private fun idle() = name.ifEmpty { L("Chat") }
	private fun paintStar() = star.setImageDrawable(icon(if (favorite) "star-on" else "star", if (favorite) T.star else T.accent))

	private fun paintHead() {
		val online = People.isOnline(person)
		val hash = person?.str("mediaHash").orEmpty()
		Img.load(headPicture, if (hash.isEmpty()) null else Img.thumb(hash), Img.noPhoto(this), dp(40))
		val visiting = People.visiting(profile)
		headDot.visibility = if (online && !visiting) View.VISIBLE else View.GONE
		headPlane.visibility = if (visiting) View.VISIBLE else View.GONE
		if (visiting) headPlane.setImageDrawable(icon("plane", if (online) T.online else T.offline))
		headTitle.text = idle()
		val state = busy ?: if (theyType) L("typing…") else
			listOf(if (online) L("Online") else "", if (person.given("distance")) People.distance(person.num("distance")) else "").filter { it.isNotEmpty() }.joinToString(" · ")
		headState.text = state
		headState.visibility = if (state.isEmpty()) View.GONE else View.VISIBLE
		headState.setTextColor(if (busy != null || theyType) T.accent else T.muted)
	}

	private fun busy(what: String?) { busy = what; paintHead() }

	/** Just blocked: back to their profile, now the Blocked page with Unblock, so it can be undone
	 *  at once (iPhone too). The one below if it is open, otherwise in the place of the chat. */
	private fun backToBlockedProfile() {
		val below = Screens.backTo { it is ProfileActivity && it.shownProfile() == profile } as? ProfileActivity
		if (below != null) { below.blockedNow(); return }
		ProfileActivity.order = emptyList()   // that profile alone, no neighbours
		startActivity(Intent(this, ProfileActivity::class.java).putExtra("id", profile).putExtra("blocked", true))
		finish()
	}

	private fun menu() {
		dialog().setItems(arrayOf(L("Hide from my grid"), L("Block"), L("Report"))) { _, i ->
			when (i) { 0 -> Actions.hide(this, profile, name); 1 -> Actions.block(this, profile, name) { backToBlockedProfile() }; else -> Actions.report(this, profile, name, true) }
		}.show()
	}

	private fun composer() {
		// The message being answered, above the field.
		replyBar = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(16), 0, dp(4), 0)
			visibility = View.GONE
		}
		replyLabel = label("", 13f, T.muted).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END }
		replyBar.addView(replyLabel, LinearLayout.LayoutParams(0, WRAP, 1f))
		replyBar.addView(label("✕", 17f, T.accent).apply { gravity = Gravity.CENTER; contentDescription = L("Cancel"); setOnClickListener { cancelReply() } }, LinearLayout.LayoutParams(dp(40), dp(34)))
		root.addView(View(this).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1))
		root.addView(replyBar, LinearLayout.LayoutParams(MATCH, dp(34)))

		// Everything that can be sent, in one row above the text (as on the iPhone).
		val tools = LinearLayout(this).apply { setBackgroundColor(T.surface); setPadding(dp(4), dp(2), dp(4), 0) }
		val all = listOfNotNull<Triple<String, String, () -> Unit>>(
			Triple("image", L("Photo"), { pickPhotos() }),
			Triple("album", L("Share an album"), { shareAlbum() }),
			if (Prefs.p.getBoolean("fg.giphy.off", false)) null else Triple("gif", L("GIF"), { gif() }),
			Triple("sticker", L("Gaymoji"), { gaymoji() }),
			Triple("phrases", L("Saved phrases"), { phrases() }),
			Triple("here", L("My location"), { sendLocation() }),
			Triple("mic-line", L("Voice message"), { record() }))
		for ((ic, what, run) in all) tools.addView(barIcon(ic, T.muted, what, run).apply { setPadding(0, dp(8), 0, dp(8)) }, LinearLayout.LayoutParams(0, dp(40), 1f))
		root.addView(tools, LinearLayout.LayoutParams(MATCH, WRAP))
		val row = LinearLayout(this).apply {
			gravity = Gravity.BOTTOM
			setBackgroundColor(T.surface)
			setPadding(dp(10), dp(2), dp(10), dp(8))
		}
		input = field(L("Message")).apply {
			inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
			setSingleLine(false)
			maxLines = 8
			minimumHeight = dp(38)
			background = rounded(T.field, dp(18).toFloat(), dp(1), T.border)
			setPadding(dp(14), dp(8), dp(14), dp(8))
			// Announce typing to the other person (throttled), unless turned off.
			addTextChangedListener(typed { t -> sendButton.alpha = if (t.isEmpty()) 0.45f else 1f })
		}
		row.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))
		sendButton = ImageView(this).apply {
			setImageDrawable(icon("send", T.accentText))
			background = rounded(T.accent, dp(19).toFloat())
			setPadding(dp(9), dp(9), dp(9), dp(9))
			alpha = 0.45f
			contentDescription = L("Send")
			setOnClickListener { sendText() }
		}
		row.addView(sendButton, LinearLayout.LayoutParams(dp(38), dp(38)).apply { leftMargin = dp(8) })
		root.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
	}

	private var shownOnce = false

	override fun onResume() {
		super.onResume()
		// Back in the app (or from another screen): what came meanwhile, without holes (as in Open Grind rc.3).
		if (shownOnce) load(true) else shownOnce = true
		open = conversation
		Notify.clear(this, conversation)
		// Changed on the profile meanwhile: the star follows.
		People.favorite(profile)?.let { if (it != favorite) { favorite = it; paintStar() } }
		Net.main.removeCallbacks(askRead)
		Net.main.postDelayed(askRead, 8000)
	}

	override fun onPause() {
		super.onPause()
		Net.main.removeCallbacks(askRead)
		if (open == conversation) open = ""
	}

	override fun onDestroy() {
		Events.remove(live)
		Outbox.remove(outbox)
		for (url in openedOnce.values) Img.forget(url)
		super.onDestroy()
	}

	// MARK: Data

	/** One per messageId, oldest first. A new message of mine takes the place of the
	 *  oldest one of its type still being sent. */
	private fun ingest(new: List<JSONObject>, settle: Boolean = true) {
		val byId = LinkedHashMap<String, JSONObject>()
		for (m in messages) byId[m.str("messageId")] = m
		for (m in new.asReversed()) {
			val mid = m.str("messageId")
			if (mid.isEmpty()) continue
			if (settle && !byId.containsKey(mid) && m.str("senderId") == me)
				messages.firstOrNull { state(it) == "sending" && byId.containsKey(it.str("messageId")) && it.str("type") == m.str("type") && m.num("timestamp") >= it.num("timestamp") - 60000 }?.let { settled.add(it.str("messageId")); byId.remove(it.str("messageId")) }
			byId[mid] = m
		}
		messages.clear()
		messages.addAll(byId.values.sortedBy { it.num("timestamp") })
	}

	private fun state(m: JSONObject): String? = m.optString("fgState").ifEmpty { null }
	private fun newestStored() = messages.lastOrNull { state(it) == null }
	private fun oldestKey() = messages.firstOrNull { state(it) == null }?.str("messageId").orEmpty()
	private fun atBottom() { if (messages.isNotEmpty()) list.scrollToPosition(messages.size - 1) }

	private fun load(stay: Boolean = false) {
		if (conversation.isEmpty()) return
		Net.req("GET", "/v5/chat/conversation/$conversation/message?profile=true") { r ->
			// Like iOS: a fresh conversation can answer 404/400 with nothing — just
			// show it empty. Only a 403 is worth telling the user about.
			if (r.error != null && r.status != 404) {
				if (r.status == 403) alert(L("Conversation unavailable"))
				return@req
			}
			val got = r.json.objects("messages")
			// More came meanwhile than one page holds: the newest page does not meet what is shown,
			// so what is shown is dropped and the thread starts again from this page (older ones
			// come back by scrolling up) rather than keeping a hole in the middle.
			val known = messages.filter { state(it) == null }
			if (stay && known.isNotEmpty() && got.isNotEmpty() && got.none { g -> known.any { it.str("messageId") == g.str("messageId") } } &&
				got.minOf { it.num("timestamp") } > known.maxOf { it.num("timestamp") }) {
				messages.removeAll { state(it) == null }
				pageKey = ""; noMore = false
			}
			ingest(got)
			askShares()
			if (pageKey.isEmpty()) { pageKey = oldestKey(); noMore = got.isEmpty() }
			lastRead = maxOf(lastRead, r.json.num("lastReadTimestamp"))
			(r.json.at("profile") as? JSONObject)?.let { p -> person = p; if (name.isEmpty()) name = p.str("name"); paintHead() }
			list.adapter?.notifyDataSetChanged()
			if (!stay) atBottom()
			newestStored()?.let { markRead(it.str("messageId")) }
		}
	}

	private fun loadOlder(done: (() -> Unit)? = null) {
		if (loadingOlder && done != null) { Net.main.postDelayed(done, 400); return }   // already on its way: look again shortly
		if (loadingOlder || noMore || pageKey.isEmpty()) { done?.invoke(); return }
		loadingOlder = true
		Net.req("GET", "/v5/chat/conversation/$conversation/message?profile=true&pageKey=" + Uri.encode(pageKey)) { r ->
			loadingOlder = false
			val older = r.json.objects("messages")
			val before = messages.size
			if (r.error != null) { done?.invoke(); return@req }   // tried again at the next scroll
			ingest(older)
			if (older.isEmpty() || messages.size == before) { noMore = true; done?.invoke(); return@req }
			pageKey = oldestKey()
			// The rows added above do not move those on screen.
			val lm = list.layoutManager as LinearLayoutManager
			val first = lm.findFirstVisibleItemPosition().coerceAtLeast(0)
			val top = lm.findViewByPosition(first)?.top ?: 0
			list.adapter?.notifyDataSetChanged()
			lm.scrollToPositionWithOffset(first + messages.size - before, top)
			done?.invoke()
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
		paintHead()
	}

	// My own typing is not announced: Grindr refuses it in many conversations (403), and it told the other side what I was doing.

	private fun event(type: String, payload: JSONObject) {
		// The live connection back after a cut: messages sent during it are asked for.
		if (type == "fg.ws_state") { if (payload.optBoolean("connected")) load(true); return }
		val m = Events.message(payload)
		if (m.str("conversationId") != conversation) return
		val fromMe = m.str("profileId") == me
		when {
			type == "chat.v1.typing_status" -> if (!fromMe) setTheyTyping(m.str("status") == "Typing")
			type == "chat.v1.conversation_read" -> if (!fromMe) { lastRead = maxOf(lastRead, m.num("timestamp")); list.adapter?.notifyDataSetChanged() }
			type == "chat.v1.message_deleted" -> {
				messages.removeAll { it.str("messageId") == m.str("messageId") }
				list.adapter?.notifyDataSetChanged()
				load(true)
			}
			type.startsWith("chat.v1.message") -> {
				if (m.str("messageId").isEmpty()) return
				ingest(listOf(m))
				list.adapter?.notifyDataSetChanged()
				atBottom()
				if (m.str("senderId") != me) {
					setTheyTyping(false)
					if (open == conversation) { markRead(m.str("messageId")); Sounds.arrived(this) }
				}
			}
		}
	}

	private fun toggleFavorite() {
		val on = !favorite
		star.isEnabled = false
		Reach.act(profile, { cb -> Net.req(if (on) "POST" else "DELETE", "/v3/me/favorites/$profile", done = cb) }) { r, far ->
			star.isEnabled = true
			if (r.error != null) { alert(L("Could not update favorites"), if (far) Reach.message() else r.error); return@act }
			favorite = on
			People.setFavorite(profile, on)
			paintStar()
		}
	}

	// MARK: Sending

	private fun sendText() {
		val text = input.text.toString().trim()
		if (text.isEmpty() || profile.isEmpty()) return
		input.setText("")
		send("Text", mapOf("text" to text))
	}

	/** Shown at once as "Sending…", then handed to the outbox: it goes on after the conversation is
	 *  closed, and a message that could not leave (offline) leaves by itself later. The stored one
	 *  takes its place. */
	private fun send(type: String, body: Map<String, Any>, preview: JSONObject? = null) {
		val quoted = replyingTo
		cancelReply()
		Sounds.play(this, "sent")
		val item = JSONObject().put("ref", UUID.randomUUID().toString()).put("conversation", conversation).put("profile", profile)
			.put("type", type).put("body", JSONObject(body)).put("timestamp", System.currentTimeMillis())
		if (preview != null) item.put("preview", preview)
		if (quoted != null) item.put("quoted", quoted)
		Outbox.send(item)
		atBottom()
	}

	/** The outbox's messages for this conversation, as rows (in place of those shown before). */
	private fun showOutbox() {
		messages.removeAll { state(it) != null }
		for (o in Outbox.of(conversation)) {
			val ref = o.optString("ref")
			if (ref in settled) continue
			val body = o.optJSONObject("body") ?: JSONObject()
			val row = JSONObject().put("messageId", ref).put("senderId", me).put("type", o.optString("type"))
				.put("body", o.optJSONObject("preview") ?: body).put("timestamp", o.optLong("timestamp"))
				.put("fgState", o.optString("state", "sending")).put("fgBody", body)
			o.optJSONObject("preview")?.let { row.put("fgPreview", it) }
			o.optJSONObject("quoted")?.let { row.put("replyToMessage", it) }
			if (o.has("why")) row.put("fgWhy", o.optString("why"))
			if (o.has("status")) row.put("fgStatus", o.optInt("status"))
			messages.add(row)
		}
		messages.sortBy { it.num("timestamp") }
		list.adapter?.notifyDataSetChanged()
	}

	private fun fromOutbox(ref: String, stored: JSONObject?) {
		if (stored == null) { showOutbox(); return }
		settled.remove(ref)
		val i = row(ref); if (i >= 0) messages.removeAt(i)
		if (stored.str("messageId").isEmpty()) { load(); return }
		ingest(listOf(stored), false)
		list.adapter?.notifyDataSetChanged()
		atBottom()
	}

	private fun row(messageId: String) = messages.indexOfFirst { it.str("messageId") == messageId }

	private fun offerHondurasForViewOnce(ref: String) {
		val alreadyOn = Honduras.enabled
		dialog()
			.setTitle(L("View-once limited"))
			.setMessage(if (alreadyOn) L("Grindr returned 402 even with Honduras on. Retry?")
				else L("Grindr limits view-once photos on free accounts. Turn on \"Unsend for everyone (Honduras)\" for this send and retry? It violates Grindr's Terms of Service; the switch warns about it in Me → Privacy."))
			.setNegativeButton(L("Cancel"), null)
			.setPositiveButton(if (alreadyOn) L("Retry") else L("Turn on and retry")) { _, _ ->
				if (!alreadyOn) Honduras.enabled = true
				// Re-sent wrapped: refresh(Honduras) → send → refresh(nil), the same message in the outbox.
				Honduras.wrap({ done -> Outbox.retry(ref) { done() } }, then = {})
			}
			.show()
	}

	/** Not sent yet: refused by Grindr (the way to send it again), or waiting for the network (it
	 *  leaves by itself; it can also be sent now, or deleted). */
	private fun retry(m: JSONObject) {
		val ref = m.str("messageId")
		val waiting = state(m) == "waiting"
		dialog().setTitle(if (waiting) L("Waiting for the network") else L("Not sent"))
			.setMessage(if (waiting) L("It will be sent by itself as soon as the phone is back online.") else m.optString("fgWhy").ifEmpty { null })
			.setPositiveButton(L("Send again")) { _, _ ->
				// 402 on a view-once: Grindr limits them on free accounts; the Honduras bypass is offered.
				if (m.optInt("fgStatus") == 402 && m.str("type") == "ExpiringImage") offerHondurasForViewOnce(ref) else Outbox.retry(ref)
			}
			.setNeutralButton(L("Delete")) { _, _ -> Outbox.delete(ref) }
			.setNegativeButton(L("Cancel"), null).show()
	}

	// MARK: Photos

	// The attach "Photo" button opens Grindr's saved photos (the drawer), with
	// an Add tile for a new one from the device — like the iPhone app.
	private fun pickPhotos() {
		PrivatePhotosActivity.conversation = conversation
		PrivatePhotosActivity.onResult = { mediaIds, viewOnce, addNew ->
			if (addNew) pickFromDevice()
			else mediaIds.forEachIndexed { i, id ->
				Net.main.postDelayed({
					if (!isFinishing) {
						if (viewOnce) send("ExpiringImage", mapOf("mediaId" to id, "expiring" to true))
						else send("Image", mapOf("mediaId" to id))
					}
				}, i * 600L)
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
		if (i >= uris.size) { busy(null); return }
		busy(if (uris.size > 1) L("Sending…") + " ${i + 1} / ${uris.size}" else L("Sending…"))
		Net.bg {
			val jpeg = try { jpegBytes(uris[i]) } catch (e: Throwable) { null }
			val raw = if (jpeg == null) "" else try {
				Core.upload("POST", "/v5/chat/media/upload?takenOnGrindr=false", "image/jpeg", jpeg, true)
			} catch (e: Throwable) { "" }
			val r = Net.finish(raw)
			val mediaId = r.json.num("mediaId").toLong()
			Net.ui {
				// The conversation may have been closed meanwhile: the upload goes on, without a window to show.
				if (r.error != null || mediaId == 0L) { busy(null); if (!isFinishing && !isDestroyed) alert(L("Upload failed"), r.error); return@ui }
				else if (viewOnce) send("ExpiringImage", mapOf("mediaId" to mediaId, "expiring" to true))
				else send("Image", mapOf("mediaId" to mediaId), preview = JSONObject().put("mediaId", mediaId).put("url", r.json.str("url")))
				uploadNext(uris, i + 1, viewOnce)
			}
		}
	}

	// MARK: What a message says

	/** When each album shared in this conversation stops being shared (ms, 0: permanent), from
	 *  Grindr's list of the albums this person shares with me: the message's own date is not that. */
	private val albumEnds = HashMap<String, Long>()
	private var sharesAsked = false

	private fun askShares() {
		if (sharesAsked || profile.isEmpty() || messages.none { isAlbum(it.str("type")) }) return
		sharesAsked = true
		Net.req("GET", "/v2/albums/shares/$profile") { r ->
			for (a in r.json.objects("albums")) {
				val end = a.num("expiresAt").takeIf { it > 0 } ?: a.num("shareExpiresAt")
				albumEnds[a.str("albumId")] = end.toLong()
			}
			list.adapter?.notifyDataSetChanged()
		}
	}

	/** The album's end if known (from the list of shares); null when not known. */
	private fun albumEnd(m: JSONObject): Long? = albumEnds[m.str("body.albumId")]

	private fun isAlbum(type: String) = (type.startsWith("Album") || type.startsWith("ExpiringAlbum")) && !type.startsWith("AlbumContent")
	private fun unsent(m: JSONObject) = m.flag("unsent") || m.str("type") == "Retract"

	/** Lists never carry the address of a view-once photo; "viewed" and "viewsRemaining"
	 *  say whether it can still be asked for. */
	private fun canOpen(m: JSONObject) = !m.flag("body.viewed") && (m.at("body.viewsRemaining") !is Number || m.num("body.viewsRemaining") > 0)

	private fun summary(m: JSONObject): String {
		val type = m.str("type")
		return when {
			unsent(m) -> L("Message unsent")
			type == "Text" -> m.str("body.text")
			type == "ExpiringImage" -> when {
				openedOnce.containsKey(m.str("messageId")) -> L("📷 View-once photo — tap to view again")
				m.str("senderId") == me || canOpen(m) -> L("📷 View-once photo — tap to view")
				else -> L("📷 View-once photo (opened)")
			}
			type == "AlbumContentReply" -> "🗂 " + m.str("body.albumContentReply")
			type == "AlbumContentReaction" -> L("🔥 Reacted to an album photo")
			isAlbum(type) -> when {
				// Its real time left, from the list of shares, before it is opened.
				(albumEnd(m) ?: 0L) > System.currentTimeMillis() -> "⏳ " + Lf("Ephemeral album: %@ left — tap to open", AlbumCache.left(albumEnd(m)!! - System.currentTimeMillis()))
				albumEnd(m) == null && type.startsWith("ExpiringAlbum") -> L("⏳ Ephemeral album — tap to open")
				m.given("body.isViewable") && !m.flag("body.isViewable") -> L("🗂 Album (no longer shared)")
				else -> L("🗂 Album — tap to open")
			}
			type == "Location" -> L("📍 Location — tap to open in Maps")
			type == "Audio" -> L("🎤 Voice message — tap to play")
			type == "Video" || type == "NonExpiringVideo" -> L("🎬 Video — tap to play")
			type == "Giphy" -> "GIF"
			type == "Image" -> L("📷 Photo")
			type == "ProfilePhotoReply" -> m.str("body.photoContentReply")
			type == "RightNowRequest" -> L("💦 Right Now request")
			type == "VideoCall" -> { val s = m.num("body.videoCallDuration").toInt(); L("📹 Video call") + if (s > 0) " · %d:%02d".format(s / 60, s % 60) else "" }
			type == "StoryReply" -> L("Replied to a story:") + " " + m.str("body.text")
			else -> MessagesTab.typeLabel(type)
		}
	}

	private fun textOf(m: JSONObject) = translations[m.str("messageId")]?.let { "${summary(m)}\n\n🌐 $it" } ?: summary(m)

	/** Picture URL for a bubble (imageFor: on the iPhone). */
	private fun mediaUrl(m: JSONObject): String {
		if (unsent(m)) return ""
		val type = m.str("type")
		return when {
			type == "Image" -> m.str("body.url")
			type == "Giphy" -> m.str("body.stillPath").ifEmpty { m.str("body.urlPath") }
			type == "Gaymoji" -> m.str("body.imageHash").removePrefix("gaymoji/").let { if (it.isEmpty()) "" else "https://cdns.grindr.com/grindr/chat/gaymoji/" + Uri.encode(it, "/") }
			type == "ProfilePhotoReply" -> m.str("body.imageHash").let { if (it.isEmpty()) "" else Img.thumb(it) }
			isAlbum(type) -> m.str("body.coverUrl")
			else -> ""
		}
	}

	/** The exact time under each message, as the app's language writes it (14:05, 2:05 PM…); the day is in the thread. */
	private val timeFormat = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, java.util.Locale.forLanguageTag(Strings.code))
	private val dayFormat = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.forLanguageTag(Strings.code), "dMMMyyyy"), java.util.Locale.forLanguageTag(Strings.code))

	/** The date above the first message of a day: today, yesterday, or the day itself. */
	private fun dayAt(i: Int): String? {
		val t = messages[i].num("timestamp").toLong()
		fun key(ms: Long) = java.util.Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(java.util.Calendar.YEAR) * 1000 + it.get(java.util.Calendar.DAY_OF_YEAR) }
		if (i > 0 && key(messages[i - 1].num("timestamp").toLong()) == key(t)) return null
		val now = System.currentTimeMillis()
		return when (key(t)) { key(now) -> L("Today"); key(now - 86400000L) -> L("Yesterday"); else -> dayFormat.format(java.util.Date(t)) }
	}

	private fun quoteOf(m: JSONObject): String? {
		val q = m.optJSONObject("replyToMessage") ?: return null
		if (unsent(m)) return null
		return (if (q.str("senderId") == me) L("You") else idle()) + " : " + summary(q)
	}

	/** "Read" goes under my newest message only. */
	private fun showsRead(i: Int): Boolean {
		val m = messages[i]
		return i == messages.size - 1 && lastRead > 0 && m.str("senderId") == me && !unsent(m) && state(m) == null && m.num("timestamp") <= lastRead
	}

	// MARK: Replies and menu

	private fun reply(m: JSONObject) {
		if (state(m) != null || unsent(m)) return
		replyingTo = m
		replyLabel.text = "↩︎ " + (if (m.str("senderId") == me) L("You") else idle()) + " : " + summary(m).replace('\n', ' ')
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

	/** 🔥 on a received message that has no reaction yet (also with two quick taps). */
	private fun react(m: JSONObject) {
		if (state(m) != null || unsent(m) || m.str("senderId") == me || m.values("reactions").isNotEmpty()) return
		Net.req("POST", "/v4/chat/message/reaction", mapOf("conversationId" to conversation, "messageId" to m.str("messageId"), "reactionType" to 1)) { load(true) }
	}

	private fun menu(m: JSONObject) {
		if (state(m) == "failed" || state(m) == "waiting") { retry(m); return }
		if (state(m) != null) return
		val items = ArrayList<Pair<String, () -> Unit>>()
		val mid = m.str("messageId")
		val mine = m.str("senderId") == me
		val body = mapOf("conversationId" to conversation, "messageId" to mid)
		if (!unsent(m)) items.add(L("Reply") to { reply(m) })
		if (m.str("type") == "Text" && !unsent(m)) {
			items.add(L("Copy") to { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("", m.str("body.text"))) })
			items.add(L("Add to saved phrases") to { Phrases.add(m.str("body.text")) })
			if (!mine && !translations.containsKey(mid)) items.add(L("Translate") to {
				Net.req("POST", "/v5/chat/translate", body + ("targetLanguageCode" to Strings.code.substringBefore("-"))) { r ->
					val text = r.json.str("translatedText")
					if (r.error != null || text.isEmpty()) alert(L("Translation unavailable"), if (r.status == 402 || r.status == 403) L("Grindr keeps translation for its subscribers.") else r.error)
					else { translations[mid] = text; list.adapter?.notifyDataSetChanged() }
				}
			})
		}
		if (m.str("type") == "Image" && m.str("body.url").isNotEmpty() && !unsent(m)) items.add(L("Save the photo") to {
			if (Media.canSave(this)) Net.bg { val ok = Media.bytes(m.str("body.url"))?.let { Media.save(this, it, false) } == true; Net.ui { toast(if (ok) L("Saved to Photos") else L("Could not save")) } }
		})
		if (m.str("type") == "Audio" && !unsent(m)) items.add(L("Save the voice message") to {
			if (Media.canSave(this)) voiceOf(m) { f ->
				val who = if (mine) L("Me") else name.ifEmpty { L("Someone") }
				val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.US).format(java.util.Date(m.num("timestamp").toLong()))
				Net.bg { val ok = Media.saveAudio(this, f.readBytes(), L("Voice message") + " " + who + " " + stamp); Net.ui { toast(if (ok) L("Saved") else L("Not saved")) } }
			}
		})
		if (!mine && !unsent(m) && m.values("reactions").isEmpty()) items.add(L("🔥 React") to { react(m) })
		if (mine && !unsent(m)) items.add(L("Unsend for everyone") to {
			// Confirmation (mirrors Open Grind), sent once the user confirms. With Honduras on:
			// refresh(Honduras) → unsend → refresh(nil). With it off: unsend straight, 402 falls back.
			confirm(L("Unsend for everyone?"), L("Unsend"), L("The message is removed from the other person's conversation too. This can't be undone.")) {
				Honduras.wrap({ done ->
					Net.req("POST", "/v4/chat/message/unsend", body) { r ->
						if (r.status == 402) alert(L("Unsend for everyone"), L("Grindr keeps this for its subscribers. You can still delete the message for yourself, or turn on \"Unsend for everyone (Honduras)\" in Me → Privacy."))
						else if (r.error != null) alert(L("Failed"), r.error)
						done()
					}
				}, then = { load(true) })
			}
		})
		items.add(L("Delete for me") to {
			Net.req("POST", "/v4/chat/message/delete", body) { r ->
				if (r.error != null) { alert(L("Failed"), r.error); return@req }
				messages.removeAll { it.str("messageId") == mid }
				list.adapter?.notifyDataSetChanged()
			}
		})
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
			return if (state(m) != null || unsent(m)) 0 else ItemTouchHelper.RIGHT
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

	/** Date, bubble (quote, picture, text, voice), then time and state under it. */
	private class Bubble(ctx: Context) : RecyclerView.ViewHolder(LinearLayout(ctx)) {
		val row = itemView as LinearLayout
		val day = ctx.label("", 12f, T.muted).apply { gravity = Gravity.CENTER; typeface = RowCell.MEDIUM; setPadding(0, ctx.dp(8), 0, ctx.dp(4)) }
		val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
		val quoteRow = LinearLayout(ctx).apply { setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), 0) }
		val quoteBar = View(ctx)
		val quote = ctx.label("", 13f, T.muted).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(ctx.dp(7), 0, 0, 0) }
		val photo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val text = ctx.label("", 16f, T.text).justified().apply { setPadding(ctx.dp(12), ctx.dp(9), ctx.dp(12), ctx.dp(10)) }
		val voice = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dp(8), 0, ctx.dp(10), 0) }
		val play = ImageView(ctx).apply { setPadding(ctx.dp(5), ctx.dp(5), ctx.dp(5), ctx.dp(5)) }
		val bar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
		val length = ctx.label("", 12f, T.text).apply { gravity = Gravity.END }
		val time = ctx.label("", 10f, T.muted)

		init {
			row.orientation = LinearLayout.VERTICAL
			row.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
			row.setPadding(ctx.dp(10), ctx.dp(4), ctx.dp(10), 0)
			row.addView(day, LinearLayout.LayoutParams(MATCH, WRAP))
			quoteRow.addView(quoteBar, LinearLayout.LayoutParams(ctx.dp(3), MATCH))
			quoteRow.addView(quote)
			box.addView(quoteRow)
			box.addView(photo, LinearLayout.LayoutParams(ctx.dp(200), ctx.dp(200)))
			box.addView(text)
			voice.addView(play, LinearLayout.LayoutParams(ctx.dp(30), ctx.dp(30)))
			voice.addView(bar, LinearLayout.LayoutParams(0, ctx.dp(16), 1f).apply { leftMargin = ctx.dp(8); rightMargin = ctx.dp(6) })
			voice.addView(length, LinearLayout.LayoutParams(ctx.dp(42), WRAP))
			box.addView(voice, LinearLayout.LayoutParams(ctx.dp(220), ctx.dp(46)))
			row.addView(box, LinearLayout.LayoutParams(WRAP, WRAP))
			row.addView(time, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(ctx.dp(4), ctx.dp(4), ctx.dp(4), ctx.dp(4)) })
		}
	}

	private inner class Adapter : RecyclerView.Adapter<Bubble>() {
		override fun getItemCount() = messages.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Bubble {
			val b = Bubble(parent.context)
			// One tap opens, two quick taps react, a long press shows the menu.
			val taps = GestureDetector(this@ChatActivity, object : GestureDetector.SimpleOnGestureListener() {
				private fun m() = messages.getOrNull(b.adapterPosition)
				override fun onDown(e: MotionEvent) = true
				override fun onSingleTapConfirmed(e: MotionEvent): Boolean { m()?.let { tapped(it) }; return true }
				override fun onDoubleTap(e: MotionEvent): Boolean { m()?.let { react(it) }; return true }
				override fun onLongPress(e: MotionEvent) { b.box.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); m()?.let { menu(it) } }
			})
			@Suppress("ClickableViewAccessibility")
			b.box.setOnTouchListener { _, e -> taps.onTouchEvent(e) }
			b.box.clipToOutline = true
			return b
		}

		override fun onBindViewHolder(b: Bubble, position: Int) {
			val m = messages[position]
			val mine = m.str("senderId") == me
			val type = m.str("type")
			val gone = unsent(m)
			val state = state(m)
			val day = dayAt(position)
			b.day.text = day.orEmpty()
			b.day.visibility = if (day == null) View.GONE else View.VISIBLE
			val side = if (mine) Gravity.END else Gravity.START
			(b.box.layoutParams as LinearLayout.LayoutParams).gravity = side
			(b.time.layoutParams as LinearLayout.LayoutParams).gravity = side
			val fill = if (mine) T.accent else T.received
			val ink = if (mine) T.accentText else T.receivedText
			fun faded(alpha: Int) = (ink and 0x00FFFFFF) or (alpha shl 24)
			b.box.background = rounded(fill, dp(16).toFloat())
			b.box.alpha = if (state != null) 0.6f else 1f
			val inner = (resources.displayMetrics.widthPixels * 0.72).toInt()

			val quote = quoteOf(m)
			b.quoteRow.visibility = if (quote == null) View.GONE else View.VISIBLE
			if (quote != null) {
				b.quote.text = quote
				b.quote.setTextColor(faded(0xB3))
				b.quote.maxWidth = inner - dp(27)
				b.quoteBar.background = rounded(faded(0x80), dp(2).toFloat())
				val qid = m.optJSONObject("replyToMessage")?.str("messageId").orEmpty()
				b.quoteRow.setOnClickListener { jumpTo(qid) }
			}
			val url = mediaUrl(m)
			b.photo.visibility = if (url.isEmpty()) View.GONE else View.VISIBLE
			if (url.isNotEmpty()) {
				b.photo.setBackgroundColor(if (type == "Gaymoji") 0 else T.surface2)
				Img.load(b.photo, url, null, dp(240))
			}
			val audio = type == "Audio" && !gone
			b.voice.visibility = if (audio) View.VISIBLE else View.GONE
			if (audio) {
				val tint = android.content.res.ColorStateList.valueOf(ink)
				b.bar.progressTintList = tint
				b.bar.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(faded(0xA0))
				b.length.setTextColor(ink)
				showVoice(m, b, ink)
			}
			// A picture speaks for itself, except an album and an answer to a profile photo.
			val withText = !audio && (url.isEmpty() || type == "ProfilePhotoReply" || isAlbum(type))
			b.text.visibility = if (withText) View.VISIBLE else View.GONE
			if (withText) {
				b.text.maxWidth = if (url.isEmpty()) inner else dp(200)
				b.text.text = textOf(m)
				b.text.setTextColor(if (gone) (if (mine) faded(0x99) else T.muted) else ink)
			}

			val line = Rich(this@ChatActivity)
			line.text(when (state) { "sending" -> L("Sending…"); "failed" -> "⚠️ " + L("Not sent, tap to try again"); "waiting" -> "⏳ " + L("Waiting for the network"); else -> timeFormat.format(java.util.Date(m.num("timestamp").toLong())) })
			if (m.values("reactions").isNotEmpty()) line.text("  🔥")
			if (showsRead(position)) line.text("  ").icon("checks", T.read).text(" " + L("Read"), T.read)
			b.time.text = line.done()
		}
	}

	// MARK: Opening what was sent

	private fun tapped(m: JSONObject) {
		if (state(m) == "failed" || state(m) == "waiting") { retry(m); return }
		if (state(m) != null || unsent(m)) return
		val mine = m.str("senderId") == me
		val type = m.str("type")
		when {
			type == "Image" -> openPhoto(m)
			type == "ExpiringImage" -> openOnce(m)
			type == "Location" -> if (m.given("body.lat") && m.given("body.lon")) Maps.open(this, m.num("body.lat"), m.num("body.lon"), name)
			type == "Audio" -> toggleVoice(m)
			type == "Video" || type == "NonExpiringVideo" -> openVideo(m)
			isAlbum(type) -> m.str("body.albumId").takeIf { it.isNotEmpty() }?.let {
				startActivity(Intent(this, AlbumActivity::class.java).putExtra("id", it).putExtra("mine", mine).putExtra("title", if (mine) L("Album") else idle()).putExtra("owner", if (mine) "" else profile).putExtra("ownerName", name)
					// Ephemeral from what Grindr says of the share (a permanent album is not, whatever the message's date).
					.putExtra("ephemeral", albumEnd(m)?.let { it > 0 } ?: type.startsWith("ExpiringAlbum")).putExtra("expires", albumEnd(m) ?: 0L))
			}
		}
	}

	/** The ordinary photos sent by the same person, swiped from one to the next; saving allowed. */
	private fun openPhoto(m: JSONObject) {
		val sender = m.str("senderId")
		val photos = photosFrom(sender)
		if (photos.isEmpty()) return
		// Swiped back past the first: older photos, fetched from further up the conversation.
		var first = photos.first().str("messageId")
		PhotoViewerActivity.older = { found ->
			photosBefore(first, sender, 8) { more ->
				if (more.isNotEmpty()) first = more.first().str("messageId")
				found(more.map { it.str("body.url") })
			}
		}
		startActivity(Intent(this, PhotoViewerActivity::class.java).putStringArrayListExtra("urls", ArrayList(photos.map { it.str("body.url") }))
			.putExtra("index", photos.indexOf(m).coerceAtLeast(0)).putExtra("save", true))
	}

	/** Ordinary photos of the conversation sent by the same person, oldest first (view-once apart). */
	private fun photosFrom(sender: String) = messages.filter { state(it) == null && !unsent(it) && it.str("type") == "Image" && it.str("senderId") == sender && it.str("body.url").isNotEmpty() }

	/** Goes back through the conversation until it meets older photos (FGChatViewController photosBefore). */
	private fun photosBefore(messageId: String, sender: String, tries: Int, found: (List<JSONObject>) -> Unit) {
		val more = photosFrom(sender).takeWhile { it.str("messageId") != messageId }
		if (more.isNotEmpty() || tries <= 0 || noMore || pageKey.isEmpty() || isFinishing) { found(more); return }
		loadOlder { photosBefore(messageId, sender, tries - 1, found) }
	}

	// The address is asked once, at the first opening; the picture (kept by Img) can then be
	// seen again until this conversation is closed. My own always open.
	private val openedOnce = HashMap<String, String>()

	private fun showOnce(url: String) {
		startActivity(Intent(this, PhotoViewerActivity::class.java).putStringArrayListExtra("urls", arrayListOf(url)).putExtra("save", false).putExtra("secure", true))
	}

	private fun openOnce(m: JSONObject) {
		val mid = m.str("messageId")
		openedOnce[mid]?.let { showOnce(it); return }
		if (busy != null || (m.str("senderId") != me && !canOpen(m))) return
		busy(L("Loading…"))
		Net.req("GET", "/v4/chat/conversation/$conversation/message/$mid") { r ->
			val url = r.json.str("message.body.url").ifEmpty { r.json.str("body.url") }
			if (r.error != null || url.isEmpty()) { busy(null); alert(L("Could not load the photo"), r.error ?: L("It was already opened.")); return@req }
			// Grindr counts the opening as soon as it gives the address: kept at once, so that a
			// photo that fails to load can still be tried again while the conversation is open.
			openedOnce[mid] = url
			list.adapter?.notifyDataSetChanged()
			Net.bg {
				val got = Img.fetch(url)
				Net.ui {
					busy(null)
					if (got == null) { alert(L("Could not load the photo"), L("Tap it again to try once more.")); return@ui }
					showOnce(url)
				}
			}
		}
	}

	/** Received videos can have no address in the list; one with a number of views is never saved. */
	private fun openVideo(m: JSONObject) {
		fun play(url: String, save: Boolean) = startActivity(Intent(this, VideoActivity::class.java).putExtra("url", url).putExtra("save", save))
		m.str("body.url").takeIf { it.isNotEmpty() }?.let { play(it, true); return }
		if (m.str("senderId") == me) return
		if (m.at("body.viewsRemaining") is Number && m.num("body.viewsRemaining") <= 0) { alert(L("No views left for this video")); return }
		busy(L("Loading…"))
		Net.req("GET", "/v4/chat/conversation/$conversation/message/${m.str("messageId")}") { r ->
			busy(null)
			val url = r.json.str("message.body.url")
			if (url.isEmpty()) alert(L("Could not load the video"), r.error) else play(url, m.at("body.maxViews") !is Number)
		}
	}

	// MARK: Voice messages

	private var player: android.media.MediaPlayer? = null
	private var playing = ""
	private val voices = HashMap<String, java.io.File>()
	private val tick = object : Runnable {
		override fun run() { val i = row(playing); if (i < 0 || player == null) return; refreshVoice(i); Net.main.postDelayed(this, 200) }
	}

	private fun refreshVoice(i: Int) { (list.findViewHolderForAdapterPosition(i) as? Bubble)?.let { showVoice(messages[i], it, if (messages[i].str("senderId") == me) T.accentText else T.receivedText) } }

	private fun showVoice(m: JSONObject, b: Bubble, ink: Int) {
		val p = if (playing == m.str("messageId")) player else null
		val total = p?.duration?.takeIf { it > 0 }?.toDouble() ?: m.num("body.length")
		val at = p?.currentPosition?.toDouble() ?: 0.0
		b.play.setImageDrawable(icon(if (p?.isPlaying == true) "pause" else "play", ink))
		b.bar.progress = if (total > 0) (at / total * 1000).toInt() else 0
		val s = Math.round((if (at > 0) at else total) / 1000).toInt()
		b.length.text = if (s > 0 || p != null) "%d:%02d".format(s / 60, s % 60) else ""
	}

	private fun stopVoice() {
		val i = row(playing)
		Net.main.removeCallbacks(tick)
		try { player?.release() } catch (e: Exception) {}
		player = null; playing = ""
		if (i >= 0) refreshVoice(i)
	}

	override fun onStop() {
		super.onStop()
		stopVoice()
		recorder?.let { try { it.stop() } catch (e: Exception) {}; it.release() }; recorder = null
	}

	private fun toggleVoice(m: JSONObject) {
		val id = m.str("messageId")
		player?.let { if (playing == id) { if (it.isPlaying) it.pause() else it.start(); refreshVoice(row(id)); return } }
		stopVoice()
		voiceOf(m) { f ->
			if (isFinishing || !hasWindowFocus()) return@voiceOf   // left while it was loading
			try {
				player = android.media.MediaPlayer().apply {
					setDataSource(f.absolutePath)
					setOnCompletionListener { stopVoice() }
					prepare(); start()
				}
				playing = id
				tick.run()
			} catch (e: Exception) {
				Journal.record("voice.play", mapOf("error" to e.toString(), "bytes" to f.length()))
				stopVoice(); alert(L("This voice message can't be played"), e.message)
			}
		}
	}

	/** The sound of a voice message: kept once loaded; its address lasts 15 minutes. */
	private fun voiceOf(m: JSONObject, done: (java.io.File) -> Unit) {
		val id = m.str("messageId")
		voices[id]?.takeIf { it.exists() }?.let { done(it); return }
		busy(L("Loading…"))
		fun fetch(url: String) = Net.bg {
			val f = Media.bytes(url)?.takeIf { it.isNotEmpty() }?.let { java.io.File(cacheDir, "voice-${id.hashCode()}.aac").apply { writeBytes(it) } }
			Net.ui { busy(null); if (f == null) alert(L("Could not load the media")) else { voices[id] = f; done(f) } }
		}
		val url = m.str("body.url")
		val end = m.num("body.expiresAt")
		if (url.isNotEmpty() && (end <= 0 || end > System.currentTimeMillis() + 10000)) { fetch(url); return }
		Net.req("GET", "/v4/chat/conversation/$conversation/message/$id") { r ->
			val fresh = r.json.str("message.body.url")
			if (fresh.isNotEmpty()) fetch(fresh) else { busy(null); alert(L("Could not load the media"), r.error) }
		}
	}

	// MARK: Location, albums, phrases, voice

	private fun sendLocation() {
		confirm(L("Send your exact location?"), L("Send")) {
			Geo.locate(this) { hash ->
				if (hash == null) { alert(L("Location unavailable. Allow it, or choose a place with the pin at the top left of Explorer.")); return@locate }
				val (lat, lon) = Geo.decode(hash)
				send("Location", mapOf("lat" to lat, "lon" to lon))
			}
		}
	}

	private fun shareAlbum() = startActivityForResult(Intent(this, MyAlbumsActivity::class.java).putExtra("pick", true), ALBUM)

	private fun shareAlbumPicked(albumId: String) {
		if (albumId.isEmpty()) return
		val profiles = { extra: Map<String, Any> -> mapOf("profiles" to listOf(mapOf<String, Any>("profileId" to (profile.toLongOrNull() ?: 0L)) + extra)) }
		val done: (Net.Res) -> Unit = { r -> if (r.error != null) alert(L("Not shared"), r.error) else Net.main.postDelayed({ load() }, 1500) }
		val durations = listOf("INDEFINITE" to L("Until I stop sharing"), "ONCE" to L("One view"), "TEN_MINUTES" to L("10 minutes"), "ONE_HOUR" to L("1 hour"), "ONE_DAY" to L("24 hours"))
		dialog().setTitle(L("Share for how long?")).setItems((durations.map { it.second } + L("Stop sharing with this person")).toTypedArray()) { _, i ->
			if (i < durations.size) Net.req("POST", "/v4/albums/$albumId/shares", profiles(mapOf("expirationType" to durations[i].first)), done = done)
			else Net.req("PUT", "/v1/albums/$albumId/unshares", profiles(emptyMap()), done = done)
		}.setNegativeButton(L("Cancel"), null).show()
	}

	/** Saved phrases in a sheet from the bottom; the one chosen replaces what was being written, ready to send. */
	private fun phrases() {
		(getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
		PhraseSheet(this) { p ->
			input.setText(p)
			input.setSelection(p.length)
			input.requestFocus()
		}.show()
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
		busy(L("Sending…"))
		Net.bg {
			val raw = try { Core.upload("POST", "/v5/chat/media/upload?length=$length&takenOnGrindr=false", "audio/aac", f.readBytes(), false) } catch (e: Throwable) { "" }
			f.delete()
			val res = Net.finish(raw)
			val mediaId = res.json.num("mediaId").toLong()
			Net.ui {
				busy(null)
				if (res.error != null || mediaId == 0L) { if (!isFinishing && !isDestroyed) alert(L("Upload failed"), res.error) }
				else send("Audio", mapOf("mediaId" to mediaId), preview = JSONObject().put("mediaId", mediaId).put("length", length))
			}
		}
	}

	override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
		if (requestCode == 12 && grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) record()
	}
}

/** The albums this person shared with me and the photos received in the conversation (FGReceivedPhotosViewController). */
class ReceivedPhotosActivity : Screen() {
	private var albums: List<JSONObject> = emptyList()
	private var urls: List<String> = emptyList()
	private var left = 2
	private var saving = false
	private lateinit var grid: RecyclerView
	private lateinit var note: TextView
	private lateinit var save: TextView
	private val profile get() = intent.getStringExtra("profile").orEmpty()
	private val name get() = intent.getStringExtra("name").orEmpty()

	/** "#…": a heading; an album; or the address of a photo. */
	private val rows = ArrayList<Any>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		save = barText(bar(L("Photos and albums")), L("Save all")) { saveAll() }.apply { visibility = View.GONE }
		val frame = FrameLayout(this)
		grid = RecyclerView(this)
		grid.setPadding(dp(2), dp(2), dp(2), dp(2)); grid.clipToPadding = false
		grid.layoutManager = GridLayoutManager(this, 3).apply { spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() { override fun getSpanSize(p: Int) = if (rows[p] is String && (rows[p] as String).startsWith("#")) 3 else 1 } }
		grid.adapter = Cells()
		note = label(L("Loading…"), 15f, T.muted).apply { gravity = Gravity.CENTER; setPadding(dp(24), 0, dp(24), 0) }
		frame.addView(grid, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(note, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
		root.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))
		Net.req("GET", "/v2/albums/shares/$profile") { r -> albums = r.json.objects("albums"); loaded(r.error) }
		Net.req("GET", "/v5/chat/media/shared/images/with-me/${intent.getStringExtra("conversation")}") { r ->
			urls = r.json.objects("images").map { it.str("url") }.filter { it.isNotEmpty() }
			save.visibility = if (urls.isEmpty()) View.GONE else View.VISIBLE
			loaded(r.error)
		}
	}

	private fun loaded(error: String?) {
		left--
		rows.clear()
		if (albums.isNotEmpty()) { rows.add("#" + L("Albums shared with you")); rows.addAll(albums) }
		if (urls.isNotEmpty()) { rows.add("#" + L("Photos received here")); rows.addAll(urls) }
		note.text = if (rows.isNotEmpty()) "" else if (left > 0) L("Loading…") else error ?: L("No photo nor album received here.")
		grid.adapter?.notifyDataSetChanged()
	}

	/** The photos received here, one after the other. Albums stay in the app. */
	private fun saveAll() {
		if (saving || !Media.canSave(this)) return
		confirm(Lf("Save %lu photo(s) to Photos?", urls.size), L("Save"), L("Albums are not saved.")) {
			saving = true
			val list = urls
			Net.bg {
				var ok = 0
				for ((i, u) in list.withIndex()) {
					Net.ui { nav?.title?.text = "${i + 1} / ${list.size}" }
					if (Media.bytes(u)?.let { Media.save(this, it, false) } == true) ok++
				}
				Net.ui { saving = false; nav?.title?.text = L("Photos and albums"); alert(Lf("%lu of %lu photo(s) saved", ok, list.size)) }
			}
		}
	}

	private inner class Cells : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
		override fun getItemCount() = rows.size
		override fun getItemViewType(p: Int) = if (rows[p] is String && (rows[p] as String).startsWith("#")) 0 else 1
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
			if (viewType == 0) return object : RecyclerView.ViewHolder(label("", 15f, T.text).apply { typeface = RowCell.MEDIUM; setPadding(dp(8), dp(10), dp(8), dp(6)); layoutParams = RecyclerView.LayoutParams(MATCH, WRAP) }) {}
			val box = Square(parent.context).apply { layoutParams = RecyclerView.LayoutParams(MATCH, WRAP).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }; clipRounded(dp(6).toFloat(), T.surface2) }
			box.addView(ImageView(parent.context), FrameLayout.LayoutParams(MATCH, MATCH))
			box.addView(label("", 11f, 0xFFFFFFFF.toInt()).apply { gravity = Gravity.CENTER; setSingleLine(); setBackgroundColor(0x8C000000.toInt()) }, FrameLayout.LayoutParams(MATCH, dp(22), Gravity.BOTTOM))
			return object : RecyclerView.ViewHolder(box) {}
		}

		override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
			val x = rows[position]
			if (getItemViewType(position) == 0) { (h.itemView as TextView).text = (x as String).drop(1); return }
			val box = h.itemView as Square
			val iv = box.getChildAt(0) as ImageView
			val tag = box.getChildAt(1) as TextView
			tag.visibility = if (x is JSONObject) View.VISIBLE else View.GONE
			if (x is JSONObject) {
				val first = x.objects("content").firstOrNull() ?: x.optJSONObject("coverContent")
				val cover = listOf("thumbUrl", "coverUrl", "location").map { first.str(it) }.firstOrNull { it.isNotEmpty() }
				iv.scaleType = if (cover == null) ImageView.ScaleType.CENTER_INSIDE else ImageView.ScaleType.CENTER_CROP
				Img.load(iv, cover, if (cover == null) icon("album", T.muted) else null, dp(160))
				val n = (x.num("contentCount.imageCount") + x.num("contentCount.videoCount")).toInt()
				tag.text = x.str("albumName").ifEmpty { L("Album") } + if (n > 0) " ($n)" else ""
				box.setOnClickListener { startActivity(Intent(this@ReceivedPhotosActivity, AlbumActivity::class.java).putExtra("id", x.str("albumId")).putExtra("mine", false).putExtra("title", name).putExtra("owner", profile).putExtra("ownerName", name)) }
				return
			}
			iv.scaleType = ImageView.ScaleType.CENTER_CROP
			Img.load(iv, x as String, null, dp(160))
			box.setOnClickListener { startActivity(Intent(this@ReceivedPhotosActivity, PhotoViewerActivity::class.java).putStringArrayListExtra("urls", ArrayList(urls)).putExtra("index", urls.indexOf(x)).putExtra("save", true)) }
		}
	}
}
