package com.kairo.app.shizuku

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import rikka.shizuku.Shizuku.OnBinderDeadListener
import rikka.shizuku.Shizuku.OnBinderReceivedListener

/**
 * Thin wrapper around the Shizuku client API.
 *
 * Shizuku runs as shell (uid 2000). It does NOT let this app rewrite the telephony
 * results of *other* apps, but it does grant shell-level access so we can call
 * hidden / system APIs (e.g. the hidden TelephonyManager.getITelephony()).
 *
 * Integration notes (all required for the binder/permission flow to work):
 *  - The ShizukuProvider in the manifest must be exported=true, multiprocess=false
 *    and must run in the main process (no android:process), otherwise the binder
 *    is delivered to the wrong process (or rejected in attachInfo) and
 *    pingBinder() stays false forever.
 *  - Use the *sticky* binder-received listener: the binder is usually delivered
 *    (via the provider, at process start) before any Activity registers a plain
 *    listener, and plain listeners are then never called back.
 *  - Never call Shizuku.requestPermission() blindly: if permission is already
 *    granted (e.g. toggled on in the Shizuku manager app), short-circuit to
 *    success from checkSelfPermission() instead of round-tripping to the server.
 *  - [state] changes are pushed to [onStateChanged] so Compose UI recomposes
 *    whenever the binder arrives/dies or a permission result lands.
 */
enum class ShizukuState {
    NOT_RUNNING,     // Shizuku app not installed or not started (no binder)
    RUNNING_NO_PERM, // running, but this app has not been granted permission
    RUNNING_PERM     // running and permission granted
}

class ShizukuGate {

    var state: ShizukuState = ShizukuState.NOT_RUNNING
        private set

    /** Optional observer (set by the UI) notified on every state re-evaluation. */
    var onStateChanged: ((ShizukuState) -> Unit)? = null

    private fun setState(newState: ShizukuState) {
        state = newState
        onStateChanged?.invoke(newState)
    }

    private val binderReceived = OnBinderReceivedListener { updateState() }
    private val binderDead = OnBinderDeadListener { setState(ShizukuState.NOT_RUNNING) }

    private var pendingCallback: ((Boolean) -> Unit)? = null

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == PERM_CODE) {
            updateState()
            val granted = grantResult == PackageManager.PERMISSION_GRANTED ||
                state == ShizukuState.RUNNING_PERM
            pendingCallback?.invoke(granted)
            pendingCallback = null
        }
    }

    fun init() {
        try {
            // Sticky: fires immediately if the binder was already received.
            Shizuku.addBinderReceivedListenerSticky(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
            // Registered once here (not per-request) so results are never missed
            // and duplicate listeners don't accumulate on repeated taps.
            Shizuku.addRequestPermissionResultListener(permissionListener)
        } catch (_: Throwable) {
            // Shizuku not present on device; state stays NOT_RUNNING.
        }
        updateState()
    }

    fun updateState() {
        val newState = try {
            when {
                !Shizuku.pingBinder() -> ShizukuState.NOT_RUNNING
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ->
                    ShizukuState.RUNNING_PERM
                else -> ShizukuState.RUNNING_NO_PERM
            }
        } catch (_: Throwable) {
            // Binder present but service not wired up yet ("binder haven't been
            // received"); the binder-received listener will re-run updateState().
            ShizukuState.NOT_RUNNING
        }
        setState(newState)
    }

    fun isReady(): Boolean = state == ShizukuState.RUNNING_PERM

    /**
     * Ensures permission, reporting the true outcome:
     *  - already granted  -> callback(true) WITHOUT calling requestPermission()
     *  - Shizuku not up   -> callback(false), state == NOT_RUNNING
     *  - otherwise        -> asks the server; callback fires with its verdict
     */
    fun requestPermission(onResult: (granted: Boolean) -> Unit) {
        updateState()
        when (state) {
            ShizukuState.RUNNING_PERM -> {
                onResult(true)
                return
            }
            ShizukuState.NOT_RUNNING -> {
                onResult(false)
                return
            }
            ShizukuState.RUNNING_NO_PERM -> Unit
        }
        pendingCallback = onResult
        try {
            Shizuku.requestPermission(PERM_CODE)
        } catch (_: Throwable) {
            pendingCallback = null
            updateState()
            onResult(state == ShizukuState.RUNNING_PERM)
        }
    }

    fun destroy() {
        try { Shizuku.removeBinderReceivedListener(binderReceived) } catch (_: Throwable) {}
        try { Shizuku.removeBinderDeadListener(binderDead) } catch (_: Throwable) {}
        try { Shizuku.removeRequestPermissionResultListener(permissionListener) } catch (_: Throwable) {}
        pendingCallback = null
        onStateChanged = null
    }

    companion object {
        private const val PERM_CODE = 1001
    }
}
