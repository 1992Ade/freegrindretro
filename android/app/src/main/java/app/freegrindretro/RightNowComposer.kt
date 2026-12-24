package app.freegrindretro

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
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
	private lateinit var list: LinearLayout
	private lateinit var postButton: android.widget.TextView

	private val shareOptions = listOf(
		"DISTANCE_AND_MAP" to "Show distance and map",
		"DISTANCE_ONLY" to "Show distance only",
		"NONE" to "Hide my location")

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(L("Right Now"))
		postButton = label(L("Post"), 16f, T.accent, true).apply {
			setPadding(dp(12), dp(10), dp(14), dp(10)); setOnClickListener { submit() }
		}
		bar.addView(postButton)
		list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(MATCH, MATCH))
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

	private fun heading(t: String) = list.addView(label(t, 13f, T.muted).apply { setPadding(dp(16), dp(16), dp(16), dp(6)) })

	private fun row(onClick: (() -> Unit)?, build: LinearLayout.() -> Unit) {
		val r = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(16), dp(14), dp(16), dp(14))
			if (onClick != null) setOnClickListener { onClick() }
			build()
		}
		list.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
	}

	private fun fill() {
		list.removeAllViews()

		heading(L("What are you looking for?"))
		row({ editText() }) {
			addView(label(if (text.isNotEmpty()) text else L("Tap to write"), 16f, if (text.isNotEmpty()) T.text else T.muted).apply {
				maxLines = 4
			}, LinearLayout.LayoutParams(0, WRAP, 1f))
		}

		heading(L("Details"))
		row(null) {
			addView(label(L("I can host"), 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
			addView(android.widget.Switch(this@RightNowComposerActivity).apply {
				isChecked = hosting
				setOnCheckedChangeListener { _, on -> hosting = on }
			})
		}
		for ((value, labelText) in shareOptions) {
			row({ shareLocation = value; fill() }) {
				addView(label(L(labelText), 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
				if (shareLocation == value) addView(label("✓", 18f, T.accent, true))
			}
		}

		// The photo can only be set at creation, like iOS.
		if (active == null) {
			heading(L("Photo"))
			row({ pickPhoto() }) {
				preview?.let {
					addView(ImageView(this@RightNowComposerActivity).apply {
						setImageBitmap(it); scaleType = ImageView.ScaleType.CENTER_CROP; clipRounded(dp(6).toFloat(), T.surface2)
					}, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(12) })
				}
				addView(label(if (mediaId != 0L) L("Photo selected") else L("Add a photo (optional)"), 16f, T.accent), LinearLayout.LayoutParams(0, WRAP, 1f))
			}
		} else {
			heading("")
			val hidden = active?.optString("postStatus") == "HIDDEN"
			row({ toggleHidden() }) {
				addView(label(if (hidden) L("Show my post again") else L("Hide my post"), 16f, T.danger), LinearLayout.LayoutParams(0, WRAP, 1f))
			}
			list.addView(label(L("A post ends on its own after its time. Hide it to take it off the feed now."), 13f, T.muted).apply {
				setPadding(dp(16), dp(8), dp(16), dp(16))
			})
		}
	}

	private fun editText() {
		val field = EditText(this).apply {
			setText(text); setSingleLine(false); minLines = 3
			hint = L("What's happening?"); setTextColor(T.text); setHintTextColor(T.muted)
		}
		val wrap = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field, LinearLayout.LayoutParams(MATCH, WRAP)) }
		dialog().setTitle(L("Your post")).setView(wrap).setNegativeButton(L("Cancel"), null)
			.setPositiveButton(L("OK")) { _, _ -> text = field.text.toString(); fill() }.show()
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
			if (r.error != null) { toast(L("Failed") + " (${r.error})"); return@req }
			m.put("postStatus", if (hidden) "HIDDEN" else "ACTIVE")
			fill()
		}
	}

	private fun submit() {
		if (busy) return
		busy = true
		val done = { r: Net.Res ->
			busy = false
			if (r.error != null) toast(L("Failed") + " (${r.error})")
			else if ((r.json as? JSONObject)?.optJSONObject("post")?.optString("postStatus") == "AWAITING_PAYMENT") {
				dialog().setTitle(L("No free post left")).setMessage(L("Grindr limits free Right Now posts.")).setPositiveButton(L("OK"), null).show()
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
