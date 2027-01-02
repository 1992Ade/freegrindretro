package app.freegrindretro

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.drawable.Drawable
import android.media.MediaPlayer
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** Photos and videos: picking, uploading, saving to the gallery. */
object Media {
	/** The viewers' download button: the icon alone on a dark circle, as wide as Close on the
	 *  other side, so that the counter between them stays in the middle. */
	fun saveButton(act: Activity): ImageView = ImageView(act).apply {
		setImageDrawable(act.icon("download", Color.WHITE))
		scaleType = ImageView.ScaleType.CENTER
		background = rounded(0x99000000.toInt(), act.dp(22).toFloat())
		contentDescription = L("Save")
	}

	/** A JPEG of at most 1600 px from a picked file. */
	fun jpegOf(ctx: Context, uri: Uri, max: Int = 1600): ByteArray? = ctx.jpegBytes(uri, max)

	fun pickIntent(video: Boolean = false): Intent = Intent(Intent.ACTION_GET_CONTENT).apply {
		type = if (video) "*/*" else "image/*"
		if (video) putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
		addCategory(Intent.CATEGORY_OPENABLE)
		putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
	}

	fun uris(data: Intent?): List<Uri> {
		val out = ArrayList<Uri>()
		data?.clipData?.let { c -> for (i in 0 until c.itemCount) out.add(c.getItemAt(i).uri) }
		if (out.isEmpty()) data?.data?.let { out.add(it) }
		return out
	}

	/** Android 9 and older ask for the storage permission first. */
	fun canSave(act: Activity): Boolean {
		if (Build.VERSION.SDK_INT >= 29 || Build.VERSION.SDK_INT < 23) return true
		if (act.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return true
		act.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 9)
		return false
	}

	/** Into the gallery, in "Pictures/Free Grind Retro" (or Movies for a video). Background thread. */
	fun save(ctx: Context, bytes: ByteArray, video: Boolean): Boolean = try {
		val name = "FGR-" + UUID.randomUUID().toString().take(8) + if (video) ".mp4" else ".jpg"
		val values = ContentValues().apply {
			put(MediaStore.MediaColumns.DISPLAY_NAME, name)
			put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg")
			if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) "Movies" else "Pictures") + "/Free Grind Retro")
		}
		val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
		if (Build.VERSION.SDK_INT < 29) {
			@Suppress("DEPRECATION")
			val dir = File(android.os.Environment.getExternalStoragePublicDirectory(if (video) android.os.Environment.DIRECTORY_MOVIES else android.os.Environment.DIRECTORY_PICTURES), "Free Grind Retro")
			dir.mkdirs()
			val file = File(dir, name)
			file.writeBytes(bytes)
			@Suppress("DEPRECATION")
			values.put(MediaStore.MediaColumns.DATA, file.absolutePath)
		}
		val uri = ctx.contentResolver.insert(collection, values)
		if (uri != null && Build.VERSION.SDK_INT >= 29) ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
		uri != null
	} catch (e: Throwable) { false }

	fun bytes(url: String, video: Boolean = false): ByteArray? = try {
		if (url.startsWith("file://")) File(url.removePrefix("file://")).readBytes()   // an album kept on the phone
		else Core.fetchMedia(url, video)
	} catch (e: Throwable) { null }

	/** A voice message (.aac) into "Music/Free Grind Retro". Background thread. */
	fun saveAudio(ctx: Context, bytes: ByteArray, label: String): Boolean = try {
		val clean = label.replace(Regex("[^\\p{Alnum} ]"), " ").trim().ifEmpty { "FGR" }
		val name = "$clean.aac"
		val values = ContentValues().apply {
			put(MediaStore.MediaColumns.DISPLAY_NAME, name)
			put(MediaStore.MediaColumns.MIME_TYPE, "audio/aac")
			if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/Free Grind Retro")
		}
		if (Build.VERSION.SDK_INT < 29) {
			@Suppress("DEPRECATION")
			val dir = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC), "Free Grind Retro")
			dir.mkdirs()
			val file = File(dir, name)
			file.writeBytes(bytes)
			@Suppress("DEPRECATION")
			values.put(MediaStore.MediaColumns.DATA, file.absolutePath)
		}
		val uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
		if (uri != null && Build.VERSION.SDK_INT >= 29) ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
		uri != null
	} catch (e: Throwable) { false }
}

