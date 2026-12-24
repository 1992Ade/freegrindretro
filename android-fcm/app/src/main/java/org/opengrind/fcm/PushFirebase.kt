package org.opengrind.fcm

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging

object PushFirebase {
    private const val TAG = "OpenGrindFcm"

    @Volatile
    private var initialized = false

    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return
        runCatching {
            val spoofed = SpoofedContext(context.applicationContext)
            val options = FirebaseOptions.Builder()
                .setApplicationId(context.getString(R.string.fcm_google_app_id))
                .setProjectId(context.getString(R.string.fcm_project_id))
                .setApiKey(context.getString(R.string.fcm_google_api_key))
                .setGcmSenderId(context.getString(R.string.fcm_gcm_defaultSenderId))
                .build()
            if (FirebaseApp.getApps(spoofed).isEmpty()) {
                FirebaseApp.initializeApp(spoofed, options)
            }
            initialized = true
        }.onFailure { Log.e(TAG, "Firebase init failed", it) }
    }

    fun token(onToken: (String) -> Unit, onError: (FcmError, Throwable?) -> Unit) {
        val messaging = messagingOrNull(onError) ?: return
        messaging.token
            .addOnSuccessListener { onToken(it) }
            .addOnFailureListener { onError(FcmError.TOKEN_FAILED, it) }
    }

    fun deleteToken(onDeleted: () -> Unit, onError: (FcmError, Throwable?) -> Unit) {
        val messaging = messagingOrNull(onError) ?: return
        messaging.deleteToken()
            .addOnSuccessListener { onDeleted() }
            .addOnFailureListener { onError(FcmError.DELETE_FAILED, it) }
    }

    private fun messagingOrNull(onError: (FcmError, Throwable?) -> Unit): FirebaseMessaging? {
        if (!initialized) {
            onError(FcmError.FIREBASE_UNAVAILABLE, null)
            return null
        }
        return runCatching { FirebaseMessaging.getInstance() }
            .onFailure { onError(FcmError.FIREBASE_UNAVAILABLE, it) }
            .getOrNull()
    }
}
