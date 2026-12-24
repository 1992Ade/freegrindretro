package app.freegrindretro

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.osmdroid.config.Configuration as OsmConfig
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.util.Locale

/**
 * Me → Location: drop a pin or search a place, and move there. "Use my GPS"
 * drops the manual pin and goes back to the live position. Saved places are
 * kept locally (Prefs: fg.loc.places), mirror of FGLocationViewController on
 * iOS (App/FGLocationMap.m).
 *
 * The tiles come from OpenStreetMap (osmdroid) — no Google Play Services.
 */
class LocationActivity : Screen() {
	private lateinit var map: MapView
	private lateinit var status: TextView
	private lateinit var useHere: TextView
	private var pin: Marker? = null
	private var pinName: String = ""

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		// osmdroid needs a user agent and a cache path before any tile loads.
		val ctx = applicationContext
		OsmConfig.getInstance().load(ctx, ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
		OsmConfig.getInstance().userAgentValue = "app.freegrindretro"
		OsmConfig.getInstance().osmdroidBasePath = cacheDir.resolve("osmdroid")
		OsmConfig.getInstance().osmdroidTileCache = cacheDir.resolve("osmdroid-tiles")

		val bar = bar(L("Location"))
		barButton(bar, "more") { showSaved() }

		// Search bar at the top.
		val search = EditText(this).apply {
			hint = L("Search a city or place")
			setHintTextColor(T.muted)
			setTextColor(T.text)
			setSingleLine()
			inputType = InputType.TYPE_TEXT_FLAG_CAP_WORDS
			setPadding(dp(14), dp(12), dp(14), dp(12))
			background = rounded(T.surface2, dp(10).toFloat(), dp(1), T.border)
			imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
			setOnEditorActionListener { _, _, _ -> searchPlace(text?.toString().orEmpty().trim()); true }
		}
		val searchWrap = LinearLayout(this).apply {
			setBackgroundColor(T.surface)
			setPadding(dp(10), dp(8), dp(10), dp(8))
			addView(search, LinearLayout.LayoutParams(MATCH, WRAP))
		}
		root.addView(searchWrap, LinearLayout.LayoutParams(MATCH, WRAP))

		// Map takes the rest of the space; the "status + buttons" panel floats over it.
		val mapWrap = FrameLayout(this)
		map = MapView(this).apply {
			setTileSource(TileSourceFactory.MAPNIK)
			setMultiTouchControls(true)
			controller.setZoom(14.0)
			if ((resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES) {
				// Minimal dark mode: invert the tile colors; OSM doesn't ship a dark tileset.
				overlayManager.tilesOverlay.setColorFilter(org.osmdroid.views.overlay.TilesOverlay.INVERT_COLORS)
			}
		}
		// Taps drop a pin; long press too, matching the iOS behaviour.
		map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
			override fun singleTapConfirmedHelper(p: GeoPoint) = run { dropAt(p); true }
			override fun longPressHelper(p: GeoPoint) = run { dropAt(p); true }
		}))
		// Blue dot for the live GPS position when the permission is granted.
		if (Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
			val me = MyLocationNewOverlay(GpsMyLocationProvider(this), map).apply { enableMyLocation() }
			map.overlays.add(me)
		} else {
			requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 7)
		}
		mapWrap.addView(map, FrameLayout.LayoutParams(MATCH, MATCH))

		// Floating panel: current status + "Use my GPS" + "Move here".
		status = label("", 13f, T.muted).apply { setLineSpacing(0f, 1.1f) }
		val gps = button(L("Use my GPS"), false) { useGPS() }.apply { if (picking) visibility = android.view.View.GONE }
		useHere = button(if (picking) L("Use this place") else L("Move here")) { moveHere() }
		useHere.isEnabled = false
		useHere.alpha = 0.4f
		val buttons = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			addView(gps, LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(8) })
			addView(useHere, LinearLayout.LayoutParams(0, WRAP, 1f))
		}
		val panel = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			background = rounded(T.surface, dp(16).toFloat(), dp(1), T.border)
			setPadding(dp(12), dp(12), dp(12), dp(12))
			addView(status, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(10) })
			addView(buttons, LinearLayout.LayoutParams(MATCH, WRAP))
		}
		val panelParams = FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply { setMargins(dp(12), 0, dp(12), dp(12)) }
		mapWrap.addView(panel, panelParams)

		root.addView(mapWrap, LinearLayout.LayoutParams(MATCH, 0, 1f))

		// Centre on the current hash, drop the pin if a manual location is set.
		val hash = Geo.manual() ?: Geo.hash()
		if (hash != null) {
			val (lat, lon) = Geo.decode(hash)
			map.controller.setCenter(GeoPoint(lat, lon))
			if (Geo.manual() != null) placePin(GeoPoint(lat, lon), Geo.manualName() ?: "Pin")
		}
		updateStatus()
	}

	override fun onResume() { super.onResume(); map.onResume() }
	override fun onPause() { map.onPause(); super.onPause() }

	private fun placePin(p: GeoPoint, name: String) {
		pinName = if (name.isNotBlank()) name else "%.4f, %.4f".format(Locale.US, p.latitude, p.longitude)
		val m = pin ?: Marker(map).also {
			it.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
			// The app's own pin, tinted, instead of osmdroid's default marker.
			it.icon = icon("pin", T.accent)
			it.isDraggable = true
			it.setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
				override fun onMarkerDrag(marker: Marker) {}
				override fun onMarkerDragStart(marker: Marker) {}
				override fun onMarkerDragEnd(marker: Marker) { placePin(marker.position, "") }
			})
			map.overlays.add(it)
			pin = it
		}
		m.position = p
		m.title = pinName
		map.invalidate()
		updateStatus()

		// Reverse geocode in the background (Android's built-in Geocoder; falls back silently).
		if (name.isBlank() && Geocoder.isPresent()) {
			Net.bg {
				try {
					val geo = Geocoder(this)
					@Suppress("DEPRECATION")
					val results = geo.getFromLocation(p.latitude, p.longitude, 1)
					val best = results?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.featureName }
					if (!best.isNullOrBlank()) Net.ui { if (pin?.position == p) { pinName = best; pin?.title = best; updateStatus() } }
				} catch (e: Throwable) {}
			}
		}
	}

	private fun dropAt(p: GeoPoint) { placePin(p, "") }

	private fun updateStatus() {
		val manual = Geo.manual()
		val now = if (manual != null) L("Now: ") + (Geo.manualName() ?: "pin") + " " + L("(moved)")
			else L("Now: your GPS position")
		status.text = if (pin == null) now + "\n" + L("Tap or long-press the map to drop a pin.")
			else "$now\n" + L("Pin: ") + pinName
		useHere.isEnabled = pin != null
		useHere.alpha = if (pin != null) 1f else 0.4f
	}

	private val picking: Boolean get() = intent.getBooleanExtra("pick", false)

	private fun moveHere() {
		val m = pin ?: return
		if (picking) {
			setResult(RESULT_OK, Intent()
				.putExtra("lat", m.position.latitude)
				.putExtra("lon", m.position.longitude)
				.putExtra("name", pinName))
			finish()
			return
		}
		Geo.setManual(m.position.latitude, m.position.longitude, pinName)
		Geo.rememberPlace(pinName, m.position.latitude, m.position.longitude)
		toast(L("Moved to ") + pinName)
		finish()
	}

	private fun useGPS() {
		Geo.clearManual()
		toast(L("Back to your GPS position"))
		finish()
	}

	private fun searchPlace(query: String) {
		if (query.isEmpty()) return
		// Android's own Geocoder first (free, no quota); falls back on Grindr's place API.
		Net.bg {
			var result: Triple<Double, Double, String>? = null
			if (Geocoder.isPresent()) try {
				val geo = Geocoder(this)
				@Suppress("DEPRECATION")
				val list = geo.getFromLocationName(query, 1)
				list?.firstOrNull()?.let { result = Triple(it.latitude, it.longitude, it.locality ?: it.featureName ?: query) }
			} catch (e: Throwable) {}
			if (result != null) { val r = result!!; Net.ui { showPlace(r.first, r.second, r.third) }; return@bg }
			// Fallback: Grindr's places search. Same endpoint as the iPhone app.
			Net.req("GET", "/v1/places/search?query=" + android.net.Uri.encode(query)) { res ->
				val place = (res.json as? org.json.JSONObject)?.optJSONArray("places")?.optJSONObject(0)
				if (place == null) { toast(L("Nothing found")); return@req }
				showPlace(place.optDouble("lat"), place.optDouble("lon"), place.optString("name", query))
			}
		}
	}

	private fun showPlace(lat: Double, lon: Double, name: String) {
		val p = GeoPoint(lat, lon)
		map.controller.animateTo(p)
		map.controller.setZoom(14.0)
		placePin(p, name)
	}

	private fun showSaved() {
		val places = Geo.savedPlaces()
		if (places.isEmpty()) { dialog().setTitle(L("Saved places")).setMessage(L("Places you move to are saved here.")).setPositiveButton(L("OK"), null).show(); return }
		val names = places.map { it.first }.toTypedArray()
		dialog().setTitle(L("Saved places")).setItems(names) { _, i ->
			val (name, lat, lon) = places[i]
			showPlace(lat, lon, name)
		}.setNegativeButton(L("Clear saved places")) { _, _ ->
			Geo.clearSavedPlaces()
			toast(L("Saved places cleared"))
		}.setNeutralButton(L("Cancel"), null).show()
	}
}
