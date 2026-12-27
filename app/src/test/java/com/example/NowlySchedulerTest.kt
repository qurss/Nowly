package com.example

import com.example.core.TimeFormatters
import com.example.core.entitlements.FeatureCapability
import com.example.core.entitlements.FreeTierEntitlementsProvider
import com.example.data.local.LocalScheduleConfig
import com.example.data.model.AudienceType
import com.example.data.model.CheckInStatus
import com.example.data.model.FriendRequestStatus
import com.example.notifications.CheckInScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import kotlin.random.Random

class NowlySchedulerTest {

    @Test
    fun quietHours_handlesOvernightWraparound() {
        val cfg = LocalScheduleConfig(quietHoursEnabled = true, quietStartMinutes = 22 * 60, quietEndMinutes = 8 * 60)
        assertTrue(CheckInScheduler.isInQuietHours(23 * 60, cfg))
        assertTrue(CheckInScheduler.isInQuietHours(2 * 60, cfg))
        assertFalse(CheckInScheduler.isInQuietHours(12 * 60, cfg))
        assertFalse(CheckInScheduler.isInQuietHours(8 * 60, cfg))
    }

    @Test
    fun quietHours_disabledNeverBlocks() {
        val cfg = LocalScheduleConfig(quietHoursEnabled = false, quietStartMinutes = 0, quietEndMinutes = 23 * 60)
        assertFalse(CheckInScheduler.isInQuietHours(12 * 60, cfg))
    }

    @Test
    fun scheduler_returnsNullWhenAllModesDisabled() {
        val cfg = LocalScheduleConfig(
            randomCheckInsEnabled = false,
            fixedIntervalEnabled = false,
            customTimesMinutes = emptyList(),
        )
        assertNull(CheckInScheduler.computeNextTriggerMs(cfg))
    }

    @Test
    fun scheduler_respectsMinimumCooldownAndQuietHours() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val cfg = LocalScheduleConfig(
            randomCheckInsEnabled = true,
            randomPerDay = 4,
            fixedIntervalEnabled = true,
            intervalMinutes = 60,
            activeStartMinutes = 9 * 60,
            activeEndMinutes = 21 * 60,
            quietHoursEnabled = true,
            quietStartMinutes = 22 * 60,
            quietEndMinutes = 8 * 60,
            activeDays = listOf(1, 2, 3, 4, 5, 6, 7),
            lastPromptedMs = now,
        )
        val next = CheckInScheduler.computeNextTriggerMs(cfg, nowMs = now, random = Random(42))
        assertNotNull(next)
        assertTrue("Expected cooldown >= 25m", (next!! - now) >= 25 * 60_000L)
        val nextCal = Calendar.getInstance().apply { timeInMillis = next }
        val mins = nextCal.get(Calendar.HOUR_OF_DAY) * 60 + nextCal.get(Calendar.MINUTE)
        assertFalse(CheckInScheduler.isInQuietHours(mins, cfg))
    }

    @Test
    fun enumDeserialization_fallsBackSafelyOnUnknownValues() {
        assertEquals(AudienceType.MUTUALS, AudienceType.fromKey("unknown_value"))
        assertEquals(CheckInStatus.RESPONDED, CheckInStatus.fromKey("legacy"))
        assertEquals(FriendRequestStatus.PENDING, FriendRequestStatus.fromKey(null))
    }

    @Test
    fun freeTierEntitlements_enablesAllCoreCapabilities() {
        val provider = FreeTierEntitlementsProvider()
        FeatureCapability.entries.forEach { cap ->
            assertTrue("Expected $cap enabled in free v1", provider.isEnabled(cap))
        }
    }

    @Test
    fun timeFormatters_formatsDurationsAndMinutes() {
        assertEquals("09:05", TimeFormatters.formatMinutesOfDay(9 * 60 + 5))
        assertEquals("0:12", TimeFormatters.formatDurationMs(12_400L))
        assertEquals("1:05", TimeFormatters.formatDurationMs(65_000L))
    }
}
