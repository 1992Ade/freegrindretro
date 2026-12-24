package app.freegrindretro

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Right Now composer — the Android twin of iOS FGRightNowComposer.
 * Text, "I can host", how the location is shared, and an optional photo. When a
 * post is already active it edits text/host/location instead and offers to hide it.
 */
class RightNowComposerActivity : Screen() {
	private var active: JSONObject? = null
	private var text = ""
	private var hosting = false
	private var shareLocation = "DISTANCE_ONLY"
	private var mediaId = 0L
	private var preview: Bitmap? = null
	private var busy = false
	private lateinit var list: Form
	private lateinit var postButton: android.widget.TextView

	private val shareOptions = listOf(
		"DISTANCE_AND_MAP" to "Show distance and map",
		"DISTANCE_ONLY" to "Show distance only",
		"NONE" to "Hide my location")

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		postButton = barText(bar(L("Right Now")), L("Post"), true) { submit() }
		list = page()
		fill()
		Net.req("GET", "/v3/rightnow/active-post") { r ->
			val post = (r.json as? JSONObject)?.optJSONObject("post")
			if (post != null && post.optString("postStatus") != "EXPIRED") {
				active = post
				text = post.optString("text")
				hosting = post.optBoolean("hosting")
				post.optString("shareLocation").takeIf { it.isNotEmpty() }?.let { shareLocation = it }
				postButton.text = L("Update")
			}
			fill()
		}
	}

	private fun fill() {
		list.clear()
		list.header(L("What are you looking for?"))
		val field = field(L("What's happening?"), text, 3).apply {
			inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
			minLines = 3
			addTextChangedListener(typed { t -> this@RightNowComposerActivity.text = t })
		}
		list.free(field, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(12), 0, dp(12), 0) })
		list.header(L("Details"))
		list.toggle(L("I can host"), on = hosting) { hosting = it }
		for ((value, name) in shareOptions) list.check(L(name), on = shareLocation == value) { shareLocation = value; fill() }
		// The photo can only be set at creation, like iOS.
		if (active == null) {
			list.header(L("Photo"))
			val shown = preview?.let { ImageView(this).apply { setImageBitmap(it); scaleType = ImageView.ScaleType.CENTER_CROP; clipRounded(dp(6).toFloat(), T.surface2); layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)) } }
			list.row(if (mediaId != 0L) L("Photo selected") else L("Add a photo (optional)"), color = T.accent, chevron = false, accessory = shown) { pickPhoto() }
		} else {
			list.gap()
			list.row(if (active?.optString("postStatus") == "HIDDEN") L("Show my post again") else L("Hide my post"), color = T.danger, chevron = false) { toggleHidden() }
			list.footer(L("A post ends on its own after its time. Hide it to take it off the feed now."))
		}
	}

	private fun pickPhoto() {
		val pick = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
		startActivityForResult(Intent.createChooser(pick, L("Add a photo (optional)")), PICK)
	}

	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (requestCode != PICK || resultCode != Activity.RESULT_OK) return
		val uri = data?.data ?: return
		val before = postButton.text
		postButton.text = L("Uploading…")
		Net.bg {
			val jpeg = try { jpegBytes(uri, 1400) } catch (e: Throwable) { null }
			val raw = if (jpeg == null) "" else try {
				Core.upload("POST", "/v2/media/upload", "image/jpeg", jpeg, false)
			} catch (e: Throwable) { "" }
			val r = Net.finish(raw)
			val id = r.json.num("mediaId").toLong()
			val thumb = if (jpeg != null) try { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) } catch (e: Throwable) { null } else null
			Net.ui {
				postButton.text = before
				if (r.error != null || id == 0L) toast(L("Upload failed") + (r.error?.let { " ($it)" } ?: ""))
				else { mediaId = id; preview = thumb; fill() }
			}
		}
	}

	private fun toggleHidden() {
		val m = active ?: return
		val postId = m.optString("id").ifEmpty { m.optString("postId") }
		val hidden = m.optString("postStatus") != "HIDDEN"
		Net.req("PATCH", "/v1/rightnow/posts/$postId/settings", mapOf("hidden" to hidden)) { r ->
			if (r.error != null) { alert(L("Failed"), r.error); return@req }
			m.put("postStatus", if (hidden) "HIDDEN" else "ACTIVE")
			fill()
		}
	}

	private fun submit() {
		if (busy) return
		busy = true
		val done = { r: Net.Res ->
			busy = false
			if (r.error != null) alert(L("Failed"), if (r.status == 400) L("You already have a post running.") else r.error)
			else if ((r.json as? JSONObject)?.optJSONObject("post")?.optString("postStatus") == "AWAITING_PAYMENT") {
				alert(L("No free post left"), L("Grindr limits free Right Now posts."))
			} else finish()
		}
		val a = active
		if (a != null) {
			val postId = a.optString("id").ifEmpty { a.optString("postId") }
			Net.req("PATCH", "/v4/rightnow/posts/$postId", mapOf("text" to text, "hosting" to hosting, "shareLocation" to shareLocation)) { done(it) }
			return
		}
		val media: List<Any> = if (mediaId != 0L)
			listOf(mapOf("type" to "image_v1", "data" to mapOf("id" to mediaId))) else emptyList()
		val body = HashMap<String, Any>()
		body["shareLocation"] = shareLocation
		body["hosting"] = hosting
		body["media"] = media
		if (text.isNotEmpty()) body["text"] = text
		Net.req("POST", "/v3/rightnow/posts", body) { done(it) }
	}

	companion object { private const val PICK = 71 }
}
