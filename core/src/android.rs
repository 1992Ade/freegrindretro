//! JNI entry points for the Android app (`app.freegrindretro.Core`).
//!
//! Each function converts the Java values, calls the C interface used by the
//! iPhone app, and gives the answer back as a Java string or byte array.
//! Kotlin calls them from background threads, never from the main thread.

use std::ffi::{c_char, c_void, CStr, CString};
use std::sync::Mutex;

use jni::objects::{GlobalRef, JByteArray, JClass, JObject, JString, JValue};
use jni::sys::{jboolean, jbyteArray, jint, jstring, JNI_TRUE};
use jni::{JNIEnv, JavaVM};
use once_cell::sync::OnceCell;

static VM: OnceCell<JavaVM> = OnceCell::new();
static LISTENER: Mutex<Option<GlobalRef>> = Mutex::new(None);

fn text(env: &mut JNIEnv, value: &JString) -> Option<CString> {
	if value.is_null() {
		return None;
	}
	let s: String = env.get_string(value).ok()?.into();
	CString::new(s).ok()
}

fn ptr(value: &Option<CString>) -> *const c_char {
	value.as_ref().map(|c| c.as_ptr()).unwrap_or(std::ptr::null())
}

/// Copies a string returned by the C interface into Java, then frees it.
fn give(env: &mut JNIEnv, returned: *mut c_char) -> jstring {
	let s = if returned.is_null() {
		String::new()
	} else {
		unsafe { CStr::from_ptr(returned) }.to_string_lossy().into_owned()
	};
	crate::fg_free(returned);
	env.new_string(s).map(|j| j.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_init(mut env: JNIEnv, _: JClass, dir: JString) -> jint {
	let dir = text(&mut env, &dir);
	crate::fg_init(ptr(&dir))
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_exportSession(mut env: JNIEnv, _: JClass) -> jstring {
	let r = crate::fg_export_session();
	give(&mut env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_importSession(mut env: JNIEnv, _: JClass, session: JString) -> jstring {
	let session = text(&mut env, &session);
	let r = crate::fg_import_session(ptr(&session));
	give(&mut env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_signInEmail(
	mut env: JNIEnv, _: JClass, email: JString, password: JString, geohash: JString,
) -> jstring {
	let (email, password, geohash) = (text(&mut env, &email), text(&mut env, &password), text(&mut env, &geohash));
	let r = crate::fg_sign_in_email(ptr(&email), ptr(&password), ptr(&geohash));
	give(&mut env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_signInThirdParty(
	mut env: JNIEnv, _: JClass, provider: JString, token: JString, geohash: JString,
) -> jstring {
	let (provider, token, geohash) = (text(&mut env, &provider), text(&mut env, &token), text(&mut env, &geohash));
	let r = crate::fg_sign_in_third_party(ptr(&provider), ptr(&token), ptr(&geohash));
	give(&mut env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_signOut(_: JNIEnv, _: JClass) {
	crate::fg_sign_out();
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_refreshAtGeohash(
	mut env: JNIEnv, _: JClass, geohash: JString,
) -> jstring {
	let geohash = text(&mut env, &geohash);
	let r = crate::fg_refresh_at_geohash(ptr(&geohash));
	give(&mut env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_profileId(mut env: JNIEnv, _: JClass) -> jstring {
	let r = crate::fg_profile_id();
	give(&mut env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_request(
	mut env: JNIEnv, _: JClass, method: JString, path: JString, body: JString,
) -> jstring {
	let (method, path, body) = (text(&mut env, &method), text(&mut env, &path), text(&mut env, &body));
	let r = crate::fg_request(ptr(&method), ptr(&path), ptr(&body));
	give(&mut env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_requestPublic(
	mut env: JNIEnv, _: JClass, method: JString, path: JString, body: JString,
) -> jstring {
	let (method, path, body) = (text(&mut env, &method), text(&mut env, &path), text(&mut env, &body));
	let r = crate::fg_request_public(ptr(&method), ptr(&path), ptr(&body));
	give(&mut env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_upload(
	mut env: JNIEnv, _: JClass, method: JString, path: JString, content_type: JString, data: JByteArray, sign: jboolean,
) -> jstring {
	let (method, path, content_type) = (text(&mut env, &method), text(&mut env, &path), text(&mut env, &content_type));
	let bytes = env.convert_byte_array(&data).unwrap_or_default();
	let r = crate::fg_upload(ptr(&method), ptr(&path), ptr(&content_type), bytes.as_ptr(), bytes.len(), (sign == JNI_TRUE) as i32);
	give(&mut env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_fetchMedia(
	mut env: JNIEnv, _: JClass, url: JString, video: jboolean,
) -> jbyteArray {
	let url = text(&mut env, &url);
	let mut len: usize = 0;
	let data = crate::fg_fetch_media(ptr(&url), (video == JNI_TRUE) as i32, &mut len);
	if data.is_null() {
		return std::ptr::null_mut();
	}
	let slice = unsafe { std::slice::from_raw_parts(data, len) };
	let array = env.byte_array_from_slice(slice).map(|a| a.into_raw()).unwrap_or(std::ptr::null_mut());
	crate::fg_free_bytes(data, len);
	array
}

/// Websocket events, called on a core thread: forwarded to listener.onEvent(type, json).
extern "C" fn on_event(event_type: *const c_char, json: *const c_char, _ctx: *mut c_void) {
	let Some(vm) = VM.get() else { return };
	let Ok(mut env) = vm.attach_current_thread_as_daemon() else { return };
	let guard = LISTENER.lock().unwrap();
	let Some(listener) = guard.as_ref() else { return };
	let t = unsafe { CStr::from_ptr(event_type) }.to_string_lossy().into_owned();
	let j = unsafe { CStr::from_ptr(json) }.to_string_lossy().into_owned();
	let (Ok(jt), Ok(jj)) = (env.new_string(t), env.new_string(j)) else { return };
	let _ = env.call_method(
		listener.as_obj(),
		"onEvent",
		"(Ljava/lang/String;Ljava/lang/String;)V",
		&[JValue::Object(&jt), JValue::Object(&jj)],
	);
	if env.exception_check().unwrap_or(false) {
		let _ = env.exception_clear();
	}
	let _ = env.delete_local_ref(jt);
	let _ = env.delete_local_ref(jj);
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_wsStart(env: JNIEnv, _: JClass, listener: JObject) {
	if let Ok(vm) = env.get_java_vm() {
		let _ = VM.set(vm);
	}
	if let Ok(global) = env.new_global_ref(&listener) {
		*LISTENER.lock().unwrap() = Some(global);
	}
	crate::fg_ws_start(on_event, std::ptr::null_mut());
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_wsSend(
	mut env: JNIEnv, _: JClass, command_type: JString, ref_id: JString, payload: JString,
) -> jboolean {
	let (command_type, ref_id, payload) = (text(&mut env, &command_type), text(&mut env, &ref_id), text(&mut env, &payload));
	(crate::fg_ws_send(ptr(&command_type), ptr(&ref_id), ptr(&payload)) == 1) as jboolean
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_setActive(_: JNIEnv, _: JClass, active: jboolean) {
	crate::fg_set_active((active == JNI_TRUE) as i32);
}

#[no_mangle]
pub extern "system" fn Java_app_freegrindretro_Core_version(mut env: JNIEnv, _: JClass) -> jstring {
	let r = crate::fg_version();
	give(&mut env, r)
}
