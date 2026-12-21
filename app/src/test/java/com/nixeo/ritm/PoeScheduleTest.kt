package com.nixeo.ritm

import com.nixeo.ritm.lapka.LapkaPowerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class PoeScheduleTest {
    private val date = LocalDate.of(2026, 12, 18)

    /** Строка таблицы, как на сайте: off — получасы без света, sw — «час для перемикань». */
    private fun row(queue: String, off: Set<Int>, sw: Set<Int> = emptySet()): String = (0 until 48).joinToString("") { s ->
        val from = "%02d:%02d".format(s / 2, s % 2 * 30)
        val to = "%02d:%02d".format((s + 1) / 2, (s + 1) % 2 * 30)
        val state = when (s) {
            in off -> "«Вимкнено», електроенергія відсутня"
            in sw -> "Час, необхідний для перемикань. Електроенергії може не бути"
            else -> "«Увімкнено», електроенергія наявна"
        }
        """<td class="gpv-c" title="$queue: $from–$to — $state"></td>"""
    }

    // 4.2: без света 03:30–04:00 и 15:30–19:00, после каждого — полчаса на перемикання.
    private val off42 = setOf(7) + (31 until 38)
    private val html = "<table>" + row("4.2", off42, setOf(8, 38)) + row("1.1", setOf(0, 1)) + "</table>" +
        // Вторая (мобильная) таблица с другими данными — должна игнорироваться.
        "<table>" + row("4.2", (0 until 48).toSet()) + "</table>"

    @Test
    fun parsesFirstTableAndTreatsSwitchingAsPower() {
        val day = PoeSchedule.parse(html, date)!!
        assertEquals(setOf("4.2", "1.1"), day.queues.keys)
        val q = day.queues.getValue("4.2")
        assertEquals(off42, q.indices.filter { q[it] }.toSet())
    }

    @Test
    fun emptyOrForeignPageGivesNull() {
        assertNull(PoeSchedule.parse("", date))
        assertNull(PoeSchedule.parse("<div>Графік на цю дату ще не опубліковано</div>", date))
    }

    @Test
    fun buildsScheduleLikeLapka() {
        val day = PoeSchedule.parse(html, date)!!
        val now = ZonedDateTime.of(2026, 12, 18, 16, 10, 0, 0, KYIV_ZONE)
        val s = PoeSchedule.toSchedule("4.2", day, null, now)!!
        assertEquals(listOf("03:30" to "04:00", "15:30" to "19:00"), s.today.intervals.map { it.start to it.end })
        assertEquals(240, s.today.outageMinutes)
        assertEquals(LapkaPowerState.OFF, s.currentPower)
        assertEquals("15:30", s.currentInterval?.start)
        assertEquals("2026-12-18T19:00+02:00", s.nextChangeAt)
        // 03:00–04:00: первая половина со светом, вторая без — частичный час.
        assertEquals(LapkaPowerState.PARTIAL, s.today.hourlySlots[3])
        assertEquals(LapkaPowerState.OFF, s.today.hourlySlots[16])
        assertNull(s.tomorrow)
    }

    // Случай с телефона автора: вчера «Лапка» сохранила версию «на завтра» (то есть на сегодня) со временем
    // «из будущего». Свежий график облэнерго всё равно должен показываться на главной.
    @Test
    fun freshPoeBeatsYesterdaysFutureVersion() {
        val day = PoeSchedule.parse(html, date)!!
        val now = ZonedDateTime.of(2026, 12, 18, 16, 10, 0, 0, KYIV_ZONE)
        val schedule = PoeSchedule.toSchedule("4.2", day, null, now)!!
        val nowMs = System.currentTimeMillis()
        val load = com.nixeo.ritm.lapka.LapkaLoadResult(schedule, fromCache = false, lastSuccessfulAtMs = nowMs, lastCheckedAtMs = nowMs)
        val fresh = com.nixeo.ritm.lapka.LapkaScheduleMapper.toScheduleVersions(load).first()
        val stale = fresh.copy(
            dayKey = "tomorrow",
            queues = mapOf("4.2" to List(48) { SlotState.OUT }),
            updatedAtEpochMillis = nowMs + 10 * 3600_000L
        )
        val mapped = com.nixeo.ritm.lapka.LapkaScheduleMapper.toScheduleVersions(load, listOf(stale))
        val merged = ScheduleRepository.mergeVersions(mapped, listOf(stale), date)
        assertEquals(fresh.queues, latestFor(merged, "4.2", date)!!.queues)
    }
}
