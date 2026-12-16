package com.example.util

import android.app.Activity
import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.TimeUnit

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
    private const val TEST_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
    private const val PROD_AD_UNIT_ID = "ca-app-pub-4291723058353396/8494256938"

    fun getAdUnitId(): String {
        return if (BuildConfig.DEBUG) TEST_AD_UNIT_ID else PROD_AD_UNIT_ID
    }

    private var rewardedAd: RewardedAd? = null
    private var isAdLoading = false

    private val _rewardStatus = MutableStateFlow(RewardStatus())
    val rewardStatus: StateFlow<RewardStatus> = _rewardStatus.asStateFlow()

    fun loadAd(context: Context, onLoaded: () -> Unit = {}, onFailed: (String) -> Unit = {}) {
        if (rewardedAd != null || isAdLoading) {
            onLoaded()
            return
        }
        isAdLoading = true
        _rewardStatus.value = _rewardStatus.value.copy(isLoading = true, errorMessage = null)

        val adRequest = AdRequest.Builder().build()
        RewardedAd.load(
            context,
            getAdUnitId(),
            adRequest,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    isAdLoading = false
                    _rewardStatus.value = _rewardStatus.value.copy(isLoading = false, errorMessage = null)
                    onLoaded()
                }

                override fun onAdFailedToLoad(loadError: LoadAdError) {
                    rewardedAd = null
                    isAdLoading = false
                    _rewardStatus.value = _rewardStatus.value.copy(
                        isLoading = false,
                        errorMessage = "Ad unavailable: ${loadError.message}"
                    )
                    onFailed(loadError.message)
                }
            }
        )
    }

    fun showAd(
        activity: Activity,
        onRewardEarned: (newCredits: Int, watchCount: Int) -> Unit,
        onAdDismissed: () -> Unit,
        onAdFailedToShow: (String) -> Unit
    ) {
        val ad = rewardedAd
        if (ad == null) {
            onAdFailedToShow("Rewarded ad is not ready yet. Please try loading again.")
            loadAd(activity)
            return
        }

        ad.show(activity) { reward ->
            val currentStatus = _rewardStatus.value
            val currentWatchCount = currentStatus.adWatchCount
            val newWatchCount = currentWatchCount + 1
            val addedCredits = 5
            val existingValidCredits = if (currentStatus.isExpired) 0 else currentStatus.credits
            val totalCredits = existingValidCredits + addedCredits
            val expiryTime = System.currentTimeMillis() + (2.5 * 3600 * 1000).toLong()

            val updatedStatus = RewardStatus(
                credits = totalCredits,
                adWatchCount = newWatchCount,
                expiresAt = expiryTime,
                isLoading = false,
                errorMessage = null
            )
            _rewardStatus.value = updatedStatus
            saveRewardToFirestore(updatedStatus)
            onRewardEarned(totalCredits, newWatchCount)

            rewardedAd = null
            loadAd(activity)
        }
    }

    private val creditMutex = Mutex()

    suspend fun reserveCredit(): String? {
        return creditMutex.withLock {
            val current = _rewardStatus.value
            if (current.isExpired || current.credits <= 0) {
                null
            } else {
                val reservationId = UUID.randomUUID().toString()
                val newCredits = (current.credits - 1).coerceAtLeast(0)
                val updated = current.copy(credits = newCredits)
                _rewardStatus.value = updated
                saveRewardToFirestore(updated)
                reservationId
            }
        }
    }

    suspend fun releaseReservation(reservationId: String?) {
        if (reservationId.isNullOrBlank()) return
        creditMutex.withLock {
            val current = _rewardStatus.value
            val restoredCredits = current.credits + 1
            val updated = current.copy(credits = restoredCredits)
            _rewardStatus.value = updated
            saveRewardToFirestore(updated)
        }
    }

    fun consumeCredit() {
        val current = _rewardStatus.value
        if (current.isExpired || current.credits <= 0) return
        val newCredits = (current.credits - 1).coerceAtLeast(0)
        val updated = current.copy(credits = newCredits)
        _rewardStatus.value = updated
        saveRewardToFirestore(updated)
    }

    fun hasValidCredits(): Boolean {
        val current = _rewardStatus.value
        return !current.isExpired && current.credits > 0
    }

    fun syncRewardFromFirestore() {
        try {
            val auth = try { com.google.firebase.auth.FirebaseAuth.getInstance() } catch (e: Exception) { null }
            val uid = auth?.currentUser?.uid ?: return
            val db = try { com.google.firebase.firestore.FirebaseFirestore.getInstance() } catch (e: Exception) { null } ?: return
            db.collection("users").document(uid).collection("rewards").document("status")
                .get()
                .addOnSuccessListener { doc ->
                    if (doc.exists()) {
                        val credits = doc.getLong("credits")?.toInt() ?: 0
                        val watchCount = doc.getLong("adWatchCount")?.toInt() ?: 0
                        val expiresAt = doc.getLong("expiresAt")?.toLong() ?: 0L
                        val status = RewardStatus(credits = credits, adWatchCount = watchCount, expiresAt = expiresAt)
                        if (!status.isExpired) {
                            _rewardStatus.value = status
                        } else {
                            // Mark expired in state
                            _rewardStatus.value = RewardStatus(credits = 0, adWatchCount = watchCount, expiresAt = expiresAt)
                        }
                    }
                }
                .addOnFailureListener { _ -> }
        } catch (e: Exception) {
            Log.e("RewardedAdManager", "Failed to sync reward from Firestore: ${e.localizedMessage}")
        }
    }

    private fun saveRewardToFirestore(status: RewardStatus) {
        try {
            val auth = try { com.google.firebase.auth.FirebaseAuth.getInstance() } catch (e: Exception) { null }
            val uid = auth?.currentUser?.uid ?: return
            val db = try { com.google.firebase.firestore.FirebaseFirestore.getInstance() } catch (e: Exception) { null } ?: return
            val data = mapOf(
                "credits" to status.credits,
                "adWatchCount" to status.adWatchCount,
                "expiresAt" to status.expiresAt,
                "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("rewards").document("status")
                .set(data)
                .addOnFailureListener { log ->
                    Log.e("RewardedAdManager", "Failed to save reward to Firestore", log)
                }
        } catch (e: Exception) {
            Log.e("RewardedAdManager", "Failed to save reward to Firestore: ${e.localizedMessage}")
        }
    }
}