/** A photo that zooms with two fingers or a double tap, and moves when zoomed (FGPhotoViewer's scroll view). */
class ZoomImage(ctx: Context) : ImageView(ctx) {
	private val m = Matrix()
	private var zoom = 1f
	val zoomed get() = zoom > 1.01f
	private val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
		override fun onScale(d: ScaleGestureDetector): Boolean { scaleBy(d.scaleFactor, d.focusX, d.focusY); return true }
	})
	private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
		override fun onDown(e: MotionEvent) = true
		override fun onSingleTapConfirmed(e: MotionEvent): Boolean { performClick(); return true }
		override fun onDoubleTap(e: MotionEvent): Boolean { if (zoomed) fit() else scaleBy(2.5f, e.x, e.y); return true }
		override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
			if (!zoomed) return false
			m.postTranslate(-dx, -dy); clamp(); return true
		}
	})

	init { scaleType = ScaleType.MATRIX }

	override fun setImageDrawable(d: Drawable?) { super.setImageDrawable(d); fit() }
	override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); fit() }

	/** The whole photo, centred, as before any zoom. */
	fun fit() {
		val d = drawable ?: return
		if (width == 0 || height == 0 || d.intrinsicWidth <= 0) return
		val s = minOf(width.toFloat() / d.intrinsicWidth, height.toFloat() / d.intrinsicHeight)
		m.reset(); m.postScale(s, s)
		m.postTranslate((width - d.intrinsicWidth * s) / 2f, (height - d.intrinsicHeight * s) / 2f)
		zoom = 1f
		imageMatrix = m
	}

	private fun scaleBy(f: Float, x: Float, y: Float) {
		val to = (zoom * f).coerceIn(1f, 5f)
		val k = to / zoom
		zoom = to
		m.postScale(k, k, x, y)
		clamp()
	}

	/** Never past the photo's edges; centred on a side where it is smaller than the screen. */
	private fun clamp() {
		val d = drawable ?: return
		val r = RectF(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
		m.mapRect(r)
		val dx = if (r.width() <= width) width / 2f - r.centerX() else if (r.left > 0) -r.left else if (r.right < width) width - r.right else 0f
		val dy = if (r.height() <= height) height / 2f - r.centerY() else if (r.top > 0) -r.top else if (r.bottom < height) height - r.bottom else 0f
		m.postTranslate(dx, dy)
		imageMatrix = m
	}

	@android.annotation.SuppressLint("ClickableViewAccessibility")
	override fun onTouchEvent(e: MotionEvent): Boolean {
		scaler.onTouchEvent(e)
		gestures.onTouchEvent(e)
		// Zoomed or pinching: the finger moves the photo, not the pages.
		parent?.requestDisallowInterceptTouchEvent(zoomed || e.pointerCount > 1)
		return true
	}
}

/** Full-screen photos, swiped one to the next (FGPhotoViewer). "save" allows the download button.
 *  "videos" (same order as "urls", empty for a photo) makes a page a video: its picture, then the player. */
class PhotoViewerActivity : Activity() {
	companion object {
		/** Set by a conversation just before opening: finds the photos sent before the first one shown. */
		var older: (((List<String>) -> Unit) -> Unit)? = null
	}
	private var findOlder: (((List<String>) -> Unit) -> Unit)? = null

