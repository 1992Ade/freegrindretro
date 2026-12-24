package app.freegrindretro

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.util.Locale

/**
 * Explorer → Location: drop a pin or search a place, and move there (FGLocationViewController
 * on iOS). The round buttons are those of TrollBox's LocSim, in the main colour: saved places,
 * save the pin, remove the pin, centre on the pin, on / off, my GPS position.
 *
 * The tiles come from OpenStreetMap (osmdroid) — no Google Play Services.
 */
class LocationActivity : Screen() {
	private lateinit var map: MapView
	private lateinit var status: TextView
	private lateinit var play: ImageView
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
		OsmMap.prepare(this)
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
		map = OsmMap.view(this, 14.0)
		// Taps drop a pin; long press too, as on the iPhone.
		map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
			override fun singleTapConfirmedHelper(p: GeoPoint) = run { placePin(p, ""); true }
			override fun longPressHelper(p: GeoPoint) = run { placePin(p, ""); true }
		}))
		if (allowed()) showMe()
		else if (Build.VERSION.SDK_INT >= 23) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 7)
		wrap.addView(map, FrameLayout.LayoutParams(MATCH, MATCH))

		// Where I am for Grindr, in one line over the map.
		status = label("", 12f, T.text).apply {
			setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; typeface = RowCell.MEDIUM; includeFontPadding = false
			background = rounded((T.surface and 0xFFFFFF) or 0xE0000000.toInt(), dp(13).toFloat())
			setPadding(dp(10), dp(6), dp(10), dp(6))
			maxWidth = resources.displayMetrics.widthPixels - dp(20)
		}
		wrap.addView(status, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.START).apply { setMargins(dp(10), dp(8), dp(10), 0) })
		// On the right, as in TrollBox's LocSim: saved places, save the pin, remove it, centre on it,
		// on / off, my position.
		val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END; clipChildren = false; clipToPadding = false }
		column.addView(round("star-on", L("Saved places")) { showSaved() }, spaced())
		save = round("plus", L("Save this place")) { savePin() }.also { column.addView(it, spaced()) }
		remove = round("pin-off", L("Remove the pin")) { removePin() }.also { column.addView(it, spaced()) }
		centre = round("target", L("Centre on the pin")) { pin?.let { map.controller.animateTo(it.position) } }.also { column.addView(it, spaced()) }
		play = round(if (picking) "check-bold" else "play-on", if (picking) L("Use this place") else L("Move here")) { onOff() }.also { column.addView(it, spaced()) }
		column.addView(round("locate", L("My GPS position"), OsmMap.BLUE, 0xFFFFFFFF.toInt()) { centreOnMe() }, LinearLayout.LayoutParams(dp(52), dp(52)).apply { rightMargin = dp(4) })
		wrap.addView(column, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(10), dp(24)) })
		// OpenStreetMap asks for its name on the map.
		wrap.addView(label("© OpenStreetMap", 10f, T.text).apply { setPadding(dp(6), dp(2), dp(6), dp(2)); background = rounded((T.surface and 0xFFFFFF) or 0xB3000000.toInt(), 0f) }, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START))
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

	private fun showMe() { if (me == null) me = OsmMap.me(this, map) }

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
			it.icon = OsmMap.needle(this)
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
		val on = !picking && Geo.manual() != null
		for (v in listOf(save, centre)) v.visibility = if (pin != null) View.VISIBLE else View.GONE
		remove.visibility = if (pin != null && !on) View.VISIBLE else View.GONE   // while on, "stop" first, as in LocSim
		if (picking) {
			play.visibility = if (pin != null) View.VISIBLE else View.GONE
			status.text = if (pin != null) pinName else if (intent.hasExtra("button")) L("Tap the map or search a city: where do you live?") else L("Tap or long-press the map to drop a pin.")
			return
		}
		// ▶ green: move to the pin. ■ red: back to my GPS position.
		play.setImageDrawable(icon(if (on) "stop" else "play-on", 0xFFFFFFFF.toInt()))
		play.background = rounded(if (on) 0xFFFF3B30.toInt() else 0xFF34C759.toInt(), dp(26).toFloat(), dp(1), 0x33FFFFFF)
		play.contentDescription = if (on) L("Use my GPS") else L("Move here")
		play.alpha = if (on || pin != null) 1f else 0.5f
		status.text = when {
			on -> Lf("Now: %@ (moved)", Geo.manualName() ?: "pin")
			pin != null -> Lf("Pin: %@", pinName)
			else -> L("Now: your GPS position")
		}
	}

	/** The one switch of the screen: on moves me to the pin, off gives my GPS position
	 *  back. The map stays open, so that what it did can be seen. */
	private fun onOff() {
		val m = pin
		if (picking) {
			if (m == null) return
			setResult(RESULT_OK, Intent().putExtra("lat", m.position.latitude).putExtra("lon", m.position.longitude).putExtra("name", pinName))
			finish()
			return
		}
		if (Geo.manual() != null) Geo.clearManual()
		else if (m == null) { alert(L("Pick a point"), L("Tap or long-press the map to drop a pin.")); return }
		else {
			Geo.setManual(m.position.latitude, m.position.longitude, pinName)
			Geo.rememberPlace(pinName, m.position.latitude, m.position.longitude)
		}
		play.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
		updateStatus()
	}

	private fun centreOnMe() {
		val here = me?.myLocation
		if (here == null) { alert(L("Location unavailable")); return }
		map.controller.animateTo(here)
		if (picking) placePin(GeoPoint(here.latitude, here.longitude), "")   // home: here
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
