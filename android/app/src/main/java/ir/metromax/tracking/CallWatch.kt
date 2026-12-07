package ir.metromax.tracking

import android.annotation.SuppressLint
import android.content.Context
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import ir.metromax.util.Permissions

/**
 * Whether the phone is in a call, from the phone state alone (owner, Dec 2026: the access to the phone the app already
 * has, READ_PHONE_STATE; never the sound settings). Null when that access is missing or the system refuses.
 */
class CallWatch(private val context: Context) {
    private val telephony = ContextCompat.getSystemService(context, TelephonyManager::class.java)

    @SuppressLint("MissingPermission") // checked just before
    fun inCall(): Boolean? {
        if (!Permissions.hasPhoneState(context)) return null
        return try {
            // OFFHOOK: dialling, talking or on hold, on either SIM (ringing alone is not a call yet).
            @Suppress("DEPRECATION")
            telephony?.callState?.let { it == TelephonyManager.CALL_STATE_OFFHOOK }
        } catch (_: SecurityException) {
            null
        }
    }
}
