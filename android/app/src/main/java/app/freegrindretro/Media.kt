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
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.VideoView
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
	/** A JPEG of at most 1600 px from a picked file. */
	fun jpegOf(ctx: Context, uri: Uri, max: Int = 1600): ByteArray? {
		val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
		ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
		var sample = 1
		while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max) sample *= 2
		val bmp = ctx.contentResolver.openInputStream(uri)?.use {
			BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
		} ?: return null
		val scale = minOf(1f, max.toFloat() / maxOf(bmp.width, bmp.height))
		val sized = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
		val out = ByteArrayOutputStream()
		sized.compress(Bitmap.CompressFormat.JPEG, 85, out)
		return out.toByteArray()
	}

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

	fun bytes(url: String, video: Boolean = false): ByteArray? = try { Core.fetchMedia(url, video) } catch (e: Throwable) { null }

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

/** Full-screen photos, swiped one to the next (FGPhotoViewer). "save" allows the download button. */
class PhotoViewerActivity : Activity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val urls = intent.getStringArrayListExtra("urls") ?: arrayListOf()
		val canSave = intent.getBooleanExtra("save", false)
		// A view-once photo: no screenshot, nothing saved.
		if (intent.getBooleanExtra("secure", false)) window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
		window.statusBarColor = Color.BLACK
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
			background = rounded(0x99000000.toInt(), dp(18).toFloat()); gravity = Gravity.CENTER
			setOnClickListener { finish() }
		}, LinearLayout.LayoutParams(dp(36), dp(36)))
		controls.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
		controls.addView(counter)
		controls.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
		val save = label("⤓", 20f, Color.WHITE, true).apply {
			background = rounded(0x99000000.toInt(), dp(18).toFloat()); gravity = Gravity.CENTER
			contentDescription = L("Save")
			visibility = if (canSave) View.VISIBLE else View.INVISIBLE
		}
		controls.addView(save, LinearLayout.LayoutParams(dp(36), dp(36)))
		pager.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
			override fun getItemCount() = urls.size
			override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(ImageView(parent.context).apply {
				layoutParams = RecyclerView.LayoutParams(MATCH, MATCH)
				scaleType = ImageView.ScaleType.FIT_CENTER
				// A tap hides or shows the buttons.
				setOnClickListener { controls.visibility = if (controls.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
			}) {}
			override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
				Img.load(h.itemView as ImageView, urls[position], null, 0)
			}
		}
		fun page(): Int = (pager.layoutManager as LinearLayoutManager).findFirstCompletelyVisibleItemPosition().let { if (it < 0) (pager.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() else it }
		pager.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) { counter.text = "${page() + 1} / ${urls.size}" }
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
	}
}

