package app.freegrindretro

/** The Rust core (core/src/android.rs). Every call blocks: never on the main thread. */
object Core {
	init {
		System.loadLibrary("fgcore")
	}

	interface Listener {
		fun onEvent(type: String, json: String)
	}

	@JvmStatic external fun init(dir: String): Int
	@JvmStatic external fun exportSession(): String
	@JvmStatic external fun importSession(session: String): String
	@JvmStatic external fun signInEmail(email: String, password: String, geohash: String?): String
	@JvmStatic external fun signInThirdParty(provider: String, token: String, geohash: String?): String
	@JvmStatic external fun signOut()
	/** Refreshes the session, tagging the request with `geohash` (null/empty = none).
	 *  Used by Honduras to keep the premium entitlements that Grindr gates on the
	 *  geohash sent at refresh. Never on the main thread. */
	@JvmStatic external fun refreshAtGeohash(geohash: String?): String
	@JvmStatic external fun profileId(): String
	@JvmStatic external fun request(method: String, path: String, body: String?): String
	@JvmStatic external fun requestPublic(method: String, path: String, body: String?): String
	@JvmStatic external fun upload(method: String, path: String, contentType: String, data: ByteArray, sign: Boolean): String
	@JvmStatic external fun fetchMedia(url: String, video: Boolean): ByteArray?
	@JvmStatic external fun wsStart(listener: Listener)
	@JvmStatic external fun wsSend(type: String, ref: String, payload: String): Boolean
	@JvmStatic external fun setActive(active: Boolean)
	@JvmStatic external fun version(): String
}
