package com.example.fakesim.model

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * A fake SIM identity. Values mirror what TelephonyManager reports for a real card.
 * simState defaults to 5 == TelephonyManager.SIM_STATE_READY.
 */
data class FakeSimProfile(
    val mccMnc: String = "310260",
    val operatorName: String = "Fake Carrier",
    val simCountryIso: String = "us",
    val subscriberId: String = "310260000000000",
    val simSerialNumber: String = "89012600000000000000",
    val line1Number: String = "+10000000000",
    val networkOperator: String = "310260",
    val networkOperatorName: String = "Fake Carrier",
    val networkCountryIso: String = "us",
    val simState: Int = 5
) {
    fun toJson(): String = JSONObject().apply {
        put("mccMnc", mccMnc)
        put("operatorName", operatorName)
        put("simCountryIso", simCountryIso)
        put("subscriberId", subscriberId)
        put("simSerialNumber", simSerialNumber)
        put("line1Number", line1Number)
        put("networkOperator", networkOperator)
        put("networkOperatorName", networkOperatorName)
        put("networkCountryIso", networkCountryIso)
        put("simState", simState)
    }.toString(2)

    companion object {
        fun fromJson(json: String): FakeSimProfile {
            val o = JSONObject(json)
            return FakeSimProfile(
                mccMnc = o.optString("mccMnc", "310260"),
                operatorName = o.optString("operatorName", "Fake Carrier"),
                simCountryIso = o.optString("simCountryIso", "us"),
                subscriberId = o.optString("subscriberId", "310260000000000"),
                simSerialNumber = o.optString("simSerialNumber", "89012600000000000000"),
                line1Number = o.optString("line1Number", "+10000000000"),
                networkOperator = o.optString("networkOperator", "310260"),
                networkOperatorName = o.optString("networkOperatorName", "Fake Carrier"),
                networkCountryIso = o.optString("networkCountryIso", "us"),
                simState = o.optInt("simState", 5)
            )
        }
    }
}

object ProfileStore {
    private const val PREFS = "fakesim"
    private const val KEY_PROFILE = "profile"
    private const val KEY_ENABLED = "enabled"

    fun load(context: Context): FakeSimProfile {
        val p = prefs(context)
        val json = p.getString(KEY_PROFILE, null)
        return if (json != null) runCatching { FakeSimProfile.fromJson(json) }
            .getOrDefault(FakeSimProfile()) else FakeSimProfile()
    }

    fun save(context: Context, profile: FakeSimProfile) {
        prefs(context).edit().putString(KEY_PROFILE, profile.toJson()).apply()
    }

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
