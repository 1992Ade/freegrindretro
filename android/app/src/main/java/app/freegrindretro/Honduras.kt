package app.freegrindretro

/**
 * Opt-in Honduras entitlement. Mirrors FGHonduras on iOS (App/FGServices.m).
 *
 * Mechanism (opengrind.org/guides/bypasses, confirmed Sep 2026): Grindr
 * re-reads tiered entitlements at every session refresh, keyed on the
 * geohash sent. A Honduras geohash maps the account to a region where
 * UnsentMessage is free. Open Grind applies this ONLY at the moment of
 * unsend — refresh(Honduras), send the unsend, refresh(nil) — so the
 * account is never shown as being in Honduras for more than one call.
 *
 * Off by default, flipped in Me → Privacy with an explicit confirmation.
 * Violates Grindr's Terms of Service; the user's account can be flagged
 * if they pay a subscription tied to a different country.
 */
object Honduras {
	private const val KEY = "fg.honduras.enabled"

	/** Inland Honduras, south/north/west/east (the areas Open Grind rc.3 draws from): a random
	 *  point inside each time, weighted by area, rather than always the same spot in the capital. */
	private val INLAND = listOf(
		doubleArrayOf(14.24, 15.49, -88.22, -85.61), doubleArrayOf(15.0, 15.59, -85.6, -84.41),
		doubleArrayOf(14.3, 15.09, -88.74, -88.23), doubleArrayOf(13.62, 14.23, -87.52, -86.97))

	fun randomGeohash(): String {
		val rnd = java.util.Random()
		var left = rnd.nextDouble() * INLAND.sumOf { (it[1] - it[0]) * (it[3] - it[2]) }
		val b = INLAND.firstOrNull { left -= (it[1] - it[0]) * (it[3] - it[2]); left <= 0 } ?: INLAND[0]
		return Geo.coarse(Geo.encode(b[0] + rnd.nextDouble() * (b[1] - b[0]), b[2] + rnd.nextDouble() * (b[3] - b[2])))
	}

	/** While a Honduras session is on: messages go as normal requests, because the live
	 *  connection keeps the entitlements of the session it was opened with. */
	@Volatile var active = false
		private set

	var enabled: Boolean
		get() = Prefs.p.getBoolean(KEY, false)
		set(value) { Prefs.p.edit().putBoolean(KEY, value).apply() }

	/**
	 * Wraps an operation in a brief Honduras session: refresh(Honduras) →
	 * [work] → refresh(nil). When the toggle is off (or there is no session),
	 * [work] runs straight away and nothing is refreshed.
	 *
	 * [work] is called on the main thread and receives a `done` lambda it
	 * must call when the operation finishes (success or error). [then] is
	 * called on the main thread after the final refresh.
	 */
	fun wrap(work: (done: () -> Unit) -> Unit, then: () -> Unit) {
		if (!enabled || !App.hasSession) { work { then() }; return }
		// The entitlement is granted on the account's *location*, not just the
		// session's geohash, so — like Open Grind — move the location to
		// Honduras (PUT /v4/location) AND refresh the session before the gated
		// call, then move both back afterwards. The real geohash is captured
		// now; if anything below fails, the app's normal location updates put
		// it back on their own.
		val home = Geo.hash()
		val there = randomGeohash()
		active = true
		putLocation(there) {
			refresh(there) {
				work {
					refresh(null) {
						active = false
						if (!home.isNullOrEmpty()) putLocation(home) { then() } else then()
					}
				}
			}
		}
	}

	private fun putLocation(geohash: String, done: () -> Unit) {
		Net.req("PUT", "/v4/location", mapOf("geohash" to Geo.coarse(geohash))) { done() }
	}

	private fun refresh(geohash: String?, done: () -> Unit) {
		Net.bg {
			try { Core.refreshAtGeohash(geohash) } catch (e: Throwable) { /* best-effort */ }
			Net.ui(done)
		}
	}
}
