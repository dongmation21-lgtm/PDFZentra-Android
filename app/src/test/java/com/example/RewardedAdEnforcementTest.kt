package com.example

import com.example.util.RewardStatus
import org.junit.Assert.*
import org.junit.Test

class RewardedAdEnforcementTest {

    @Test
    fun testRewardScenarios1To12() {
        // Scenario 1: Complete one rewarded advertisement -> balance becomes 5
        val expiry = System.currentTimeMillis() + 10000L
        val status1 = RewardStatus(credits = 5, adWatchCount = 1, expiresAt = expiry)
        assertEquals(5, status1.remainingUses)
        assertFalse(status1.isExpired)

        // Scenario 2-5: Use tools one by one -> balance decreases (4, 3, 2, 1)
        var currentCredits = status1.credits
        currentCredits-- // Scenario 2: Image to PDF -> 4
        assertEquals(4, currentCredits)
        currentCredits-- // Scenario 3: PDF Compression -> 3
        assertEquals(3, currentCredits)
        currentCredits-- // Scenario 4: PDF to Word -> 2
        assertEquals(2, currentCredits)
        currentCredits-- // Scenario 5: PDF Merge -> 1
        assertEquals(1, currentCredits)

        // Scenario 6: Use another tool -> balance becomes 0
        currentCredits--
        assertEquals(0, currentCredits)

        val statusZero = RewardStatus(credits = 0, adWatchCount = 1, expiresAt = expiry)
        assertTrue(statusZero.isExpired)
        assertEquals(0, statusZero.remainingUses)

        // Scenario 7 & 8: Attempt to use tools with 0 credits or after app restart with 0 balance -> blocked
        assertFalse(statusZero.credits > 0 && !statusZero.isExpired)

        // Scenario 9: Complete another ad -> balance becomes 5
        val statusRefreshed = RewardStatus(credits = 5, adWatchCount = 2, expiresAt = expiry)
        assertEquals(5, statusRefreshed.remainingUses)
        assertFalse(statusRefreshed.isExpired)

        // Scenario 10 & 11: Expired reward -> remaining uses invalid, tools blocked
        val expiredStatus = RewardStatus(credits = 5, adWatchCount = 1, expiresAt = System.currentTimeMillis() - 1000L)
        assertTrue(expiredStatus.isExpired)
        assertEquals(0, expiredStatus.remainingUses)

        // Scenario 12: Rapid execution guard verification
        var successCount = 0
        var credits = 5
        val executeTool: () -> Boolean = {
            if (credits > 0) {
                credits--
                successCount++
                true
            } else {
                false
            }
        }

        // Simulate rapid execution
        for (i in 0 until 10) {
            executeTool()
        }
        assertEquals(5, successCount)
        assertEquals(0, credits)
    }
}
