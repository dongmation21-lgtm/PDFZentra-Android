package com.example

import android.app.Application
import android.util.Log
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

        // Firebase initializes automatically via FirebaseInitProvider (zero main-thread blocking).
        // Initialize PDFBox and AdMob asynchronously in background to ensure zero cold-start ANR.
        CoroutineScope(Dispatchers.IO).launch {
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
