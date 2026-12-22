package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ui.MoonPhase
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class MoonTest {
    private fun at(s: String) = MoonPhase.of(Instant.parse(s).toEpochMilli())

    @Test fun phases() {
        // полнолуние 15.12.2024 09:02 UTC, новолуние 30.12.2024 22:27 UTC, первая четверть 8.12.2024 15:26 UTC
        assertTrue(at("2024-12-15T09:02:00Z").illum > 0.98)
        assertTrue(at("2024-12-30T22:27:00Z").illum < 0.02)
        val q = at("2024-12-08T15:26:00Z")
        assertTrue(q.illum in 0.4..0.6 && q.waxing)
        val last = at("2024-12-22T22:18:00Z")
        assertTrue(last.illum in 0.4..0.6 && !last.waxing)
    }
}
