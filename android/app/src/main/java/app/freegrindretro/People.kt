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

/** Names of the profile choices (same lists as the iPhone app). */
object Fields {
	val lists: Map<String, List<Pair<Int, String>>> = mapOf(
		"sexualPosition" to listOf(1 to "Top", 5 to "Vers top", 3 to "Versatile", 4 to "Vers bottom", 2 to "Bottom", 6 to "Side"),
		"grindrTribes" to listOf(1 to "Bear", 2 to "Clean-cut", 3 to "Daddy", 4 to "Discreet", 5 to "Geek", 6 to "Jock", 7 to "Leather",
			8 to "Otter", 9 to "Poz", 10 to "Rugged", 11 to "Trans", 12 to "Twink", 13 to "Sober"),
		"bodyType" to listOf(1 to "Toned", 2 to "Average", 3 to "Large", 4 to "Muscular", 5 to "Slim", 6 to "Stocky"),
		"lookingFor" to listOf(2 to "Chat", 3 to "Dates", 4 to "Friends", 5 to "Networking", 6 to "Relationship", 7 to "Hookups"),
		"meetAt" to listOf(1 to "My place", 2 to "Your place", 3 to "Bar", 4 to "Coffee shop", 5 to "Restaurant"),
		"nsfw" to listOf(1 to "Never", 2 to "Not at first", 3 to "Yes please"),
		"relationshipStatus" to listOf(1 to "Single", 2 to "Dating", 3 to "Exclusive", 4 to "Committed", 5 to "Partnered", 6 to "Engaged",
			7 to "Married", 8 to "Open relationship"),
		"ethnicity" to listOf(1 to "Asian", 2 to "Black", 3 to "Latino", 4 to "Middle Eastern", 5 to "Mixed", 6 to "Native American",
			9 to "South Asian", 7 to "White", 8 to "Other"),
	)

	fun text(p: JSONObject, key: String): String {
		val raw = p.at(key) ?: return ""
		val values = if (raw is org.json.JSONArray) p.values(key) else listOf(raw)
		val options = lists[key] ?: return ""
		return values.mapNotNull { v -> options.firstOrNull { it.first == (v as? Number)?.toInt() }?.let { L(it.second) } }.joinToString(", ")
	}

	/** Name, then text: what a profile shows under its photos. */
	fun lines(p: JSONObject): List<Pair<String, String>> {
		val out = ArrayList<Pair<String, String>>()
		fun add(name: String, text: String) { if (text.isNotEmpty()) out.add(L(name) to text) }
		val imperial = Prefs.p.getBoolean("fg.imperial", false)
		val cm = p.num("height")
		val kg = p.num("weight") / 1000
		if (cm > 0) add("Height", if (imperial) { val inches = Math.round(cm / 2.54).toInt(); "${inches / 12}'${inches % 12}\"" } else "%.0f cm".format(cm))
		if (kg > 0) add("Weight", if (imperial) "%.0f lb".format(kg * 2.20462) else "%.0f kg".format(kg))
		add("Body type", text(p, "bodyType"))
		add("Position", text(p, "sexualPosition"))
		add("Ethnicity", text(p, "ethnicity"))
		add("Relationship status", text(p, "relationshipStatus"))
		add("Tribes", text(p, "grindrTribes"))
		add("Looking for", text(p, "lookingFor"))
		add("Meet at", text(p, "meetAt"))
		add("Accepts NSFW pics", text(p, "nsfw"))
		return out
	}
}
