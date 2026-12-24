package app.freegrindretro

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject

/** Interface check only: invented answers from assets/mock (never in a release). */
object Core {
	private val app: Application by lazy { Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as Application }
	private val rules by lazy { JSONArray(app.assets.open("mock/mock.json").bufferedReader().readText()) }
	interface Listener { fun onEvent(type: String, json: String) }
	@Volatile private var out = false
	@JvmStatic fun init(dir: String) = 1
	@JvmStatic fun exportSession() = "{\"ok\":true,\"session\":{\"mock\":1}}"
	@JvmStatic fun importSession(session: String) = "{\"ok\":true}"
	@JvmStatic fun signInEmail(email: String, password: String, geohash: String?) = "{\"ok\":true}"
	@JvmStatic fun signInThirdParty(provider: String, token: String, geohash: String?) = "{\"ok\":true}"
	@JvmStatic fun signOut() {}
	@JvmStatic fun refreshAtGeohash(geohash: String?) = "{\"ok\":true}"
	@JvmStatic fun profileId() = "999"
	@JvmStatic fun request(method: String, path: String, body: String?): String {
		android.util.Log.i("FGMOCK", "$method $path")
		for (i in 0 until rules.length()) {
			val r = rules.getJSONArray(i)
			if (Regex(r.getString(0)).matches(method) && Regex(r.getString(1)).containsMatchIn(path))
				return JSONObject().put("ok", true).put("status", r.getInt(2)).put("body", r.get(3).toString()).toString()
		}
		return "{\"ok\":false,\"error\":\"none\"}"
	}
	@JvmStatic fun requestPublic(method: String, path: String, body: String?) = request(method, path, body)
	@JvmStatic fun upload(method: String, path: String, contentType: String, data: ByteArray, sign: Boolean) = "{\"ok\":true,\"status\":200,\"body\":\"{}\"}"
	@JvmStatic fun fetchMedia(url: String, video: Boolean): ByteArray? {
		val n = Regex("a{38}(\\d\\d)").find(url)?.groupValues?.get(1) ?: return null
		return app.assets.open("mock/p$n.jpg").readBytes()
	}
	@JvmStatic fun wsStart(listener: Listener) { listener.onEvent("fg.ws_state", "{\"connected\":true}") }
	@JvmStatic fun wsSend(type: String, ref: String, payload: String) = true
	@JvmStatic fun setActive(active: Boolean) {}
	@JvmStatic fun version() = "{\"core\":\"mock\",\"grindr\":\"mock\"}"
}
