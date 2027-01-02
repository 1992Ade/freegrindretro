//! Free Grind Retro core.
//!
//! A small C interface over the `grindr` crate, the Grindr API transport
//! written for Open Grind (MIT). The iOS app (Objective-C, UIKit) calls these
//! functions from background queues: every call blocks on a shared Tokio
//! runtime and returns a JSON string the caller frees with `fg_free`.
//!
//! Persistence lives in the directory given to `fg_init`:
//! - `device.json`  generated device identity, kept across sign-ins
//! - `session.json` durable credentials (auth token), rewritten on change
//! - `signing.json` device signing key used for media uploads

use std::ffi::{c_char, c_void, CStr, CString};
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Mutex, RwLock};
use std::time::{Duration, Instant, SystemTime};

use grindr::{
	AuthEvent, Bytes, Credentials, DeviceInfo, DeviceSigningKey, GrindrClient,
	GrindrError, MediaFetcher, MediaRequest, Method, Session, WsCommand,
	WsConnectionState,
};
use once_cell::sync::Lazy;
use serde_json::{json, Value};
use tokio::runtime::Runtime;

#[cfg(target_os = "android")]
mod android;

static RUNTIME: Lazy<Runtime> = Lazy::new(|| {
	tokio::runtime::Builder::new_multi_thread()
		.worker_threads(2)
		.enable_all()
		.thread_name("fgcore")
		.build()
		.expect("tokio runtime")
});

struct Core {
	dir: PathBuf,
	client: GrindrClient,
	/// The event loop of this client runs.
	listening: AtomicBool,
}

// Replaced as a whole when a session comes from another iPhone. The former
// one is leaked: background tasks still hold it, signed out and idle.
static CORE: RwLock<Option<&'static Core>> = RwLock::new(None);

/// Callback for websocket events: (event type, full event JSON, context).
pub type FgEventCallback =
	extern "C" fn(event_type: *const c_char, json: *const c_char, ctx: *mut c_void);

struct Listener {
	cb: FgEventCallback,
	ctx: usize,
}

static LISTENER: Mutex<Option<Listener>> = Mutex::new(None);

fn emit(event_type: &str, payload: &Value) {
	let guard = LISTENER.lock().unwrap();
	if let Some(listener) = guard.as_ref() {
		let t = CString::new(event_type).unwrap_or_default();
		let j = CString::new(payload.to_string()).unwrap_or_default();
		(listener.cb)(t.as_ptr(), j.as_ptr(), listener.ctx as *mut c_void);
	}
}

fn cstr(ptr: *const c_char) -> Option<String> {
	if ptr.is_null() {
		return None;
	}
	unsafe { CStr::from_ptr(ptr) }
		.to_str()
		.ok()
		.map(str::to_owned)
}

fn out(value: Value) -> *mut c_char {
	CString::new(value.to_string())
		.unwrap_or_default()
		.into_raw()
}

fn error_json(error: &GrindrError) -> Value {
	json!({ "ok": false, "error": error.to_string() })
}

fn read_json<T: serde::de::DeserializeOwned>(path: &PathBuf) -> Option<T> {
	std::fs::read(path)
		.ok()
		.and_then(|bytes| serde_json::from_slice(&bytes).ok())
}

fn write_json<T: serde::Serialize>(path: &PathBuf, value: &T) {
	if let Ok(bytes) = serde_json::to_vec(value) {
		let tmp = path.with_extension("tmp");
		if std::fs::write(&tmp, bytes).is_ok() {
			let _ = std::fs::rename(&tmp, path);
		}
	}
}

fn core() -> Option<&'static Core> {
	*CORE.read().unwrap()
}

