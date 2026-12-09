package dev.wiserlocal.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** Homes with only plugs (no whole-home meter) get 0 for every cloud total; the devices' figures count instead. */
class EnergyTotalsTest {

    private val day = LocalDate.of(2026, 12, 8)
    private val plug = EnergyLoad("PowerTag", "uuid", "SmartPlug")

    private fun history(totalKwh: Double?, vararg kwh: Double) = LoadHistory(
        EnergyRange.DAY, day, listOf(plug),
        kwh.mapIndexed { h, v -> LoadPeriod(day.atTime(h, 0), listOf(v), v) },
        totalKwh, estimated = false,
    )

    @Test
    fun historyTotalIsNeverBelowTheDevices() {
        assertEquals(0.1, history(0.0, 0.02, 0.05, 0.03).total, 1e-9)
        assertEquals(2.5, history(2.5, 0.02, 0.05).total, 1e-9)
    }

    @Test
    fun liveWithoutMeterUsesTheDevices() {
        val live = LiveEnergy(
            totalKw = 0.0, gridKw = null, todayKwh = 0.0,
            loads = listOf(LiveLoad("PowerTag", "SmartPlug", 0.082)),
            hourly = listOf(LocalDateTime.of(2026, 12, 8, 0, 0) to 0.0),
        )
        assertTrue(live.noMeter)
        assertEquals(0.082, live.nowKw, 1e-9)
        val filled = live.withToday(history(0.0, 0.0, 0.04, 0.03))
        assertEquals(0.07, filled.todayKwh!!, 1e-9)
        assertEquals(listOf(0.0, 0.04, 0.03), filled.hourly.map { it.second })
    }
}
