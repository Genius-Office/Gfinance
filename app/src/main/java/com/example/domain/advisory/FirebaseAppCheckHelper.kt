package com.example.domain.advisory

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

/**
 * Configures Firebase App Check according to the build variant contract:
 * - Debug: reads FIREBASE_APPCHECK_DEBUG_TOKEN from launch Intent and persists it
 *   synchronously with commit() before installing DebugAppCheckProviderFactory.
 * - Release: safely resolves recaptcha_site_key from string resources and installs
 *   RecaptchaAppCheckProviderFactory.
 */
object FirebaseAppCheckHelper {

    private const val TAG = "AppCheckInit"

    // App Check contract keys defined by the Firebase SDK and runtime harness.
    private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
    private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
    private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
    private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

    @Volatile
    private var initialized = false
    private val initLock = Any()

    fun configureAppCheck(context: Context, intent: Intent?) {
        synchronized(initLock) {
            try {
                // 1. Ensure FirebaseApp is initialized
                if (FirebaseApp.getApps(context).isEmpty()) {
                    FirebaseApp.initializeApp(context)
                }
                if (FirebaseApp.getApps(context).isEmpty()) {
                    Log.w(TAG, "FirebaseApp could not be initialized; skipping App Check setup.")
                    return
                }

                if (BuildConfig.DEBUG) {
                    // 2. Debug: Read debug token from Intent extra
                    val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

                    if (!debugToken.isNullOrEmpty()) {
                        val persistenceKey = FirebaseApp.getInstance().persistenceKey
                        val prefs = context.getSharedPreferences(
                            "$DEBUG_STORE_PREFIX$persistenceKey",
                            Context.MODE_PRIVATE
                        )
                        // CRITICAL: MUST use commit() instead of apply() so the secret is written
                        // synchronously before DebugAppCheckProviderFactory reads it.
                        prefs.edit()
                            .putString(DEBUG_SECRET_KEY, debugToken)
                            .commit()
                        Log.d(TAG, "App Check debug secret configured successfully.")
                    } else if (!initialized) {
                        Log.w(TAG, "No debug token found in Intent extra.")
                    }

                    if (!initialized) {
                        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                            DebugAppCheckProviderFactory.getInstance()
                        )
                        Log.d(TAG, "DebugAppCheckProviderFactory installed.")
                        initialized = true
                    }
                } else if (!initialized) {
                    // 3. Release: Look up recaptcha_site_key safely without throwing Resources.NotFoundException
                    val resId = context.resources.getIdentifier(
                        RECAPTCHA_SITE_KEY_RES,
                        "string",
                        context.packageName
                    )
                    if (resId != 0) {
                        val siteKey = context.getString(resId)
                        if (siteKey.isNotBlank()) {
                            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                            )
                            Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                            initialized = true
                        } else {
                            Log.e(TAG, "recaptcha_site_key resource string is blank.")
                        }
                    } else {
                        Log.e(TAG, "recaptcha_site_key string resource not found in package.")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize Firebase App Check", e)
            }
        }
    }

    fun ensureInitialized(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        if (initialized) return isFirebaseAvailable(appCtx)
        configureAppCheck(appCtx, null)
        return initialized && isFirebaseAvailable(appCtx)
    }

    fun isFirebaseAvailable(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        return try {
            FirebaseApp.getApps(appCtx).isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }
}
