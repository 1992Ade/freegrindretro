package app.freegrindretro

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoCanvas
import io.agora.rtc2.video.VideoEncoderConfiguration
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/** Video calls: Grindr sets the call up (/v1/video-call) and hands out an
 *  Agora token; Agora carries the picture and the sound (FGCall on iOS). */
object Calls {
	@Volatile var current: String? = null   // channel of the call on screen

	/** The token names the Agora application and the user number it was made
	 *  for. Version 007: "007" + base64(zlib(signature, app, …, services)). */
	fun readToken(token: String): Pair<String, Long?>? {
		if (token.startsWith("006") && token.length > 35) return token.substring(3, 35) to null
		if (!token.startsWith("007")) return null
		val packed = try { Base64.decode(token.substring(3), Base64.DEFAULT) } catch (e: Exception) { return null }
		val d = try {
			val inf = Inflater().apply { setInput(packed) }
			val out = ByteArray(8192)
			val n = inf.inflate(out)
			inf.end()
			out.copyOf(n)
		} catch (e: Exception) { return null }
		val b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
		fun short(): Int? = if (b.remaining() >= 2) b.short.toInt() and 0xFFFF else null
		fun text(): String? {
			val n = short() ?: return null
			if (b.remaining() < n) return null
			val bytes = ByteArray(n); b.get(bytes); return String(bytes, Charsets.UTF_8)
		}
		text() ?: return null                      // signature
		val app = text() ?: return null
		if (app.length != 32) return null
		if (b.remaining() < 12) return app to null
		b.position(b.position() + 12)               // issued at, lifetime, salt
		val services = short() ?: return app to null
		val type = short() ?: return app to null
		val rights = short() ?: return app to null
		if (services == 0 || type != 1) return app to null
		if (b.remaining() < rights * 6) return app to null
		b.position(b.position() + rights * 6)       // each right: 2 bytes, then its end on 4
		text() ?: return app to null                // channel
		return app to text()?.toLongOrNull()
	}

	/** From a chat or a profile: how much call time Grindr leaves today, then the call. */
	fun call(act: Activity, profileId: String, name: String) {
		if (current != null) return
		Net.req("GET", "/v3/video-call") { r ->
			val left = if (r.error == null && r.json.given("remainingSeconds")) r.json.num("remainingSeconds").toLong() else -1L
			if (left == 0L) { act.toast(L("Your call time for today is used up.")); return@req }
			val message = if (left in 1..35999) Lf("Grindr leaves you %ld seconds of video call today.", left) else null
			act.dialog().setTitle(Lf("Video call %@?", name.ifEmpty { L("this profile") })).setMessage(message)
				.setNegativeButton(L("Cancel"), null)
				.setPositiveButton(L("Call")) { _, _ ->
					act.startActivity(Intent(act, CallActivity::class.java).putExtra("profile", profileId).putExtra("name", name))
				}.show()
		}
	}

	/** "videocall.v1.incoming_call" {senderId, channelId}: the ringing screen, or a notification when closed. */
	fun incoming(ctx: Context, payload: JSONObject, foreground: Boolean) {
		val p = Events.message(payload)
		val sender = p.str("senderId"); val channel = p.str("channelId")
		if (sender.isEmpty() || channel.isEmpty() || current == channel) return
		if (current != null) { Net.req("PATCH", "/v1/video-call/leave", mapOf("channelId" to channel)); return }   // already in a call: decline
		val name = Prefs.p.getString("fg.name.$sender", "").orEmpty()
		val open = Intent(ctx, CallActivity::class.java).putExtra("profile", sender).putExtra("name", name).putExtra("channel", channel)
			.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		if (foreground) ctx.startActivity(open)
		else Notify.call(ctx, open, name)
	}
}

class CallActivity : Activity() {
	private var profile = ""
	private var name = ""
	private var channel = ""
	private var token = ""
	private var incoming = false
	private var engine: RtcEngine? = null
	private var remote = 0
	private var limit = 0L
	private var started = 0L
	private var over = false
	private val uids = ArrayList<Long>()
	private lateinit var status: TextView
	private lateinit var remoteBox: FrameLayout
	private lateinit var localBox: FrameLayout
	private lateinit var buttons: LinearLayout
	private var micOff = false
	private var cameraOff = false

