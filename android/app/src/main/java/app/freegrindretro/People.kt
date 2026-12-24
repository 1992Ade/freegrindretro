package app.freegrindretro

import org.json.JSONObject

/** What the app has learned about people (favorite, Right Now, travelling), like FGPeople on iOS. */
object People {
	private val known = HashMap<String, HashMap<String, Boolean>>()

	fun learn(p: JSONObject) {
		val id = p.str("profileId")
		if (id.isEmpty()) return
		val k = known.getOrPut(id) { HashMap() }
		for (key in listOf("isVisiting", "isFavorite")) if (p.at(key) is Boolean) k[key] = p.flag(key)
		rightNowIn(p)?.let { k["rightNow"] = it }
	}

	fun favorite(id: String): Boolean? = known[id]?.get("isFavorite")
	fun setFavorite(id: String, on: Boolean) {
		known.getOrPut(id) { HashMap() }["isFavorite"] = on
	}
	fun rightNow(id: String) = known[id]?.get("rightNow") == true
	fun forget() = known.clear()
	fun visiting(id: String) = known[id]?.get("isVisiting") == true

	/** "rightNow" (NOT_ACTIVE, HOSTING, NOT_HOSTING) or "rightNowStatus" (NONE, HIDDEN, ACTIVE, ACTIVE_WITH_BOOST). */
	fun rightNowIn(p: JSONObject): Boolean? {
		val direct = p.at("rightNow")
		if (direct is Boolean) return direct
		for (key in listOf("rightNow", "rightNowStatus")) {
			val v = p.at(key) as? String ?: continue
			if (v.isEmpty()) continue
			return v in setOf("HOSTING", "NOT_HOSTING", "ACTIVE", "ACTIVE_WITH_BOOST")
		}
		return null
	}

	fun isOnline(p: JSONObject?) = p != null && p.num("onlineUntil") / 1000.0 > System.currentTimeMillis() / 1000.0

	fun distance(meters: Double?): String {
		if (meters == null) return ""
		if (Prefs.p.getBoolean("fg.imperial", false)) {
			return if (meters < 304.8) "%.0f ft".format(meters / 0.3048) else "%.1f mi".format(meters / 1609.344)
		}
		return if (meters < 1000) "%.0f m".format(meters) else "%.1f km".format(meters / 1000.0)
	}

	// When an account was made, guessed from its number (ids grow with time).
	// Points from Free Grind (MIT, Jay Brammeld), straight lines between them.
	private val created = arrayOf(
		1238563200.0 to 0.0, 1285027200.0 to 1000000.0, 1462924800.0 to 35512000.0, 1501804800.0 to 132076000.0, 1546547829.0 to 201948000.0,
		1618531200.0 to 351220000.0, 1636150385.0 to 390338000.0, 1637963460.0 to 394800000.0, 1680393600.0 to 505225000.0, 1717200000.0 to 630495000.0,
		1717372800.0 to 634942000.0, 1729950240.0 to 699724000.0, 1732986600.0 to 710609000.0, 1733349060.0 to 711676000.0, 1735229820.0 to 718934000.0,
		1738065780.0 to 730248000.0, 1739059200.0 to 733779000.0, 1741564800.0 to 744008000.0)

	fun createdEstimate(profileId: String): Long? {
		val id = profileId.trim().toLongOrNull()?.toDouble() ?: return null
		if (id <= 0) return null
		var i = 0
		while (i < created.size - 2 && id > created[i + 1].second) i++
		val (t0, i0) = created[i]; val (t1, i1) = created[i + 1]
		val t = minOf(t0 + (id - i0) / (i1 - i0) * (t1 - t0), System.currentTimeMillis() / 1000.0)
		return (t * 1000).toLong()
	}

	fun ago(ms: Double): String {
		if (ms <= 0) return ""
		val s = System.currentTimeMillis() / 1000.0 - ms / 1000.0
		return when {
			s < 60 -> L("now")
			s < 3600 -> Lf("%.0f min", s / 60)
			s < 86400 -> Lf("%.0f h", s / 3600)
			else -> Lf("%.0f d", s / 86400)
		}
	}
}

/** Taps I sent. Grindr allows one tap per person every 24 hours and answers 425
 *  before that; until then the tap stays lit, as in Grindr (FGSentTaps on iOS). */
object SentTaps {
	private const val LIFETIME = 24 * 3600 * 1000L
	private const val KEY = "fg.taps.sent"

