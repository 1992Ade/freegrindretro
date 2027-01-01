package app.freegrindretro

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONObject

/** Me: my profile, the settings, then the QR code, updates and about (FGMeViewController on iOS). */
class MeTab(act: MainActivity) : Tab(act) {
	private val form = Form(act)
	private var name = ""
	override val view: View = LinearLayout(act).apply {
		orientation = LinearLayout.VERTICAL
		addView(NavBar(act).apply { title.text = L("Me") }, LinearLayout.LayoutParams(MATCH, act.dp(NavBar.HEIGHT)))
		addView(View(act).apply { setBackgroundColor(T.border) }, LinearLayout.LayoutParams(MATCH, 1))
		addView(form.scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
	}

	init { build() }

	private fun go(c: Class<*>) = act.startActivity(Intent(act, c))
	private fun menu(m: String) = act.startActivity(Intent(act, SettingsActivity::class.java).putExtra("menu", m))

	/** "Edit profile" is on my profile, "Location" on the grid. */
	private fun build() {
		form.clear()
		form.title(name.ifEmpty { L("My profile") })
		form.row(L("View my profile")) { act.openProfile(App.me) }
		form.row(L("Private photos")) { PrivatePhotosActivity.onResult = null; PrivatePhotosActivity.conversation = ""; go(PrivatePhotosActivity::class.java) }
		form.row(L("My albums")) { go(MyAlbumsActivity::class.java) }
		form.row(L("Saved phrases")) { go(PhrasesActivity::class.java) }
		form.header(L("Settings"))
		// A-Z in French: Application, Compte, Confidentialité, Notifications.
		form.row(L("App")) { menu("display") }
		form.row(L("Account")) { menu("account") }
		form.row(L("Privacy")) { menu("privacy") }
		form.row(L("Notifications and sounds")) { menu("notifications") }
		form.gap()
		form.row(L("Open on another device"), accessory = ImageView(act).apply { setImageDrawable(act.icon("qr", T.accent)); layoutParams = LinearLayout.LayoutParams(act.dp(24), act.dp(24)) }) { go(TransferActivity::class.java) }
		form.row(L("Check for updates"), chevron = false) { Updates.check(act) }
		form.row(L("About Free Grind Retro")) { about() }
		form.gap()
	}

	private fun about() {
		val v = try { Json.parse(Core.version()) } catch (e: Throwable) { null }
		val version = act.packageManager.getPackageInfo(act.packageName, 0).versionName
		act.dialog().setTitle("Free Grind Retro").setMessage("Version $version (core ${v.str("core")}, Grindr API ${v.str("grindrApp")})\n\n" +
			"A native client for Android 5 and later, built on Open Grind's grindr.rs library (MIT). Look and name from Free Grind by imaoreo (MIT).\n\n" +
			"Not affiliated with or endorsed by Grindr LLC.")
			.setNeutralButton(L("Source code")) { _, _ -> act.browse("https://github.com/1992Ade/freegrindretro") }
			.setPositiveButton(L("OK"), null).show()
	}

	override fun again() { form.scroll.smoothScrollTo(0, 0) }

	override fun shown() {
		Net.req("GET", "/v7/profiles/${App.me}") { r ->
			val n = r.json.objects("profiles").firstOrNull().str("displayName")
			if (n.isNotEmpty() && n != name) { name = n; build() }
		}
	}
}

/** The four settings pages of Me ("menu" extra: display, account, privacy, notifications). */
class SettingsActivity : Screen() {
	private var menu = ""
	private lateinit var form: Form

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		menu = intent.getStringExtra("menu").orEmpty()
		bar(L(mapOf("account" to "Account", "notifications" to "Notifications and sounds", "display" to "App", "privacy" to "Privacy")[menu] ?: "Settings"))
		form = page()
		if (menu == "privacy") loadPrivacy()
	}

	override fun onResume() { super.onResume(); Fcm.changed = { if (menu == "notifications") rebuild() }; rebuild() }
	override fun onPause() { Fcm.changed = null; super.onPause() }

	private fun rebuild() {
		if (isFinishing) return
		val y = form.scroll.scrollY
		form.clear()
		when (menu) {
			"account" -> account()
			"notifications" -> notifications()
			"display" -> display()
			"privacy" -> privacy()
		}
		form.gap()
		form.scroll.post { form.scroll.scrollTo(0, y) }
	}