	private val ticker = object : Runnable {
		override fun run() {
			if (over || started == 0L) return
			val s = (System.currentTimeMillis() - started) / 1000
			status.text = "%d:%02d".format(s / 60, s % 60) + if (limit > 0) " / %d:%02d".format(limit / 60, limit % 60) else ""
			if (limit > 0 && s >= limit) { end(L("Call time is up")); return }
			Net.main.postDelayed(this, 1000)
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
		profile = intent.getStringExtra("profile").orEmpty()
		name = intent.getStringExtra("name").orEmpty()
		channel = intent.getStringExtra("channel").orEmpty()
		incoming = channel.isNotEmpty()
		Calls.current = channel.ifEmpty { "calling" }
		val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
		remoteBox = FrameLayout(this)
		frame.addView(remoteBox, FrameLayout.LayoutParams(MATCH, MATCH))
		val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(48), 0, 0) }
		top.addView(label(name.ifEmpty { L("Video call") }, 24f, Color.WHITE, true).apply { setShadowLayer(6f, 0f, 1f, Color.BLACK) })
		status = label("", 16f, Color.WHITE).apply { setShadowLayer(6f, 0f, 1f, Color.BLACK); setPadding(0, dp(6), 0, 0) }
		top.addView(status)
		frame.addView(top, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
		localBox = FrameLayout(this).apply { clipRounded(dp(10).toFloat(), Color.DKGRAY); visibility = View.GONE }
		frame.addView(localBox, FrameLayout.LayoutParams(dp(110), dp(160), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(40), dp(14), 0) })
		buttons = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(40)) }
		frame.addView(buttons, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
		setContentView(frame)
		if (incoming) ringingButtons() else { callingButtons(); withPermissions { place() } }
	}

	private fun round(icon: String, color: Int, label: String, click: () -> Unit) = ImageView(this).apply {
		setImageDrawable(icon(icon, Color.WHITE))
		scaleType = ImageView.ScaleType.CENTER_INSIDE
		background = rounded(color, dp(32).toFloat())
		contentDescription = label
		setOnClickListener { click() }
	}

	/** [gap]: the space between two buttons, as on the iPhone (80 while ringing, 22, or 12 on a narrow screen). */
	private fun addButton(v: View, gap: Int) = buttons.addView(v, LinearLayout.LayoutParams(dp(64), dp(64)).apply { setMargins(dp(gap) / 2, 0, dp(gap) / 2, 0) })

	private fun callGap() = if (resources.configuration.screenWidthDp <= 340) 12 else 22

	private var ringing = false

	private fun ringingButtons() {
		status.text = L("Incoming video call")
		ringing = true
		buttons.removeAllViews()
		// As on the iPhone: decline (the phone put down) on the left, answer with the camera on the right.
		addButton(round("phone-off", 0xFFDC2626.toInt(), L("Decline")) { decline() }, 80)
		addButton(round("video", 0xFF16A34A.toInt(), L("Answer")) { withPermissions { answer() } }, 80)
		try {
			Sounds.ring(this)
		} catch (e: Exception) {}
		// Unanswered after 45 s: missed.
		Net.main.postDelayed({ if (!over && engine == null) end(L("Missed call")) }, 45_000)
	}

	private fun callingButtons() {
		status.text = L("Calling…")
		ringing = false
		buttons.removeAllViews()
		// As on the iPhone: microphone, camera, switch camera, then hang up (red, the phone put down) last.
		val gap = callGap()
		val mic = round("mic", 0xBF4D4D4D.toInt(), L("Microphone")) {}
		mic.setOnClickListener { toggleMic(mic) }
		addButton(mic, gap)
		val cam = round("video", 0xBF4D4D4D.toInt(), L("Camera")) {}
		cam.setOnClickListener { toggleCamera(cam) }
		addButton(cam, gap)
		addButton(round("camera-turn", 0xBF4D4D4D.toInt(), L("Switch camera")) { engine?.switchCamera() }, gap)
		addButton(round("phone-off", 0xFFDC2626.toInt(), L("Hang up")) { end(L("Call ended")) }, gap)
	}

	private fun toggleMic(v: ImageView) {
		micOff = !micOff
		v.setImageDrawable(icon(if (micOff) "mic-off" else "mic", Color.WHITE))
		engine?.muteLocalAudioStream(micOff)
	}

	private fun toggleCamera(v: ImageView) {
		cameraOff = !cameraOff
		v.setImageDrawable(icon(if (cameraOff) "video-off" else "video", Color.WHITE))
		engine?.muteLocalVideoStream(cameraOff)
		engine?.enableLocalVideo(!cameraOff)
		localBox.visibility = if (cameraOff) View.GONE else View.VISIBLE
	}

	private var afterPermission: (() -> Unit)? = null

	private fun withPermissions(then: () -> Unit) {
		val need = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO).filter {
			Build.VERSION.SDK_INT >= 23 && checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
		}
		if (need.isEmpty()) { then(); return }
		afterPermission = then
		requestPermissions(need.toTypedArray(), 30)
	}

	override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
		if (requestCode != 30) return
		if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) afterPermission?.invoke()
		else end(L("Camera and microphone are needed for a video call."))
	}

	private fun place() {
		Net.req("POST", "/v1/video-call", mapOf("targetProfileId" to (profile.toLongOrNull() ?: 0L))) { r ->
			if (over) { r.json.str("channelId").takeIf { it.isNotEmpty() }?.let { leave(it) }; return@req }
			// Grindr answers 400 when the person can't be called: offline.
			if (r.status == 400) { end(L("This person is offline. Try again when they are online.")); return@req }
			received(r)
		}
	}

	private fun answer() {
		Sounds.stop()
		callingButtons()
		status.text = L("Connecting…")
		Net.req("PATCH", "/v1/video-call/join", mapOf("channelId" to channel)) { r -> received(r) }
	}

	private fun decline() {
		leave(channel)
		end(null)
	}

	private fun received(r: Net.Res) {
		val ch = r.json.str("channelId")
		val tk = r.json.str("token")
		if (r.error != null || tk.isEmpty() || (ch.isEmpty() && channel.isEmpty())) {
			val why = r.json.str("message").ifEmpty { r.error.orEmpty() }
			end(if (why.isNotEmpty()) L("The call could not start") + "\n" + why else L("The call could not start"))
			return
		}
		if (ch.isNotEmpty()) channel = ch
		Calls.current = channel
		token = tk
		limit = r.json.num("maxSeconds").toLong()
		join()
	}

	private val handler = object : IRtcEngineEventHandler() {
		override fun onUserJoined(uid: Int, elapsed: Int) {
			Net.ui {
				if (over) return@ui
				remote = uid
				val view = SurfaceView(this@CallActivity)
				remoteBox.removeAllViews()
				remoteBox.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
				engine?.setupRemoteVideo(VideoCanvas(view, VideoCanvas.RENDER_MODE_HIDDEN, uid))
				if (started == 0L) { started = System.currentTimeMillis(); ticker.run() }
			}
		}

		override fun onUserOffline(uid: Int, reason: Int) { Net.ui { if (uid == remote) end(L("Call ended")) } }

		override fun onError(err: Int) {
			Journal.record("call.error", mapOf("code" to err))
			Net.ui {
				if (over) return@ui
				// 110: this token is for another user number.
				if (err == 110 && uids.isNotEmpty()) { engine?.leaveChannel(); enter() }
				else if (err == 101 || err == 109 || err == 110) end(L("The call could not start") + " ($err)")
			}
		}

		override fun onConnectionStateChanged(state: Int, reason: Int) {
			Net.ui {
				// State 5: refused. Reason 8: invalid token.
				if (state != 5 || over) return@ui
				if (reason == 8 && uids.isNotEmpty()) { engine?.leaveChannel(); enter() } else end(L("Connection lost"))
			}
		}

		override fun onTokenPrivilegeWillExpire(t: String?) {
			Net.req("PATCH", "/v1/video-call") { r -> r.json.str("token").takeIf { it.isNotEmpty() && !over }?.let { engine?.renewToken(it) } }
		}
	}

	private fun join() {
		val about = Calls.readToken(token)
		if (about == null) { end(L("The call could not start")); return }
		val e = try {
			RtcEngine.create(RtcEngineConfig().apply { mContext = applicationContext; mAppId = about.first; mEventHandler = handler })
		} catch (x: Throwable) { null }
		if (e == null) { end(L("The call could not start")); return }
		engine = e
		e.enableVideo()
		e.setDefaultAudioRoutetoSpeakerphone(true)
		e.setVideoEncoderConfiguration(VideoEncoderConfiguration(VideoEncoderConfiguration.VD_640x360, VideoEncoderConfiguration.FRAME_RATE.FRAME_RATE_FPS_15,
			VideoEncoderConfiguration.STANDARD_BITRATE, VideoEncoderConfiguration.ORIENTATION_MODE.ORIENTATION_MODE_ADAPTIVE))
		val local = SurfaceView(this).apply { setZOrderMediaOverlay(true) }
		localBox.removeAllViews()
		localBox.addView(local, FrameLayout.LayoutParams(MATCH, MATCH))
		localBox.visibility = View.VISIBLE
		e.setupLocalVideo(VideoCanvas(local, VideoCanvas.RENDER_MODE_HIDDEN, 0))
		e.startPreview()
		// The user number must be the one the token was made for.
		uids.clear()
		about.second?.let { uids.add(it) }
		for (n in listOf(App.me.toLongOrNull() ?: 0L, 0L)) if (n !in uids) uids.add(n)
		status.text = if (incoming) L("Connecting…") else L("Calling…")
		enter()
	}

	private fun enter() {
		if (uids.isEmpty()) { end(L("The call could not start")); return }
		val uid = uids.removeAt(0)
		val o = ChannelMediaOptions().apply {
			channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
			clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
			publishCameraTrack = true
			publishMicrophoneTrack = true
			autoSubscribeAudio = true
			autoSubscribeVideo = true
		}
		val code = engine?.joinChannel(token, channel, uid.toInt(), o) ?: -1
		if (code != 0) end(L("The call could not start") + " ($code)")
	}

	private fun leave(ch: String) {
		if (ch.isNotEmpty()) Net.req("PATCH", "/v1/video-call/leave", mapOf("channelId" to ch))
	}

	private fun end(why: String?) {
		if (over) return
		over = true
		Sounds.stop()
		if (channel.isNotEmpty() && engine != null) leave(channel)
		engine?.let { it.leaveChannel(); it.stopPreview() }
		Net.bg { try { RtcEngine.destroy() } catch (e: Throwable) {} }
		engine = null
		Calls.current = null
		(getSystemService(Context.AUDIO_SERVICE) as AudioManager).mode = AudioManager.MODE_NORMAL
		if (why == null) { finish(); return }
		status.text = why
		buttons.removeAllViews()
		Net.main.postDelayed({ finish() }, 1800)
	}

	/** Back no longer ends the call by surprise: it asks first (the red button hangs up at once). */
	@Deprecated("Back")
	override fun onBackPressed() {
		if (over) { finish(); return }
		dialog().setTitle(if (ringing) L("Decline the call?") else L("Hang up?"))
			.setNegativeButton(L("Cancel"), null)
			.setPositiveButton(if (ringing) L("Decline") else L("Hang up")) { _, _ -> if (ringing) decline() else end(L("Call ended")) }
			.show()
	}

	override fun onDestroy() {
		if (!over) { over = true; Sounds.stop(); if (channel.isNotEmpty()) leave(channel); engine?.leaveChannel(); try { RtcEngine.destroy() } catch (e: Throwable) {}; Calls.current = null }
		super.onDestroy()
	}
}
