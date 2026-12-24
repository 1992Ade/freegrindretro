package org.opengrind.fcm

object FcmContract {
    // The main Free Grind Retro app. The service only talks to it, and only when it
    // is signed with the same key as the service (checked at runtime), so no third
    // party can bind the service or receive its broadcasts.
    const val TRUSTED_CALLER_PACKAGE = "app.freegrindretro"

    const val ACTION_BIND = "org.opengrind.fcm.action.BIND"
    const val ACTION_MESSAGE = "org.opengrind.fcm.action.MESSAGE"
    const val ACTION_NEW_TOKEN = "org.opengrind.fcm.action.NEW_TOKEN"

    const val EXTRA_DATA = "org.opengrind.fcm.extra.DATA"
    const val EXTRA_MESSAGE_ID = "org.opengrind.fcm.extra.MESSAGE_ID"
    const val EXTRA_NONCE = "org.opengrind.fcm.extra.NONCE"
    const val EXTRA_SENT_TIME = "org.opengrind.fcm.extra.SENT_TIME"
    const val EXTRA_TOKEN = "org.opengrind.fcm.extra.TOKEN"
    const val EXTRA_ERROR = "org.opengrind.fcm.extra.ERROR"
    const val EXTRA_ERROR_DETAIL = "org.opengrind.fcm.extra.ERROR_DETAIL"

    const val MSG_GET_TOKEN = 1
    const val MSG_DELETE_TOKEN = 2
    const val MSG_TOKEN = 101
    const val MSG_DELETED = 102
    const val MSG_ERROR = 103
}

enum class FcmError(val marker: String) {
    UNTRUSTED_CALLER("untrusted-caller"),
    FIREBASE_UNAVAILABLE("firebase-unavailable"),
    TOKEN_FAILED("token-failed"),
    DELETE_FAILED("delete-failed"),
}
