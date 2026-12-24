package org.opengrind.fcm

import android.content.Intent
import android.os.Bundle
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class FcmMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data.isEmpty()) return
        broadcast(FcmContract.ACTION_MESSAGE) {
            putExtra(FcmContract.EXTRA_DATA, message.data.toBundle())
            putExtra(FcmContract.EXTRA_SENT_TIME, message.sentTime)
            message.messageId?.let { putExtra(FcmContract.EXTRA_MESSAGE_ID, it) }
        }
    }

    override fun onNewToken(token: String) =
        broadcast(FcmContract.ACTION_NEW_TOKEN) {
            putExtra(FcmContract.EXTRA_TOKEN, token)
        }

    private fun broadcast(action: String, fill: Intent.() -> Unit) =
        sendBroadcast(
            Intent(action)
                .setPackage(FcmContract.TRUSTED_CALLER_PACKAGE)
                .putExtra(FcmContract.EXTRA_NONCE, PushNonce.of(this))
                .apply(fill),
        )

    private fun Map<String, String>.toBundle() =
        Bundle(size).also { bundle -> forEach { (key, value) -> bundle.putString(key, value) } }
}