	override fun onDestroy() { if (older === findOlder) older = null; super.onDestroy() }

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		findOlder = older
		val urls = intent.getStringArrayListExtra("urls") ?: arrayListOf()
		val videos = intent.getStringArrayListExtra("videos") ?: arrayListOf()
		fun video(i: Int) = videos.getOrNull(i).orEmpty()
		val canSave = intent.getBooleanExtra("save", false)
		// A view-once photo: no screenshot, nothing saved.
		if (intent.getBooleanExtra("secure", false)) window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
		window.statusBarColor = Color.BLACK
		// No bigger than the screen: a huge photo, decoded whole, is more than Android draws (and memory holds).
		val side = minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
		val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
		val pager = RecyclerView(this)
		pager.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
		PagerSnapHelper().attachToRecyclerView(pager)
		val counter = label("", 14f, Color.WHITE, true).apply {
			background = rounded(0x99000000.toInt(), dp(14).toFloat())
			setPadding(dp(12), dp(4), dp(12), dp(4))
		}
		val controls = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(10)) }
		controls.addView(label("✕", 20f, Color.WHITE, true).apply {
			background = rounded(0x99000000.toInt(), dp(22).toFloat()); gravity = Gravity.CENTER
			contentDescription = L("Close")
			setOnClickListener { finish() }
		}, LinearLayout.LayoutParams(dp(44), dp(44)))
		controls.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
		controls.addView(counter)
		controls.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
		val save = Media.saveButton(this)
		save.visibility = if (canSave) View.VISIBLE else View.INVISIBLE
		controls.addView(save, LinearLayout.LayoutParams(dp(44), dp(44)))
		val toggle = { controls.visibility = if (controls.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
		pager.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
			override fun getItemCount() = urls.size
			override fun getItemViewType(position: Int) = if (video(position).isEmpty()) 0 else 1
			override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
				val page: View = if (viewType == 0) ZoomImage(parent.context).apply { setOnClickListener { toggle() } }
				else FrameLayout(parent.context).apply {
					addView(ImageView(parent.context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }, FrameLayout.LayoutParams(MATCH, MATCH))
					addView(label("▶", 34f, Color.WHITE, true).apply {
						gravity = Gravity.CENTER; background = rounded(0x99000000.toInt(), dp(36).toFloat())
						contentDescription = L("Play")
					}, FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER))
				}
				page.layoutParams = RecyclerView.LayoutParams(MATCH, MATCH)
				return object : RecyclerView.ViewHolder(page) {}
			}
			override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
				val v = h.itemView
				if (v is ZoomImage) { Img.load(v, urls[position], null, side); return }
				Img.load((v as FrameLayout).getChildAt(0) as ImageView, urls[position].ifEmpty { null }, null, side)
				v.setOnClickListener { startActivity(Intent(this@PhotoViewerActivity, VideoActivity::class.java).putExtra("url", video(h.adapterPosition)).putExtra("save", canSave)) }
			}
		}
		fun page(): Int = (pager.layoutManager as LinearLayoutManager).findFirstCompletelyVisibleItemPosition().let { if (it < 0) (pager.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() else it }
		var asking = false
		pager.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
				counter.text = "${page() + 1} / ${urls.size}"
				save.visibility = if (canSave && video(page()).isEmpty()) View.VISIBLE else View.INVISIBLE   // a video saves from its player
				// At the first photo: the older ones of the conversation are put before it, as on the iPhone.
				val ask = findOlder
				if (ask == null || asking || page() != 0) return
				asking = true
				ask { more ->
					if (isFinishing) return@ask
					if (more.isEmpty()) { findOlder = null; return@ask }   // nothing further back
					val at = page()
					urls.addAll(0, more)
					if (videos.isNotEmpty()) videos.addAll(0, more.map { "" })
					rv.adapter?.notifyItemRangeInserted(0, more.size)
					(rv.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(at + more.size, 0)
					counter.text = "${at + more.size + 1} / ${urls.size}"
					counter.visibility = View.VISIBLE
					asking = false
				}
			}
		})
		save.setOnClickListener {
			val url = urls.getOrNull(page()) ?: return@setOnClickListener
			if (!Media.canSave(this)) return@setOnClickListener
			Net.bg {
				val ok = Media.bytes(url)?.let { Media.save(this, it, false) } == true
				Net.ui { toast(if (ok) L("Saved to Photos") else L("Could not save")) }
			}
		}
		frame.addView(pager, FrameLayout.LayoutParams(MATCH, MATCH))
		frame.addView(controls, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
		setContentView(frame)
		val start = intent.getIntExtra("index", 0)
		pager.scrollToPosition(start)
		counter.text = "${start + 1} / ${urls.size}"
		counter.visibility = if (urls.size > 1) View.VISIBLE else View.INVISIBLE
		save.visibility = if (canSave && video(start).isEmpty()) View.VISIBLE else View.INVISIBLE
	}
}

/** A video: shown at once with a loading note, played when downloaded (FGVideoViewer). Drawn on a
 *  TextureView: VideoView's own surface stays black on some phones while the sound plays. A thin bar
 *  at the very bottom, hidden by default: a tap shows it with the controls, and it hides again. */
class VideoActivity : Activity(), TextureView.SurfaceTextureListener {
	private var file: File? = null
	private var player: ExoPlayer? = null
	private lateinit var note: TextView
	private var surface: Surface? = null
	private lateinit var texture: TextureView
	private lateinit var chrome: View
	private lateinit var seek: SeekBar
	private lateinit var playPause: TextView
	private lateinit var time: TextView
	private var videoW = 0
	private var videoH = 0
	private val tick = object : Runnable {
		override fun run() {
			player?.let { p ->
				val total = p.duration.takeIf { it != C.TIME_UNSET }?.toInt() ?: 0
				if (total > 0 && seek.max != total) seek.max = total
				if (!seeking) seek.progress = p.currentPosition.toInt()
				time.text = "${clock(p.currentPosition.toInt())} / ${clock(total)}"
			}
			Net.main.postDelayed(this, 250)
		}
	}
	private val hide = Runnable { chrome.visibility = View.GONE }
	private var seeking = false

