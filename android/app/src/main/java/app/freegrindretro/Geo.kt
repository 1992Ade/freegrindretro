package app.freegrindretro

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper

/** Position as a geohash, like FGLocation on iOS. A chosen place wins over the GPS. */
object Geo {
	private const val BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz"
	private var current: String? = null

	fun encode(lat: Double, lon: Double, precision: Int = 12): String {
		val latRange = doubleArrayOf(-90.0, 90.0)
		val lonRange = doubleArrayOf(-180.0, 180.0)
		val out = StringBuilder()
		var bit = 0
		var ch = 0
		var even = true
		while (out.length < precision) {
			val range = if (even) lonRange else latRange
			val value = if (even) lon else lat
			val mid = (range[0] + range[1]) / 2
			if (value >= mid) {
				ch = ch or (1 shl (4 - bit))
				range[0] = mid
			} else range[1] = mid
			even = !even
			if (bit < 4) bit++ else {
				out.append(BASE32[ch])
				bit = 0
				ch = 0
			}
		}
		return out.toString()
	}

	fun decode(hash: String): Pair<Double, Double> {
		val latRange = doubleArrayOf(-90.0, 90.0)
		val lonRange = doubleArrayOf(-180.0, 180.0)
		var even = true
		for (c in hash) {
			val v = BASE32.indexOf(c)
			if (v < 0) break
			for (b in 4 downTo 0) {
				val range = if (even) lonRange else latRange
				val mid = (range[0] + range[1]) / 2
				if ((v shr b) and 1 == 1) range[0] = mid else range[1] = mid
				even = !even
			}
		}
		return Pair((latRange[0] + latRange[1]) / 2, (lonRange[0] + lonRange[1]) / 2)
	}

	/** 12 characters on a 0.001° grid, as Open Grind sends it. */
	fun coarse(hash: String): String {
		val (lat, lon) = decode(hash)
		return encode(Math.round(lat * 1000) / 1000.0, Math.round(lon * 1000) / 1000.0, 12)
	}

	fun manual(): String? = Prefs.p.getString("fg.manual.geohash", null)
	fun manualName(): String? = Prefs.p.getString("fg.manual.name", null)
	fun hash(): String? = manual() ?: current ?: Prefs.p.getString("fg.last.geohash", null)

	fun setManual(lat: Double, lon: Double, name: String?) {
		Prefs.p.edit()
			.putString("fg.manual.geohash", encode(lat, lon))
			.putString("fg.manual.name", name ?: "Pin")
			.apply()
	}

	fun clearManual() {
		Prefs.p.edit().remove("fg.manual.geohash").remove("fg.manual.name").apply()
	}

	fun savedPlaces(): List<Triple<String, Double, Double>> {
		val raw = Prefs.p.getString("fg.loc.places", "[]") ?: "[]"
		return try {
			val arr = org.json.JSONArray(raw)
			(0 until arr.length()).mapNotNull {
				val o = arr.optJSONObject(it) ?: return@mapNotNull null
				Triple(o.optString("name", "Pin"), o.optDouble("lat", 0.0), o.optDouble("lon", 0.0))
			}
		} catch (e: Throwable) { emptyList() }
	}

	fun rememberPlace(name: String, lat: Double, lon: Double) {
		val current = savedPlaces().filter { it.first != name }
		val next = (listOf(Triple(name, lat, lon)) + current).take(12)
		val arr = org.json.JSONArray()
		for ((n, la, lo) in next) arr.put(org.json.JSONObject().put("name", n).put("lat", la).put("lon", lo))
		Prefs.p.edit().putString("fg.loc.places", arr.toString()).apply()
	}

	fun clearSavedPlaces() {
		Prefs.p.edit().remove("fg.loc.places").apply()
	}

	private fun keep(l: Location) {
		current = encode(l.latitude, l.longitude)
		Prefs.p.edit().putString("fg.last.geohash", current).apply()
	}

	/** Asks for the permission if needed; answers with the best geohash known.
	 *  Never throws: location off, refused or missing gives the last one known. */
	fun locate(act: Activity, done: (String?) -> Unit) {
		try {
			locateOrThrow(act, done)
		} catch (e: Throwable) {
			done(hash())
		}
	}

	private fun locateOrThrow(act: Activity, done: (String?) -> Unit) {
		if (Build.VERSION.SDK_INT >= 23 && act.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
			act.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 7)
			done(hash())
			return
		}
		val lm = act.getSystemService(Context.LOCATION_SERVICE) as LocationManager
		var best: Location? = null
		for (p in lm.getProviders(true)) {
			try {
				val l = lm.getLastKnownLocation(p)
				if (l != null && (best == null || l.time > best.time)) best = l
			} catch (e: Exception) {}
		}
		best?.let { keep(it) }
		fun on(p: String) = try { lm.isProviderEnabled(p) } catch (e: Exception) { false }
		val provider = when {
			on(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
			on(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
			else -> null
		}
		if (provider == null || manual() != null) {
			done(hash())
			return
		}
		var answered = false
		val listener = object : LocationListener {
			override fun onLocationChanged(location: Location) {
				keep(location)
				if (!answered) {
					answered = true
					done(hash())
				}
			}
			override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
			override fun onProviderEnabled(provider: String) {}
			override fun onProviderDisabled(provider: String) {}
		}
		try {
			@Suppress("DEPRECATION")
			lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
		} catch (e: Exception) {}
		Net.main.postDelayed({
			if (!answered) {
				answered = true
				try { lm.removeUpdates(listener) } catch (e: Exception) {}
				done(hash())
			}
		}, if (best != null) 1500L else 10000L)
	}
}