/// Keeps `session.json` and `signing.json` in step with the client, and
/// forwards auth events (signed out, banned) to the app.
fn spawn_watchers(core: &'static Core) {
	let mut sessions = core.client.session_receiver();
	let session_path = core.dir.join("session.json");
	RUNTIME.spawn(async move {
		loop {
			let current = sessions.borrow_and_update().clone();
			match current {
				Some(session) => write_json(&session_path, &session.credentials),
				None => {
					let _ = std::fs::remove_file(&session_path);
				}
			}
			if sessions.changed().await.is_err() {
				break;
			}
		}
	});

	let mut keys = core.client.signing_key_receiver();
	let key_path = core.dir.join("signing.json");
	RUNTIME.spawn(async move {
		loop {
			if let Some(key) = keys.borrow_and_update().clone() {
				write_json(&key_path, &key);
			}
			if keys.changed().await.is_err() {
				break;
			}
		}
	});

	let mut auth = core.client.auth_event_receiver();
	RUNTIME.spawn(async move {
		while let Ok(event) = auth.recv().await {
			match event {
				AuthEvent::SignedOut => emit("fg.signed_out", &json!({})),
				AuthEvent::Banned(info) => {
					emit("fg.banned", &json!({ "info": format!("{info:?}") }))
				}
				_ => {}
			}
		}
	});
}

/// Initialises the core with a writable directory. Returns 1 when a saved
/// session was found, 0 when signed out, -1 on failure.
#[no_mangle]
pub extern "C" fn fg_init(dir: *const c_char) -> i32 {
	if let Some(core) = core() {
		return core.client.session_receiver().borrow().is_some() as i32;
	}
	let Some(dir) = cstr(dir) else { return -1 };
	let dir = PathBuf::from(dir);
	let _ = std::fs::create_dir_all(&dir);

	// panic = "abort": record the reason before the app dies, for the
	// crash report shown at the next launch.
	let panic_path = dir.join("panic.txt");
	std::panic::set_hook(Box::new(move |info| {
		let _ = std::fs::write(&panic_path, format!("Rust core panic: {info}"));
	}));

	let device_path = dir.join("device.json");
	let device: DeviceInfo = read_json(&device_path).unwrap_or_else(|| {
		let device = DeviceInfo::generate();
		write_json(&device_path, &device);
		device
	});

	let credentials: Option<Credentials> = read_json(&dir.join("session.json"));
	let has_session = credentials.is_some();
	if !start_core(dir, device, credentials) {
		return -1;
	}
	has_session as i32
}

fn start_core(dir: PathBuf, device: DeviceInfo, credentials: Option<Credentials>) -> bool {
	let session = credentials.map(|credentials| Session {
		credentials,
		token: None,
	});
	let client = match GrindrClient::new(device, session) {
		Ok(client) => client,
		Err(_) => return false,
	};
	if let Some(key) = read_json::<DeviceSigningKey>(&dir.join("signing.json")) {
		let client = client.clone();
		RUNTIME.block_on(async move {
			let _ = client.restore_signing_key(key).await;
		});
	}
	let core: &'static Core = Box::leak(Box::new(Core { dir, client, listening: AtomicBool::new(false) }));
	*CORE.write().unwrap() = Some(core);
	spawn_watchers(core);
	true
}

/// What another iPhone needs to open the same account, as JSON. A secret.
#[no_mangle]
pub extern "C" fn fg_export_session() -> *mut c_char {
	let credentials = core().and_then(|core| {
		core.client
			.session_receiver()
			.borrow()
			.as_ref()
			.map(|session| session.credentials.clone())
	});
	match credentials {
		Some(credentials) => out(json!({ "ok": true, "session": credentials })),
		None => out(json!({ "ok": false, "error": "not signed in" })),
	}
}