	private fun clock(ms: Int) = (ms / 1000).let { "%d:%02d".format(it / 60, it % 60) }

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val url = intent.getStringExtra("url").orEmpty()
		val canSave = intent.getBooleanExtra("save", false)
		window.statusBarColor = Color.BLACK
		val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
		texture = TextureView(this).apply { surfaceTextureListener = this@VideoActivity }
		frame.addView(texture, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
		note = label(L("Loading…"), 15f, Color.WHITE).apply { gravity = Gravity.CENTER; setPadding(dp(30), 0, dp(30), 0) }
		frame.addView(note, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
		// Everything that hides together: the top bar and the thin bar with its play button.
		val box = FrameLayout(this)
		val top = LinearLayout(this).apply { setPadding(dp(10), dp(10), dp(10), dp(10)) }
		top.addView(label("✕", 20f, Color.WHITE, true).apply {
			background = rounded(0x99000000.toInt(), dp(22).toFloat()); gravity = Gravity.CENTER
			contentDescription = L("Close")
			setOnClickListener { finish() }
		}, LinearLayout.LayoutParams(dp(44), dp(44)))
		top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
		if (canSave) top.addView(Media.saveButton(this).apply {
			setOnClickListener {
				val f = file ?: return@setOnClickListener
				if (!Media.canSave(this@VideoActivity)) return@setOnClickListener
				Net.bg { val ok = Media.save(this@VideoActivity, f.readBytes(), true); Net.ui { toast(if (ok) L("Saved to Photos") else L("Could not save")) } }
			}
		}, LinearLayout.LayoutParams(dp(44), dp(44)))
		box.addView(top, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
		val bottom = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			setPadding(dp(8), dp(4), dp(12), dp(10))
			setBackgroundColor(0x66000000)
		}
		playPause = label("❚❚", 16f, Color.WHITE, true).apply {
			gravity = Gravity.CENTER
			setOnClickListener { player?.let { p -> if (p.isPlaying) p.pause() else { if (p.playbackState == Player.STATE_ENDED) p.seekTo(0); p.play() }; Net.main.postDelayed({ paintPlay() }, 100); showChrome() } }
		}
		bottom.addView(playPause, LinearLayout.LayoutParams(dp(40), dp(36)))
		seek = SeekBar(this).apply {
			setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
				override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) { if (fromUser) player?.seekTo(v.toLong()) }
				override fun onStartTrackingTouch(s: SeekBar) { seeking = true; Net.main.removeCallbacks(hide) }
				override fun onStopTrackingTouch(s: SeekBar) { seeking = false; showChrome() }
			})
		}
		bottom.addView(seek, LinearLayout.LayoutParams(0, WRAP, 1f))
		time = label("", 12f, Color.WHITE)
		bottom.addView(time)
		box.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
		box.visibility = View.GONE
		chrome = box
		frame.addView(box, FrameLayout.LayoutParams(MATCH, MATCH))
		// A short tap shows or hides the controls; nothing else on the picture reacts to a touch.
		frame.setOnClickListener { if (chrome.visibility == View.VISIBLE) { Net.main.removeCallbacks(hide); chrome.visibility = View.GONE } else showChrome() }
		setContentView(frame)
		Net.bg {
			val data = Media.bytes(url, true)
			val f = data?.let { File(cacheDir, "video-${UUID.randomUUID()}.mp4").apply { writeBytes(it) } }
			Net.ui {
				if (isDestroyed) { f?.delete(); return@ui }   // left while it was loading
				if (f == null) { note.text = L("Could not load the video"); return@ui }
				file = f
				note.visibility = View.GONE
				play()
			}
		}
	}

	private fun showChrome() {
		chrome.visibility = View.VISIBLE
		Net.main.removeCallbacks(hide)
		Net.main.postDelayed(hide, 3000)
	}

	private fun paintPlay() { playPause.text = if (player?.isPlaying == true) "❚❚" else "▶" }

	/** Once both the file and the surface are there. ExoPlayer, with decoder fallback: when the
	 *  first decoder cannot show the picture (HDR / Dolby Vision from an iPhone) another one is
	 *  tried, where MediaPlayer played the sound over a black picture. */
	private fun play() {
		val f = file ?: return
		val s = surface ?: return
		if (player != null) return
		val renderers = DefaultRenderersFactory(this).setEnableDecoderFallback(true)
		// After the phone's own decoder failed: Android's software decoder first. Slower, but it
		// decodes what an old chip cannot (1080p at 50 fps, H.264 level 4.2 on a Redmi 4X).
		if (software) renderers.setMediaCodecSelector { mime, secure, tunneling ->
			androidx.media3.exoplayer.mediacodec.MediaCodecUtil.getDecoderInfos(mime, secure, tunneling).sortedBy { if (it.softwareOnly) 0 else 1 }
		}
		val p = ExoPlayer.Builder(this, renderers).build()
		player = p
		p.setVideoSurface(s)
		p.addListener(object : Player.Listener {
			override fun onVideoSizeChanged(size: VideoSize) {
				videoW = (size.width * size.pixelWidthHeightRatio).toInt(); videoH = size.height
				if (size.unappliedRotationDegrees % 180 != 0) { val w = videoW; videoW = videoH; videoH = w }
				fitVideo()
			}
			override fun onIsPlayingChanged(isPlaying: Boolean) { paintPlay() }
			// A picture on screen: "Loading…" (or any message) goes away.
			override fun onRenderedFirstFrame() { note.visibility = View.GONE }
			override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) { paintPlay(); showChrome() } }
			override fun onTracksChanged(tracks: Tracks) {
				// A picture this phone cannot decode: said on screen (the sound goes on), and noted in
				// the journal with its format so that it can be looked at.
				for (g in tracks.groups) {
					if (g.type != C.TRACK_TYPE_VIDEO || g.isSupported) continue
					val fmt = g.getTrackFormat(0)
					// Only noted: the software decoder often shows it anyway; the message comes only if
					// the picture really cannot be shown (sound alone, below).
					Journal.record("video.unsupported", mapOf("mime" to fmt.sampleMimeType.orEmpty(), "codecs" to fmt.codecs.orEmpty(), "size" to "${fmt.width}x${fmt.height}"))
				}
			}
			override fun onPlayerError(error: PlaybackException) {
				// In the journal: the error, the video's format and this phone's decoders for it,
				// so that what fails can be looked at.
				val fmt = p.videoFormat ?: p.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.getTrackFormat(0)
				val mime = fmt?.sampleMimeType.orEmpty()
				Journal.record("video.error", mapOf("code" to error.errorCodeName, "message" to (error.cause?.toString() ?: error.message.orEmpty()).take(300),
					"mime" to mime, "codecs" to fmt?.codecs.orEmpty(), "size" to "${fmt?.width}x${fmt?.height}", "decoders" to decoders(mime)))
				// The picture cannot be decoded: the sound at least, as before, and it says so.
				val decoding = error.errorCode in PlaybackException.ERROR_CODE_DECODER_INIT_FAILED..PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED
				if (decoding && !software) {
					// Once more with the software decoder, from where it stopped.
					software = true
					val at = p.currentPosition
					p.release(); player = null
					play()
					player?.seekTo(at)
					return
				}
				if (decoding && !soundOnly) {
					soundOnly = true
					p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
					p.prepare(); p.play()
					note.text = L("This phone cannot show this video's picture.")
					note.visibility = View.VISIBLE
					return
				}
				toast(L("Could not load the video"))
			}
		})
		p.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
		p.prepare()
		p.play()
		Net.main.post(tick)
	}

	private var soundOnly = false
	private var software = false

	/** This phone's decoders for [mime] (for the journal). */
	private fun decoders(mime: String): String = if (mime.isEmpty()) "" else try {
		android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS).codecInfos
			.filter { !it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } }.joinToString(",") { it.name }
	} catch (e: Throwable) { "" }

	/** Its own proportions, as large as the screen allows. */
	private fun fitVideo() {
		if (videoW <= 0 || videoH <= 0 || texture.width == 0) return
		val vw = texture.width.toFloat(); val vh = texture.height.toFloat()
		val s = minOf(vw / videoW, vh / videoH)
		val m = Matrix()
		m.setScale(videoW * s / vw, videoH * s / vh, vw / 2f, vh / 2f)
		texture.setTransform(m)
	}

	override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { surface = Surface(st); play() }
	override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = fitVideo()
	override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { player?.clearVideoSurface(); surface?.release(); surface = null; return true }
	override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

	override fun onPause() { super.onPause(); player?.let { if (it.isPlaying) it.pause(); paintPlay() } }

	override fun onDestroy() {
		Net.main.removeCallbacks(tick); Net.main.removeCallbacks(hide)
		player?.release(); player = null
		file?.delete()
		super.onDestroy()
	}
}

