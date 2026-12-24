package app.freegrindretro

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import org.json.JSONObject
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** Edit profile › Travel › Trips: the planned trips, add and remove (FGTripsViewController on iOS). */
class TripsActivity : Screen() {
	private lateinit var list: Form

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(L("Trips"))
		barButton(bar, "plus") { startActivity(Intent(this, TripActivity::class.java)) }
		list = page()
	}

	override fun onResume() { super.onResume(); load() }

	private fun day(ms: Double): String =
		if (ms <= 0) "" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms.toLong()))

	private fun load() {
		val pid = App.me
		Net.req("GET", "/v6/profiles/travel/$pid") { r ->
			list.clear()
			list.gap()
			val trips = r.json.objects("travelPlans")
			if (trips.isEmpty()) { list.footer(if (r.error != null && r.status != 404) r.error!! else L("No trip. Add one with +.")); return@req }
			for (t in trips) {
				val id = t.str("travelPlanId")
				val notes = t.str("notes")
				val meta = "${day(t.num("startDate"))} – ${day(t.num("endDate"))}" +
					(if (!t.optBoolean("showOnProfile")) " · " + L("not on the profile") else "") +
					(if (notes.isNotEmpty()) "\n$notes" else "")
				val ask = { confirm(L("Remove this trip?"), L("Remove")) { remove(id) } }
				list.row(t.str("locationName").ifEmpty { L("Trip") }, meta, big = true, accessory = label(L("Remove"), 15f, T.danger).apply { setPadding(dp(8), dp(8), 0, dp(8)); setOnClickListener { ask() } })
			}
		}
	}

	private fun remove(id: String) {
		Net.req("DELETE", "/v6/profiles/travel/$id") { r ->
			if (r.error != null) alert(L("Failed"), r.error) else load()
		}
	}
}

/** Edit profile › Travel › Trips › New trip: destination, dates, notes, show-on-profile (FGTripViewController). */
class TripActivity : Screen() {
	private var lat = 0.0
	private var lon = 0.0
	private var placeName = ""
	private var start = System.currentTimeMillis()
	private var end = System.currentTimeMillis() + 3 * 86400000L
	private var notes = ""
	private var shown = true
	private lateinit var list: Form

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		barText(bar(L("New trip")), L("Save"), true) { save() }
		list = page()
		fill()
	}

	override fun onResume() { super.onResume(); fill() }   // back from the notes

	private fun day(ms: Long) = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

	private fun fill() {
		list.clear()
		list.gap()
		list.row(L("Destination"), placeName.ifEmpty { "—" }) { pickDestination() }
		list.row(L("Start"), day(start)) { pickDate(true) }
		list.row(L("End"), day(end)) { pickDate(false) }
		list.row(L("Notes"), notes.ifEmpty { "—" }, big = true) { TextPageActivity.open(this, L("Notes"), notes, 255) { notes = it.trim() } }
		list.toggle(L("Show on my profile"), on = shown) { shown = it }
	}

	private fun pickDestination() =
		startActivityForResult(Intent(this, LocationActivity::class.java).putExtra("pick", true).putExtra("title", L("Destination")), PICK)

	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (requestCode == PICK && resultCode == Activity.RESULT_OK && data != null) {
			lat = data.getDoubleExtra("lat", 0.0)
			lon = data.getDoubleExtra("lon", 0.0)
			placeName = data.getStringExtra("name").orEmpty()
			fill()
		}
	}

	private fun pickDate(isStart: Boolean) {
		val cal = Calendar.getInstance().apply { timeInMillis = if (isStart) start else end }
		DatePickerDialog(this, { _, y, mo, d ->
			cal.set(y, mo, d)
			if (isStart) { start = cal.timeInMillis; if (end < start) end = start } else end = cal.timeInMillis
			fill()
		}, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).apply {
			datePicker.minDate = if (isStart) System.currentTimeMillis() - 86400000L else start
		}.show()
	}

	private fun save() {
		if (placeName.isEmpty()) { toast(L("Choose a destination")); return }
		val trip = mapOf(
			"travelPlanId" to 0,
			"profileId" to (App.me.toLongOrNull() ?: 0L),
			"geohash" to Geo.encode(lat, lon, 12),
			"startDate" to start,
			"endDate" to end,
			"showOnProfile" to shown,
			"notes" to notes)
		Net.req("POST", "/v6/profiles/travel", trip) { r ->
			if (r.error != null) toast(L("Not saved") + " (${r.error})") else finish()
		}
	}

	companion object { private const val PICK = 72 }
}