/** A video: shown at once with a loading note, played when downloaded (FGVideoViewer). */
class VideoActivity : Activity() {
	private var file: File? = null

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val url = intent.getStringExtra("url").orEmpty()
		val canSave = intent.getBooleanExtra("save", false)
		val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
		val video = VideoView(this)
		frame.addView(video, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
		val note = label(L("Loading…"), 15f, Color.WHITE)
		frame.addView(note, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
		val bar = LinearLayout(this).apply { setPadding(dp(10), dp(10), dp(10), dp(10)) }
		bar.addView(label("✕", 20f, Color.WHITE, true).apply {
			background = rounded(0x99000000.toInt(), dp(18).toFloat()); gravity = Gravity.CENTER
			setOnClickListener { finish() }
		}, LinearLayout.LayoutParams(dp(36), dp(36)))
		bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
		if (canSave) bar.addView(label("⤓", 20f, Color.WHITE, true).apply {
			background = rounded(0x99000000.toInt(), dp(18).toFloat()); gravity = Gravity.CENTER
			setOnClickListener {
				val f = file ?: return@setOnClickListener
				if (!Media.canSave(this@VideoActivity)) return@setOnClickListener
				Net.bg { val ok = Media.save(this@VideoActivity, f.readBytes(), true); Net.ui { toast(if (ok) L("Saved to Photos") else L("Could not save")) } }
			}
		}, LinearLayout.LayoutParams(dp(36), dp(36)))
		frame.addView(bar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
		setContentView(frame)
		Net.bg {
			val data = Media.bytes(url, true)
			val f = data?.let { File(cacheDir, "video-${UUID.randomUUID()}.mp4").apply { writeBytes(it) } }
			Net.ui {
				if (f == null) { note.text = L("Could not load the video"); return@ui }
				file = f
				note.visibility = View.GONE
				video.setMediaController(MediaController(this))
				video.setVideoURI(Uri.fromFile(f))
				video.start()
			}
		}
	}

	override fun onDestroy() {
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

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		id = intent.getStringExtra("id").orEmpty()
		mine = intent.getBooleanExtra("mine", false)
		bar = bar(intent.getStringExtra("title").orEmpty().ifEmpty { L("Album") })
		if (mine) {
			barButton(bar, "plus") { startActivityForResult(Media.pickIntent(), 31) }
			barButton(bar, "download") { saveAll() }
			bar.addView(label(L("Select"), 15f, T.accent).apply { setPadding(dp(8), 0, dp(8), 0); setOnClickListener { toggleSelect(this) } })
		} else intent.getStringExtra("owner")?.takeIf { it.isNotEmpty() }?.let { owner ->
			barButton(bar, "person") { startActivity(Intent(this, ProfileActivity::class.java).putExtra("id", owner)) }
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
		val path = if (mine) "/v2/albums/$id" else "/v3/albums/$id/view"
		Net.req("GET", path) { first ->
			fun show(r: Net.Res) {
				content = r.json.objects("content").ifEmpty { r.json.objects("album.content") }
				note.text = if (r.error != null) (if (r.status == 403) L("This album is no longer shared with you.") else r.error) else if (content.isEmpty()) L("Empty album.") else ""
				note.visibility = if (note.text.isEmpty()) View.GONE else View.VISIBLE
				grid.adapter?.notifyDataSetChanged()
			}
			if (mine || first.json.objects("content").isNotEmpty()) show(first)
			else Net.req("GET", "/v2/albums/$id") { show(it) }
		}
	}

	private fun thumb(c: JSONObject) = c.str("thumbUrl").ifEmpty { c.str("coverUrl") }.ifEmpty { c.str("url") }
	private fun isVideo(c: JSONObject) = c.str("contentType").startsWith("video")

	private fun toggleSelect(label: TextView) {
		selecting = !selecting
		picked.clear()
		label.text = if (selecting) L("Delete") else L("Select")
		label.setTextColor(if (selecting) T.danger else T.accent)
		if (!selecting) return
		label.setOnClickListener {
			if (picked.isEmpty()) { selecting = false; label.text = L("Select"); label.setTextColor(T.accent); label.setOnClickListener { toggleSelect(label) }; grid.adapter?.notifyDataSetChanged(); return@setOnClickListener }
			confirm(Lf("Delete %lu item(s)?", picked.size), L("Delete")) {
				var left = picked.size
				for (cid in picked.toList()) Net.req("DELETE", "/v1/albums/$id/content/$cid") { if (--left == 0) { picked.clear(); load() } }
			}
		}
		grid.adapter?.notifyDataSetChanged()
	}

	private fun saveAll() {
		if (content.isEmpty() || !Media.canSave(this)) return
		confirm(Lf("Save %lu item(s) to Photos?", content.size), L("Save")) {
			val items = content.toList()
			Net.bg {
				var saved = 0
				for ((i, c) in items.withIndex()) {
					Net.ui { title = "${i + 1} / ${items.size}" }
					val url = c.str("url").ifEmpty { thumb(c) }
					val data = Media.bytes(url, isVideo(c)) ?: continue
					if (Media.save(this, data, isVideo(c))) saved++
				}
				Net.ui { toast(Lf("%lu of %lu item(s) saved", saved, items.size)) }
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
			for (u in uris) {
				val jpeg = Media.jpegOf(this, u) ?: continue
				val boundary = UUID.randomUUID().toString()
				val body = ByteArrayOutputStream()
				body.write("--$boundary\r\nContent-Disposition: form-data; name=\"content\"; filename=\"\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray())
				body.write(jpeg)
				body.write("\r\n--$boundary--\r\n".toByteArray())
				try { Core.upload("POST", "/v1/albums/$id/content?isFresh=false", "multipart/form-data; boundary=$boundary", body.toByteArray(), false) } catch (e: Throwable) {}
			}
			Net.ui { load() }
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
				if (selecting) { if (!picked.add(cid)) picked.remove(cid); notifyItemChanged(h.adapterPosition); return@setOnClickListener }
				if (isVideo(c)) startActivity(Intent(this@AlbumActivity, VideoActivity::class.java).putExtra("url", c.str("url")).putExtra("save", mine))
				else {
					val photos = content.filter { !isVideo(it) }
					startActivity(Intent(this@AlbumActivity, PhotoViewerActivity::class.java)
						.putStringArrayListExtra("urls", ArrayList(photos.map { it.str("url").ifEmpty { thumb(it) } }))
						.putExtra("index", photos.indexOf(c).coerceAtLeast(0)).putExtra("save", mine))
				}
			}
		}
	}
}

/** Me › Albums: my albums, created, renamed, deleted, opened. */
class MyAlbumsActivity : Screen() {
	private lateinit var list: LinearLayout

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(L("My albums"))
		barButton(bar, "plus") { create() }
		list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		root.addView(android.widget.ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(MATCH, MATCH))
	}

	override fun onResume() {
		super.onResume()
		load()
	}

	private fun load() {
		Net.req("GET", "/v1/albums") { r ->
			list.removeAllViews()
			val albums = r.json.objects("albums")
			if (albums.isEmpty()) list.addView(label(r.error ?: L("No albums yet. Create one with +."), 15f, T.muted).apply { setPadding(dp(16), dp(24), dp(16), dp(24)) })
			for (a in albums) {
				val id = a.str("albumId")
				val name = a.str("albumName").ifEmpty { L("Untitled album") }
				val row = LinearLayout(this).apply {
					orientation = LinearLayout.VERTICAL
					setBackgroundColor(T.surface)
					setPadding(dp(16), dp(12), dp(16), dp(12))
					setOnClickListener {
						// From a chat: the album to share.
						if (intent.getBooleanExtra("pick", false)) { setResult(RESULT_OK, Intent().putExtra("id", id)); finish() }
						else startActivity(Intent(this@MyAlbumsActivity, AlbumActivity::class.java).putExtra("id", id).putExtra("mine", true).putExtra("title", name))
					}
					setOnLongClickListener { manage(id, name); true }
				}
				row.addView(label(name, 16f, T.text))
				val n = a.objects("content").size
				row.addView(label(Lf("%ld items · shared with %@", n, a.str("sharedCount").ifEmpty { "0" }), 13f, T.muted))
				list.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
			}
			list.addView(label(L("Press and hold an album to rename or delete it."), 13f, T.muted).apply { setPadding(dp(16), dp(12), dp(16), dp(12)) })
		}
	}

	private fun ask(title: String, start: String, done: (String) -> Unit) {
		val field = EditText(this).apply { setText(start); setTextColor(T.text) }
		dialog().setTitle(title).setView(field).setNegativeButton(L("Cancel"), null)
			.setPositiveButton(L("Save")) { _, _ -> done(field.text.toString().trim()) }.show()
	}

	private fun create() = ask(L("New album"), "") { name -> Net.req("POST", "/v2/albums", mapOf("albumName" to name)) { load() } }

	private fun manage(id: String, name: String) {
		dialog().setTitle(name).setItems(arrayOf(L("Rename"), L("Delete"))) { _, i ->
			if (i == 0) ask(L("Rename"), name) { n -> Net.req("PUT", "/v2/albums/$id", mapOf("albumName" to n)) { load() } }
			else confirm(L("Delete this album?"), L("Delete")) { Net.req("DELETE", "/v1/albums/$id") { load() } }
		}.show()
	}
}
