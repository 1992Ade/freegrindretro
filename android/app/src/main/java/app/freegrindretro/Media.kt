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
		var asking = false
		pager.addOnScrollListener(object : RecyclerView.OnScrollListener() {
			override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
				counter.text = "${page() + 1} / ${urls.size}"
				// At the first photo: the older ones of the conversation are put before it, as on the iPhone.
				val ask = findOlder
				if (ask == null || asking || page() != 0) return
				asking = true
				ask { more ->
					if (isFinishing) return@ask
					if (more.isEmpty()) { findOlder = null; return@ask }   // nothing further back
					val at = page()
					urls.addAll(0, more)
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
				if (isDestroyed) { f?.delete(); return@ui }   // left while it was loading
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
		val path = if (mine) "/v2/albums/$id" else "/v3/albums/$id/view"
		Net.req("GET", path) { first ->
			fun show(r: Net.Res) {
				content = r.json.objects("content").ifEmpty { r.json.objects("album.content") }
				note.text = if (r.error != null) (if (r.status == 403) L("This album is no longer shared with you.") else r.error) else if (content.isEmpty()) L("Empty album.") else ""
				note.visibility = if (note.text.isEmpty()) View.GONE else View.VISIBLE
				grid.adapter?.notifyDataSetChanged()
			}
			if (mine) show(first)
			else Net.req("GET", "/v2/albums/$id") { show(it) }
		}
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
				if (isVideo(c)) startActivity(Intent(this@AlbumActivity, VideoActivity::class.java).putExtra("url", c.str("url")).putExtra("save", mine))
				else if (mine) dialog().setItems(arrayOf(L("View"), L("Remove from album"))) { _, i -> if (i == 0) view(c) else remove(listOf(cid)) }.show()
				else view(c)
			}
		}

		private fun view(c: JSONObject) {
			val photos = content.filter { !isVideo(it) }
			startActivity(Intent(this@AlbumActivity, PhotoViewerActivity::class.java)
				.putStringArrayListExtra("urls", ArrayList(photos.map { it.str("url").ifEmpty { thumb(it) } }))
				.putExtra("index", photos.indexOf(c).coerceAtLeast(0)).putExtra("save", mine))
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
