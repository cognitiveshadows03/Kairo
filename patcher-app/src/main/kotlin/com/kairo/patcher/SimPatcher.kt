package com.kairo.patcher

/**
 * On-device port of `patcher/patch_sim.py`.
 *
 * Rewrites smali call sites to TelephonyManager / SubscriptionManager so a patched
 * target app believes a SIM is present: every
 *   invoke-virtual {...}, Landroid/telephony/<Cls>;-><method>()<ret>
 * immediately followed by a move-result(-object) is replaced with a constant
 * (const/4 for int/boolean results, const-string for String results), exactly
 * like the Python script. Keep PATCH_SPECS in sync with patch_sim.py.
 */

/** Fake SIM identity values (mirrors patcher/default_profile.json). */
data class SimProfile(
    val mccMnc: String = "310260",
    val operatorName: String = "Fake Carrier",
    val simCountryIso: String = "us",
    val subscriberId: String = "310260000000000",
    val simSerialNumber: String = "89012600000000000000",
    val line1Number: String = "+10000000000",
    val networkOperator: String = "310260",
    val networkOperatorName: String = "Fake Carrier",
    val networkCountryIso: String = "us"
)

enum class PatchKind { INT, STR }

/**
 * @param value for INT: the smali literal (e.g. "0x5"); for STR: the SimProfile
 *              field name to take the string value from.
 */
data class PatchSpec(
    val cls: String,
    val method: String,
    val ret: String,
    val kind: PatchKind,
    val value: String
) {
    val label: String get() = "$cls.$method"
}

object SimPatcher {

    // (class, method, return, kind, value) — keep in sync with patch_sim.py PATCH_SPECS.
    val specs: List<PatchSpec> = listOf(
        PatchSpec("TelephonyManager", "getSimState", "I", PatchKind.INT, "0x5"),
        PatchSpec("TelephonyManager", "hasIccCard", "Z", PatchKind.INT, "0x1"),
        PatchSpec("TelephonyManager", "getSimSerialNumber", "Ljava/lang/String;", PatchKind.STR, "simSerialNumber"),
        PatchSpec("TelephonyManager", "getSubscriberId", "Ljava/lang/String;", PatchKind.STR, "subscriberId"),
        PatchSpec("TelephonyManager", "getSimOperator", "Ljava/lang/String;", PatchKind.STR, "mccMnc"),
        PatchSpec("TelephonyManager", "getSimOperatorName", "Ljava/lang/String;", PatchKind.STR, "operatorName"),
        PatchSpec("TelephonyManager", "getSimCountryIso", "Ljava/lang/String;", PatchKind.STR, "simCountryIso"),
        PatchSpec("TelephonyManager", "getLine1Number", "Ljava/lang/String;", PatchKind.STR, "line1Number"),
        PatchSpec("TelephonyManager", "getNetworkOperator", "Ljava/lang/String;", PatchKind.STR, "networkOperator"),
        PatchSpec("TelephonyManager", "getNetworkOperatorName", "Ljava/lang/String;", PatchKind.STR, "networkOperatorName"),
        PatchSpec("TelephonyManager", "getNetworkCountryIso", "Ljava/lang/String;", PatchKind.STR, "networkCountryIso"),
        PatchSpec("SubscriptionManager", "getActiveSubscriptionInfoCount", "I", PatchKind.INT, "0x1")
    )

    fun escapeSmali(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun profileValue(profile: SimProfile, key: String): String = when (key) {
        "mccMnc" -> profile.mccMnc
        "operatorName" -> profile.operatorName
        "simCountryIso" -> profile.simCountryIso
        "subscriberId" -> profile.subscriberId
        "simSerialNumber" -> profile.simSerialNumber
        "line1Number" -> profile.line1Number
        "networkOperator" -> profile.networkOperator
        "networkOperatorName" -> profile.networkOperatorName
        "networkCountryIso" -> profile.networkCountryIso
        else -> ""
    }

    private fun regexFor(spec: PatchSpec): Regex {
        // All specs take no arguments: () with nothing inside, as in patch_sim.py.
        val sig = "Landroid/telephony/${spec.cls};->${spec.method}\\(\\)${spec.ret}"
        val move = if (spec.kind == PatchKind.INT)
            "move-result\\s+(?<reg>\\w+)"
        else
            "move-result-object\\s+(?<reg>\\w+)"
        val pattern =
            "^[ \\t]*invoke-virtual(?:/range)?[ \\t]+\\{[^}]*\\},[ \\t]*" + sig + "[ \\t]*\\n" +
                "(?:^[ \\t]*#[^\\n]*\\n)*" +              // optional comment lines in between
                "^[ \\t]*" + move + "[ \\t]*$\n?"
        return Regex(pattern, RegexOption.MULTILINE)
    }

    private val compiled: List<Pair<PatchSpec, Regex>> = specs.map { it to regexFor(it) }

    /**
     * Applies every spec to [text].
     * @return the patched text and per-spec patch counts keyed by PatchSpec.label.
     */
    fun applyToText(text: String, profile: SimProfile): Pair<String, Map<String, Int>> {
        var result = text
        val totals = mutableMapOf<String, Int>()
        for ((spec, regex) in compiled) {
            var count = 0
            result = regex.replace(result) { m ->
                count++
                val reg = m.groups["reg"]!!.value
                when (spec.kind) {
                    PatchKind.INT -> "    const/4 $reg, ${spec.value}\n"
                    PatchKind.STR -> "    const-string $reg, \"${escapeSmali(profileValue(profile, spec.value))}\"\n"
                }
            }
            if (count > 0) totals[spec.label] = (totals[spec.label] ?: 0) + count
        }
        return result to totals
    }
}
