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
            val existingApp = FirebaseApp.getApps(this).firstOrNull()
            val firebaseApp = existingApp ?: FirebaseApp.initializeApp(this)
            if (firebaseApp != null) {
                Log.d(TAG, "FirebaseApp initialized successfully: ${firebaseApp.name}")
                val defaultInstance = FirebaseApp.getInstance()
                Log.d(TAG, "FirebaseApp.getInstance() verified successfully.")
            } else {
                Log.e(TAG, "FirebaseApp.initializeApp(this) returned null.")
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