/// Opens an account exported by another iPhone, and checks it with Grindr.
#[no_mangle]
pub extern "C" fn fg_import_session(session_json: *const c_char) -> *mut c_char {
	let (Some(old), Some(text)) = (core(), cstr(session_json)) else {
		return out(json!({ "ok": false, "error": "bad arguments" }));
	};
	let Ok(credentials) = serde_json::from_str::<Credentials>(&text) else {
		return out(json!({ "ok": false, "error": "unreadable session" }));
	};
	let device = {
		let client = old.client.clone();
		RUNTIME.block_on(async move { client.current_device().await })
	};
	old.client.set_active(false);
	let _ = std::fs::remove_file(old.dir.join("signing.json"));
	if !start_core(old.dir.clone(), device, Some(credentials)) {
		return out(json!({ "ok": false, "error": "could not start" }));
	}
	let Some(new) = core() else {
		return out(json!({ "ok": false, "error": "could not start" }));
	};
	let client = new.client.clone();
	let result = RUNTIME.block_on(async move { client.refresh_session().await });
	if result.is_err() {
		// Nothing half-open is kept.
		let client = new.client.clone();
		RUNTIME.block_on(async move { client.sign_out().await });
		let _ = std::fs::remove_file(new.dir.join("session.json"));
	}
	signed_in_result(result)
}

fn signed_in_result(
	result: Result<grindr::SignInResult, GrindrError>,
) -> *mut c_char {
	let Some(core) = core() else {
		return out(json!({ "ok": false, "error": "not initialised" }));
	};
	match result {
		Ok(signed) => {
			let client = core.client.clone();
			// Media uploads need a registered device key; failure is not fatal.
			let key = RUNTIME.block_on(async move { client.register_device_key().await });
			// The account's restriction, if any, so the app can explain it (age check to do in the
			// official app, a timed ban…) instead of a bare "restricted". Never a bypass.
			let restriction = match &signed.restriction {
				None => json!(null),
				Some(grindr::Restriction::AgeVerification { region, .. }) => json!({
					"kind": "age",
					"region": match region {
						grindr::VerificationRegion::Uk => "UK",
						grindr::VerificationRegion::Br => "BR",
						grindr::VerificationRegion::Au => "AU",
						grindr::VerificationRegion::Us => "US",
						_ => "",
					},
				}),
				Some(grindr::Restriction::TimedBan(d)) => json!({
					"kind": "ban",
					"until": d.expiry_time,
					"reason": d.reason.clone().unwrap_or_default(),
				}),
				Some(grindr::Restriction::TrustVendorRejected) => json!({ "kind": "fraud" }),
				Some(grindr::Restriction::Other(v)) => json!({ "kind": "other", "info": v }),
				// Restriction is #[non_exhaustive]: a future kind is shown as a generic restriction.
				Some(_) => json!({ "kind": "other" }),
			};
			out(json!({
				"ok": true,
				"profileId": signed.profile_id,
				"restricted": signed.restriction.is_some(),
				"restriction": restriction,
				"deviceKey": key.is_ok(),
			}))
		}
		Err(error) => out(error_json(&error)),
	}
}

#[no_mangle]
pub extern "C" fn fg_sign_in_email(
	email: *const c_char,
	password: *const c_char,
	geohash: *const c_char,
) -> *mut c_char {
	let (Some(core), Some(email), Some(password)) = (core(), cstr(email), cstr(password))
	else {
		return out(json!({ "ok": false, "error": "bad arguments" }));
	};
	let geohash = cstr(geohash);
	let client = core.client.clone();
	let result = RUNTIME.block_on(async move {
		client
			.sign_in_with_email_at_geohash(&email, &password, geohash.as_deref())
			.await
	});
	signed_in_result(result)
}

/// `provider`: "google" or "facebook" (access token), "apple" (authorization code).
#[no_mangle]
pub extern "C" fn fg_sign_in_third_party(
	provider: *const c_char,
	token: *const c_char,
	geohash: *const c_char,
) -> *mut c_char {
	let (Some(core), Some(provider), Some(token)) = (core(), cstr(provider), cstr(token))
	else {
		return out(json!({ "ok": false, "error": "bad arguments" }));
	};
	let geohash = cstr(geohash);
	let client = core.client.clone();
	let result = RUNTIME.block_on(async move {
		match provider.as_str() {
			"google" => {
				client
					.sign_in_with_google_at_geohash(&token, geohash.as_deref())
					.await
			}
			"facebook" => {
				client
					.sign_in_with_facebook_at_geohash(&token, geohash.as_deref())
					.await
			}
			_ => client.sign_in_with_apple(&token).await,
		}
	});
	signed_in_result(result)
}

