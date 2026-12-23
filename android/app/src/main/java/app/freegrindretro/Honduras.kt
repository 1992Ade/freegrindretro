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
		refresh(GEOHASH) {
			work {
				refresh(null) { then() }
			}
		}
	}

	private fun refresh(geohash: String?, done: () -> Unit) {
		Net.bg {
			try { Core.refreshAtGeohash(geohash) } catch (e: Throwable) { /* best-effort */ }
			Net.ui(done)
		}
	}
}
