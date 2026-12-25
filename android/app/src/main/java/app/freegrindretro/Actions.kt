package app.freegrindretro

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject

/** Block, hide and report a profile, as FGActions does on the iPhone. */
object Actions {
	fun block(act: Activity, id: String, name: String, done: (() -> Unit)? = null) {
		act.confirm(Lf("Block %@?", name.ifEmpty { L("this profile") }), L("Block"), L("You won't see each other anymore, and your conversation disappears.")) {
			Net.req("POST", "/v3/me/blocks/$id") { r ->
				if (r.error != null) act.alert(L("Block failed"), r.error) else { act.toast(L("Blocked")); done?.invoke() }
			}
		}
	}

	fun hide(act: Activity, id: String, name: String, done: (() -> Unit)? = null) {
		act.confirm(Lf("Hide %@?", name.ifEmpty { L("this profile") }), L("Hide"), L("You won't see this profile in your grid anymore.")) {
			Net.req("POST", "/v1/me/hides/$id") { r ->
				// When the screen closes right after (report), a toast, which outlives it.
				if (r.error != null) act.alert(L("Hide failed"), r.error)
				else if (done != null) { act.toast(L("Hidden")); done() } else act.alert(L("Hidden"), L("Unhide it in Me → Hidden profiles."))
			}
		}
	}

	fun report(act: Activity, id: String, name: String, inChat: Boolean) {
		act.startActivity(Intent(act, ReportActivity::class.java).putExtra("id", id).putExtra("name", name).putExtra("chat", inChat))
	}

	/** Profile menu "•••": copy ID, hide, block, report. */
	fun menu(act: Activity, id: String, name: String, inChat: Boolean, gone: () -> Unit) {
		val entries = arrayListOf<Pair<String, () -> Unit>>(Lf("Copy ID %@", id) to {
			val clip = act.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
			clip.setPrimaryClip(android.content.ClipData.newPlainText("profileId", id))
			act.toast(L("Copied"))
		})
		if (id != App.me) {
			entries.add(L("Hide from my grid") to { hide(act, id, name) })
			entries.add(L("Block") to { block(act, id, name) { gone() } })
			entries.add(L("Report") to { report(act, id, name, inChat) })
		}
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
	private lateinit var form: Form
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
		go = barText(bar(""), "", true) { forward() }
		titleView = nav!!.title
		form = page()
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

	private fun header(t: String) = form.title(t)
	private fun footer(t: String) = form.footer(t)

	private fun row(title: String, detail: String?, checked: Boolean, color: Int = T.text, click: (() -> Unit)?) {
		form.row(title, detail.orEmpty(), color, false, true, if (checked) label("✓", 18f, T.accent, true) else null, onClick = click)
	}

	private fun show(s: Int) {
		step = s
		form.clear()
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
				val field = field(text = details, lines = 5).apply {
					inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
					minLines = 5
					addTextChangedListener(typed { details = it })
				}
				form.free(field, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(12), dp(4), dp(12), dp(4)) })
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

/** Me › Privacy › Blocked or Hidden profiles ("hidden" extra): photo, name, number and
 *  date, with "Unblock" / "Show" on each and "all" at the top (FGBlockedViewController). */
class PeopleListActivity : Screen() {
	private var hidden = false
	private lateinit var all: TextView
	private lateinit var help: TextView
	private lateinit var list: RecyclerView
	private val people = ArrayList<String>()
	private var known: Map<String, JSONObject> = emptyMap()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		hidden = intent.getBooleanExtra("hidden", false)
		all = barText(bar(if (hidden) L("Hidden") else L("Blocked")), if (hidden) L("Unhide all") else L("Unblock all")) {
			confirm(if (hidden) Lf("Unhide %lu profile(s)?", people.size) else Lf("Unblock %lu profile(s)?", people.size), if (hidden) L("Unhide all") else L("Unblock all"),
				if (hidden) L("They come back in your grid.") else L("They can see you and write to you again.")) {
				Net.req("DELETE", if (hidden) "/v1/hides" else "/v3/me/blocks") { r -> if (r.error != null) alert(L("Failed"), r.error); load() }
			}
		}.apply { visibility = android.view.View.GONE }
		help = label(L("Loading…"), 13f, T.muted).justified().apply { setPadding(dp(16), dp(12), dp(16), dp(10)) }
		root.addView(help, LinearLayout.LayoutParams(MATCH, WRAP))
		list = RecyclerView(this)
		list.layoutManager = LinearLayoutManager(this)
		list.adapter = Rows()
		root.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
		swipeAway(list, if (hidden) L("Unhide") else L("Unblock"), T.danger) { i ->
			val pid = people[i]
			Net.req("DELETE", if (hidden) "/v1/hides/$pid" else "/v3/me/blocks/$pid") { r ->
				val now = people.indexOf(pid)
				if (now < 0) return@req
				if (r.error != null) { alert(L("Failed"), r.error); list.adapter?.notifyItemChanged(now); return@req }   // the row comes back
				people.removeAt(now)
				list.adapter?.notifyItemRemoved(now)
				explain(null)
			}
		}
		load()
	}

	private fun load() {
		Net.bg {
			fun call(method: String, path: String, body: Any? = null) = Net.finish(try { Core.request(method, path, body?.toString()) } catch (e: Throwable) { "" })
			val r = call("GET", if (hidden) "/v1/hides" else "/v3.1/me/blocks")
			// {"blocking": [{profileId, blockedTime}]}, newest first; {"hides": [{profileId}]}
			val ids = r.json.objects(if (hidden) "hides" else "blocking").sortedByDescending { it.num("blockedTime") }.map { it.str("profileId") }.filter { it.isNotEmpty() }
			val found = HashMap<String, JSONObject>()
			for (part in ids.chunked(30))
				for (p in call("POST", "/v3/profiles", JSONObject().put("targetProfileIds", org.json.JSONArray(part.mapNotNull { it.toLongOrNull() }))).json.objects("profiles")) found[p.str("profileId")] = p
			Net.ui {
				if (isFinishing) return@ui
				people.clear(); people.addAll(ids); known = found
				list.adapter?.notifyDataSetChanged()
				explain(r.error)
			}
		}
	}

	private fun explain(error: String?) {
		all.visibility = if (people.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
		help.text = when {
			people.isEmpty() -> error ?: if (hidden) L("No hidden profiles.") else L("Nobody blocked.")
			hidden -> L("Hidden profiles don't appear in your grid. Swipe left to unhide.")
			else -> L("Swipe left to unblock.")
		}
	}

	private class Row(val cell: RowCell) : RecyclerView.ViewHolder(cell)

	private inner class Rows : RecyclerView.Adapter<Row>() {
		override fun getItemCount() = people.size
		override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int) = Row(RowCell(parent.context))
		override fun onBindViewHolder(h: Row, position: Int) {
			val pid = people[position]
			val p = known[pid]
			val name = p?.str("displayName").orEmpty()
			h.cell.title.text = if (name.isEmpty() || name == "4") L(if (hidden) "Profile" else "Blocked profile") else name
			h.cell.detail.text = "ID $pid"
			h.cell.showBadge(0)
			val hash = p?.str("profileImageMediaHash").orEmpty().ifEmpty { p.objects("medias").firstOrNull().str("mediaHash") }
			Img.load(h.cell.picture, if (hash.isEmpty()) null else Img.thumb(hash), if (hash.isEmpty()) Img.noPhoto(this@PeopleListActivity) else null, dp(RowCell.SIDE))
			h.cell.setOnClickListener { if (hidden) openProfile(pid) }
		}
	}
}