#[no_mangle]
pub extern "C" fn fg_sign_out() {
	if let Some(core) = core() {
		let client = core.client.clone();
		RUNTIME.block_on(async move { client.sign_out().await });
		let _ = std::fs::remove_file(core.dir.join("session.json"));
		let _ = std::fs::remove_file(core.dir.join("signing.json"));
	}
}

/// Refreshes the session, tagging the request with the given `geohash`.
///
/// The crate's own automatic refreshes carry no geohash. Grindr re-reads the
/// account's tiered entitlements at each refresh, so the caller can shift
/// them by calling this ahead of the automatic refresh with a geohash that
/// maps the account to a different pricing region.
///
/// Pass an empty or null `geohash` to behave like a normal refresh.
///
/// Returns `{ok, profileId, restricted, deviceKey}` on success or
/// `{ok:false, error, ...}` on failure, same shape as sign-in.
#[no_mangle]
pub extern "C" fn fg_refresh_at_geohash(geohash: *const c_char) -> *mut c_char {
	let Some(core) = core() else {
		return out(json!({ "ok": false, "error": "not initialised" }));
	};
	let geohash = cstr(geohash).filter(|s| !s.is_empty());
	let client = core.client.clone();
	let result = RUNTIME.block_on(async move {
		client.refresh_session_at_geohash(geohash.as_deref()).await
	});
	signed_in_result(result)
}

/// Current account profile id, or an empty string.
#[no_mangle]
pub extern "C" fn fg_profile_id() -> *mut c_char {
	let id = core()
		.and_then(|core| {
			core.client
				.session_receiver()
				.borrow()
				.as_ref()
				.and_then(|session| session.credentials.profile_id.clone())
		})
		.unwrap_or_default();
	CString::new(id).unwrap_or_default().into_raw()
}

fn parse_method(method: &str) -> Method {
	match method {
		"POST" => Method::POST,
		"PUT" => Method::PUT,
		"PATCH" => Method::PATCH,
		"DELETE" => Method::DELETE,
		_ => Method::GET,
	}
}

/// The last time the session was renewed by `renew`, and whether it worked.
static RENEWED: Lazy<tokio::sync::Mutex<Option<(Instant, bool)>>> =
	Lazy::new(|| tokio::sync::Mutex::new(None));

/// Another go at renewing a session Grindr just refused (`401`). The crate
/// renews it by itself, but when that fails (the network is not back yet as the
/// phone wakes up) it holds back for a while, and every request sent meanwhile
/// is refused. Requests refused together share one attempt.
async fn renew(client: &GrindrClient) -> bool {
	let mut last = RENEWED.lock().await;
	if let Some((at, worked)) = *last {
		if at.elapsed() < Duration::from_secs(8) {
			return worked;
		}
	}
	tokio::time::sleep(Duration::from_millis(1200)).await;
	let worked = client.refresh_session().await.is_ok();
	*last = Some((Instant::now(), worked));
	worked
}

fn refused(result: &Result<grindr::RawResponse, GrindrError>) -> bool {
	matches!(result, Ok(response) if response.status == 401)
}

fn response_json(result: Result<grindr::RawResponse, GrindrError>) -> *mut c_char {
	match result {
		Ok(response) => {
			let body = String::from_utf8_lossy(&response.body).into_owned();
			out(json!({ "ok": true, "status": response.status, "body": body }))
		}
		Err(error) => out(error_json(&error)),
	}
}

