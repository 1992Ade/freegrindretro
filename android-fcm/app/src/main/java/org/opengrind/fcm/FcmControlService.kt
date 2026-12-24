package org.opengrind.fcm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException

class FcmControlService : Service() {
    private val messenger by lazy { Messenger(IncomingHandler(applicationContext)) }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    private class IncomingHandler(private val context: Context) : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            val reply = msg.replyTo
            if (!callerIsTrusted(msg)) {
                reply.trySend(FcmContract.MSG_ERROR, errorBundle(FcmError.UNTRUSTED_CALLER, null))
                return
            }
            when (msg.what) {
                FcmContract.MSG_GET_TOKEN -> PushFirebase.token(
                    onToken = { token ->
                        reply.trySend(
                            FcmContract.MSG_TOKEN,
                            trustedBundle().apply { putString(FcmContract.EXTRA_TOKEN, token) },
                        )
                    },
                    onError = { error, cause -> reply.trySend(FcmContract.MSG_ERROR, errorBundle(error, cause)) },
                )
                FcmContract.MSG_DELETE_TOKEN -> PushFirebase.deleteToken(
                    onDeleted = { reply.trySend(FcmContract.MSG_DELETED, trustedBundle()) },
                    onError = { error, cause -> reply.trySend(FcmContract.MSG_ERROR, errorBundle(error, cause)) },
                )
                else -> super.handleMessage(msg)
            }
        }

        // Trust the Free Grind Retro app only, and only when it is signed with the
        // same certificate as this service (both are signed with the app's key).
        private fun callerIsTrusted(msg: Message): Boolean = with(context.packageManager) {
            val caller = getPackagesForUid(msg.sendingUid)?.contains(FcmContract.TRUSTED_CALLER_PACKAGE) == true
            caller && checkSignatures(FcmContract.TRUSTED_CALLER_PACKAGE, context.packageName) == android.content.pm.PackageManager.SIGNATURE_MATCH
        }

        private fun trustedBundle() =
            Bundle().apply { putString(FcmContract.EXTRA_NONCE, PushNonce.of(context)) }

        private fun errorBundle(error: FcmError, cause: Throwable?) =
            Bundle().apply {
                putString(FcmContract.EXTRA_ERROR, error.marker)
                cause?.let { putString(FcmContract.EXTRA_ERROR_DETAIL, it.javaClass.simpleName) }
            }

        private fun Messenger?.trySend(what: Int, data: Bundle?) {
            this ?: return
            try {
                send(Message.obtain(null, what).apply { this.data = data })
            } catch (_: RemoteException) {
            }
        }
    }
}
