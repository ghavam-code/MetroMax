package ir.metromax.radio

import android.os.Build
import android.os.SystemClock
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthNr
import androidx.annotation.RequiresApi
import ir.metromax.model.CellObservation
import ir.metromax.model.Rat

/**
 * Converts Android's per-RAT CellInfo classes into one [CellObservation] shape.
 *
 * Android 9 reports no 5G cells (they exist from 10). A missing value stays null; nothing is guessed.
 */
object CellInfoMapper {

    fun map(
        info: CellInfo,
        slot: Int,
        fallbackMcc: String?,
        fallbackMnc: String?
    ): CellObservation? {
        val raw = raw(info) ?: return null
        // Neighbour cells usually omit the operator; they belong to the SIM that heard them.
        val mcc = raw.mcc ?: fallbackMcc ?: return null
        val mnc = raw.mnc ?: fallbackMnc ?: return null
        if (raw.cid == null && (raw.pci == null || raw.arfcn == null)) return null
        return CellObservation(
            slot = slot, mcc = mcc, mnc = mnc, rat = raw.rat, registered = info.isRegistered,
            areaCode = raw.area, cid = raw.cid, pci = raw.pci, arfcn = raw.arfcn,
            // Some modems put ASU or garbage here (e.g. +13 for WCDMA neighbours).
            rsrp = raw.rsrp?.takeIf { it in SIGNAL_DBM_RANGE }, rsrq = raw.rsrq,
            ageMs = ageMs(info),
            rssi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoLte)
                info.cellSignalStrength.rssi.valid()?.takeIf { it in SIGNAL_DBM_RANGE } else null,
        )
    }

    /** How old the modem's reading is (both times are since boot); null when the modem gives no time. */
    private fun ageMs(info: CellInfo): Long? {
        val at = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) info.timestampMillis
        else @Suppress("DEPRECATION") (info.timeStamp / 1_000_000L)
        if (at <= 0L) return null
        return (SystemClock.elapsedRealtime() - at).takeIf { it >= 0 }
    }

    /** The operator (MCC, MNC) a cell reports, or nulls. */
    fun operatorOf(info: CellInfo): Pair<String?, String?> =
        raw(info)?.let { it.mcc to it.mnc } ?: (null to null)

    private fun raw(info: CellInfo): Raw? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr) return Nr.raw(info)
        return when (info) {
            is CellInfoLte -> {
                val id = info.cellIdentity
                val sig = info.cellSignalStrength
                Raw(
                    Rat.LTE,
                    id.mccString,
                    id.mncString,
                    id.tac.valid(),
                    id.ci.valid()?.toLong(),
                    id.pci.valid(),
                    id.earfcn.valid(),
                    sig.rsrp.valid(),
                    sig.rsrq.valid(),
                )
            }

            is CellInfoWcdma -> {
                val id = info.cellIdentity
                Raw(
                    Rat.WCDMA,
                    id.mccString,
                    id.mncString,
                    id.lac.valid(),
                    id.cid.valid()?.toLong(),
                    id.psc.valid(),
                    id.uarfcn.valid(),
                    info.cellSignalStrength.dbm.valid(),
                    null,
                )
            }

            is CellInfoGsm -> {
                val id = info.cellIdentity
                Raw(
                    Rat.GSM, id.mccString, id.mncString, id.lac.valid(), id.cid.valid()?.toLong(),
                    id.bsic.valid(), id.arfcn.valid(),
                    info.cellSignalStrength.dbm.valid(), null,
                )
            }

            else -> null
        }
    }

    /** 5G cells exist from Android 10 only; kept apart so older phones never load these classes. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private object Nr {
        fun raw(info: CellInfoNr): Raw {
            val id = info.cellIdentity as CellIdentityNr
            val sig = info.cellSignalStrength as CellSignalStrengthNr
            return Raw(
                Rat.NR, id.mccString, id.mncString, id.tac.valid(),
                id.nci.takeIf { it != CellInfo.UNAVAILABLE_LONG && it > 0 },
                id.pci.valid(), id.nrarfcn.valid(), sig.ssRsrp.valid(), sig.ssRsrq.valid(),
            )
        }
    }

    private data class Raw(
        val rat: Rat, val mcc: String?, val mnc: String?, val area: Int?, val cid: Long?,
        val pci: Int?, val arfcn: Int?, val rsrp: Int?, val rsrq: Int?,
    )

    private fun Int.valid(): Int? = takeIf { it != Int.MAX_VALUE && it != Int.MIN_VALUE }

    /** An operator number as its code with leading zeros ("11", "035"), or null when unknown. */
    internal fun Int.code(digits: Int): String? =
        valid()?.takeIf { it >= 0 }?.toString()?.padStart(digits, '0')

    private val SIGNAL_DBM_RANGE = -156..-31
}