	/** A switch kept on this phone; what is stored is "off", as on the iPhone. */
	private fun kept(title: String, offKey: String, detail: String = "", then: (Boolean) -> Unit = {}) =
		form.toggle(L(title), detail, !Prefs.p.getBoolean(offKey, false)) { on -> Prefs.p.edit().putBoolean(offKey, !on).apply(); then(on) }

	private fun choose(title: String, names: List<String>, now: Int, message: String? = null, done: (Int) -> Unit) {
		val d = dialog()
		if (message == null) d.setTitle(title)
		else d.setCustomTitle(boxed(label(title, 18f, T.text, true), label(message, 14f, T.muted).justified()).apply { setPadding(dp(24), dp(20), dp(24), dp(6)) })
		d.setSingleChoiceItems(names.toTypedArray(), now) { x, i -> x.dismiss(); done(i); rebuild() }.setNegativeButton(L("Cancel"), null).show()
	}

	// MARK: App

	private fun display() {
		val p = Prefs.p
		form.gap()
		form.row(L("Theme")) { startActivity(Intent(this, ThemeActivity::class.java)) }
		val codes = listOf("") + Strings.all.map { it.first }
		val names = listOf(L("System")) + Strings.all.map { it.second }
		val lang = codes.indexOf(p.getString("fg.lang", "")).coerceAtLeast(0)
		form.row(L("Language"), names[lang]) {
			choose(L("Language"), names, lang) { i -> p.edit().putString("fg.lang", codes[i]).apply(); Strings.load(this); App.look++; recreate() }
		}
		val units = listOf(L("Metric (km, cm, kg)"), L("Imperial (mi, ft, lb)"))
		val unit = if (p.getBoolean("fg.imperial", false)) 1 else 0
		form.row(L("Units"), units[unit]) { choose(L("Units"), units, unit) { i -> p.edit().putBoolean("fg.imperial", i == 1).apply() } }
		val columns = maxOf(3, p.getInt("fg.grid.columns", 3))
		form.row(L("Grid columns"), Lf("%ld columns", columns)) {
			choose(L("Grid columns"), listOf(3, 4, 5).map { Lf("%ld columns", it) }, columns - 3) { i -> p.edit().putInt("fg.grid.columns", i + 3).apply() }
		}
		form.row(L("App icon"), AppIcons.currentName(this)) { startActivity(Intent(this, AppIconActivity::class.java)) }
		form.row(L("Maps app"), Maps.name(this)) {
			val choices = Maps.choices(this)
			choose(L("Maps app"), choices.map { it.second }, choices.indexOfFirst { it.first == Maps.choice(this) }) { i -> p.edit().putString("fg.maps", choices[i].first).apply() }
		}
		form.gap()
		form.row(L("Clear image cache"), chevron = false) {
			Net.bg { val freed = Img.size(); Img.clear(); Net.ui { alert(L("Cache cleared"), Lf("%.1f MB freed.", freed / 1048576.0)) } }
		}
		form.row(L("Journal")) { startActivity(Intent(this, JournalActivity::class.java)) }
	}

	// MARK: Account

	private fun account() {
		form.gap()
		form.row(L("Account type"), Account.methodName())
		form.row(L("Email"), Account.email())
		form.footer(L("Known from the sign-in on this device (or the device that showed the QR code); Grindr does not send it back."))
		form.gap()
		form.row(L("Change password")) { startActivity(Intent(this, CredentialsActivity::class.java)) }
		form.row(L("Change email")) { startActivity(Intent(this, CredentialsActivity::class.java).putExtra("email", true)) }
		form.gap()
		form.row(L("Sign out"), color = T.danger, chevron = false) { signOut() }
		form.row(L("Delete my account"), color = T.danger, chevron = false) { deleteAccount() }
	}

