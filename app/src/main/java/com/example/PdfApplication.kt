package com.example

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.android.gms.ads.MobileAds
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PdfApplication : Application() {
    companion object {
        private const val TAG = "PdfApplication"
    }

    override fun onCreate() {
        super.onCreate()

        // Initialize Firebase, PDFBox, and AdMob asynchronously in background to ensure zero main-thread blocking on cold startup
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val existingApp = try {
                    FirebaseApp.getApps(applicationContext).firstOrNull()
                } catch (e: Exception) {
                    null
                }
                val firebaseApp = existingApp ?: try {
                    FirebaseApp.initializeApp(applicationContext)
                } catch (e: Exception) {
                    null
                }
                if (firebaseApp != null) {
                    Log.d(TAG, "FirebaseApp initialized successfully in background: ${firebaseApp.name}")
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
                MobileAds.initialize(applicationContext) { initializationStatus ->
                    Log.d(TAG, "AdMob initialization completed: $initializationStatus")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize AdMob: ${e.localizedMessage}", e)
            }
        }
    }
}