/** An album: mine (add, delete, save all) or someone else's (view only, nothing saved). */
class AlbumActivity : Screen() {
	private var id = ""
	private var mine = false
	private var content: List<JSONObject> = emptyList()
	private val picked = LinkedHashSet<String>()
	private var selecting = false
	private lateinit var grid: RecyclerView
	private lateinit var note: TextView
	private lateinit var bar: LinearLayout
	private var trash: View? = null
	private var select: TextView? = null

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		id = intent.getStringExtra("id").orEmpty()
		mine = intent.getBooleanExtra("mine", false)
		bar = bar(intent.getStringExtra("title").orEmpty().ifEmpty { L("Album") })
		if (mine) {
			barButton(bar, "plus", label = L("Add")) { startActivityForResult(Media.pickIntent(), 31) }
			barButton(bar, "download", label = L("Save all")) { saveAll() }
			trash = barButton(bar, "trash", T.danger, L("Remove from album")) { removePicked() }
			select = barText(bar, L("Select")) { toggleSelect() }
			refreshBar()
		} else intent.getStringExtra("owner")?.takeIf { it.isNotEmpty() }?.let { owner ->
			barButton(bar, "bubble", label = L("Chat")) { openChat(owner, intent.getStringExtra("ownerName") ?: intent.getStringExtra("title").orEmpty()) }
			barButton(bar, "person", label = L("Profile")) { openProfile(owner) }
		}
		note = label("", 15f, T.muted).apply { gravity = Gravity.CENTER; setPadding(dp(24), dp(24), dp(24), dp(24)) }
		root.addView(note, LinearLayout.LayoutParams(MATCH, WRAP))
		grid = RecyclerView(this)
		grid.layoutManager = GridLayoutManager(this, 3)
		grid.adapter = Adapter()
		root.addView(grid, LinearLayout.LayoutParams(MATCH, 0, 1f))
		load()
	}

	private fun load() {
		note.text = L("Loading…")
		var ephemeral = intent.getBooleanExtra("ephemeral", false)
		var expires = intent.getLongExtra("expires", 0L)
		if (!mine) AlbumCache.sweep(this)
		// Kept on the phone: shown at once (and without network), then brought up to date.
		if (!mine) AlbumCache.get(this, id)?.let { kept -> content = kept; note.visibility = View.GONE; grid.adapter?.notifyDataSetChanged() }
		// Someone else's album: its content first, then the view recorded. After the view of a
		// view-once album, Grindr refuses everything else (403): asked the other way round, it showed nothing.
		Net.req("GET", "/v2/albums/$id") { first ->
			fun show(r: Net.Res) {
				val got = r.json.objects("content").ifEmpty { r.json.objects("album.content") }
				// The album's own answer says whether its share ends: it has the last word.
				val end = listOf("expiresAt", "shareExpiresAt", "album.expiresAt", "album.shareExpiresAt").map { r.json.num(it) }.firstOrNull { it > 0 }
				if (end != null) { expires = end.toLong(); ephemeral = true }
				val kept = if (mine) null else AlbumCache.get(this, id)
				when {
					// Someone else's album, seen: kept on the phone until it expires.
					!mine && r.error == null && got.isNotEmpty() -> { content = got; AlbumCache.keep(this, id, got, expires, ephemeral) }
					// Refused or failed after the first opening: the copy kept on the phone, until its end.
					kept != null && (r.error != null || got.isEmpty()) -> {
						// A refusal is not always the end of the share: Grindr also refuses albums
						// beyond what a free account may open. The copy goes only if the album is
						// really no longer in the list of what this person shares with me.
						if (r.status == 403) intent.getStringExtra("owner")?.takeIf { it.isNotEmpty() }?.let { owner ->
							Net.req("GET", "/v2/albums/shares/$owner") { sh ->
								val listed = sh.json.objects("albums").any { it.str("albumId") == id }
								if (sh.error == null && !listed) AlbumCache.noLongerShared(this, id)
							}
						}
						content = AlbumCache.get(this, id) ?: emptyList()
					}
					else -> content = got
				}
				val fromCopy = !mine && (r.error != null || got.isEmpty()) && content.isNotEmpty()
				note.text = when {
					fromCopy -> keptNote(expires)
					r.error != null -> if (r.status == 403) L("This album is no longer shared with you.") else r.error
					content.isEmpty() -> L("Empty album.")
					ephemeral || expires > 0 -> keptNote(expires)
					else -> ""
				}
				note.visibility = if (note.text.isEmpty()) View.GONE else View.VISIBLE
				grid.adapter?.notifyDataSetChanged()
			}
			show(first)
			if (!mine && first.error == null) Net.req("GET", "/v3/albums/$id/view") {}
		}
	}

	/** An ephemeral album says so, with how long it stays. */
	private fun keptNote(fallback: Long = intent.getLongExtra("expires", 0L)): String {
		val end = AlbumCache.expires(this, id).takeIf { it > 0 } ?: fallback
		val rest = end - System.currentTimeMillis()
		return if (rest <= 0) L("⏳ Ephemeral album") else "⏳ " + Lf("Ephemeral album: kept on this phone for %@ more", AlbumCache.left(rest))
	}

	private fun thumb(c: JSONObject) = c.str("thumbUrl").ifEmpty { c.str("coverUrl") }.ifEmpty { c.str("url") }
	private fun isVideo(c: JSONObject) = c.str("contentType").startsWith("video")

	private fun refreshBar() {
		select?.text = if (selecting) L("Done") else L("Select")
		trash?.visibility = if (selecting) View.VISIBLE else View.GONE
		trash?.alpha = if (picked.isEmpty()) 0.4f else 1f
		for (i in 0..1) bar.getChildAt(i).visibility = if (selecting) View.GONE else View.VISIBLE
	}

	private fun toggleSelect() {
		selecting = !selecting
		picked.clear()
		refreshBar()
		grid.adapter?.notifyDataSetChanged()
	}

	private fun removePicked() {
		if (picked.isEmpty()) return
		confirm(Lf("Remove %lu item(s) from the album?", picked.size), L("Remove")) { remove(picked.toList()) }
	}

	private fun remove(ids: List<String>) {
		var left = ids.size
		var failures = 0
		for (cid in ids) Net.req("DELETE", "/v1/albums/$id/content/$cid") { r ->
			if (r.error != null) failures++
			if (--left == 0) {
				if (failures > 0) alert(Lf("%ld failed", failures))
				if (selecting) toggleSelect()
				load()
			}
		}
	}

	private fun saveAll() {
		if (content.isEmpty() || !Media.canSave(this)) return
		confirm(Lf("Save %lu item(s) to Photos?", content.size), L("Save")) {
			val items = content.toList()
			Net.bg {
				var saved = 0
				for ((i, c) in items.withIndex()) {
					Net.ui { nav?.title?.text = "${i + 1} / ${items.size}" }
					val url = c.str("url").ifEmpty { thumb(c) }
					val data = Media.bytes(url, isVideo(c)) ?: continue
					if (Media.save(this, data, isVideo(c))) saved++
				}
				Net.ui { nav?.title?.text = intent.getStringExtra("title").orEmpty().ifEmpty { L("Album") }; alert(Lf("%lu of %lu item(s) saved", saved, items.size)) }
			}
		}
	}

	@Deprecated("Activity result")
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (requestCode != 31 || resultCode != RESULT_OK) return
		val uris = Media.uris(data)
		toast(L("Sending…"))
		Net.bg {
			var failures = 0
			for (u in uris) {
				val jpeg = Media.jpegOf(this, u)
				if (jpeg == null) { failures++; continue }
				val boundary = UUID.randomUUID().toString()
				val body = ByteArrayOutputStream()
				body.write("--$boundary\r\nContent-Disposition: form-data; name=\"content\"; filename=\"\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray())
				body.write(jpeg)
				body.write("\r\n--$boundary--\r\n".toByteArray())
				if (Net.finish(try { Core.upload("POST", "/v1/albums/$id/content?isFresh=false", "multipart/form-data; boundary=$boundary", body.toByteArray(), false) } catch (e: Throwable) { "" }).error != null) failures++
			}
			Net.ui { if (failures > 0) alert(L("Upload failed"), Lf("%ld failed", failures)); load() }
		}
	}

	private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
		override fun getItemCount() = content.size
		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
			val box = Square(parent.context).apply {
				layoutParams = RecyclerView.LayoutParams(MATCH, WRAP).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
				clipRounded(dp(6).toFloat(), T.surface2)
			}
			box.addView(ImageView(parent.context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(MATCH, MATCH))
			box.addView(label("▶", 26f, Color.WHITE).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(MATCH, MATCH))
			return object : RecyclerView.ViewHolder(box) {}
		}

		override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
			val c = content[position]
			val box = h.itemView as Square
			val iv = box.getChildAt(0) as ImageView
			Img.load(iv, thumb(c), null, dp(160))
			box.getChildAt(1).visibility = if (isVideo(c)) View.VISIBLE else View.GONE
			val cid = c.str("contentId")
			iv.alpha = if (selecting && cid !in picked) 0.5f else 1f
			box.foreground = if (selecting && cid in picked) rounded(0, dp(6).toFloat(), dp(3), T.accent) else null
			box.setOnClickListener {
				if (selecting) { if (!picked.add(cid)) picked.remove(cid); refreshBar(); notifyItemChanged(h.adapterPosition); return@setOnClickListener }
				if (mine && !isVideo(c)) dialog().setItems(arrayOf(L("View"), L("Remove from album"))) { _, i -> if (i == 0) view(c) else remove(listOf(cid)) }.show()
				else view(c)
			}
		}

		/** Photos and videos in one row, swiped from one to the next. */
		private fun view(c: JSONObject) {
			startActivity(Intent(this@AlbumActivity, PhotoViewerActivity::class.java)
				.putStringArrayListExtra("urls", ArrayList(content.map { if (isVideo(it)) thumb(it) else it.str("url").ifEmpty { thumb(it) } }))
				.putStringArrayListExtra("videos", ArrayList(content.map { if (isVideo(it)) it.str("url") else "" }))
				.putExtra("index", content.indexOf(c).coerceAtLeast(0)).putExtra("save", mine))
		}
	}
}

