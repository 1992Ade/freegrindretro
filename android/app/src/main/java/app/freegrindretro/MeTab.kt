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

	/** The submenu shown: null (Me), "account", "notifications", "display", "theme". */
	private var menu: String? = null

	private fun open(m: String?) { menu = m; rebuild(); (view as ScrollView).scrollTo(0, 0) }

	/** Back closes the submenu first (Theme and display goes back to Display). */
	override fun back(): Boolean {
		if (menu == null) return false
		open(if (menu == "theme") "display" else null)
		return true
	}

	/** Like the iPhone: my profile; the settings (three submenus); the QR code, updates and about on their own.
	 *  Signing out and deleting the account are in Account. */
	private fun build() {
		column.getChildAt(0).visibility = if (menu == null) View.VISIBLE else View.GONE
		when (menu) {
			"account" -> account()
			"notifications" -> notifications()
			"display" -> display()
			"privacy" -> privacy()
			"theme" -> theme()
			else -> main()
		}
	}

	/** Title of a submenu, with the way back. */
	private fun heading(title: String) {
		val r = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			setPadding(act.dp(8), act.dp(14), act.dp(16), act.dp(6))
			setOnClickListener { back() }
		}
		r.addView(act.label("‹", 26f, T.accent).apply { setPadding(act.dp(8), 0, act.dp(10), 0) })
		r.addView(act.label(title, 20f, T.text, true))
		column.addView(r)
	}

	private fun gap() = column.addView(View(act), LinearLayout.LayoutParams(MATCH, act.dp(20)))

	private fun main() {
		section(L("My profile"))
		row(L("View my profile"), "") { act.startActivity(Intent(act, ProfileActivity::class.java).putExtra("id", App.me)) }
		row(L("Edit profile"), "") { act.startActivity(Intent(act, ProfileEditActivity::class.java)) }
		row(L("My photos"), "") { act.startActivity(Intent(act, MyPhotosActivity::class.java)) }
		row(L("My albums"), "") { act.startActivity(Intent(act, MyAlbumsActivity::class.java)) }
		row(L("Saved phrases"), Phrases.all().size.toString()) { act.startActivity(Intent(act, PhrasesActivity::class.java)) }
		row(L("Location"), if (Geo.manual() != null) Geo.manualName() ?: L("moved") else L("GPS")) {
			act.startActivity(Intent(act, LocationActivity::class.java))
		}
		section(L("Settings"))
		// A-Z in French: Application, Compte, Confidentialité, Notifications.
		row(L("App"), "›") { open("display") }   // the app's settings
		row(L("Account"), "›") { open("account") }
		row(L("Privacy"), "›") { open("privacy") }
		row(L("Notifications and sounds"), "›") { open("notifications") }
		gap()
		row(L("Open on another device"), "", icon = "qr") { act.startActivity(Intent(act, TransferActivity::class.java)) }
		row(L("Check for updates"), "") { Updates.check(act) }
		val versions = try { Json.parse(Core.version()) as? JSONObject } catch (e: Throwable) { null }
		row(L("About Free Grind Retro"), Lf("Version %@", act.packageManager.getPackageInfo(act.packageName, 0).versionName)) {
			act.dialog().setTitle("Free Grind Retro")
				.setMessage("Android ${Build.VERSION.RELEASE} · core ${versions.str("core")} · Grindr ${versions.str("grindrApp")}\n\nhttps://github.com/1992Ade/freegrindretro")
				.setPositiveButton(L("OK"), null).show()
		}
	}

	private fun account() {
		heading(L("Account"))
		row(L("Account type"), Account.methodName()) {}
		row(L("Email"), Account.email()) {}
		column.addView(act.label(L("Known from the sign-in on this device (or the device that showed the QR code); Grindr does not send it back."), 13f, T.muted).apply { setPadding(act.dp(16), act.dp(6), act.dp(16), 0) })
		gap()
		row(L("Change password"), "") { changePassword() }
		row(L("Change email"), "") { changeEmail() }
		gap()
		row(L("Sign out"), "", T.danger) { signOut() }
		row(L("Delete my account"), "", T.danger) { deleteAccount() }
	}

	private fun notifications() {
		heading(L("Notifications and sounds"))
		toggle(L("Notifications"), "fg.notify.off")
		row(L("Delivery method"), notifyMethodName()) { chooseNotifyMethod() }
		gap()
		toggle(L("Sound in the app"), "fg.inapp.sound.off")
		row(L("Sound when sending"), Sounds.name(act, "sent")) { Sounds.pick(act, "sent", 21) }
		row(L("Sound when receiving"), Sounds.name(act, "received")) { Sounds.pick(act, "received", 22) }
	}

	private fun currentMethod(): String = when {
		Fcm.isEnabled() -> "fcm"
		RealtimeService.isEnabled() -> "realtime"
		else -> "periodic"
	}

	private fun notifyMethodName() = when (currentMethod()) {
		"fcm" -> L("Instant (FCM)")
		"realtime" -> L("Instant (on-device)")
		else -> L("Battery-saving")
	}

	private fun chooseNotifyMethod() {
		val keys = listOf("periodic", "realtime", "fcm")
		val labels = arrayOf<CharSequence>(
			L("Battery-saving") + "\n" + L("Android checks about every 15 minutes. No server, least battery."),
			L("Instant (on-device)") + "\n" + L("Keeps the app running in the background. No third-party server. More battery."),
			L("Instant (FCM)") + "\n" + L("Through Google Firebase, like the official app. Needs Google Play Services or microG and the companion app. No Grindr session leaves to any third-party server."))
		act.dialog().setTitle(L("Delivery method"))
			.setSingleChoiceItems(labels, keys.indexOf(currentMethod())) { d, which -> d.dismiss(); applyMethod(keys[which]) }
			.setNegativeButton(L("Cancel"), null)
			.show()
	}

	private fun applyMethod(method: String) {
		when (method) {
			"periodic" -> { RealtimeService.setEnabled(act, false); Fcm.disable(act); rebuild() }
			"realtime" -> act.dialog()
				.setTitle(L("Instant (on-device)"))
				.setMessage(L("The app keeps running in the background with a persistent notification, so messages arrive at once. No third-party server. It uses noticeably more battery."))
				.setPositiveButton(L("Turn on")) { _, _ -> Fcm.disable(act); RealtimeService.setEnabled(act, true); rebuild() }
				.setNegativeButton(L("Cancel")) { _, _ -> rebuild() }
				.setOnCancelListener { rebuild() }
				.show()
			"fcm" -> if (!Fcm.companionInstalled(act)) {
				act.dialog().setTitle(L("Instant (FCM)"))
					.setMessage(L("This needs the separate Free Grind Retro FCM companion app (plus Google Play Services or microG). Install it from the releases page, then choose this method again. No Grindr session leaves to any third-party server — Grindr pushes through Google Firebase, like the official app."))
					.setPositiveButton(L("OK")) { _, _ -> rebuild() }
					.setOnCancelListener { rebuild() }
					.show()
			} else {
				act.dialog().setTitle(L("Instant (FCM)"))
					.setMessage(L("Grindr will push through Google Firebase to the companion app. Needs Google Play Services or microG. No Grindr session leaves to any third-party server."))
					.setPositiveButton(L("Turn on")) { _, _ -> RealtimeService.setEnabled(act, false); Fcm.enable(act); rebuild() }
					.setNegativeButton(L("Cancel")) { _, _ -> rebuild() }
					.setOnCancelListener { rebuild() }
					.show()
			}
		}
	}

	private fun display() {
		heading(L("App"))
		row(L("Theme"), themeName() + "  ›") { open("theme") }
		row(L("Language"), Strings.all.firstOrNull { it.first == Prefs.p.getString("fg.lang", "") }?.second ?: L("System")) { pickLanguage() }
		row(L("Units"), if (Prefs.p.getBoolean("fg.imperial", false)) L("Imperial (mi, ft, lb)") else L("Metric (km, cm, kg)")) {
			val options = listOf(L("Metric (km, cm, kg)"), L("Imperial (mi, ft, lb)"))
			act.dialog().setTitle(L("Units")).setSingleChoiceItems(options.toTypedArray(), if (Prefs.p.getBoolean("fg.imperial", false)) 1 else 0) { d, i ->
				d.dismiss(); Prefs.p.edit().putBoolean("fg.imperial", i == 1).apply(); rebuild()
			}.show()
		}
		row(L("Grid columns"), Lf("%ld columns", maxOf(3, Prefs.p.getInt("fg.grid.columns", 3)))) { pickColumns() }
		row(L("Maps app"), Maps.name(act)) {
			val choices = Maps.choices(act)
			act.dialog().setTitle(L("Maps app")).setSingleChoiceItems(choices.map { it.second }.toTypedArray(),
				choices.indexOfFirst { it.first == (Prefs.p.getString("fg.maps", "ask") ?: "ask") }) { d, i ->
				d.dismiss(); Prefs.p.edit().putString("fg.maps", choices[i].first).apply(); rebuild()
			}.show()
		}
		gap()
		row(L("Clear image cache"), "") {
			Net.bg { Img.clear() }
			act.toast(L("Done"))
		}
		row(L("Journal"), "") { act.startActivity(Intent(act, JournalActivity::class.java)) }
	}

	/** Privacy: Grindr's own privacy settings, then blocked and hidden profiles (like the iPhone). */
	private fun privacy() {
		heading(L("Privacy"))
		section(L("This device"))
		switchRow(L("App lock"), L("Phone's fingerprint or screen lock"), AppLock.enabled()) { on ->
			if (on && !AppLock.canLock(act)) { act.toast(L("Set a screen lock on the phone first.")); rebuild(); return@switchRow }
			AppLock.setEnabled(on)
		}
		val s = privacy
		val me = myProfile
		if (s == null || me == null) { loadPrivacy(); row(L("Loading…"), "") {} }
		else {
			// Grouped by subject, as on the iPhone. "Show my distance" is a field of my profile
			// (PATCH /v4/me/profile); the others are Grindr's settings (PUT /v3/me/prefs/settings).
			for (group in listOf("Location", "Profile and views", "Content")) {
				val rows = privacyRows.filter { it.group == group && (if (it.profile) me else s).opt(it.key) is Boolean }
				if (rows.isEmpty()) continue
				section(L(group))
				for (r in rows) {
					val holder = if (r.profile) me else s
					switchRow(L(r.title), if (r.detail.isEmpty()) "" else L(r.detail), holder.optBoolean(r.key)) { on ->
						val done: (Net.Res) -> Unit = { res -> if (res.error != null) { act.toast(L("Not saved") + " (${res.error})"); rebuild() } else holder.put(r.key, on) }
						if (r.profile) Net.req("PATCH", "/v4/me/profile", mapOf(r.key to on), done = done)
						else Net.req("PUT", "/v3/me/prefs/settings", mapOf("settings" to mapOf(r.key to on)), done = done)
					}
				}
			}
		}
		section(L("Messages"))
		// Device-local, like iOS: the key stores "off", so the switch is its inverse.
		toggle(L("Send read receipts"), "fg.reads.off")
		toggle(L("Show when I'm typing"), "fg.typing.off")
		gap()
		switchRow(L("GIF search"), L("When off, the GIF button is hidden and the app never contacts GIPHY."), !Prefs.p.getBoolean("fg.giphy.off", false)) { on ->
			Prefs.p.edit().putBoolean("fg.giphy.off", !on).apply()
		}
		switchRow(L("Unsend for everyone (Honduras)"), L("Bypasses Grindr's paywall"), Honduras.enabled) { on ->
			if (on) {
				act.dialog()
					.setTitle(L("Unsend for everyone (Honduras)"))
					.setMessage(L("This briefly sends a Honduras geohash to Grindr at the moment of each unsend (and view-once photo sent while turned on), to bypass the paid-tier check. It violates Grindr's Terms of Service. If you currently pay a Grindr subscription tied to a different country, your account may be flagged. Turn on anyway?"))
					.setPositiveButton(L("Turn on")) { _, _ -> Honduras.enabled = true; rebuild() }
					.setNegativeButton(L("Cancel")) { _, _ -> rebuild() }
					.setOnCancelListener { rebuild() }
					.show()
			} else {
				Honduras.enabled = false
			}
		}
		gap()
		row(L("Blocked profiles"), "") { act.startActivity(Intent(act, PeopleListActivity::class.java)) }
		row(L("Hidden profiles"), "") { act.startActivity(Intent(act, PeopleListActivity::class.java).putExtra("hidden", true)) }
	}

	/** Theme: the mode and each palette's colours (FGDisplaySettingsViewController). */
	private fun theme() {
		heading(L("Theme"))
		section(L("Theme"))
		row(L("Theme"), themeName()) { pickTheme() }
		// Each palette's colours; "Automatic" goes from one to the other.
		for ((side, heading) in listOf("dark" to L("Dark theme colours"), "light" to L("Light theme colours"))) {
			section(heading)
			for ((k, title) in listOf("background" to L("Background colour"), "accent" to L("Button colour"), "received" to L("Received messages"))) {
				val which = "$side.$k"
				val c = T.customColor(which)
				row(title, "#%06X · %d %%".format(c and 0xFFFFFF, ((c ushr 24) and 0xFF) * 100 / 255), c or (0xFF shl 24)) {
					ColorPicker.show(act, title, T.customColor(which)) { picked ->
						T.setCustomColor(which, picked)
						if (T.refresh(act)) act.recreate() else rebuild()
					}
				}
			}
			if (T.isCustom(side)) row(L("Reset the colours"), "", T.accent) {
				for (k in listOf("background", "accent", "received")) T.setCustomColor("$side.$k", null)
				if (T.refresh(act)) act.recreate() else rebuild()
			}
		}
	}

	private var privacy: JSONObject? = null
	private var myProfile: JSONObject? = null
	private class PrivacyRow(val key: String, val title: String, val detail: String, val group: String, val profile: Boolean = false)
	private val privacyRows = listOf(
		PrivacyRow("showDistance", "Show my distance", "", "Location", true),
		PrivacyRow("approximateDistance", "Approximate distance", "Show a rounded distance", "Location"),
		PrivacyRow("showOnMap", "Show me on the map", "", "Location"),
		PrivacyRow("locationSearchOptOut", "Hide from location search", "Not shown to people exploring your area", "Location"),
		PrivacyRow("incognito", "Incognito", "Hide your profile from the grid", "Profile and views"),
		PrivacyRow("hideViewedMe", "Hide my views", "Others don't see you in Viewed Me", "Profile and views"),
		PrivacyRow("viewRightNowNsfw", "Show NSFW in Right Now", "", "Content"),
		PrivacyRow("showNudity", "Show nudity", "", "Content"))

	private fun loadPrivacy() {
		Net.req("GET", "/v3/me/prefs/settings") { r ->
			// GET gives the preferences at the top level ({incognito, …}); PUT takes them under "settings".
			val o = r.json as? JSONObject ?: return@req
			privacy = o.optJSONObject("settings") ?: o
			if (menu == "privacy" && myProfile != null) rebuild()
		}
		Net.req("GET", "/v7/profiles/${App.me}") { r ->
			val p = r.json.objects("profiles").firstOrNull() ?: return@req
			myProfile = JSONObject().put("showDistance", p.optBoolean("showDistance"))
			if (menu == "privacy" && privacy != null) rebuild()
		}
	}

	/** A switch for a setting of the account (on/off as given). */
	private fun switchRow(title: String, detail: String, on: Boolean, changed: (Boolean) -> Unit) {
		val r = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(act.dp(16), act.dp(8), act.dp(12), act.dp(8))
		}
		val texts = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
		texts.addView(act.label(title, 16f, T.text))
		if (detail.isNotEmpty()) texts.addView(act.label(detail, 13f, T.muted))
		r.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
		r.addView(android.widget.Switch(act).apply {
			isChecked = on
			setOnCheckedChangeListener { _, v -> changed(v) }
		})
		column.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
	}

	private fun signOut() {
		act.confirm(L("Sign out?"), L("Sign out")) {
			RealtimeService.stop(act)
			if (Fcm.isEnabled()) Fcm.disable(act)   // drop the push token on the way out
			Net.bg {
				try { Core.signOut() } catch (e: Throwable) {}
				SentTaps.forget()
				Account.forget()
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

	private fun field(hint: String, password: Boolean) = android.widget.EditText(act).apply {
		this.hint = hint
		inputType = android.text.InputType.TYPE_CLASS_TEXT or if (password) android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD else android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
		setSingleLine()
	}

	private fun form(title: String, fields: List<android.widget.EditText>, note: String? = null, done: (List<String>) -> Unit) {
		val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(act.dp(20), act.dp(8), act.dp(20), 0) }
		if (note != null) box.addView(act.label(note, 14f, T.muted).apply { setPadding(0, 0, 0, act.dp(8)) })
		for (f in fields) box.addView(f)
		act.dialog().setTitle(title).setView(box)
			.setPositiveButton(L("OK")) { _, _ -> done(fields.map { it.text.toString() }) }
			.setNegativeButton(L("Cancel"), null).show()
	}

	/** POST /v3/users/update-password {newPassword, oldPassword}, as on the iPhone. */
	private fun changePassword() {
		form(L("Change password"), listOf(field(L("Current password"), true), field(L("New password"), true)),
			L("For accounts that sign in with an email and a password. An account opened with Google, Apple or Facebook has no Grindr password.")) { (old, new) ->
			if (old.isEmpty() || new.isEmpty()) return@form
			Net.req("POST", "/v3/users/update-password", mapOf("oldPassword" to old, "newPassword" to new)) { r ->
				act.toast(if (r.error != null) L("Failed") + " (${r.error})" else L("Done"))
			}
		}
	}

	/** /v3/users/email {newEmail, password}. */
	private fun changeEmail() {
		form(L("Change email"), listOf(field(L("New email"), false), field(L("Password"), true))) { (email, password) ->
			if (email.isEmpty() || password.isEmpty()) return@form
			Net.req("POST", "/v3/users/email", mapOf("newEmail" to email, "password" to password)) { r ->
				act.toast(if (r.error != null) L("Failed") + " (${r.error})" else L("Done"))
			}
		}
	}

	/** DELETE /v3/me/profile, after a warning and the word to type, as on the iPhone. */
	private fun deleteAccount() {
		act.dialog().setTitle(L("Delete your Grindr account?"))
			.setMessage(L("Your profile, photos, albums and conversations are deleted from Grindr, not only from this app. This can't be undone. A subscription bought in the App Store is not cancelled: do it in the App Store."))
			.setNegativeButton(L("Cancel"), null)
			.setPositiveButton(L("Continue")) { _, _ ->
				val word = L("DELETE")
				form(L("Last step"), listOf(field(word, false)), Lf("Type %@ to delete the account for good.", word)) { (typed) ->
					if (typed.trim() != word) { act.toast(L("Nothing was deleted")); return@form }
					Net.req("DELETE", "/v3/me/profile") { r ->
						if (r.error != null) { act.toast(L("Failed") + " (${r.error})"); return@req }
						Net.bg { try { Core.signOut() } catch (e: Throwable) {}; Net.ui { App.hasSession = false; act.startActivity(Intent(act, SignInActivity::class.java)); act.finishAffinity() } }
					}
				}
			}.show()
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

	private fun row(title: String, detail: String, color: Int = T.text, icon: String? = null, onClick: () -> Unit) {
		val r = LinearLayout(act).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(act.dp(16), act.dp(14), act.dp(16), act.dp(14))
			setOnClickListener { onClick() }
		}
		r.addView(act.label(title, 16f, color), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
		r.addView(act.label(detail, 15f, T.muted))
		// The QR icon at the far right of its row, as on the iPhone.
		if (icon != null) r.addView(ImageView(act).apply { setImageDrawable(act.icon(icon, T.accent)) }, LinearLayout.LayoutParams(act.dp(22), act.dp(22)))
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
