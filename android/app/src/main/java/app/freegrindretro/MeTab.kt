package app.freegrindretro

import android.content.Intent
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONObject

/** Me: my profile and the app's settings (FGMeViewController on iOS). */
class MeTab(act: MainActivity) : Tab(act) {
	private val column = LinearLayout(act).apply {
		orientation = LinearLayout.VERTICAL
		setPadding(0, 0, 0, act.dp(24))
	}
	private val photo = ImageView(act).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
	private val name = act.label("", 20f, T.text, true)
	override val view: View = ScrollView(act).apply { addView(column) }

	init {
		val head = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			setPadding(act.dp(16), act.dp(16), act.dp(16), act.dp(8))
		}
		photo.clipRounded(act.dp(8).toFloat(), T.surface2)
		head.addView(photo, LinearLayout.LayoutParams(act.dp(64), act.dp(64)))
		head.addView(name.apply { setPadding(act.dp(14), 0, 0, 0) })
		head.setOnClickListener { act.startActivity(Intent(act, ProfileActivity::class.java).putExtra("id", App.me)) }
		column.addView(head)
		build()
	}

	private fun build() {
		section(L("My profile"))
		row(L("Edit profile"), "") { act.startActivity(Intent(act, ProfileEditActivity::class.java)) }
		row(L("My photos"), "") { act.startActivity(Intent(act, MyPhotosActivity::class.java)) }
		row(L("My albums"), "") { act.startActivity(Intent(act, MyAlbumsActivity::class.java)) }
		section(L("Notifications"))
		toggle(L("Notifications"), "fg.notify.off")
		toggle(L("Sound in the app"), "fg.inapp.sound.off")
		row(L("Sound when sending"), Sounds.name(act, "sent")) { Sounds.pick(act, "sent", 21) }
		row(L("Sound when receiving"), Sounds.name(act, "received")) { Sounds.pick(act, "received", 22) }
		section(L("Account & privacy"))
		row(L("Open on another device"), "") { act.startActivity(Intent(act, TransferActivity::class.java)) }
		row(L("Blocked profiles"), "") { act.startActivity(Intent(act, PeopleListActivity::class.java)) }
		row(L("Hidden profiles"), "") { act.startActivity(Intent(act, PeopleListActivity::class.java).putExtra("hidden", true)) }
		section(L("Theme"))
		row(L("Theme"), themeName()) { pickTheme() }
		// Each palette's colours; "Automatic" goes from one to the other.
		for ((side, heading) in listOf("dark" to L("Dark theme colours"), "light" to L("Light theme colours"))) {
			section(heading)
			for ((k, title) in listOf("background" to L("Background colour"), "accent" to L("Button colour"), "received" to L("Received messages"))) {
				val which = "$side.$k"
				val c = T.customColor(which)
				row("    $title", "#%06X · %d %%".format(c and 0xFFFFFF, ((c ushr 24) and 0xFF) * 100 / 255), c or (0xFF shl 24)) {
					ColorPicker.show(act, title, T.customColor(which)) { picked ->
						T.setCustomColor(which, picked)
						if (T.refresh(act)) act.recreate() else rebuild()
					}
				}
			}
			if (T.isCustom(side)) row("    " + L("Reset the colours"), "", T.accent) {
				for (k in listOf("background", "accent", "received")) T.setCustomColor("$side.$k", null)
				if (T.refresh(act)) act.recreate() else rebuild()
			}
		}
		section(L("Display"))
		row(L("Language"), Strings.all.firstOrNull { it.first == Prefs.p.getString("fg.lang", "") }?.second ?: L("System")) { pickLanguage() }
		row(L("Grid columns"), Lf("%ld columns", maxOf(3, Prefs.p.getInt("fg.grid.columns", 3)))) { pickColumns() }
		row(L("Units"), if (Prefs.p.getBoolean("fg.imperial", false)) L("Imperial (mi, ft, lb)") else L("Metric (km, cm, kg)")) {
			Prefs.p.edit().putBoolean("fg.imperial", !Prefs.p.getBoolean("fg.imperial", false)).apply()
			rebuild()
		}
		row(L("Maps app"), Maps.name(act)) {
			val choices = Maps.choices(act)
			act.dialog().setTitle(L("Maps app")).setSingleChoiceItems(choices.map { it.second }.toTypedArray(),
				choices.indexOfFirst { it.first == (Prefs.p.getString("fg.maps", "ask") ?: "ask") }) { d, i ->
				d.dismiss(); Prefs.p.edit().putString("fg.maps", choices[i].first).apply(); rebuild()
			}.show()
		}
		row(L("Saved phrases"), Phrases.all().size.toString()) { act.startActivity(Intent(act, PhrasesActivity::class.java)) }
		row(L("Clear image cache"), "") {
			Net.bg { Img.clear() }
			act.toast(L("Done"))
		}
		section(L("App"))
		row(L("Check for updates"), "") { Updates.check(act) }
		val versions = try { Json.parse(Core.version()) as? JSONObject } catch (e: Throwable) { null }
		row(L("About Free Grind Retro"), Lf("Version %@", act.packageManager.getPackageInfo(act.packageName, 0).versionName)) {
			act.dialog().setTitle("Free Grind Retro")
				.setMessage("Android ${Build.VERSION.RELEASE} · core ${versions.str("core")} · Grindr ${versions.str("grindrApp")}\n\nhttps://github.com/1992Ade/freegrindretro")
				.setPositiveButton(L("OK"), null).show()
		}
		row(L("Sign out"), "", T.danger) {
			act.confirm(L("Sign out?"), L("Sign out")) {
				Net.bg {
					try { Core.signOut() } catch (e: Throwable) {}
					SentTaps.forget()
					Net.ui {
						// Nothing of the account stays in the notification shade.
						Notify.clearAll(act)
						Prefs.p.edit().remove("fg.notify.seen").apply()
						App.hasSession = false
						act.startActivity(Intent(act, SignInActivity::class.java))
						act.finishAffinity()
					}
				}
			}
		}
	}

	/** A switch; the setting stored is the "off" one, as on the iPhone. */
	private fun toggle(title: String, offKey: String) {
		val r = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(act.dp(16), act.dp(6), act.dp(12), act.dp(6))
		}
		r.addView(act.label(title, 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
		r.addView(android.widget.Switch(act).apply {
			isChecked = !Prefs.p.getBoolean(offKey, false)
			setOnCheckedChangeListener { _, on -> Prefs.p.edit().putBoolean(offKey, !on).apply() }
		})
		column.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
	}

	fun refresh() = rebuild()

	private fun rebuild() {
		while (column.childCount > 1) column.removeViewAt(1)
		build()
	}

	override fun shown() {
		Net.req("GET", "/v7/profiles/${App.me}") { r ->
			val p = r.json.objects("profiles").firstOrNull() ?: return@req
			name.text = p.str("displayName").ifEmpty { L("My profile") }
			val hash = p.objects("medias").firstOrNull().str("mediaHash")
			Img.load(photo, if (hash.isNotEmpty()) Img.thumb(hash) else null, Img.noPhoto(act), act.dp(80))
		}
	}

	private fun section(title: String) {
		column.addView(act.label(title.uppercase(), 13f, T.muted).apply { setPadding(act.dp(16), act.dp(20), act.dp(16), act.dp(6)) })
	}

	private fun row(title: String, detail: String, color: Int = T.text, onClick: () -> Unit) {
		val r = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(act.dp(16), act.dp(14), act.dp(16), act.dp(14))
			setOnClickListener { onClick() }
		}
		r.addView(act.label(title, 16f, color), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
		r.addView(act.label(detail, 15f, T.muted))
		column.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
	}

	private fun themeName() = when (T.mode()) {
		"light" -> L("Light")
		"auto" -> L("Automatic (like the phone)")
		else -> L("Dark")
	}

	private fun pickTheme() {
		val modes = if (Build.VERSION.SDK_INT >= 29) listOf("dark", "light", "auto") else listOf("dark", "light")
		val names = modes.map { mapOf("dark" to L("Dark"), "light" to L("Light"), "auto" to L("Automatic (like the phone)"))[it]!! }
		act.dialog().setTitle(L("Theme")).setSingleChoiceItems(names.toTypedArray(), modes.indexOf(T.mode())) { d, i ->
			d.dismiss()
			Prefs.p.edit().putString("fg.theme", modes[i]).apply()
			if (T.refresh(act)) act.recreate() else rebuild()
		}.show()
	}

	private fun pickLanguage() {
		val codes = listOf("") + Strings.all.map { it.first }
		val names = listOf(L("System")) + Strings.all.map { it.second }
		act.dialog().setTitle(L("Language")).setSingleChoiceItems(names.toTypedArray(), codes.indexOf(Prefs.p.getString("fg.lang", ""))) { d, i ->
			d.dismiss()
			Prefs.p.edit().putString("fg.lang", codes[i]).apply()
			Strings.load(act)
			act.recreate()
		}.show()
	}

	private fun pickColumns() {
		val options = listOf(3, 4, 5)
		act.dialog().setTitle(L("Grid columns")).setSingleChoiceItems(options.map { Lf("%ld columns", it) }.toTypedArray(),
			options.indexOf(maxOf(3, Prefs.p.getInt("fg.grid.columns", 3)))) { d, i ->
			d.dismiss()
			Prefs.p.edit().putInt("fg.grid.columns", options[i]).apply()
			act.recreate()
		}.show()
	}
}
