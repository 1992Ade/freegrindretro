package app.freegrindretro

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Block, hide and report a profile, as FGActions does on the iPhone. */
object Actions {
	fun block(act: Activity, id: String, name: String, done: (() -> Unit)? = null) {
		act.confirm(Lf("Block %@?", name.ifEmpty { L("this profile") }), L("Block")) {
			Net.req("POST", "/v3/me/blocks/$id") { r ->
				if (r.error != null) act.toast(L("Failed") + " (${r.error})") else { act.toast(L("Blocked")); done?.invoke() }
			}
		}
	}

	fun hide(act: Activity, id: String, name: String, done: (() -> Unit)? = null) {
		act.confirm(Lf("Hide %@ from your grid?", name.ifEmpty { L("this profile") }), L("Hide")) {
			Net.req("POST", "/v1/me/hides/$id") { r ->
				if (r.error != null) act.toast(L("Failed") + " (${r.error})") else { act.toast(L("Hidden")); done?.invoke() }
			}
		}
	}

	fun report(act: Activity, id: String, name: String, inChat: Boolean) {
		act.startActivity(Intent(act, ReportActivity::class.java).putExtra("id", id).putExtra("name", name).putExtra("chat", inChat))
	}

	/** Profile menu "•••": copy ID, private note (only when onNote is supplied),
	 *  hide, block, report. The note is only shown for favorite profiles (where
	 *  Grindr keeps one): the caller decides whether to pass onNote. */
	fun menu(act: Activity, id: String, name: String, inChat: Boolean, onNote: (() -> Unit)? = null, gone: () -> Unit) {
		// A list of (label, action) pairs so the clicked index always maps to the
		// right one, even when some entries are omitted.
		val entries = ArrayList<Pair<String, () -> Unit>>()
		entries.add(Lf("Copy ID %@", id) to {
			val clip = act.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
			clip.setPrimaryClip(android.content.ClipData.newPlainText("profileId", id))
			if (act is Screen) act.toast(L("Copied"))
		})
		if (onNote != null) entries.add(L("Private note") to onNote)
		entries.add(L("Hide from my grid") to { hide(act, id, name) })
		entries.add(L("Block") to { block(act, id, name) { gone() } })
		entries.add(L("Report") to { report(act, id, name, inChat) })
		act.dialog().setItems(entries.map { it.first }.toTypedArray()) { _, i -> entries[i].second() }.show()
	}
}

/** Reporting in steps: why, where, what happened, review, then block or hide (FGReportViewController). */
class ReportActivity : Screen() {
	private var id = ""
	private var name = ""
	private var step = 1
	private var reason: String? = null
	private val where = LinkedHashSet<String>()
	private var details = ""
	private var sent = false
	private lateinit var column: LinearLayout
	private lateinit var titleView: TextView
	private lateinit var go: TextView

