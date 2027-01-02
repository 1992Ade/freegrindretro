package app.freegrindretro

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Someone else's album, kept on the phone from its first opening until it expires, so that a
 *  failed load (or Grindr counting an opening that showed nothing) does not cost the one look the
 *  sender gave. Nothing is kept past the end of the share: an expired album is deleted, and an
 *  album without a known end is deleted when Grindr says it is no longer shared. */
object AlbumCache {
	/** An ephemeral album whose end Grindr did not give: kept one day after its first opening. */
	private const val UNKNOWN_END_MS = 24 * 3600_000L

	private fun dir(ctx: Context) = File(ctx.filesDir, "albums").apply { mkdirs() }
	private fun meta(ctx: Context, id: String) = File(dir(ctx), "$id.json")
	private fun files(ctx: Context, id: String) = File(dir(ctx), id)

	/** Time left, short: 45 min, 5 h, 3 d. */
	fun left(ms: Long): String = if (ms < 3600e3) Lf("%.0f min", Math.ceil(ms / 60e3)) else if (ms < 86400e3) Lf("%.0f h", ms / 3600e3) else Lf("%.0f d", ms / 86400e3)

	/** The end of the share in ms, 0 when unknown. */
	private fun end(j: JSONObject) = j.optLong("expires")

	/** Keeps the album's list at once, then its photos and videos one by one, in the background. */
	fun keep(ctx: Context, id: String, content: List<JSONObject>, expires: Long, ephemeral: Boolean) {
		val app = ctx.applicationContext
		val end = if (expires > 0) expires else if (ephemeral) System.currentTimeMillis() + UNKNOWN_END_MS else 0L
		val old = read(app, id)
		val keptEnd = old?.let { end(it) }?.takeIf { it > 0 } ?: end   // the first opening's end stays
		Net.bg {
			val folder = files(app, id).apply { mkdirs() }
			val list = JSONArray()
			for ((n, c) in content.withIndex()) {
				val video = c.optString("contentType").startsWith("video")
				val copy = JSONObject(c.toString())
				val url = c.optString("url")
				val local = File(folder, "$n" + if (video) ".mp4" else ".jpg")
				if (!local.exists() && url.isNotEmpty()) Media.bytes(url, video)?.let { local.writeBytes(it) }
				if (local.exists()) copy.put("url", "file://" + local.path)
				val thumb = c.optString("thumbUrl").ifEmpty { c.optString("coverUrl") }
				val small = File(folder, "$n-thumb.jpg")
				if (video && thumb.isNotEmpty() && !small.exists()) Media.bytes(thumb)?.let { small.writeBytes(it) }
				if (small.exists()) copy.put("thumbUrl", "file://" + small.path)
				list.put(copy)
			}
			meta(app, id).writeText(JSONObject().put("expires", keptEnd).put("ephemeral", ephemeral).put("content", list).toString())
		}
	}

	private fun read(ctx: Context, id: String): JSONObject? = try { JSONObject(meta(ctx, id).readText()) } catch (e: Exception) { null }

	/** The kept copy, if any and not expired. */
	fun get(ctx: Context, id: String): List<JSONObject>? {
		val j = read(ctx, id) ?: return null
		if (end(j) in 1 until System.currentTimeMillis()) { forget(ctx, id); return null }
		return j.objects("content").takeIf { it.isNotEmpty() }
	}

	/** Its end, while kept (ms; 0 unknown). */
	fun expires(ctx: Context, id: String) = read(ctx, id)?.let { end(it) } ?: 0L

	/** Grindr says it is no longer shared: kept only if its known end is still ahead (an ephemeral album). */
	fun noLongerShared(ctx: Context, id: String) {
		val j = read(ctx, id) ?: return
		if (end(j) <= System.currentTimeMillis()) forget(ctx, id)
	}

	fun forget(ctx: Context, id: String) {
		meta(ctx, id).delete()
		files(ctx, id).deleteRecursively()
	}

	/** Expired albums go. */
	fun sweep(ctx: Context) {
		val app = ctx.applicationContext
		Net.bg {
			val now = System.currentTimeMillis()
			dir(app).listFiles { f -> f.name.endsWith(".json") }?.forEach { f ->
				val id = f.name.removeSuffix(".json")
				val j = try { JSONObject(f.readText()) } catch (e: Exception) { null }
				if (j == null || end(j) in 1 until now) forget(app, id)
			}
		}
	}
}
