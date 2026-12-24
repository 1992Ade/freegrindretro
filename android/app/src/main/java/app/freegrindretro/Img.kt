package app.freegrindretro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.LruCache
import android.widget.ImageView
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Read a picked image, downscaled to at most [maxPx] on its long edge, as JPEG bytes. Shared by chat and Right Now. */
fun Context.jpegBytes(uri: Uri, maxPx: Int = 1600): ByteArray? {
	val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
	contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
	var sample = 1
	while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
	val bmp = contentResolver.openInputStream(uri)?.use {
		BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
	} ?: return null
	val scale = minOf(1f, maxPx.toFloat() / maxOf(bmp.width, bmp.height))
	val sized = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
	val out = ByteArrayOutputStream()
	sized.compress(Bitmap.CompressFormat.JPEG, 85, out)
	return out.toByteArray()
}

/** Pictures through the core (its own certificates: fine on old Android), cached in memory and on disk. */
object Img {
	private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
		override fun sizeOf(key: String, value: Bitmap) = value.byteCount
	}
	private val pool = Executors.newFixedThreadPool(3)
	private lateinit var dir: File
	private lateinit var app: Context

	fun init(ctx: Context) {
		app = ctx.applicationContext
		dir = File(ctx.cacheDir, "img").apply { mkdirs() }
	}

	fun thumb(hash: String) = "https://cdns.grindr.com/images/thumb/320x320/$hash"
	fun full(hash: String) = "https://cdns.grindr.com/images/profile/1024x1024/$hash"

	/** The picture already in memory, if any. */
	fun known(url: String): Bitmap? = memory.get(url)

	fun load(view: ImageView, url: String?, placeholder: Drawable? = null, size: Int = 0) {
		view.tag = url
		if (url.isNullOrEmpty()) {
			view.setImageDrawable(placeholder)
			return
		}
		val known = memory.get(url)
		if (known != null) {
			view.setImageBitmap(known)
			return
		}
		view.setImageDrawable(placeholder)
		pool.execute {
			val bitmap = fetch(url, size)
			Net.main.post { if (view.tag == url && bitmap != null) view.setImageBitmap(bitmap) }
		}
	}

	fun fetch(url: String, size: Int = 0): Bitmap? {
		val file = File(dir, sha1(url))
		var bytes: ByteArray? = if (file.exists()) file.readBytes() else null
		if (bytes == null) {
			bytes = try { Core.fetchMedia(url, false) } catch (e: Throwable) { null }
			if (bytes != null) try { file.writeBytes(bytes) } catch (e: Exception) {}
		}
		if (bytes == null) return null
		val opts = BitmapFactory.Options()
		if (size > 0) {
			opts.inJustDecodeBounds = true
			BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
			var sample = 1
			while (opts.outWidth / (sample * 2) >= size && opts.outHeight / (sample * 2) >= size) sample *= 2
			opts.inSampleSize = sample
			opts.inJustDecodeBounds = false
		}
		val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
		memory.put(url, bitmap)
		return bitmap
	}

	fun size(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

	fun clear() {
		memory.evictAll()
		dir.listFiles()?.forEach { it.delete() }
	}

	private fun sha1(s: String): String =
		MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

	/** Grey silhouette for profiles without a photo, in the current palette. */
	fun noPhoto(ctx: Context): Drawable {
		val side = ctx.dp(120)
		val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
		val canvas = Canvas(bitmap)
		canvas.drawColor(T.surface2)
		ctx.icon("tab-user", T.muted)?.let {
			val pad = side / 4
			it.setBounds(pad, pad, side - pad, side - pad)
			it.draw(canvas)
		}
		return BitmapDrawable(ctx.resources, bitmap)
	}
}
