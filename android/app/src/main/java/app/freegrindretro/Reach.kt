package app.freegrindretro

import org.json.JSONObject

/** Since mid-December 2026 Grindr lets a free account favorite, tap and message only the people its
 *  grid has shown in full (Open Grind #612). A refusal is answered by loading the grid filtered to that
 *  person's exact age (and genders), which unlocks them if they are among the nearest; then the action
 *  is tried once more. Someone still out of reach is not asked about again for 5 minutes. */
object Reach {
	/** Goes up at each grid query of our own (exact age, genders): Grindr may build the following
	 *  pages of the Explorer from the last first page asked, so the Explorer walks its pages again. */
	@Volatile var foreign = 0
	private const val RETRY_AFTER_MS = 5 * 60_000L
	private val outOfReachSince = HashMap<String, Long>()

	/** Grindr's answer for someone too far: 403 with an empty body, or "unauthorized_action". */
	fun refused(r: Net.Res): Boolean {
		if (r.status != 403) return false
		val j = r.json
		return j == null || (j is JSONObject && (j.length() == 0 || j.optString("type").endsWith("unauthorized_action")))
	}

	fun message() = L("Too far away for a free Grindr account. It unlocks when they show in your grid, or once you have talked.")

	/** Runs [request]; on a refusal, unlocks [id] and runs it once more. [done] gets the last answer
	 *  and whether it was a refusal for distance. */
	fun act(id: String, request: ((Net.Res) -> Unit) -> Unit, done: (Net.Res, Boolean) -> Unit) {
		request { first ->
			if (!refused(first)) { done(first, false); return@request }
			unlock(id) { unlocked ->
				if (!unlocked) { done(first, true); return@unlock }
				request { again -> done(again, refused(again)) }
			}
		}
	}

	/** True when the filtered grid showed [id] in full. */
	fun unlock(id: String, done: (Boolean) -> Unit) {
		val since = outOfReachSince[id]
		if (since != null && System.currentTimeMillis() - since < RETRY_AFTER_MS) { done(false); return }
		val hash = Geo.hash()
		if (hash == null) { done(false); return }
		Net.req("GET", "/v7/profiles/$id") { r ->
			val p = (r.json as? JSONObject)?.optJSONArray("profiles")?.optJSONObject(0) ?: (r.json as? JSONObject)
			if (r.error != null || p == null) { done(false); return@req }
			val age = p.optInt("age", 0)
			val genders = p.optJSONArray("genders")?.let { a -> (0 until a.length()).map { a.optInt(it) }.filter { it > 0 } }.orEmpty()
			val exactAge = if (age > 0) "&ageMin=$age&ageMax=$age" else ""
			// With the genders first; if that misses them (a gender the grid cannot filter by), the age alone.
			val tries = ArrayList<String>()
			if (genders.isNotEmpty()) tries.add(exactAge + "&genders=" + genders.joinToString(","))
			tries.add(exactAge)
			step(id, hash, tries, done)
		}
	}

	private fun step(id: String, hash: String, tries: MutableList<String>, done: (Boolean) -> Unit) {
		if (tries.isEmpty()) { outOfReachSince[id] = System.currentTimeMillis(); done(false); return }
		val filters = tries.removeAt(0)
		foreign++
		Net.req("GET", "/v4/cascade?nearbyGeoHash=${Geo.coarse(hash)}&pageNumber=1$filters") { r ->
			if (r.error != null) { done(false); return@req }
			val found = r.json.objects("items").firstOrNull { it.optJSONObject("data")?.str("profileId") == id }
			when {
				found?.optString("type") == "full_profile_v1" -> { outOfReachSince.remove(id); done(true) }
				// Shown in part, or more pages after this one: too far, a wider grid would not help.
				found != null || (r.json.at("nextPage") as? Number) != null -> { outOfReachSince[id] = System.currentTimeMillis(); done(false) }
				else -> step(id, hash, tries, done)
			}
		}
	}
}
