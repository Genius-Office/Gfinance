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
    private val initLock = Any()

    fun ensureInitialized(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        if (initialized) return isFirebaseAvailable(appCtx)
        return synchronized(initLock) {
            if (initialized) return@synchronized isFirebaseAvailable(appCtx)
            try {
                if (FirebaseApp.getApps(appCtx).isEmpty()) {
                    FirebaseApp.initializeApp(appCtx)
                }
                if (FirebaseApp.getApps(appCtx).isEmpty()) {
                    return@synchronized false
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
