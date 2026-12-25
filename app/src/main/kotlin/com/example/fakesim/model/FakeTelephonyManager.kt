package com.example.fakesim.model

import android.content.Context
import android.telephony.TelephonyManager

/**
 * Proof-of-concept override. Subclassing TelephonyManager lets OUR app see a fake
 * SIM when it calls these getters.
 *
 * IMPORTANT: This only affects code that uses THIS object. It cannot change what
 * other apps see — Android serves those from the system telephony service. To fool
 * an unmodified third-party app, patch its APK with patcher/patch_sim.py.
 */
class FakeTelephonyManager(
    context: Context,
    private val profile: FakeSimProfile,
    private val enabled: Boolean = true
) : TelephonyManager(context) {

    override fun getSimState(): Int =
        if (enabled) profile.simState else super.getSimState()

    override fun hasIccCard(): Boolean =
        if (enabled) true else super.hasIccCard()

    override fun getSimOperator(): String =
        if (enabled) profile.mccMnc else super.getSimOperator()

    override fun getSimOperatorName(): String =
        if (enabled) profile.operatorName else super.getSimOperatorName()

    override fun getSimCountryIso(): String =
        if (enabled) profile.simCountryIso else super.getSimCountryIso()

    override fun getSubscriberId(): String? =
        if (enabled) profile.subscriberId else super.getSubscriberId()

    override fun getSimSerialNumber(): String? =
        if (enabled) profile.simSerialNumber else super.getSimSerialNumber()

    override fun getLine1Number(): String? =
        if (enabled) profile.line1Number else super.getLine1Number()

    override fun getNetworkOperator(): String =
        if (enabled) profile.networkOperator else super.getNetworkOperator()

    override fun getNetworkOperatorName(): String =
        if (enabled) profile.networkOperatorName else super.getNetworkOperatorName()

    override fun getNetworkCountryIso(): String =
        if (enabled) profile.networkCountryIso else super.getNetworkCountryIso()
}
