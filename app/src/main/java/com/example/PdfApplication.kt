package com.example

import android.app.Application
import android.content.Context
import android.util.Log
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.util.concurrent.atomic.AtomicBoolean

class PdfApplication : Application() {
    companion object {
        private const val TAG = "PdfApplication"
        private val pdfBoxInitialized = AtomicBoolean(false)
        private val pdfBoxLock = Any()

        @Volatile
        private var appContext: Context? = null

        /**
         * Lazily and idempotently initializes PDFBox's Android resource loader once per process.
         * Fast path is a single lock-free atomic read once initialized.
         */
        fun ensurePdfBoxInitialized(context: Context? = appContext) {
            if (pdfBoxInitialized.get()) return
            val target = context?.applicationContext ?: return
            synchronized(pdfBoxLock) {
                if (pdfBoxInitialized.get()) return
                try {
                    PDFBoxResourceLoader.init(target)
                    pdfBoxInitialized.set(true)
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to initialize PDFBox: ${t.localizedMessage}", t)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        // Keep Application.onCreate() minimal so the first Compose frame renders without delay.
        // Firebase initializes automatically via FirebaseInitProvider.
        // PDFBox, AdMob, anonymous auth, Firestore reward sync, and cache cleanup are started
        // asynchronously after the first frame in PdfToolViewModel.onFirstFrameRendered()
        // (and on demand via ensurePdfBoxInitialized / RewardedAdManager if invoked earlier).
    }
}
