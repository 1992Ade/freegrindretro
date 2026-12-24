package app.freegrindretro

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONObject
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** Edit profile › Travel › Trips: the planned trips, add and remove (FGTripsViewController on iOS). */
class TripsActivity : Screen() {
	private lateinit var list: LinearLayout

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(L("Trips"))
		barButton(bar, "plus") { startActivity(Intent(this, TripActivity::class.java)) }
		list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(MATCH, MATCH))
	}

	override fun onResume() { super.onResume(); load() }

	private fun day(ms: Double): String =
		if (ms <= 0) "" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms.toLong()))

	private fun load() {
		val pid = App.me
		Net.req("GET", "/v6/profiles/travel/$pid") { r ->
			list.removeAllViews()
			val trips = r.json.objects("travelPlans")
			if (trips.isEmpty()) {
				list.addView(label(if (r.error != null && r.status != 404) r.error!! else L("No trip. Add one with +."), 15f, T.muted)
					.apply { setPadding(dp(16), dp(24), dp(16), dp(24)) })
				return@req
			}
			for (t in trips) {
				val id = t.str("travelPlanId")
				val where = t.str("locationName").ifEmpty { L("Trip") }
				val notes = t.str("notes")
				val meta = "${day(t.num("startDate"))} – ${day(t.num("endDate"))}" +
					(if (!t.optBoolean("showOnProfile")) " · " + L("not on the profile") else "") +
					(if (notes.isNotEmpty()) "\n$notes" else "")
				val row = LinearLayout(this).apply {
					orientation = LinearLayout.VERTICAL
					setBackgroundColor(T.surface)
					setPadding(dp(16), dp(12), dp(16), dp(12))
					setOnLongClickListener { confirm(L("Remove this trip?"), L("Remove")) { remove(id) }; true }
				}
				row.addView(label(where, 16f, T.text))
				row.addView(label(meta, 13f, T.muted))
				list.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
			}
			list.addView(label(L("Press and hold a trip to remove it."), 13f, T.muted).apply { setPadding(dp(16), dp(12), dp(16), dp(12)) })
		}
	}

	private fun remove(id: String) {
		Net.req("DELETE", "/v6/profiles/travel/$id") { r ->
			if (r.error != null) toast(L("Failed") + " (${r.error})") else load()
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
	private lateinit var list: LinearLayout

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val bar = bar(L("New trip"))
		bar.addView(label(L("Save"), 16f, T.accent, true).apply {
			setPadding(dp(12), dp(10), dp(14), dp(10)); setOnClickListener { save() }
		})
		list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(MATCH, MATCH))
		fill()
	}

	private fun day(ms: Long) = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

	private fun row(title: String, value: String, onClick: () -> Unit) {
		val r = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(16), dp(14), dp(16), dp(14))
			setOnClickListener { onClick() }
		}
		r.addView(label(title, 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
		r.addView(label(value.ifEmpty { "—" }, 15f, T.muted).apply { maxLines = 2; maxWidth = dp(190); gravity = Gravity.END })
		list.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
	}

	private fun fill() {
		list.removeAllViews()
		row(L("Destination"), placeName) { pickDestination() }
		row(L("Start"), day(start)) { pickDate(true) }
		row(L("End"), day(end)) { pickDate(false) }
		row(L("Notes"), notes) { editNotes() }
		val r = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(16), dp(10), dp(16), dp(10))
		}
		r.addView(label(L("Show on my profile"), 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
		r.addView(android.widget.Switch(this).apply { isChecked = shown; setOnCheckedChangeListener { _, on -> shown = on } })
		list.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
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

	private fun editNotes() {
		val field = EditText(this).apply { setText(notes); setTextColor(T.text) }
		dialog().setTitle(L("Notes")).setView(field).setNegativeButton(L("Cancel"), null)
			.setPositiveButton(L("OK")) { _, _ -> notes = field.text.toString(); fill() }.show()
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
