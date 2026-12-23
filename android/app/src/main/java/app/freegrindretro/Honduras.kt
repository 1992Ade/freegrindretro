package app.freegrindretro

import android.os.Handler
import android.os.Looper

/**
 * Opt-in Honduras entitlement. Mirrors FGHonduras on iOS (App/FGServices.m).
 *
 * Mechanism (publicly documented on opengrind.org/guides/bypasses, confirmed
 * working Sep 2026): Grindr re-reads the account's tiered feature
 * entitlements at every session refresh, keyed on the geohash sent in the
 * refresh request. Sending a Honduras geohash maps the account to a pricing
 * region where paid features (notably Unsend for everyone) are free. The
 * grindr crate's automatic background refreshes send no geohash, so a plain
 * refresh wipes the entitlements; we therefore proactively refresh with the
 * Honduras geohash well before the crate would refresh on its own.
 *
 * Off by default, flipped in Me → Privacy with an explicit confirmation.
 * Violates Grindr's Terms of Service; the user's account can be flagged if
 * they pay a subscription tied to a different country.
 */
object Honduras {
	private const val KEY = "fg.honduras.enabled"
	private const val INTERVAL_MS = 15L * 60L * 1000L   // 15 minutes
	const val GEOHASH = "d4ddr0u000"                     // ~14.07°N, 87.19°W (central Tegucigalpa)
	private val main = Handler(Looper.getMainLooper())

	var enabled: Boolean
		get() = Prefs.p.getBoolean(KEY, false)
		set(value) {
			val was = enabled
			Prefs.p.edit().putBoolean(KEY, value).apply()
			if (value && !was) { refreshNowIfEnabled(); startTimer() }
			else if (!value && was) { stopTimer(); refreshNow(null) }   // clear the entitlements server-side
		}

	fun refreshNowIfEnabled() {
		if (!enabled || !App.hasSession) return
		refreshNow(GEOHASH)
	}

	private fun refreshNow(geohash: String?) {
		Net.bg {
			try { Core.refreshAtGeohash(geohash) } catch (e: Throwable) { /* best-effort */ }
		}
	}

	private val tick = object : Runnable {
		override fun run() {
			refreshNowIfEnabled()
			if (enabled) main.postDelayed(this, INTERVAL_MS)
		}
	}

	fun startTimer() {
		stopTimer()
		if (!enabled) return
		main.postDelayed(tick, INTERVAL_MS)
	}

	fun stopTimer() {
		main.removeCallbacks(tick)
	}
}