/// REST call. `body_json` may be null. Returns {ok, status, body} where body
/// is the raw response text (usually JSON).
#[no_mangle]
pub extern "C" fn fg_request(
	method: *const c_char,
	path: *const c_char,
	body_json: *const c_char,
) -> *mut c_char {
	let (Some(core), Some(method), Some(path)) = (core(), cstr(method), cstr(path)) else {
		return out(json!({ "ok": false, "error": "bad arguments" }));
	};
	let body: Option<Value> = cstr(body_json).and_then(|s| serde_json::from_str(&s).ok());
	let client = core.client.clone();
	let result = RUNTIME.block_on(async move {
		let build = || {
			let request = client.request(parse_method(&method), &path);
			match body.as_ref() {
				Some(body) => request.json(body),
				None => request,
			}
		};
		let result = build().send().await;
		if refused(&result) && renew(&client).await {
			return build().send().await;
		}
		result
	});
	response_json(result)
}

/// Like `fg_request`, without the session: for calls made while signed out
/// (forgotten password).
#[no_mangle]
pub extern "C" fn fg_request_public(
	method: *const c_char,
	path: *const c_char,
	body_json: *const c_char,
) -> *mut c_char {
	let (Some(core), Some(method), Some(path)) = (core(), cstr(method), cstr(path)) else {
		return out(json!({ "ok": false, "error": "bad arguments" }));
	};
	let body: Option<Value> = cstr(body_json).and_then(|s| serde_json::from_str(&s).ok());
	let client = core.client.clone();
	let result = RUNTIME.block_on(async move {
		let mut request = client.request(parse_method(&method), &path).unauthenticated();
		if let Some(body) = body.as_ref() {
			request = request.json(body);
		}
		request.send().await
	});
	response_json(result)
}

/// Upload raw bytes. `sign` != 0 signs the body with the device key (chat and
/// profile media uploads require it).
#[no_mangle]
pub extern "C" fn fg_upload(
	method: *const c_char,
	path: *const c_char,
	content_type: *const c_char,
	data: *const u8,
	len: usize,
	sign: i32,
) -> *mut c_char {
	let (Some(core), Some(method), Some(path), Some(content_type)) =
		(core(), cstr(method), cstr(path), cstr(content_type))
	else {
		return out(json!({ "ok": false, "error": "bad arguments" }));
	};
	if data.is_null() {
		return out(json!({ "ok": false, "error": "no data" }));
	}
	let bytes = Bytes::copy_from_slice(unsafe { std::slice::from_raw_parts(data, len) });
	let client = core.client.clone();
	let result = RUNTIME.block_on(async move {
		let build = || {
			let request = client.request(parse_method(&method), &path);
			if sign != 0 {
				request.signed_bytes(&content_type, bytes.clone())
			} else {
				request.bytes(&content_type, bytes.clone())
			}
		};
		let result = build().send().await;
		if refused(&result) && renew(&client).await {
			return build().send().await;
		}
		result
	});
	response_json(result)
}

/// Downloads a Grindr CDN (or GIPHY) file with the official app's headers.
/// Returns a buffer to free with `fg_free_bytes`, or null. `video` != 0 uses
/// the media player header set (album videos).
#[no_mangle]
pub extern "C" fn fg_fetch_media(
	url: *const c_char,
	video: i32,
	out_len: *mut usize,
) -> *mut u8 {
	let (Some(core), Some(url)) = (core(), cstr(url)) else {
		return std::ptr::null_mut();
	};
	let client = core.client.clone();
	let result = RUNTIME.block_on(async move {
		client
			.fetch_media(MediaRequest {
				url: &url,
				range: None,
				max_bytes: 64 * 1024 * 1024,
				fetcher: if video != 0 {
					MediaFetcher::MediaPlayer
				} else {
					MediaFetcher::ImageLoader
				},
			})
			.await
	});
	match result {
		Ok(response) if (200..300).contains(&response.status) => {
			let mut bytes = response.body.to_vec().into_boxed_slice();
			unsafe { *out_len = bytes.len() };
			let ptr = bytes.as_mut_ptr();
			std::mem::forget(bytes);
			ptr
		}
		_ => std::ptr::null_mut(),
	}
}