	/** profileId → (type, sent at in ms), kept so a tap stays lit after a restart. */
	private val store: HashMap<String, Pair<Int, Long>> by lazy {
		val m = HashMap<String, Pair<Int, Long>>()
		(Json.parse(Prefs.p.getString(KEY, "")) as? JSONObject)?.let { o ->
			for (k in o.keys()) o.optJSONArray(k)?.let { m[k] = it.optInt(0) to it.optLong(1) }
		}
		m
	}

	private fun save() {
		val now = System.currentTimeMillis()
		store.entries.removeAll { it.value.second + LIFETIME <= now }
		val o = JSONObject()
		for ((k, v) in store) o.put(k, org.json.JSONArray().put(v.first).put(v.second))
		Prefs.p.edit().putString(KEY, o.toString()).apply()
	}

	/** Grindr gives milliseconds; seconds or a date text are read too. */
	private fun time(v: Any?): Long = when (v) {
		is Number -> v.toDouble().let { if (it > 1e11) it.toLong() else (it * 1000).toLong() }
		is String -> v.toDoubleOrNull()?.let { time(it) } ?: iso(v)
		else -> 0L
	}

	/** "2026-12-23T09:48:19.123Z" without java.time (Android 5 has none). */
	private fun iso(v: String): Long {
		for (f in listOf("yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")) {
			try {
				val d = java.text.SimpleDateFormat(f, java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
				return d.parse(v)?.time ?: continue
			} catch (e: Exception) {}
		}
		return 0L
	}

	/** GET /v1/interactions/taps/sent: [{senderId, receiverId, tapType, sentOn, readOn, deleted}]. */
	private var asked = 0L
	fun refresh(now: Boolean = false, done: (() -> Unit)? = null) {
		// Asked by every profile made ready: once a minute is enough, what I send is noted at once.
		val t = android.os.SystemClock.elapsedRealtime()
		if (!now && asked > 0 && t - asked < 60_000) { done?.invoke(); return }
		asked = t
		Net.req("GET", "/v1/interactions/taps/sent") { r ->
			if (r.error != null) asked = 0
			if (r.error != null) return@req
			val list = r.json as? org.json.JSONArray ?: (r.json as? JSONObject)?.let { it.optJSONArray("taps") ?: it.optJSONArray("items") } ?: return@req
			val time = System.currentTimeMillis()
			store.clear()
			for (i in 0 until list.length()) {
				val t = list.optJSONObject(i) ?: continue
				if (t.optBoolean("deleted")) continue
				val to = t.opt("receiverId")?.toString().orEmpty()
				val at = time(t.opt("sentOn"))
				if (to.isEmpty() || at + LIFETIME <= time) continue
				if ((store[to]?.second ?: 0L) >= at) continue   // keep the latest
				store[to] = t.optInt("tapType") to at
			}
			save()
			done?.invoke()
		}
	}

	private fun running(id: String) = store[id]?.takeIf { it.second + LIFETIME > System.currentTimeMillis() }
	fun typeTo(id: String): Int = running(id)?.first ?: -1
	fun expiryTo(id: String): Long? = running(id)?.let { it.second + LIFETIME }
	fun sent(type: Int, id: String) {
		if (id.isEmpty()) return
		store[id] = type to System.currentTimeMillis()
		save()
	}
	fun forget() {
		store.clear()
		asked = 0
		Prefs.p.edit().remove(KEY).apply()
	}
}

/** How this account signs in (email, google, apple, facebook) and its e-mail when known,
 *  kept on the phone for Me › Account (Grindr does not give them back). Same as the iPhone. */
object Account {
	fun remember(method: String, email: String?) {
		Prefs.p.edit().putString("fg.account.method", method).apply {
			if (email.isNullOrEmpty()) remove("fg.account.email") else putString("fg.account.email", email)
		}.apply()
	}
	fun forget() = Prefs.p.edit().remove("fg.account.method").remove("fg.account.email").apply()
	fun methodName(): String = when (Prefs.p.getString("fg.account.method", "")) {
		"email" -> L("Email and password"); "google" -> "Google"; "apple" -> "Apple"; "facebook" -> "Facebook"; else -> L("Not known")
	}
	fun email(): String = Prefs.p.getString("fg.account.email", "")?.takeIf { it.isNotEmpty() } ?: L("Not known")
}