	private fun signOut() {
		confirm(L("Sign out?"), L("Sign out")) {
			RealtimeService.stop(this)
			Net.bg {
				Fcm.signOut()   // drop the push token on the way out
				try { Core.signOut() } catch (e: Throwable) {}
				SentTaps.forget()
				People.forget()
				Account.forget()
				Net.ui {
					// Nothing of the account stays in the notification shade.
					Notify.clearAll(this)
					Prefs.p.edit().remove("fg.notify.seen").apply()
					App.hasSession = false
					startActivity(Intent(this, SignInActivity::class.java))
					finishAffinity()
				}
			}
		}
	}

	/** DELETE /v3/me/profile, after a warning and the word to type, as on the iPhone. */
	private fun deleteAccount() {
		dialog().setTitle(L("Delete your Grindr account?"))
			.setMessage(L("Your profile, photos, albums and conversations are deleted from Grindr, not only from this app. This can't be undone. A subscription bought in the App Store is not cancelled: do it in the App Store."))
			.setNegativeButton(L("Cancel"), null)
			.setPositiveButton(L("Continue")) { _, _ ->
				val word = L("DELETE")
				val field = field(word)
				dialog().setTitle(L("Last step")).setView(boxed(label(Lf("Type %@ to delete the account for good.", word), 14f, T.muted), field))
					.setNegativeButton(L("Cancel"), null)
					.setPositiveButton(L("OK")) { _, _ ->
						if (field.text.toString().trim() != word) { alert(L("Nothing was deleted")); return@setPositiveButton }
						Net.req("DELETE", "/v3/me/profile") { r ->
							if (r.error != null) { alert(L("Failed"), r.error); return@req }
							Net.bg { try { Core.signOut() } catch (e: Throwable) {}; Net.ui { App.hasSession = false; startActivity(Intent(this, SignInActivity::class.java)); finishAffinity() } }
						}
					}.show()
			}.show()
	}

	// MARK: Notifications and sounds

	private fun notifications() {
		form.gap()
		kept("Notifications", "fg.notify.off") { on -> if (!on) { RealtimeService.setEnabled(this, false); if (Fcm.isEnabled()) Fcm.disable(this) }; rebuild() }
		kept("New versions", "fg.updates.off", L("A notification when an update is out (checked on GitHub once a day)"))
		if (!Prefs.p.getBoolean("fg.notify.off", false)) form.row(L("Delivery method"), notifyMethodName()) { chooseNotifyMethod() }
		// The companion was just installed from here: on at once.
		if (Prefs.p.getBoolean("fg.fcm.wanted", false) && Fcm.companionInstalled(this)) {
			Prefs.p.edit().remove("fg.fcm.wanted").apply()
			RealtimeService.setEnabled(this, false); Fcm.enable(this)
			Net.main.post { rebuild() }
		}
		if (Fcm.isEnabled()) form.row(L("Companion app"), when {
			Fcm.state == "ready" -> L("Ready")
			Fcm.state.startsWith("error:companion") -> L("Not installed")
			Fcm.state.startsWith("error:") -> L("Failed")
			else -> L("Waiting…")
		}, color = T.text) { fcmState() }
		val sounds = listOf("" to L("Phone's sound"), "freegrind" to L("Free Grind sound"), "none" to L("Silent"))
		val now = sounds.indexOfFirst { it.first == Prefs.p.getString("fg.sound", "") }.coerceAtLeast(0)
		form.row(L("Notification sound"), sounds[now].second) {
			choose(L("Notification sound"), sounds.map { it.second }, now) { i -> Prefs.p.edit().putString("fg.sound", sounds[i].first).apply(); Notify.channel(this); Sounds.preview(this, Sounds.notificationKey()) }
		}
		form.footer(L("Grindr only pushes to its own app. Free Grind Retro checks your inbox when Android wakes it in the background (every 15 minutes or more), or at once with one of the two other delivery methods."))
		form.gap()
		kept("Sound in the app", "fg.inapp.sound.off")
		for ((role, title) in Sounds.roles) form.row(L(title), Sounds.name(this, role)) { startActivity(Intent(this, SoundPickerActivity::class.java).putExtra("role", role)) }
		kept("Vibration in the app", "fg.inapp.vibration.off")
	}