	private val reasons = listOf(
		Triple("SPAM", "Spam", "Advertising, selling, links to other sites, fake profiles"),
		Triple("HARASSMENT_BULLYING", "Harassment or bullying", "Insults, threats, insistent messages, sharing someone's private information"),
		Triple("HATE_DISCRIMINATION", "Hate or discrimination", "Racist, sexist, transphobic or other hateful words or symbols"),
		Triple("NUDITY_PORNOGRAPHY", "Nudity or pornography", "Explicit photos where they are not allowed, such as public profile photos"),
		Triple("UNDERAGE", "Underage", "Someone who looks or says they are under 18, or photos of minors"),
		Triple("IMPERSONATION", "Impersonation", "Using someone else's photos or identity, a celebrity included"),
		Triple("ILLEGAL_ACTIVITY", "Illegal activity", "Selling drugs, trafficking or other crimes"),
		Triple("SEXUAL_SOLICITATION", "Paid sex", "Offering or asking for sex for money, escorting"),
		Triple("SERIOUS_IN_PERSON_INCIDENT", "Serious incident in person", "Something that happened when you met: assault, theft, violence"))
	private val places = listOf("PROFILE_PHOTO" to "Profile photos", "PROFILE_INFORMATION" to "Profile text", "CHAT_MESSAGE" to "Messages",
		"ALBUM" to "Albums", "RIGHT_NOW_PHOTO" to "Right Now photo", "RIGHT_NOW_TEXT" to "Right Now text")

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		id = intent.getStringExtra("id").orEmpty()
		name = intent.getStringExtra("name").orEmpty()
		if (intent.getBooleanExtra("chat", false)) where.add("CHAT_MESSAGE")
		val bar = bar("")
		titleView = (bar.getChildAt(1) as TextView)
		go = label("", 16f, T.accent, true).apply { setPadding(dp(12), 0, dp(12), 0); setOnClickListener { forward() } }
		bar.addView(go)
		column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(24)) }
		root.addView(ScrollView(this).apply { addView(column) }, LinearLayout.LayoutParams(MATCH, MATCH))
		show(1)
	}

	private fun steps() = when (reason) {
		"SPAM" -> listOf(1, 4)
		"SERIOUS_IN_PERSON_INCIDENT" -> listOf(1, 3, 4)
		else -> listOf(1, 2, 3, 4)
	}

	@Deprecated("Back")
	override fun onBackPressed() {
		val s = steps()
		val at = s.indexOf(step)
		if (sent || at <= 0) super.onBackPressed() else show(s[at - 1])
	}

	private fun forward() {
		if (sent) { finish(); return }
		val ready = when (step) { 1 -> reason != null; 2 -> where.isNotEmpty(); else -> true }
		if (!ready) return
		if (step == 4) { send(); return }
		val s = steps()
		show(s[minOf(s.indexOf(step) + 1, s.size - 1)])
	}

	private fun header(t: String) = column.addView(label(t, 14f, T.muted).apply { setPadding(dp(16), dp(18), dp(16), dp(8)) })
	private fun footer(t: String) = column.addView(label(t, 13f, T.muted).apply { setPadding(dp(16), dp(8), dp(16), dp(8)) })

	private fun row(title: String, detail: String?, checked: Boolean, color: Int = T.text, click: (() -> Unit)?) {
		val r = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			setBackgroundColor(T.surface)
			setPadding(dp(16), dp(12), dp(16), dp(12))
			if (click != null) setOnClickListener { click() }
		}
		val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		texts.addView(label(title, 16f, color))
		if (!detail.isNullOrEmpty()) texts.addView(label(detail, 13f, T.muted))
		r.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
		if (checked) r.addView(label("✓", 18f, T.accent, true))
		column.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
	}

	private fun show(s: Int) {
		step = s
		column.removeAllViews()
		val list = steps()
		titleView.text = if (sent) L("Report sent") else Lf("Step %ld of %ld", list.indexOf(s).coerceAtLeast(0) + 1, list.size)
		go.text = if (sent) L("Done") else if (s == 4) L("Send") else L("Next")
		val ready = when (s) { 1 -> reason != null; 2 -> where.isNotEmpty(); else -> true }
		go.alpha = if (ready || sent) 1f else 0.4f
		val who = name.ifEmpty { L("this profile") }
		when (s) {
			1 -> {
				header(Lf("Why are you reporting %@?", who))
				for ((code, title, desc) in reasons) row(L(title), L(desc), code == reason) { reason = code; show(1) }
				footer(L("Being blocked or not answered is not a reason to report someone."))
			}
			2 -> {
				header(L("Where did it happen? Choose all that apply."))
				for ((code, title) in places) row(L(title), null, code in where) { if (!where.add(code)) where.remove(code); show(2) }
			}
			3 -> {
				header(L("What happened?"))
				val field = EditText(this).apply {
					setText(details)
					setTextColor(T.text)
					minLines = 5
					gravity = Gravity.TOP
					background = rounded(T.surface, 0f)
					setPadding(dp(16), dp(12), dp(16), dp(12))
					addTextChangedListener(object : TextWatcher {
						override fun afterTextChanged(e: Editable) { details = e.toString() }
						override fun beforeTextChanged(a: CharSequence, b: Int, c: Int, d: Int) {}
						override fun onTextChanged(a: CharSequence, b: Int, c: Int, d: Int) {}
					})
				}
				column.addView(field, LinearLayout.LayoutParams(MATCH, WRAP))
				footer(if (reason == "SERIOUS_IN_PERSON_INCIDENT") L("If you were hurt or are in danger, call the emergency services first. Then describe what happened, when and where. Optional, but it helps Grindr's team.")
					else L("Any detail that helps understand: what was said or shown, when. Optional."))
			}
			4 -> {
				header(L("Check your report"))
				row(reasons.first { it.first == reason }.second.let { L(it) }, L("Why"), false, T.text, null)
				if (reason != "SPAM") {
					val w = if (reason == "SERIOUS_IN_PERSON_INCIDENT") L("In person") else where.joinToString(", ") { c -> L(places.first { it.first == c }.second) }
					row(w, L("Where"), false, T.text, null)
					row(details.ifEmpty { L("None") }, L("Details"), false, T.text, null)
				}
				footer(L("Grindr's team reviews every report. The person is not told who reported them."))
			}
			else -> {
				header(L("Thank you for your report"))
				footer(L("Grindr's team will look at the profile and act if it breaks their rules. Meanwhile you can block or hide this person."))
				row(L("Block"), L("You will no longer see each other."), false, T.danger) { Actions.block(this, id, name) { finish() } }
				row(L("Hide from my grid"), L("They leave your grid; you can show them again later."), false, T.text) { Actions.hide(this, id, name) { finish() } }
			}
		}
	}

	/** v3.1, as Open Grind sends it (v5 asks for a reCAPTCHA token the app does not make). */
	private fun send() {
		go.alpha = 0.4f
		val locations = when (reason) {
			"SPAM" -> listOf(if (intent.getBooleanExtra("chat", false)) "CHAT_MESSAGE" else "PROFILE_INFORMATION")
			"SERIOUS_IN_PERSON_INCIDENT" -> listOf("PROFILE_INFORMATION")
			else -> where.toList()
		}
		val comment = if (reason == "SPAM") "" else details.trim()
		Net.req("POST", "/v3.1/flags/$id", mapOf("reason" to reason!!, "comment" to comment, "locations" to locations)) { r ->
			if (r.error != null) { toast(L("Report failed") + " (${r.error})"); go.alpha = 1f; return@req }
			sent = true
			show(5)
		}
	}
}

