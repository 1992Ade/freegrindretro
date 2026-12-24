package org.opengrind.fcm

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Parcel

class SpoofedPackageManager(
    base: PackageManager,
    private val basePackageName: String,
    private val grindrCertHex: String,
) : AbstractSpoofedPackageManager(base) {

    @Suppress("DEPRECATION")
    override fun getPackageInfo(p0: String, p1: Int): PackageInfo {
        if (p0 != GRINDR_PACKAGE) return base.getPackageInfo(p0, p1)
        return copyOf(base.getPackageInfo(basePackageName, p1)).apply {
            packageName = GRINDR_PACKAGE
            signatures = arrayOf(Signature(decodeHex(grindrCertHex)))
        }
    }

    override fun getApplicationInfo(p0: String, p1: Int): ApplicationInfo =
        base.getApplicationInfo(p0, p1)

    // Android 11+ returns the instance held in its process-wide PackageInfo cache, so editing it in
    // place would show Grindr's name and certificate to every other reader of this package's info.
    private fun copyOf(info: PackageInfo): PackageInfo {
        val parcel = Parcel.obtain()
        try {
            info.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            return PackageInfo.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }

    private fun decodeHex(hex: String): ByteArray {
        val cleaned = hex.filterNot(Char::isWhitespace)
        require(cleaned.length % 2 == 0) { "grindr_cert hex must have an even length" }
        return cleaned.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    companion object {
        const val GRINDR_PACKAGE = "com.grindrapp.android"
    }
}
