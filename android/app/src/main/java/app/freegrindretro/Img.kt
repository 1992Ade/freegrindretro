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

/** Read a picked image, upright and downscaled to at most [maxPx] on its long edge, as JPEG bytes; null when it
 *  cannot be read. Phones often keep a portrait photo lying down, with a note (EXIF) saying how to turn it: the
 *  new JPEG has no such note (nor the place where the photo was taken), so the picture itself is turned. */
fun Context.jpegBytes(uri: Uri, maxPx: Int = 1600): ByteArray? = try {
	val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
	contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
	var sample = 1
	while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
	val bmp = contentResolver.openInputStream(uri)?.use {
		BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
	}
	if (bmp == null) null else {
		val m = android.graphics.Matrix()
		val scale = minOf(1f, maxPx.toFloat() / maxOf(bmp.width, bmp.height))
		if (scale < 1f) m.postScale(scale, scale)
		when (contentResolver.openInputStream(uri)?.use { jpegOrientation(it) } ?: 1) {
			2 -> m.postScale(-1f, 1f)
			3 -> m.postRotate(180f)
			4 -> m.postScale(1f, -1f)
			5 -> { m.postRotate(90f); m.postScale(-1f, 1f) }
			6 -> m.postRotate(90f)
			7 -> { m.postRotate(-90f); m.postScale(-1f, 1f) }
			8 -> m.postRotate(-90f)
		}
		val sized = if (m.isIdentity) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
		val out = ByteArrayOutputStream()
		sized.compress(Bitmap.CompressFormat.JPEG, 85, out)
		out.toByteArray()
	}
} catch (e: Throwable) {
	Journal.record("photo", mapOf("error" to e.toString()))
	null
}

/** The EXIF orientation of a JPEG, 1 to 8 (1: upright, or nothing said). Android's own reader takes a stream
 *  only from Android 7 on. */
fun jpegOrientation(input: java.io.InputStream): Int {
	val d = java.io.DataInputStream(java.io.BufferedInputStream(input))
	try {
		if (d.readUnsignedShort() != 0xFFD8) return 1
		while (true) {
			val marker = d.readUnsignedShort()
			val size = d.readUnsignedShort() - 2
			if (marker and 0xFF00 != 0xFF00 || marker == 0xFFDA || size < 0) return 1
			val part = ByteArray(size); d.readFully(part)
			if (marker != 0xFFE1 || size < 14 || String(part, 0, 4, Charsets.US_ASCII) != "Exif") continue
			val b = java.nio.ByteBuffer.wrap(part, 6, size - 6).slice()
			b.order(if (b.get(0) == 'I'.code.toByte()) java.nio.ByteOrder.LITTLE_ENDIAN else java.nio.ByteOrder.BIG_ENDIAN)
			val dir = b.getInt(4)
			for (k in 0 until (b.getShort(dir).toInt() and 0xFFFF)) {
				val at = dir + 2 + k * 12
				if (b.getShort(at).toInt() == 0x0112) return (b.getShort(at + 8).toInt()).takeIf { it in 1..8 } ?: 1
			}
			return 1
		}
	} catch (e: Exception) { return 1 }   // cut short or odd: as it is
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
		pool.execute { try { trim() } catch (e: Throwable) {} }
	}

	fun thumb(hash: String) = "https://cdns.grindr.com/images/thumb/320x320/$hash"
	fun full(hash: String) = "https://cdns.grindr.com/images/profile/1024x1024/$hash"

	/** The picture already in memory, if any. */
	fun known(url: String): Bitmap? = memory.snapshot().entries.filter { it.key.startsWith("$url#") }.maxByOrNull { it.value.width }?.value

	/** Kept in memory per size asked: a thumbnail never stands in for the full-screen picture. */
	private fun key(url: String, size: Int) = "$url#$size"

	fun load(view: ImageView, url: String?, placeholder: Drawable? = null, size: Int = 0) {
		view.tag = url
		if (url.isNullOrEmpty()) {
			view.setImageDrawable(placeholder)
			return
		}
		val known = memory.get(key(url, size))
		if (known != null) {
			view.setImageBitmap(known)
			return
		}
		view.setImageDrawable(placeholder)
		pool.execute {
			// A broken file or a lack of memory leaves the picture empty, it does not close the app.
			val bitmap = try { fetch(url, size) } catch (e: Throwable) { null }
			Net.main.post { if (view.tag == url && bitmap != null) view.setImageBitmap(bitmap) }
		}
	}

	fun fetch(url: String, size: Int = 0): Bitmap? {
		val file = File(dir, sha1(url))
		var bytes: ByteArray? = if (url.startsWith("file://")) File(url.removePrefix("file://")).takeIf { it.exists() }?.readBytes()   // an album kept on the phone
			else if (file.exists()) file.readBytes() else null
		if (bytes == null && !url.startsWith("file://")) {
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
		val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
		if (bitmap == null) { file.delete(); return null }   // cut short: asked again next time
		memory.put(key(url, size), bitmap)
		return bitmap
	}

	/** No more than 150 MB kept, the oldest go first: old phones have little room. */
	private fun trim() {
		val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
		var sum = 0L
		for (f in files) { sum += f.length(); if (sum > 150_000_000L) f.delete() }
	}

	/** A view-once photo leaves nothing behind once its conversation is closed. */
	fun forget(url: String) { memory.snapshot().keys.filter { it.startsWith("$url#") }.forEach { memory.remove(it) }; File(dir, sha1(url)).delete() }

	fun size(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

	fun clear() {
		memory.evictAll()
		dir.listFiles()?.forEach { it.delete() }
	}

	private fun sha1(s: String): String =
		MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

	private var blank: Bitmap? = null
	private var blankFor = 0

	/** Grey silhouette for profiles without a photo, in the current palette: the iPhone's, drawn as
	 *  shapes and large enough for the full-width photo of a profile. */
	fun noPhoto(ctx: Context): Drawable {
		val key = T.surface2 xor (T.muted * 31)
		val made = blank?.takeIf { blankFor == key } ?: Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888).also { b ->
			val s = b.width.toFloat()
			val c = Canvas(b)
			c.drawColor(T.surface2)
			val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = T.muted; alpha = 140 }
			c.drawOval(android.graphics.RectF(s * 0.37f, s * 0.22f, s * 0.63f, s * 0.48f), p)
			c.drawPath(android.graphics.Path().apply { moveTo(s * 0.22f, s * 0.80f); cubicTo(s * 0.22f, s * 0.50f, s * 0.78f, s * 0.50f, s * 0.78f, s * 0.80f); close() }, p)
			b.setHasMipMap(true)   // smooth in the small tiles too
			blank = b; blankFor = key
		}
		return BitmapDrawable(ctx.resources, made).apply { setAntiAlias(true); isFilterBitmap = true }
	}
}
