package app.freegrindretro

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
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
 * Explorer → Location: drop a pin or search a place, and move there (FGLocationViewController
 * on iOS). The round buttons are those of TrollBox's LocSim, in the main colour: saved places,
 * save the pin, remove the pin, centre on the pin, my GPS position.
 *
 * The tiles come from OpenStreetMap (osmdroid) — no Google Play Services.
 */
class LocationActivity : Screen() {
	private lateinit var map: MapView
	private lateinit var status: TextView
	private lateinit var useHere: TextView
	private lateinit var save: View
	private lateinit var remove: View
	private lateinit var centre: View
	private var me: MyLocationNewOverlay? = null
	private var pin: Marker? = null
	private var pinName: String = ""
	/** "pick" extra: a place is chosen (home, trip), nobody moves. */
	private val picking: Boolean get() = intent.getBooleanExtra("pick", false)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		// osmdroid needs a user agent and a cache path before any tile loads.
		val ctx = applicationContext
		OsmConfig.getInstance().load(ctx, ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
		OsmConfig.getInstance().userAgentValue = "app.freegrindretro"
		OsmConfig.getInstance().osmdroidBasePath = cacheDir.resolve("osmdroid")
		OsmConfig.getInstance().osmdroidTileCache = cacheDir.resolve("osmdroid-tiles")

		bar(intent.getStringExtra("title") ?: L("Location"))
		val search = field(L("Search a city or place")).apply {
			inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
			imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
			setPadding(dp(14), dp(9), dp(14), dp(9))
			setOnEditorActionListener { v, _, _ ->
				(getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
				v.clearFocus()
				searchPlace(text.toString().trim()); true
			}
		}
		root.addView(LinearLayout(this).apply {
			setBackgroundColor(T.surface)
			setPadding(dp(10), dp(8), dp(10), dp(8))
			isFocusableInTouchMode = true
			addView(search, LinearLayout.LayoutParams(MATCH, WRAP))
		}, LinearLayout.LayoutParams(MATCH, WRAP))

		val wrap = FrameLayout(this)
		map = MapView(this).apply {
			setTileSource(TileSourceFactory.MAPNIK)
			setMultiTouchControls(true)
			zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
			controller.setZoom(14.0)
			// The map follows the app's palette (OpenStreetMap has no dark tiles).
			if (!T.light) overlayManager.tilesOverlay.setColorFilter(org.osmdroid.views.overlay.TilesOverlay.INVERT_COLORS)
		}
		// Taps drop a pin; long press too, as on the iPhone.
		map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
			override fun singleTapConfirmedHelper(p: GeoPoint) = run { placePin(p, ""); true }
			override fun longPressHelper(p: GeoPoint) = run { placePin(p, ""); true }
		}))
		if (allowed()) showMe()
		else if (Build.VERSION.SDK_INT >= 23) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 7)
		wrap.addView(map, FrameLayout.LayoutParams(MATCH, MATCH))

		status = label("", 13f, T.muted)
		val gps = button(if (picking) L("My GPS position") else L("Use my GPS"), false) { useGPS() }
		useHere = button(if (picking) intent.getStringExtra("button") ?: L("Use this place") else L("Move here")) { moveHere() }
		val panel = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			background = rounded(T.surface, dp(16).toFloat())
			elevation = dp(4).toFloat()
			setPadding(dp(12), dp(12), dp(12), dp(12))
			isClickable = true   // a tap beside a button is not a tap on the map
			addView(status, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(10) })
			addView(LinearLayout(this@LocationActivity).apply {
				addView(gps, LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(10) })
				addView(useHere, LinearLayout.LayoutParams(0, WRAP, 1f))
			}, LinearLayout.LayoutParams(MATCH, WRAP))
		}
		val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END; clipChildren = false; clipToPadding = false }
		column.addView(round("star-on", L("Saved places")) { showSaved() }, spaced())
		save = round("plus", L("Save this place")) { savePin() }.also { column.addView(it, spaced()) }
		remove = round("pin-off", L("Remove the pin")) { removePin() }.also { column.addView(it, spaced()) }
		centre = round("target", L("Centre on the pin")) { pin?.let { map.controller.animateTo(it.position) } }.also { column.addView(it, spaced()) }
		column.addView(round("locate", L("My GPS position"), 0xFF0A84FF.toInt(), 0xFFFFFFFF.toInt()) { centreOnMe() }, spaced())
		column.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))
		wrap.addView(column, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply { setMargins(dp(12), 0, dp(12), dp(12)) })
		// OpenStreetMap asks for its name on the map.
		wrap.addView(label("© OpenStreetMap", 10f, T.text).apply { setPadding(dp(6), dp(2), dp(6), dp(2)); background = rounded((T.surface and 0xFFFFFF) or 0xB3000000.toInt(), 0f) }, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END))
		root.addView(wrap, LinearLayout.LayoutParams(MATCH, 0, 1f))

		// Centre on the current place, with the pin if it was chosen.
		val hash = Geo.hash()
		if (hash != null) {
			val (lat, lon) = Geo.decode(hash)
			map.controller.setCenter(GeoPoint(lat, lon))
			if (Geo.manual() != null) placePin(GeoPoint(lat, lon), Geo.manualName() ?: "Pin")
		}
		updateStatus()
	}

	private fun spaced() = LinearLayout.LayoutParams(dp(52), dp(52)).apply { bottomMargin = dp(12); rightMargin = dp(4) }

	private fun round(name: String, label: String, color: Int = T.accent, symbol: Int = T.accentText, run: () -> Unit) = ImageView(this).apply {
		setImageDrawable(icon(name, symbol))
		scaleType = ImageView.ScaleType.FIT_CENTER
		setPadding(dp(15), dp(15), dp(15), dp(15))
		background = rounded(color, dp(26).toFloat(), dp(1), 0x33FFFFFF)
		elevation = dp(5).toFloat()
		contentDescription = label
		setOnClickListener { run() }
	}

	private fun allowed() = Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

	/** My real position: a blue disc ringed with white in a pale halo, as on the iPhone. */
	private fun showMe() {
		if (me != null) return
		val dot = blueDot()
		me = MyLocationNewOverlay(GpsMyLocationProvider(this), map).apply {
			setPersonIcon(dot); setDirectionIcon(dot)
			setPersonAnchor(0.5f, 0.5f); setDirectionAnchor(0.5f, 0.5f)
			enableMyLocation()
		}
		map.overlays.add(me)
	}

	private fun blueDot(): Bitmap {
		val side = dp(44); val c = side / 2f
		val b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
		val p = Paint(Paint.ANTI_ALIAS_FLAG)
		Canvas(b).apply {
			p.color = 0x330A84FF; drawCircle(c, c, c, p)
			p.color = 0xFFFFFFFF.toInt(); drawCircle(c, c, dp(11).toFloat(), p)
			p.color = 0xFF0A84FF.toInt(); drawCircle(c, c, dp(8).toFloat(), p)
		}
		return b
	}

	/** The iPhone's pin: a glossy ball in the main colour on a thin metal needle. */
	private fun needle(): android.graphics.drawable.Drawable {
		val w = dp(30); val h = dp(46); val c = w / 2f; val r = dp(8).toFloat(); val top = dp(2) + r
		val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
		val p = Paint(Paint.ANTI_ALIAS_FLAG)
		Canvas(b).apply {
			p.color = 0x40000000; drawOval(android.graphics.RectF(c - dp(5), h - dp(4).toFloat(), c + dp(5), h.toFloat()), p)
			p.color = 0xFF8E8E93.toInt(); drawRect(c - dp(1), top, c + dp(1), h - dp(2).toFloat(), p)
			p.color = 0xFFD1D1D6.toInt(); drawRect(c - dp(1), top, c, h - dp(2).toFloat(), p)
			p.color = T.accent or (0xFF shl 24); drawCircle(c, top, r, p)
			p.shader = RadialGradient(c - r * 0.35f, top - r * 0.4f, r * 1.3f, intArrayOf(0x99FFFFFF.toInt(), 0x00FFFFFF, 0x33000000), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
			drawCircle(c, top, r, p)
		}
		return android.graphics.drawable.BitmapDrawable(resources, b)
	}

	override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
		super.onRequestPermissionsResult(code, permissions, results)
		if (allowed()) showMe()
	}

	override fun onResume() { super.onResume(); map.onResume(); if (allowed()) me?.enableMyLocation() }
	override fun onPause() { me?.disableMyLocation(); map.onPause(); super.onPause() }

	private fun placePin(p: GeoPoint, name: String) {
		pinName = name.ifBlank { "%.4f, %.4f".format(Locale.US, p.latitude, p.longitude) }
		val m = pin ?: Marker(map).also {
			it.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
			it.icon = needle()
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
		// Name the pin from the nearest address, when available.
		if (name.isBlank() && Geocoder.isPresent()) Net.bg {
			try {
				@Suppress("DEPRECATION")
				val best = Geocoder(this).getFromLocation(p.latitude, p.longitude, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.featureName }
				if (!best.isNullOrBlank()) Net.ui { if (pin?.position == p) { pinName = best; pin?.title = best; updateStatus() } }
			} catch (e: Throwable) {}
		}
	}

	private fun removePin() {
		pin?.let { it.closeInfoWindow(); map.overlays.remove(it) }
		pin = null; pinName = ""
		map.invalidate()
		updateStatus()
	}

	private fun updateStatus() {
		val now = if (Geo.manual() != null) Lf("Now: %@ (moved)", Geo.manualName() ?: "pin") else L("Now: your GPS position")
		status.text = when {
			picking -> if (pin != null) pinName else if (intent.hasExtra("button")) L("Tap the map or search a city: where do you live?") else L("Tap or long-press the map to drop a pin.")
			pin != null -> Lf("%@\nPin: %@", now, pinName)
			else -> now + "\n" + L("Tap or long-press the map to drop a pin.")
		}
		useHere.isEnabled = pin != null
		useHere.alpha = if (pin != null) 1f else 0.4f
		for (v in listOf(save, remove, centre)) v.visibility = if (pin != null) View.VISIBLE else View.GONE
	}

	private fun moveHere() {
		val m = pin ?: return
		if (picking) {
			setResult(RESULT_OK, Intent().putExtra("lat", m.position.latitude).putExtra("lon", m.position.longitude).putExtra("name", pinName))
			finish()
			return
		}
		Geo.setManual(m.position.latitude, m.position.longitude, pinName)
		Geo.rememberPlace(pinName, m.position.latitude, m.position.longitude)
		finish()
	}

	private fun useGPS() {
		if (picking) {
			val here = me?.myLocation
			if (here == null) alert(L("Location unavailable")) else { map.controller.animateTo(here); placePin(GeoPoint(here.latitude, here.longitude), "") }
			return
		}
		Geo.clearManual()
		finish()
	}

	private fun centreOnMe() {
		val here = me?.myLocation
		if (here != null) map.controller.animateTo(here) else alert(L("Location unavailable"))
	}

	private fun savePin() {
		val m = pin ?: return
		val field = field(L("Name"), pinName)
		dialog().setTitle(L("Save this place")).setView(boxed(field)).setNegativeButton(L("Cancel"), null)
			.setPositiveButton(L("Save")) { _, _ ->
				Geo.rememberPlace(field.text.toString().trim().ifEmpty { pinName }, m.position.latitude, m.position.longitude)
				toast(L("Saved"))
			}.show()
	}

	private fun searchPlace(query: String) {
		if (query.isEmpty()) return
		// Android's own search first (free, no quota), then Grindr's, as on the iPhone.
		Net.bg {
			val found = try {
				@Suppress("DEPRECATION")
				if (Geocoder.isPresent()) Geocoder(this).getFromLocationName(query, 1)?.firstOrNull() else null
			} catch (e: Throwable) { null }
			Net.ui {
				if (found != null) { showPlace(found.latitude, found.longitude, found.locality ?: found.featureName ?: query); return@ui }
				Net.req("GET", "/v3/places/search?placeName=" + android.net.Uri.encode(query)) { r ->
					val place = r.json.objects("places").firstOrNull()
					if (place == null) alert(L("Nothing found")) else showPlace(place.num("lat"), place.num("lon"), place.str("name").ifEmpty { query })
				}
			}
		}
	}

	private fun showPlace(lat: Double, lon: Double, name: String) {
		val p = GeoPoint(lat, lon)
		map.controller.setZoom(14.0)
		map.controller.animateTo(p)
		placePin(p, name)
	}

	private fun showSaved() {
		val places = Geo.savedPlaces()
		if (places.isEmpty()) { alert(L("Saved places"), L("Places you move to are saved here. + saves the pin on the map.")); return }
		dialog().setTitle(L("Saved places")).setItems(places.map { it.first }.toTypedArray()) { _, i ->
			val (name, lat, lon) = places[i]
			showPlace(lat, lon, name)
		}.setNeutralButton(L("Clear saved places")) { _, _ -> confirm(L("Clear saved places"), L("Clear")) { Geo.clearSavedPlaces() } }
			.setNegativeButton(L("Cancel"), null).show()
	}
}
