package com.example.domain.advisory

import android.content.Context
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Safely initializes Firebase App Check when Firebase is configured in the build.
 * Never crashes in offline/unit-test environments where google-services.json is absent.
 */
object FirebaseAppCheckHelper {

    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context): Boolean {
        if (initialized) return isFirebaseAvailable(context)
        return try {
            if (FirebaseApp.getApps(context.applicationContext).isEmpty()) {
                FirebaseApp.initializeApp(context.applicationContext)
            }
            if (FirebaseApp.getApps(context.applicationContext).isEmpty()) {
                return false
            }
            val appCheck = FirebaseAppCheck.getInstance()
            if (BuildConfig.DEBUG) {
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
            }
            initialized = true
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun isFirebaseAvailable(context: Context): Boolean {
        return try {
            FirebaseApp.getApps(context.applicationContext).isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }
}