	/** What the registration is waiting for, and another try. */
	private fun fcmState() {
		val s = Fcm.state
		dialog().setTitle(L("Companion app")).setMessage(when {
			s == "ready" -> L("Registered with Grindr. New messages arrive at once, even with the app closed.")
			s.startsWith("error:companion") -> L("The companion app is not installed, or not signed like this one. Install the one of the same release.")
			s.startsWith("error:Grindr") -> L("Grindr refused the registration.") + " (" + s.removePrefix("error:") + ")"
			s.startsWith("error:") -> L("Google did not give an address for the pushes. Check that Google Play Services or microG is installed and, in microG, that device registration and Cloud Messaging are on.") + " (" + s.removePrefix("error:") + ")"
			else -> L("Waiting for Google's answer.")
		}).setNegativeButton(L("OK"), null).setPositiveButton(L("Try again")) { _, _ -> Fcm.enable(this); rebuild() }.show()
	}

	private fun currentMethod(): String = when {
		Fcm.isEnabled() -> "fcm"
		RealtimeService.isEnabled() -> "realtime"
		else -> "periodic"
	}

	private fun notifyMethodName() = when (currentMethod()) {
		"fcm" -> L("Instant (Google Firebase)")
		"realtime" -> L("Instant (on-device)")
		else -> L("Periodic")
	}

	private fun chooseNotifyMethod() {
		val keys = listOf("periodic", "realtime", "fcm")
		fun way(name: String, what: String): CharSequence = Rich(this).text(name + "\n", bold = true).text(what, T.muted, 13f).done()
		val labels = arrayOf<CharSequence>(
			way(L("Periodic"), L("Very easy on the battery. Android checks your messages about every 15 minutes, so they can arrive late.")),
			way(L("Instant (on-device)"), L("Uses more battery. The app stays connected to Grindr in the background, with a permanent notification.")),
			way(L("Instant (Google Firebase)"), L("Easy on the battery. Grindr sends its notifications through Google, as for the official app. Needs the companion app, and Google Play Services or microG.")))
		dialog().setTitle(L("Delivery method"))
			.setSingleChoiceItems(labels, keys.indexOf(currentMethod())) { d, which -> d.dismiss(); applyMethod(keys[which]) }
			.setNegativeButton(L("Cancel"), null)
			.show()
	}

	private fun applyMethod(method: String) {
		when (method) {
			"periodic" -> { RealtimeService.setEnabled(this, false); Fcm.disable(this); rebuild() }
			"realtime" -> dialog()
				.setTitle(L("Instant (on-device)"))
				.setMessage(L("Messages arrive at once. The app stays connected in the background, with a permanent notification, and uses noticeably more battery. Nothing goes through a third-party server."))
				.setPositiveButton(L("Turn on")) { _, _ -> Fcm.disable(this); RealtimeService.setEnabled(this, true); rebuild() }
				.setNegativeButton(L("Cancel")) { _, _ -> rebuild() }
				.setOnCancelListener { rebuild() }
				.show()
			"fcm" -> if (!Fcm.companionInstalled(this)) {
				dialog().setTitle(L("Instant (Google Firebase)"))
					.setMessage(L("Install the companion app, then come back here: it turns itself on. It also needs Google Play Services or microG (with microG, turn on Cloud Messaging in its settings). Your Grindr session stays on this phone."))
					.setOnCancelListener { rebuild() }
					.setNegativeButton(L("Cancel")) { _, _ -> rebuild() }
					.setPositiveButton(L("Download")) { _, _ ->
						Prefs.p.edit().putBoolean("fg.fcm.wanted", true).apply()
						val v = packageManager.getPackageInfo(packageName, 0).versionName
						browse("https://github.com/1992Ade/freegrindretro/releases/download/v$v/FreeGrindRetro-$v-fcm-companion.apk")
					}
					.show()
			} else {
				dialog().setTitle(L("Instant (Google Firebase)"))
					.setMessage(L("Messages arrive at once and the battery is spared. Grindr sends its notifications through Google to the companion app; your Grindr session stays on this phone."))
					.setPositiveButton(L("Turn on")) { _, _ -> RealtimeService.setEnabled(this, false); Fcm.enable(this); rebuild() }
					.setNegativeButton(L("Cancel")) { _, _ -> rebuild() }
					.setOnCancelListener { rebuild() }
					.show()
			}
		}
	}

	// MARK: Privacy

	private var settings: JSONObject? = null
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

