package app.freegrindretro

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

/** What the two maps share: the tiles, the iPhone's pin, the blue dot of my position. */
object OsmMap {
	const val BLUE = 0xFF0A84FF.toInt()

	/** osmdroid needs a user agent and a cache path before any tile loads. */
	fun prepare(ctx: Context) {
		val app = ctx.applicationContext
		Configuration.getInstance().load(app, app.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
		Configuration.getInstance().userAgentValue = "app.freegrindretro"
		Configuration.getInstance().osmdroidBasePath = app.cacheDir.resolve("osmdroid")
		Configuration.getInstance().osmdroidTileCache = app.cacheDir.resolve("osmdroid-tiles")
	}

	fun view(ctx: Context, zoom: Double) = MapView(ctx).apply {
		setTileSource(TileSourceFactory.MAPNIK)
		setMultiTouchControls(true)
		zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
		controller.setZoom(zoom)
		// The map follows the app's palette (OpenStreetMap has no dark tiles).
		// Light and dark change places, the hues stay: the water is still blue.
		if (!T.light) overlayManager.tilesOverlay.setColorFilter(android.graphics.ColorMatrixColorFilter(floatArrayOf(
			0.574f, -1.430f, -0.144f, 0f, 255f, -0.426f, -0.430f, -0.144f, 0f, 255f, -0.426f, -1.430f, 0.856f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)))
	}

	fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 23 || ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

	/** My real position: a blue disc ringed with white in a pale halo. */
	fun me(ctx: Context, map: MapView): MyLocationNewOverlay {
		val side = ctx.dp(44); val c = side / 2f
		val dot = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
		val p = Paint(Paint.ANTI_ALIAS_FLAG)
		Canvas(dot).apply {
			p.color = 0x330A84FF; drawCircle(c, c, c, p)
			p.color = 0xFFFFFFFF.toInt(); drawCircle(c, c, ctx.dp(11).toFloat(), p)
			p.color = BLUE; drawCircle(c, c, ctx.dp(8).toFloat(), p)
		}
		return MyLocationNewOverlay(GpsMyLocationProvider(ctx), map).apply {
			setPersonIcon(dot); setDirectionIcon(dot)
			setPersonAnchor(0.5f, 0.5f); setDirectionAnchor(0.5f, 0.5f)
			enableMyLocation()
			map.overlays.add(this)
		}
	}

	/** The iPhone's pin: a glossy ball in the main colour on a thin metal needle, and the
	 *  shadow it casts to the right. The point is at the bottom, in the middle. */
	fun needle(ctx: Context): Drawable {
		val d = ctx.resources.displayMetrics.density * 2   // drawn at twice the size: smooth edges
		val w = 40 * d; val h = 46 * d; val c = w / 2; val r = 8.5f * d; val top = 1.5f * d + r; val foot = h - 1.5f * d
		val b = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
		val p = Paint(Paint.ANTI_ALIAS_FLAG)
		val full = T.accent or (0xFF shl 24)
		fun mix(to: Int, f: Float): Int {
			fun part(s: Int) = (((full shr s) and 0xFF) * (1 - f) + ((to shr s) and 0xFF) * f).toInt() shl s
			return (0xFF shl 24) or part(16) or part(8) or part(0)
		}
		Canvas(b).apply {
			// The shadow, lying on the ground.
			p.shader = LinearGradient(c, foot, c + 15 * d, foot - 9 * d, 0x55000000, 0x00000000, Shader.TileMode.CLAMP)
			p.strokeWidth = 2.4f * d; p.strokeCap = Paint.Cap.ROUND
			drawLine(c, foot, c + 13 * d, foot - 8 * d, p)
			// The needle, thinner towards its point.
			p.shader = LinearGradient(c - d, 0f, c + d, 0f, intArrayOf(0xFF7D7D82.toInt(), 0xFFF2F2F7.toInt(), 0xFF8E8E93.toInt()), null, Shader.TileMode.CLAMP)
			drawPath(android.graphics.Path().apply { moveTo(c - 1.1f * d, top + r * 0.8f); lineTo(c + 1.1f * d, top + r * 0.8f); lineTo(c + 0.35f * d, foot); lineTo(c - 0.35f * d, foot); close() }, p)
			// The ball, lit from the top left.
			p.shader = RadialGradient(c - r * 0.3f, top - r * 0.35f, r * 1.45f, intArrayOf(mix(0xFFFFFF, 0.35f), full, mix(0x000000, 0.35f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
			drawCircle(c, top, r, p)
			p.shader = RadialGradient(c - r * 0.35f, top - r * 0.42f, r * 0.42f, 0xE6FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
			drawOval(RectF(c - r * 0.8f, top - r * 0.8f, c + r * 0.1f, top - r * 0.05f), p)
		}
		return BitmapDrawable(ctx.resources, Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true))
	}
}

/** A place received in a conversation, on the app's own map (FGPlaceViewController). */
class PlaceActivity : Screen() {
	private lateinit var map: MapView
	private var me: MyLocationNewOverlay? = null

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		OsmMap.prepare(this)
		val lat = intent.getDoubleExtra("lat", 0.0); val lon = intent.getDoubleExtra("lon", 0.0)
		val name = intent.getStringExtra("name").orEmpty()
		barText(bar(name.ifEmpty { L("Location") }), L("Open in…")) { openIn(lat, lon, name) }
		val wrap = FrameLayout(this)
		map = OsmMap.view(this, 16.5)
		val here = GeoPoint(lat, lon)
		map.controller.setCenter(here)
		if (OsmMap.allowed(this)) me = OsmMap.me(this, map)
		map.overlays.add(Marker(map).apply {
			setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
			icon = OsmMap.needle(this@PlaceActivity)
			position = here
			title = name.ifEmpty { L("Location") }
		})
		wrap.addView(map, FrameLayout.LayoutParams(MATCH, MATCH))
		// OpenStreetMap asks for its name on the map.
		wrap.addView(label("© OpenStreetMap", 10f, T.text).apply { setPadding(dp(6), dp(2), dp(6), dp(2)); background = rounded((T.surface and 0xFFFFFF) or 0xB3000000.toInt(), 0f) }, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START))
		root.addView(wrap, LinearLayout.LayoutParams(MATCH, 0, 1f))
	}

	private fun openIn(lat: Double, lon: Double, name: String) {
		val apps = Maps.choices(this).filter { it.first != "app" && it.first != "ask" }
		dialog().setItems((apps.map { it.second } + L("Copy the coordinates")).toTypedArray()) { _, i ->
			if (i < apps.size) Maps.open(this, lat, lon, name, apps[i].first)
			else {
				(getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("place", "%.6f, %.6f".format(java.util.Locale.US, lat, lon)))
				toast(L("Copied"))
			}
		}.show()
	}

	override fun onResume() { super.onResume(); map.onResume(); if (OsmMap.allowed(this)) me?.enableMyLocation() }
	override fun onPause() { me?.disableMyLocation(); map.onPause(); super.onPause() }

	companion object {
		fun open(act: Activity, lat: Double, lon: Double, name: String) =
			act.startActivity(Intent(act, PlaceActivity::class.java).putExtra("lat", lat).putExtra("lon", lon).putExtra("name", name))
	}
}
