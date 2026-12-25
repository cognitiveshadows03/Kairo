package com.example.fakesim.shizuku

import rikka.shizuku.Shizuku
import rikka.shizuku.Shizuku.OnBinderDeadListener
import rikka.shizuku.Shizuku.OnBinderReceivedListener

/**
 * Thin wrapper around the Shizuku client API.
 *
 * Shizuku runs as shell (uid 2000). It does NOT let this app rewrite the telephony
 * results of *other* apps, but it does grant shell-level access so we can call
 * hidden / system APIs (e.g. the hidden TelephonyManager.getITelephony()).
 */
enum class ShizukuState {
    NOT_RUNNING,     // Shizuku app not installed or not started
    RUNNING_NO_PERM, // running, but this app has not been granted permission
    RUNNING_PERM     // running and permission granted
}

class ShizukuGate {

    var state: ShizukuState = ShizukuState.NOT_RUNNING
        private set

    private val binderReceived = OnBinderReceivedListener { updateState() }
    private val binderDead = OnBinderDeadListener { state = ShizukuState.NOT_RUNNING }

    fun init() {
        try {
            Shizuku.addBinderReceivedListener(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
        } catch (_: Throwable) {
            // Shizuku not present on device; state stays NOT_RUNNING.
        }
        updateState()
    }

    fun updateState() {
        if (!safePing()) {
            state = ShizukuState.NOT_RUNNING
            return
        }
        state = if (Shizuku.checkSelfPermission() == 0)
            ShizukuState.RUNNING_PERM
        else
            ShizukuState.RUNNING_NO_PERM
    }

    fun isReady(): Boolean = state == ShizukuState.RUNNING_PERM

    private var pendingCallback: ((Boolean) -> Unit)? = null

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == PERM_CODE) {
            updateState()
            pendingCallback?.invoke(grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED)
            pendingCallback = null
        }
    }

    /** Requests permission; the callback fires once with the grant result. */
    fun requestPermission(onResult: (granted: Boolean) -> Unit) {
        if (!safePing()) {
            onResult(false)
            return
        }
        pendingCallback = onResult
        try {
            Shizuku.addRequestPermissionResultListener(permissionListener)
            Shizuku.requestPermission(PERM_CODE)
        } catch (_: Throwable) {
            pendingCallback = null
            onResult(false)
        }
    }

    fun destroy() {
        try { Shizuku.removeBinderReceivedListener(binderReceived) } catch (_: Throwable) {}
        try { Shizuku.removeBinderDeadListener(binderDead) } catch (_: Throwable) {}
        try { Shizuku.removeRequestPermissionResultListener(permissionListener) } catch (_: Throwable) {}
    }

    private fun safePing(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    companion object {
        private const val PERM_CODE = 1001
    }
}
