package com.example

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.android.gms.ads.MobileAds
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class PdfApplication : Application() {
    companion object {
        private const val TAG = "PdfApplication"
    }

    override fun onCreate() {
        super.onCreate()
        try {
            val existingApp = try {
                FirebaseApp.getApps(this).firstOrNull()
            } catch (e: Exception) {
                null
            }
            val firebaseApp = existingApp ?: try {
                FirebaseApp.initializeApp(this)
            } catch (e: Exception) {
                null
            }
            if (firebaseApp != null) {
                Log.d(TAG, "FirebaseApp initialized successfully: ${firebaseApp.name}")
            } else {
                Log.e(TAG, "FirebaseApp initialization returned null.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize FirebaseApp: ${e.localizedMessage}", e)
        }

        try {
            PDFBoxResourceLoader.init(applicationContext)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize PDFBox: ${e.localizedMessage}", e)
        }

        try {
            MobileAds.initialize(this) { initializationStatus ->
                Log.d(TAG, "AdMob initialization completed: $initializationStatus")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize AdMob: ${e.localizedMessage}", e)
        }
    }
}
