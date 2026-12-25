package com.example.fakesim.telephony

import android.content.Context
import android.telephony.TelephonyManager
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.Method

/**
 * Reads the *real* telephony state, including hidden methods reachable through the
 * hidden ITelephony binder. Useful to see exactly what a target app currently sees.
 *
 * Hidden-API access is exempted via LSPosed's HiddenApiBypass so getITelephony()
 * works on Android 9+. On Android 13+ the framework may still block some calls;
 * the public getters are always available.
 */
object HiddenTelephony {

    @Volatile
    private var exempted = false

    private fun ensureExempt() {
        if (!exempted) {
            try {
                HiddenApiBypass.addHiddenApiExemptions("L")
            } catch (_: Throwable) {
                // ignore — some ROMs already allow it
            }
            exempted = true
        }
    }

    fun readReal(context: Context): Map<String, String> {
        ensureExempt()
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val out = LinkedHashMap<String, String>()

        fun put(key: String, block: () -> Any?) {
            out[key] = try {
                block()?.toString() ?: "<null>"
            } catch (e: Throwable) {
                "ERR: ${e.message}"
            }
        }

        put("getSimState") { tm.simState }
        put("hasIccCard") { tm.hasIccCard() }
        put("getSimOperator") { tm.simOperator }
        put("getSimOperatorName") { tm.simOperatorName }
        put("getSimCountryIso") { tm.simCountryIso }
        put("getNetworkOperator") { tm.networkOperator }
        put("getNetworkOperatorName") { tm.networkOperatorName }
        put("getNetworkCountryIso") { tm.networkCountryIso }
        put("getLine1Number") { tm.line1Number }

        try {
            val it = getITelephony(tm)
            if (it != null) {
                invokeString(it, "getSubscriberId")?.let { v -> out["getSubscriberId(hidden)"] = v }
                invokeString(it, "getSimSerialNumber")?.let { v -> out["getSimSerialNumber(hidden)"] = v }
                invokeString(it, "getDeviceId")?.let { v -> out["getDeviceId(hidden)"] = v }
            } else {
                out["ITelephony"] = "<unavailable>"
            }
        } catch (e: Throwable) {
            out["ITelephony"] = "ERR: ${e.message}"
        }

        return out
    }

    private fun getITelephony(tm: TelephonyManager): Any? {
        return try {
            val m: Method = TelephonyManager::class.java.getDeclaredMethod("getITelephony")
            m.isAccessible = true
            m.invoke(tm)
        } catch (_: Throwable) {
            null
        }
    }

    private fun invokeString(obj: Any, name: String): String? {
        return try {
            val m = obj.javaClass.getMethod(name)
            m.isAccessible = true
            m.invoke(obj) as? String
        } catch (_: Throwable) {
            null
        }
    }
}