	private fun privacy() {
		form.header(L("This device"))
		form.toggle(L("App lock"), L("Phone's fingerprint or screen lock"), AppLock.enabled()) { on ->
			if (on && !AppLock.canLock(this)) { alert(L("Set a screen lock on the phone first.")); rebuild(); return@toggle }
			AppLock.setEnabled(on)
		}
		// Grouped by subject; a Grindr setting shows once Grindr gave it.
		group("Location")
		group("Profile and views")
		form.header(L("Messages"))
		kept("Send read receipts", "fg.reads.off")
		kept("GIF search (GIPHY)", "fg.giphy.off")
		form.toggle(L("Unsend for everyone (Honduras)"), L("Bypasses Grindr's paywall"), Honduras.enabled) { on ->
			if (!on) { Honduras.enabled = false; return@toggle }
			dialog().setTitle(L("Unsend for everyone (Honduras)"))
				.setMessage(L("This briefly sends a Honduras geohash to Grindr at the moment of each unsend (and view-once photo sent while turned on), to bypass the paid-tier check. It violates Grindr's Terms of Service. If you currently pay a Grindr subscription tied to a different country, your account may be flagged. Turn on anyway?"))
				.setPositiveButton(L("Turn on")) { _, _ -> Honduras.enabled = true }
				.setNegativeButton(L("Cancel")) { _, _ -> rebuild() }
				.setOnCancelListener { rebuild() }
				.show()
		}
		form.footer(L("Kept on this device.") + " " + L("GIF search off: the button is hidden and the app never contacts GIPHY."))
		group("Content")
		if (settings == null) { form.gap(); form.row(L("Loading…"), color = T.muted) }
		form.gap()
		form.row(L("Blocked profiles")) { startActivity(Intent(this, PeopleListActivity::class.java)) }
		form.row(L("Hidden profiles")) { startActivity(Intent(this, PeopleListActivity::class.java).putExtra("hidden", true)) }
	}

	/** "Show my distance" is a field of my profile (PATCH /v4/me/profile); the others are Grindr's settings. */
	private fun group(name: String) {
		val rows = privacyRows.filter { it.group == name && (if (it.profile) myProfile else settings)?.opt(it.key) is Boolean }
		if (rows.isEmpty()) return
		form.header(L(name))
		for (r in rows) {
			val holder = (if (r.profile) myProfile else settings)!!
			form.toggle(L(r.title), if (r.detail.isEmpty()) "" else L(r.detail), holder.optBoolean(r.key)) { on ->
				val done: (Net.Res) -> Unit = { res -> if (res.error != null) { alert(L("Not saved"), res.error); rebuild() } else holder.put(r.key, on) }
				if (r.profile) Net.req("PATCH", "/v4/me/profile", mapOf(r.key to on), done = done)
				else Net.req("PUT", "/v3/me/prefs/settings", mapOf("settings" to mapOf(r.key to on)), done = done)
			}
		}
	}

	private fun loadPrivacy() {
		Net.req("GET", "/v3/me/prefs/settings") { r ->
			// GET gives the preferences at the top level ({incognito, …}); PUT takes them under "settings".
			val o = r.json as? JSONObject ?: return@req
			settings = o.optJSONObject("settings") ?: o
			rebuild()
		}
		Net.req("GET", "/v7/profiles/${App.me}") { r ->
			val p = r.json.objects("profiles").firstOrNull() ?: return@req
			myProfile = JSONObject().put("showDistance", p.optBoolean("showDistance"))
			rebuild()
		}
	}
}

