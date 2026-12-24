package app.freegrindretro

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.Executors
import kotlin.math.abs

/** Requests through the core, answered on the main thread (like FGCore on iOS). */
object Net {
	val main = Handler(Looper.getMainLooper())
	private val pool = Executors.newFixedThreadPool(4)

	class Res(val json: Any?, val status: Int, val error: String?)

	fun req(method: String, path: String, body: Any? = null, public: Boolean = false, done: ((Res) -> Unit)? = null) {
		val text = if (body == null) null else Json.write(body)
		pool.execute {
			val raw = try {
				if (public) Core.requestPublic(method, path, text) else Core.request(method, path, text)
			} catch (e: Throwable) {
				""
			}
			val r = finish(raw)
			if (r.error != null && r.status >= 400) Journal.http(method, path, r.status, r.error)
			if (done != null) main.post { done(r) }
		}
	}

	fun finish(raw: String): Res {
		val wrap = Json.parse(raw) as? JSONObject ?: return Res(null, 0, L("Network error"))
		if (!wrap.optBoolean("ok")) return Res(null, 0, wrap.optString("error").ifEmpty { L("Network error") })
		val status = wrap.optInt("status")
		val text = wrap.optString("body")
		val json = if (text.isNotEmpty()) Json.parse(text) else null
		if (status !in 200..299) {
			val message = (json as? JSONObject)?.optString("message").orEmpty()
			return Res(json, status, message.ifEmpty { "HTTP $status" })
		}
		return Res(json, status, null)
	}

	/** Whatever goes wrong in the background is written in the journal: it does not close the app. */
	fun bg(work: () -> Unit) = pool.execute { try { work() } catch (e: Throwable) { Journal.record("background", mapOf("error" to e.toString(), "at" to e.stackTrace.take(6).joinToString("\n"))) } }
	fun ui(work: () -> Unit) {
		main.post(work)
	}
}

object Json {
	fun parse(s: String?): Any? = try {
		if (s.isNullOrEmpty()) null else JSONTokener(s).nextValue()
	} catch (e: Exception) {
		null
	}

	fun write(v: Any?): String = when (v) {
		null -> "null"
		is JSONObject, is JSONArray -> v.toString()
		is Map<*, *> -> JSONObject(v).toString()
		is List<*> -> JSONArray(v).toString()
		else -> JSONObject.wrap(v)?.toString() ?: "null"
	}
}

/** Reads "a.b.0.c" in a JSON value; null when missing or JSON null. */
fun Any?.at(path: String): Any? {
	var cur: Any? = this
	if (path.isEmpty()) return cur
	for (k in path.split('.')) {
		cur = when (cur) {
			is JSONObject -> if (cur.isNull(k)) null else cur.opt(k)
			is JSONArray -> k.toIntOrNull()?.let { if (it < cur.length() && !cur.isNull(it)) cur.opt(it) else null }
			else -> null
		}
	}
	return cur
}

fun Any?.str(path: String = ""): String = when (val v = at(path)) {
	null -> ""
	is String -> v
	is Int, is Long -> v.toString()
	is Number -> {
		val d = v.toDouble()
		if (d % 1.0 == 0.0 && abs(d) < 1e15) d.toLong().toString() else d.toString()
	}
	else -> v.toString()
}

fun Any?.num(path: String = ""): Double = when (val v = at(path)) {
	is Number -> v.toDouble()
	is String -> v.toDoubleOrNull() ?: 0.0
	else -> 0.0
}

fun Any?.flag(path: String = ""): Boolean = when (val v = at(path)) {
	is Boolean -> v
	is Number -> v.toInt() != 0
	is String -> v == "true"
	else -> false
}

/** Not "has": JSONObject has its own, which ignores "a.b" paths and says yes to null. */
fun Any?.given(path: String): Boolean = at(path) != null

fun Any?.objects(path: String = ""): List<JSONObject> {
	val a = at(path) as? JSONArray ?: return emptyList()
	return (0 until a.length()).mapNotNull { a.opt(it) as? JSONObject }
}

fun Any?.values(path: String = ""): List<Any> {
	val a = at(path) as? JSONArray ?: return emptyList()
	return (0 until a.length()).mapNotNull { if (a.isNull(it)) null else a.opt(it) }
}
