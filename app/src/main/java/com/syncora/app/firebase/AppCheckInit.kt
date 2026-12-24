package com.syncora.app.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp

private const val TAG = "AppCheckInit"

/**
 * Initializes FirebaseApp (if needed) and installs the build-variant Firebase App Check
 * provider before any UI, ViewModel, or Firestore call executes.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        installVariantAppCheckProvider(context, intent)
    } catch (e: Throwable) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