#[no_mangle]
pub extern "C" fn fg_free_bytes(ptr: *mut u8, len: usize) {
	if !ptr.is_null() {
		unsafe {
			drop(Box::from_raw(std::slice::from_raw_parts_mut(ptr, len)));
		}
	}
}

#[no_mangle]
pub extern "C" fn fg_free(ptr: *mut c_char) {
	if !ptr.is_null() {
		unsafe { drop(CString::from_raw(ptr)) };
	}
}

/// Registers the websocket listener and opens the connection. Events arrive
/// on a core thread: the app must hop to the main queue itself. Connection
/// changes arrive as `fg.ws_state` with {"connected": bool}.
#[no_mangle]
pub extern "C" fn fg_ws_start(cb: FgEventCallback, ctx: *mut c_void) {
	let Some(core) = core() else { return };
	*LISTENER.lock().unwrap() = Some(Listener {
		cb,
		ctx: ctx as usize,
	});

	if core.listening.swap(true, Ordering::SeqCst) {
		return;
	}

	let client = core.client.clone();
	RUNTIME.spawn(async move {
		let mut events = client.ws_receiver();
		let mut state = client.connection_state();
		client.connect().await;
		loop {
			tokio::select! {
				event = events.recv() => match event {
					Ok(event) => emit(&event.event_type, &event.payload),
					Err(tokio::sync::broadcast::error::RecvError::Lagged(_)) => continue,
					Err(_) => break,
				},
				changed = state.changed() => {
					if changed.is_err() { break; }
					let connected = *state.borrow() == WsConnectionState::Connected;
					emit("fg.ws_state", &json!({ "connected": connected }));
				}
			}
		}
	});
}

/// Sends a websocket command; the reply comes back as an event carrying
/// the same `ref`. Returns 1 when queued.
#[no_mangle]
pub extern "C" fn fg_ws_send(
	command_type: *const c_char,
	ref_id: *const c_char,
	payload_json: *const c_char,
) -> i32 {
	let (Some(core), Some(command_type), Some(ref_id), Some(payload)) =
		(core(), cstr(command_type), cstr(ref_id), cstr(payload_json))
	else {
		return 0;
	};
	let Ok(payload) = serde_json::from_str::<Value>(&payload) else {
		return 0;
	};
	core.client
		.ws_sender()
		.try_send(WsCommand {
			r#type: command_type,
			ref_id,
			payload,
		})
		.is_ok() as i32
}

/// When the app went to the background (the clock of the wall: the other one
/// stops while an iPhone sleeps).
static PAUSED: Mutex<Option<SystemTime>> = Mutex::new(None);

/// Foreground (1) or background (0): pauses token refresh and the socket
/// while the app is suspended.
#[no_mangle]
pub extern "C" fn fg_set_active(active: i32) {
	let Some(core) = core() else { return };
	// Connections left open while the phone slept are often dead without either
	// end knowing: after a real pause, new ones.
	if active == 0 {
		*PAUSED.lock().unwrap() = Some(SystemTime::now());
	} else if let Some(since) = PAUSED.lock().unwrap().take() {
		if since.elapsed().map_or(true, |pause| pause > Duration::from_secs(60)) {
			let client = core.client.clone();
			let _ = RUNTIME.block_on(async move { client.reset_transport().await });
		}
	}
	core.client.set_active(active != 0);
}

/// Library and targeted Grindr app versions, for the About screen.
#[no_mangle]
pub extern "C" fn fg_version() -> *mut c_char {
	out(json!({
		"core": env!("CARGO_PKG_VERSION"),
		"grindrApp": grindr::APP_VERSION,
	}))
}
