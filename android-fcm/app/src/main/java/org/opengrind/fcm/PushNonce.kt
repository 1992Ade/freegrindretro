package org.opengrind.fcm

import android.content.Context
import java.security.SecureRandom

object PushNonce {
    private const val PREFERENCES = "org.opengrind.fcm"
    private const val KEY = "broadcast_nonce"
    private const val BYTES = 32

    @Synchronized
    fun of(context: Context): String {
        val preferences = context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        preferences.getString(KEY, null)?.let { return it }
        val minted = ByteArray(BYTES)
            .also(SecureRandom()::nextBytes)
            .joinToString("") { byte -> "%02x".format(byte) }
        preferences.edit().putString(KEY, minted).commit()
        return minted
    }
}
