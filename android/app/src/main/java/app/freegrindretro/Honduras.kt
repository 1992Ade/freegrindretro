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
	const val GEOHASH = "d4ddr0u000"   // ~14.07°N, 87.19°W (central Tegucigalpa)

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
		putLocation(GEOHASH) {
			refresh(GEOHASH) {
				work {
					refresh(null) {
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
