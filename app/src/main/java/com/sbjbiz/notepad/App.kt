package com.sbjbiz.notepad

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager

/** Fingerprint/face first, phone PIN/pattern as fallback. */
const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL

/** Locks the app whenever none of its screens are visible any more. */
class LockGate {
    var locked = true
    /** Set while a system file picker is open, so export/import doesn't re-lock. */
    var holdOpen = false
    private var started = 0

    fun onStart() { started++ }

    fun onStop(changingConfig: Boolean) {
        started = maxOf(0, started - 1)
        if (started == 0 && !changingConfig && !holdOpen) locked = true
    }
}

class App : Application(), Application.ActivityLifecycleCallbacks {
    val gate = LockGate()
    private val prefs by lazy { getSharedPreferences("prefs", MODE_PRIVATE) }

    var lockEnabled: Boolean
        get() = prefs.getBoolean("lock", false)
        set(v) = prefs.edit().putBoolean("lock", v).apply()

    /** Note text size in sp. */
    var textSize: Int
        get() = prefs.getInt("textSize", 15)
        set(v) = prefs.edit().putInt("textSize", v).apply()

    var links: Boolean
        get() = prefs.getBoolean("links", true)
        set(v) = prefs.edit().putBoolean("links", v).apply()

    // No screen lock on the phone means nothing to unlock with, so don't trap the user out.
    fun canLock(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) {
            getSystemService(BiometricManager::class.java).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            getSystemService(KeyguardManager::class.java).isDeviceSecure
        }

    fun needsUnlock() = lockEnabled && gate.locked && canLock()

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(a: Activity) = gate.onStart()
    override fun onActivityStopped(a: Activity) = gate.onStop(a.isChangingConfigurations)
    override fun onActivityCreated(a: Activity, b: Bundle?) {}
    override fun onActivityResumed(a: Activity) {}
    override fun onActivityPaused(a: Activity) {}
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
    override fun onActivityDestroyed(a: Activity) {}
}

/** Base screen: covers itself with the lock screen until fingerprint, face or PIN unlocks it. */
abstract class LockedActivity : Activity() {
    val app get() = application as App
    private var lockView: View? = null
    private var prompting = false
    private var autoPrompted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Blank thumbnail in the Recents screen, but screenshots still work.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
    }

    override fun onResume() {
        super.onResume()
        // Android 10-12 can't hide only the Recents preview, so block screen capture there while the lock is on.
        if (Build.VERSION.SDK_INT < 33) {
            if (app.lockEnabled && app.canLock()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        renderLock()
    }

    /** Runs on every resume once the app is unlocked (or has no lock), so notes are only read after unlocking. */
    protected open fun onUnlocked() {}

    override fun onStop() {
        super.onStop()
        autoPrompted = false
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Asking before the window has focus makes the prompt fail at once; that was the reopen bug.
        if (hasFocus && !autoPrompted && app.needsUnlock()) {
            autoPrompted = true
            prompt()
        }
    }

    private fun renderLock() {
        val locked = app.needsUnlock()
        if (locked && lockView == null) {
            lockView = layoutInflater.inflate(R.layout.lock, null).also {
                addContentView(it, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                it.findViewById<View>(R.id.unlock).setOnClickListener { prompt() }
            }
        }
        lockView?.visibility = if (locked) View.VISIBLE else View.GONE
        if (locked) {
            actionBar?.hide()
            currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
        } else {
            actionBar?.show()
            onUnlocked()
        }
    }

    private fun prompt() {
        if (prompting || !app.needsUnlock()) return
        prompting = true
        val builder = BiometricPrompt.Builder(this).setTitle("Unlock NotePad")
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setAllowedAuthenticators(AUTH)
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        builder.build().authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                prompting = false
                app.gate.locked = false
                renderLock()
            }

            // Cancelled or failed: stay on the lock screen, the Unlock button tries again.
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                prompting = false
            }
        })
    }
}