/** Me › Blocked or Hidden profiles ("hidden" extra), with unblock / unhide and "all". */
class PeopleListActivity : Screen() {
	private var hidden = false
	private lateinit var list: LinearLayout

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		hidden = intent.getBooleanExtra("hidden", false)
		val bar = bar(if (hidden) L("Hidden profiles") else L("Blocked profiles"))
		bar.addView(label(if (hidden) L("Unhide all") else L("Unblock all"), 15f, T.accent).apply {
			setPadding(dp(10), 0, dp(10), 0)
			setOnClickListener {
				confirm(if (hidden) L("Unhide all") else L("Unblock all"), L("OK")) {
					Net.req("DELETE", if (hidden) "/v1/hides" else "/v3/me/blocks") { load() }
				}
			}
		})
		list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
		root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(MATCH, MATCH))
		load()
	}

	private fun load() {
		Net.req("GET", if (hidden) "/v1/hides" else "/v3.1/me/blocks") { r ->
			list.removeAllViews()
			val people = r.json.objects("profiles").ifEmpty { r.json.objects("blocking") }.ifEmpty { r.json.objects("hiddenProfiles") }
			val ids = if (people.isEmpty()) r.json.values("profileIds").map { it.toString() } else people.map { it.str("profileId") }
			if (ids.isEmpty()) list.addView(label(r.error ?: if (hidden) L("Nobody hidden.") else L("Nobody blocked."), 15f, T.muted).apply { setPadding(dp(16), dp(24), dp(16), dp(24)) })
			for ((i, pid) in ids.withIndex()) {
				val p = people.getOrNull(i)
				val row = LinearLayout(this).apply {
					gravity = Gravity.CENTER_VERTICAL
					setBackgroundColor(T.surface)
					setPadding(dp(16), dp(12), dp(12), dp(12))
				}
				row.addView(label(p?.str("displayName").orEmpty().ifEmpty { "#$pid" }, 16f, T.text), LinearLayout.LayoutParams(0, WRAP, 1f))
				row.addView(label(if (hidden) L("Unhide") else L("Unblock"), 15f, T.accent).apply {
					setPadding(dp(10), dp(4), dp(4), dp(4))
					setOnClickListener { Net.req("DELETE", if (hidden) "/v1/hides/$pid" else "/v3/me/blocks/$pid") { load() } }
				})
				list.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 1 })
			}
		}
	}
}
