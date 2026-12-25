package com.example.fakesim.model

import android.telephony.TelephonyManager

/**
 * Proof-of-concept override. Wraps a real TelephonyManager and returns fake values
 * when enabled. (TelephonyManager cannot be subclassed from the public SDK, so this
 * is a delegating wrapper instead.)
 *
 * IMPORTANT: This only affects code that uses THIS object. It cannot change what
 * other apps see; for that, patch the target APK with patcher/patch_sim.py.
 */
class FakeTelephonyManager(
    private val real: TelephonyManager,
    private val profile: FakeSimProfile,
    private val enabled: Boolean = true
) {
    val simState: Int
        get() = if (enabled) profile.simState else real.simState

    fun hasIccCard(): Boolean =
        if (enabled) true else real.hasIccCard()

    val simOperator: String?
        get() = if (enabled) profile.mccMnc else real.simOperator

    val simOperatorName: String?
        get() = if (enabled) profile.operatorName else real.simOperatorName

    val simCountryIso: String?
        get() = if (enabled) profile.simCountryIso else real.simCountryIso

    val subscriberId: String?
        get() = if (enabled) profile.subscriberId else real.subscriberId

    val simSerialNumber: String?
        get() = if (enabled) profile.simSerialNumber else real.simSerialNumber

    val line1Number: String?
        get() = if (enabled) profile.line1Number else real.line1Number

    val networkOperator: String?
        get() = if (enabled) profile.networkOperator else real.networkOperator

    val networkOperatorName: String?
        get() = if (enabled) profile.networkOperatorName else real.networkOperatorName

    val networkCountryIso: String?
        get() = if (enabled) profile.networkCountryIso else real.networkCountryIso
}
