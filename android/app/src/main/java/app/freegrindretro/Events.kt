package app.freegrindretro

import org.json.JSONObject

/** Grindr's live events (websocket), handed to the screens on the main thread. */
object Events : Core.Listener {
	private val listeners = ArrayList<(String, JSONObject) -> Unit>()
	private var started = false
	/** The real-time connection is up ("fg.ws_state" from the core, like FGCore.wsConnected). */
	@Volatile var connected = false
		private set

	fun start() {
		if (started) return
		started = true
		Net.bg { Core.wsStart(this) }
	}

	fun add(listener: (String, JSONObject) -> Unit) = listeners.add(listener)
	fun remove(listener: (String, JSONObject) -> Unit) = listeners.remove(listener)

	override fun onEvent(type: String, json: String) {
		val payload = Json.parse(json) as? JSONObject ?: JSONObject()
		if (type == "fg.ws_state") connected = payload.optBoolean("connected")
		Net.ui { for (l in listeners.toList()) l(type, payload) }
	}

	/** Message events carry the message under "payload" (or are the message). */
	fun message(payload: JSONObject): JSONObject {
		var m = payload.optJSONObject("payload") ?: payload
		m.optJSONObject("message")?.let { m = it }
		return m
	}
}
