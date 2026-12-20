package com.example.util

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@Immutable
data class RewardStatus(
    val credits: Int = 0,
    val adWatchCount: Int = 0,
    val expiresAt: Long = 0L,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
) {
    val isExpired: Boolean
        get() = System.currentTimeMillis() > expiresAt || credits <= 0
    val remainingUses: Int
        get() = if (isExpired) 0 else credits
    val remainingTimeFormatted: String
        get() {
            if (isExpired) return "Expired"
            val diffMs = expiresAt - System.currentTimeMillis()
            if (diffMs <= 0) return "Expired"
            val hours = TimeUnit.MILLISECONDS.toHours(diffMs)
            val minutes = TimeUnit.MILLISECONDS.toMinutes(diffMs) % 60
            return "${hours}h ${minutes}m remaining"
        }
}

object RewardedAdManager {
    private const val TAG = "RewardedAdManager"
    private const val TEST_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
    private const val PROD_AD_UNIT_ID = "ca-app-pub-4291723058353396/8494256938"
    private const val REWARD_CREDITS_PER_AD = 5
    private const val REWARD_VALIDITY_MS = (2.5 * 3600 * 1000).toLong()

    fun getAdUnitId(): String {
        return if (BuildConfig.DEBUG) TEST_AD_UNIT_ID else PROD_AD_UNIT_ID
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val adsInitStarted = AtomicBoolean(false)
    private val adsInitialized = AtomicBoolean(false)
    private val signInInFlight = AtomicBoolean(false)
    private val isSyncInFlight = AtomicBoolean(false)
    private val localMutationVersion = AtomicLong(0L)

    @Volatile
    private var lastSyncedUid: String? = null

    @Volatile
    private var rewardedAd: RewardedAd? = null

    @Volatile
    private var isAdLoading = false

    private val _rewardStatus = MutableStateFlow(RewardStatus())
    val rewardStatus: StateFlow<RewardStatus> = _rewardStatus.asStateFlow()

    private val creditMutex = Mutex()
    private val activeReservations = mutableSetOf<String>()

    /**
     * Initializes the Google Mobile Ads SDK once on a background thread and then preloads
     * a rewarded ad on the main thread using applicationContext.
     */
    fun ensureAdsInitializedAndLoad(context: Context) {
        val appContext = context.applicationContext ?: context
        if (adsInitialized.get()) {
            loadAd(appContext)
            return
        }
        if (!adsInitStarted.compareAndSet(false, true)) return

        ioScope.launch {
            try {
                MobileAds.initialize(appContext) { initializationStatus ->
                    adsInitialized.set(true)
                    Log.d(TAG, "AdMob initialization completed: $initializationStatus")
                    mainHandler.post { loadAd(appContext) }
                }
            } catch (t: Throwable) {
                adsInitStarted.set(false)
                Log.e(TAG, "Failed to initialize AdMob: ${t.localizedMessage}", t)
            }
        }
    }

    /**
     * Ensures Firebase Anonymous Auth has a signed-in session (once Firebase is initialized)
     * and triggers a deduplicated Firestore reward balance sync off the main thread.
     */
    fun ensureSignedInAndSync(context: Context) {
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            var waitingForSignIn = false
            try {
                if (FirebaseApp.getApps(appContext).isEmpty()) {
                    Log.w(TAG, "Firebase is not initialized; skipping anonymous sign-in and reward sync.")
                    return@launch
                }
                val auth = FirebaseAuth.getInstance()
                if (auth.currentUser != null) {
                    syncRewardFromFirestore(force = false)
                } else if (signInInFlight.compareAndSet(false, true)) {
                    waitingForSignIn = true
                    auth.signInAnonymously()
                        .addOnSuccessListener { result ->
                            signInInFlight.set(false)
                            Log.d(TAG, "Anonymous authentication successful: ${result.user?.uid}")
                            syncRewardFromFirestore(force = true)
                        }
                        .addOnFailureListener { exception ->
                            signInInFlight.set(false)
                            Log.e(TAG, "Anonymous authentication failed: ${exception.localizedMessage}", exception)
                        }
                        .addOnCanceledListener {
                            signInInFlight.set(false)
                        }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error initiating anonymous authentication: ${t.localizedMessage}", t)
            } finally {
                if (!waitingForSignIn) {
                    signInInFlight.set(false)
                }
            }
        }
    }

    fun loadAd(context: Context, onLoaded: () -> Unit = {}, onFailed: (String) -> Unit = {}) {
        val appContext = context.applicationContext ?: context
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { loadAd(appContext, onLoaded, onFailed) }
            return
        }
        if (rewardedAd != null) {
            onLoaded()
            return
        }
        if (isAdLoading) {
            return
        }

        isAdLoading = true
        _rewardStatus.update { it.copy(isLoading = true, errorMessage = null) }

        try {
            val adRequest = AdRequest.Builder().build()
            RewardedAd.load(
                appContext,
                getAdUnitId(),
                adRequest,
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAd = ad
                        isAdLoading = false
                        _rewardStatus.update { it.copy(isLoading = false, errorMessage = null) }
                        onLoaded()
                    }

                    override fun onAdFailedToLoad(loadError: LoadAdError) {
                        rewardedAd = null
                        isAdLoading = false
                        _rewardStatus.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = "Ad unavailable: ${loadError.message}"
                            )
                        }
                        onFailed(loadError.message)
                    }
                }
            )
        } catch (t: Throwable) {
            rewardedAd = null
            isAdLoading = false
            val message = t.localizedMessage ?: "Unable to load ad"
            _rewardStatus.update { it.copy(isLoading = false, errorMessage = "Ad unavailable: $message") }
            onFailed(message)
        }
    }

    fun showAd(
        activity: Activity,
        onRewardEarned: (newCredits: Int, watchCount: Int) -> Unit,
        onAdDismissed: () -> Unit,
        onAdFailedToShow: (String) -> Unit
    ) {
        val appContext = activity.applicationContext ?: activity
        val ad = rewardedAd
        if (ad == null) {
            val message = "Rewarded ad is not ready yet. Please try loading again."
            _rewardStatus.update { it.copy(errorMessage = message) }
            onAdFailedToShow(message)
            ensureAdsInitializedAndLoad(appContext)
            return
        }

        rewardedAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                ad.fullScreenContentCallback = null
                onAdDismissed()
                loadAd(appContext)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                ad.fullScreenContentCallback = null
                _rewardStatus.update { it.copy(errorMessage = "Ad failed to show: ${adError.message}") }
                onAdFailedToShow(adError.message)
                loadAd(appContext)
            }
        }

        try {
            ad.show(activity) { _ ->
                localMutationVersion.incrementAndGet()
                val expiryTime = System.currentTimeMillis() + REWARD_VALIDITY_MS
                lateinit var updatedStatus: RewardStatus
                _rewardStatus.update { currentStatus ->
                    val newWatchCount = currentStatus.adWatchCount + 1
                    val existingValidCredits = if (currentStatus.isExpired) 0 else currentStatus.credits
                    val totalCredits = existingValidCredits + REWARD_CREDITS_PER_AD
                    currentStatus.copy(
                        credits = totalCredits,
                        adWatchCount = newWatchCount,
                        expiresAt = expiryTime,
                        isLoading = false,
                        errorMessage = null
                    ).also { updatedStatus = it }
                }
                saveRewardToFirestoreAsync(updatedStatus)
                onRewardEarned(updatedStatus.credits, updatedStatus.adWatchCount)
            }
        } catch (t: Throwable) {
            ad.fullScreenContentCallback = null
            val message = t.localizedMessage ?: "Unable to display rewarded ad."
            _rewardStatus.update { it.copy(errorMessage = message) }
            onAdFailedToShow(message)
            loadAd(appContext)
        }
    }

    suspend fun reserveCredit(): String? {
        return creditMutex.withLock {
            val current = _rewardStatus.value
            if (current.isExpired || current.credits <= 0) {
                null
            } else {
                val reservationId = UUID.randomUUID().toString()
                activeReservations.add(reservationId)
                localMutationVersion.incrementAndGet()
                lateinit var updated: RewardStatus
                _rewardStatus.update { latest ->
                    val newCredits = (latest.credits - 1).coerceAtLeast(0)
                    latest.copy(credits = newCredits).also { updated = it }
                }
                saveRewardToFirestoreAsync(updated)
                reservationId
            }
        }
    }

    suspend fun releaseReservation(reservationId: String?) {
        if (reservationId.isNullOrBlank()) return
        withContext(NonCancellable) {
            creditMutex.withLock {
                if (!activeReservations.remove(reservationId)) return@withLock
                localMutationVersion.incrementAndGet()
                lateinit var updated: RewardStatus
                _rewardStatus.update { latest ->
                    latest.copy(credits = latest.credits + 1).also { updated = it }
                }
                saveRewardToFirestoreAsync(updated)
            }
        }
    }

    fun consumeCredit() {
        var updated: RewardStatus? = null
        _rewardStatus.update { current ->
            if (current.isExpired || current.credits <= 0) {
                current
            } else {
                localMutationVersion.incrementAndGet()
                current.copy(credits = (current.credits - 1).coerceAtLeast(0)).also { updated = it }
            }
        }
        updated?.let { saveRewardToFirestoreAsync(it) }
    }

    fun hasValidCredits(): Boolean {
        val current = _rewardStatus.value
        return !current.isExpired && current.credits > 0
    }

    fun syncRewardFromFirestore(force: Boolean = false) {
        if (!isSyncInFlight.compareAndSet(false, true)) return
        ioScope.launch {
            var waitingForTask = false
            try {
                val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
                val uid = auth?.currentUser?.uid
                if (uid == null || (!force && lastSyncedUid == uid)) {
                    return@launch
                }
                val db = runCatching { FirebaseFirestore.getInstance() }.getOrNull() ?: return@launch
                val versionAtStart = localMutationVersion.get()
                waitingForTask = true
                db.collection("users").document(uid).collection("rewards").document("status")
                    .get()
                    .addOnSuccessListener { doc ->
                        ioScope.launch {
                            try {
                                if (doc.exists()) {
                                    val credits = (doc.getLong("credits")?.toInt() ?: 0).coerceAtLeast(0)
                                    val watchCount = (doc.getLong("adWatchCount")?.toInt() ?: 0).coerceAtLeast(0)
                                    val expiresAt = doc.getLong("expiresAt") ?: 0L
                                    val remoteStatus = RewardStatus(
                                        credits = credits,
                                        adWatchCount = watchCount,
                                        expiresAt = expiresAt
                                    )
                                    creditMutex.withLock {
                                        if (localMutationVersion.get() == versionAtStart) {
                                            val resolvedCredits = if (remoteStatus.isExpired) 0 else credits
                                            _rewardStatus.update { current ->
                                                current.copy(
                                                    credits = resolvedCredits,
                                                    adWatchCount = watchCount,
                                                    expiresAt = expiresAt
                                                )
                                            }
                                        }
                                    }
                                }
                                lastSyncedUid = uid
                            } catch (t: Throwable) {
                                Log.e(TAG, "Failed to apply synced reward state: ${t.localizedMessage}")
                            } finally {
                                isSyncInFlight.set(false)
                            }
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Failed to sync reward from Firestore: ${e.localizedMessage}")
                        isSyncInFlight.set(false)
                    }
                    .addOnCanceledListener {
                        isSyncInFlight.set(false)
                    }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to sync reward from Firestore: ${t.localizedMessage}")
            } finally {
                if (!waitingForTask) {
                    isSyncInFlight.set(false)
                }
            }
        }
    }

    private fun saveRewardToFirestoreAsync(status: RewardStatus) {
        ioScope.launch {
            try {
                val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
                val uid = auth?.currentUser?.uid ?: return@launch
                val db = runCatching { FirebaseFirestore.getInstance() }.getOrNull() ?: return@launch
                val data = mapOf(
                    "credits" to status.credits,
                    "adWatchCount" to status.adWatchCount,
                    "expiresAt" to status.expiresAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("users").document(uid).collection("rewards").document("status")
                    .set(data)
                    .addOnFailureListener { log ->
                        Log.e(TAG, "Failed to save reward to Firestore", log)
                    }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to save reward to Firestore: ${t.localizedMessage}")
            }
        }
    }
}