/** Me › My albums: created, opened, renamed, deleted; from a chat ("pick"), the one to share. */
class MyAlbumsActivity : Screen() {
	private lateinit var list: Form
	private val picking get() = intent.getBooleanExtra("pick", false)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		barButton(bar(if (picking) L("Share an album") else L("My albums")), "plus", label = L("New album")) {
			ask(L("New album"), "", L("Create")) { name -> Net.req("POST", "/v2/albums", mapOf("albumName" to name)) { r -> if (r.error != null) alert(L("Failed"), r.error); load() } }
		}
		list = page()
	}

	override fun onResume() { super.onResume(); load() }

	private fun load() {
		Net.req("GET", "/v1/albums") { r ->
			list.clear()
			list.gap()
			val albums = r.json.objects("albums")
			if (albums.isEmpty()) { list.footer(r.error ?: L("No albums yet.")); return@req }
			for (a in albums) {
				val id = a.str("albumId")
				val name = a.str("albumName").ifEmpty { L("Untitled album") }
				val n = a.objects("content").size.let { if (it > 0) it else (a.num("contentCount.imageCount") + a.num("contentCount.videoCount")).toInt() }
				list.row(name, Lf("%ld items · shared with %@", n, a.str("sharedCount").ifEmpty { "0" }), chevron = !picking, big = true) {
					if (picking) { setResult(RESULT_OK, Intent().putExtra("id", id)); finish() }
					else startActivity(Intent(this, AlbumActivity::class.java).putExtra("id", id).putExtra("mine", true).putExtra("title", name))
				}.apply { if (!picking) setOnLongClickListener { manage(id, a.str("albumName")); true } }
			}
			if (!picking) list.footer(L("Press and hold an album to rename or delete it."))
		}
	}

	private fun ask(title: String, start: String, button: String, done: (String) -> Unit) {
		val field = field(L("Name"), start)
		dialog().setTitle(title).setView(boxed(field)).setNegativeButton(L("Cancel"), null)
			.setPositiveButton(button) { _, _ -> done(field.text.toString().trim()) }.show()
	}

	private fun manage(id: String, name: String) {
		dialog().setTitle(name.ifEmpty { L("Untitled album") }).setItems(arrayOf(L("Rename"), L("Delete"))) { _, i ->
			if (i == 0) ask(L("Rename"), name, L("Save")) { n -> Net.req("PUT", "/v2/albums/$id", mapOf("albumName" to n)) { load() } }
			else confirm(L("Delete this album?"), L("Delete")) { Net.req("DELETE", "/v1/albums/$id") { load() } }
		}.show()
	}
}
