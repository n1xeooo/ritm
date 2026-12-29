package com.nixeo.ritm

import com.nixeo.ritm.lapka.LapkaApiException
import com.nixeo.ritm.lapka.LapkaKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LapkaKeysTest {
    @Test
    fun exhaustedKeyGoesToTheEnd() {
        LapkaKeys.resetForTests()
        val keys = LapkaKeys.split("k1, k2,k3")
        assertEquals(listOf("k1", "k2", "k3"), LapkaKeys.order(keys))
        LapkaKeys.markExhausted("k1", null)
        assertEquals(listOf("k2", "k3", "k1"), LapkaKeys.order(keys))
        LapkaKeys.markExhausted("k2", 120)
        assertEquals(listOf("k3", "k2", "k1"), LapkaKeys.order(keys))
    }

    @Test
    fun quotaErrorsAreRecognised() {
        assertTrue(LapkaKeys.isQuotaError(LapkaApiException(429, null, "Too many")))
        assertTrue(LapkaKeys.isQuotaError(LapkaApiException(403, "daily_limit_exceeded", "x")))
        assertFalse(LapkaKeys.isQuotaError(LapkaApiException(401, "invalid_key", "bad key")))
        assertFalse(LapkaKeys.isQuotaError(LapkaApiException(500, null, "oops")))
    }
}
