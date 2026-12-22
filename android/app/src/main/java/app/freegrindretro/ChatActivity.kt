package app.freegrindretro

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject
import java.util.UUID

/** A conversation: messages, live updates, sending text (FGChatViewController on iOS). */
class ChatActivity : Screen() {
	private var conversation = ""
	private var profile = ""
	private val messages = ArrayList<JSONObject>()
	private lateinit var list: RecyclerView
	private lateinit var input: EditText
	private val me = App.me
	private val live: (String, JSONObject) -> Unit = { type, payload -> event(type, payload) }

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		profile = intent.getStringExtra("profile") ?: ""
		// A direct conversation is "smaller id:larger id".
		conversation = intent.getStringExtra("conversation").orEmpty().ifEmpty {
			listOf(me, profile).sortedBy { it.toLongOrNull() ?: 0L }.joinToString(":")
		}
		val bar = bar(intent.getStringExtra("name").orEmpty().ifEmpty { L("Chat") })
		barButton(bar, "person") { startActivity(Intent(this, ProfileActivity::class.java).putExtra("id", profile)) }
		list = RecyclerView(this)
		list.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
		list.adapter = Adapter()
		root.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))

		val row = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(8), dp(6), dp(8), dp(6))
		}
		input = EditText(this).apply {
			hint = L("Message")
			setTextColor(T.text)
			setHintTextColor(T.muted)
			maxLines = 5
			background = rounded(T.surface2, dp(18).toFloat())
			setPadding(dp(14), dp(8), dp(14), dp(8))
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

	override fun onDestroy() {
		Events.remove(live)
		super.onDestroy()
	}

	private fun load() {
		Net.req("GET", "/v5/chat/conversation/$conversation/message?profile=true") { r ->
			if (r.error != null && r.status != 404) {
				toast(r.error)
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
		if (messageId.isNotEmpty()) Net.req("POST", "/v4/chat/conversation/$conversation/read/$messageId")
	}

	private fun event(type: String, payload: JSONObject) {
		if (!type.startsWith("chat.v1.message") || type == "chat.v1.message.send.response") return
		val m = Events.message(payload)
		if (m.str("conversationId") != conversation) return
		val id = m.str("messageId")
		if (id.isEmpty() || messages.any { it.str("messageId") == id }) return
		messages.add(m)
		list.adapter?.notifyItemInserted(messages.size - 1)
		list.scrollToPosition(messages.size - 1)
		if (m.str("senderId") != me) markRead(id)
	}

	private fun sendText() {
		val text = input.text.toString().trim()
		if (text.isEmpty() || profile.isEmpty()) return
		input.setText("")
		val body = mapOf(
			"type" to "Text",
			"target" to mapOf("type" to "Direct", "targetId" to (profile.toLongOrNull() ?: 0L)),
			"body" to mapOf("text" to text),
			"ref" to UUID.randomUUID().toString(),
		)
		Net.req("POST", "/v4/chat/message/send", body) { r ->
			if (r.error != null) {
				toast(r.error)
				input.setText(text)
				return@req
			}
			val sent = r.json as? JSONObject
			if (sent != null && sent.str("messageId").isNotEmpty()) event("chat.v1.message", sent) else load()
		}
	}

	private class Bubble(ctx: Context) : RecyclerView.ViewHolder(FrameLayout(ctx)) {
		val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
		val text = ctx.label("", 16f, T.text)
		val photo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
		val time = ctx.label("", 11f, T.muted)

		init {
			val frame = itemView as FrameLayout
			frame.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
			frame.setPadding(ctx.dp(10), ctx.dp(3), ctx.dp(10), ctx.dp(3))
			box.setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(6))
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
			val textColor = if (mine) T.accentText else T.receivedText
			b.text.setTextColor(textColor)
			b.time.setTextColor(if (mine) (T.accentText and 0x00FFFFFF) or 0xAA000000.toInt() else T.muted)
			b.text.maxWidth = (resources.displayMetrics.widthPixels * 0.72).toInt()
			val url = m.str("body.url")
			val isPhoto = type == "Image" && url.isNotEmpty()
			b.photo.visibility = if (isPhoto) android.view.View.VISIBLE else android.view.View.GONE
			if (isPhoto) {
				b.photo.clipRounded(dp(10).toFloat(), T.surface)
				Img.load(b.photo, url, null, dp(240))
			}
			b.text.text = when {
				type == "Text" -> m.str("body.text")
				isPhoto -> ""
				else -> MessagesTab.typeLabel(type)
			}
			b.text.visibility = if (b.text.text.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
			b.time.text = People.ago(m.num("timestamp"))
		}
	}
}