/** Change password or e-mail ("email" extra), then sign in again so this phone keeps a valid session (FGCredentialsViewController). */
class CredentialsActivity : Screen() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val forEmail = intent.getBooleanExtra("email", false)
		val save = barText(bar(if (forEmail) L("Change email") else L("Change password")), L("Save"), true) {}
		fun secret(hint: String) = field(hint).apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; typeface = android.graphics.Typeface.DEFAULT }
		fun mail(hint: String) = field(hint).apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS }
		val fields: List<EditText> = if (forEmail) listOf(mail(L("New email")), secret(L("Password")))
			else listOf(mail(L("Email of the account")).apply { Prefs.p.getString("fg.account.email", "")?.let { setText(it) } }, secret(L("Current password")), secret(L("New password")), secret(L("New password again")))
		val note = label(L("For accounts that sign in with an email and a password. An account opened with Google, Apple or Facebook has no Grindr password."), 13f, T.muted).justified()
		root.addView(boxed(*fields.toTypedArray(), note).apply { setPadding(dp(14), dp(14), dp(14), dp(14)) })
		save.setOnClickListener {
			fields.firstOrNull { it.text.isEmpty() }?.let { it.requestFocus(); return@setOnClickListener }
			val email = fields[0].text.toString().trim()
			val next = fields[if (forEmail) 1 else 2].text.toString()
			if (!forEmail && next != fields[3].text.toString()) { alert(L("The two new passwords differ")); return@setOnClickListener }
			save.isEnabled = false; save.alpha = 0.4f
			val done: (Net.Res) -> Unit = { r ->
				if (r.error != null) { save.isEnabled = true; save.alpha = 1f; alert(L("Not saved"), r.error) }
				else Net.bg {
					val answer = Json.parse(try { Core.signInEmail(email, next, Geo.hash()?.let { Geo.coarse(it) }) } catch (e: Throwable) { "" })
					Net.ui {
						Account.remember("email", email)
						if (!isFinishing) dialog().setTitle(L("Saved"))
							.setMessage(if (answer.flag("ok")) null else L("The change is done. If the app stops responding, sign out and sign in again."))
							.setPositiveButton(L("OK")) { _, _ -> finish() }.setOnCancelListener { finish() }.show()
					}
				}
			}
			if (forEmail) Net.req("POST", "/v3/users/email", mapOf("newEmail" to email, "password" to next), done = done)
			else Net.req("POST", "/v3/users/update-password", mapOf("oldPassword" to fields[1].text.toString(), "newPassword" to next), done = done)
		}
	}
}

/** Theme: dark, light or automatic, then each palette's colours as round samples (FGDisplaySettingsViewController). */
class ThemeActivity : Screen() {
	private lateinit var form: Form

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		bar(L("Theme"))
		form = page()
		build()
	}

	private fun changed() { if (T.refresh(this)) { App.look++; recreate() } else build() }

	private fun build() {
		form.clear()
		form.header(L("Theme"))
		val modes = listOf("dark" to "Dark", "light" to "Light") + if (Build.VERSION.SDK_INT >= 29) listOf("auto" to "Automatic (like the phone)") else emptyList()
		for ((mode, title) in modes) form.check(L(title), on = T.mode() == mode) { Prefs.p.edit().putString("fg.theme", mode).apply(); changed() }
		if (modes.size > 2) form.footer(L("Automatic goes from your dark theme to your light theme with the phone's setting."))
		// Each palette's colours; "Automatic" goes from one to the other.
		for ((side, heading) in listOf("dark" to "Dark theme colours", "light" to "Light theme colours")) {
			form.header(L(heading))
			for ((k, title) in listOf("background" to "Background colour", "accent" to "Button colour", "received" to "Received messages")) {
				val which = "$side.$k"
				form.row(L(title), accessory = swatch(T.customColor(which))) {
					ColorActivity.open(this, L(title), T.customColor(which)) { c -> T.setCustomColor(which, c); changed() }
				}
			}
			if (T.isCustom(side)) form.row(L("Reset the colours"), color = T.accent, chevron = false) {
				for (k in listOf("background", "accent", "received")) T.setCustomColor("$side.$k", null)
				changed()
			}
		}
		form.footer(L("The background's transparency lets black show through. Text, cards and borders follow the background: dark text on a light colour, light text on a dark one."))
		form.header(L("Conversations"))
		form.toggle(L("Textured background"), on = T.chatPattern) { on -> T.chatPattern = on }
		form.footer(L("Small drawings behind the messages, in the background's colour."))
		form.gap()
	}

	/** A round sample of the colour, on a checkerboard so that transparency shows. */
	private fun swatch(color: Int) = View(this).apply {
		background = android.graphics.drawable.LayerDrawable(arrayOf(ColorActivity.checker(context, 15f), rounded(color, dp(15).toFloat(), dp(1), T.border)))
		layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
	}
}
