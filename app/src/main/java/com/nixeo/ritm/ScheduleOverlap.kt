package com.nixeo.ritm

/** Состояние получаса при сравнении двух графиков. */
enum class OverlapState {
    /** Свет есть у обоих. */
    BOTH_ON,
    /** Свет только по первому графику. */
    ONLY_FIRST,
    /** Свет только по второму графику. */
    ONLY_SECOND,
    /** Света нет ни у кого. */
    BOTH_OUT,
    /** Хотя бы в одном графике «возможно отключение»: точно сказать нельзя. */
    UNKNOWN
}

/** Отрезок общего состояния: слоты [startSlot, endSlot). */
data class OverlapRun(val state: OverlapState, val startSlot: Int, val endSlot: Int) {
    val durationMinutes: Int get() = (endSlot - startSlot) * 30
    val startText: String get() = slotToTime(startSlot)
    val endText: String get() = slotToTime(endSlot)
}

data class ScheduleOverlap(
    val slots: List<OverlapState>,
    val runs: List<OverlapRun>
) {
    /** Окна, когда свет есть у обоих. */
    val bothOn: List<OverlapRun> get() = runs.filter { it.state == OverlapState.BOTH_ON }
    val bothOnMinutes: Int get() = bothOn.sumOf { it.durationMinutes }
    val bothOutMinutes: Int get() = runs.filter { it.state == OverlapState.BOTH_OUT }.sumOf { it.durationMinutes }
    val longestBothOn: OverlapRun? get() = bothOn.maxByOrNull { it.durationMinutes }
    val hasOverlap: Boolean get() = bothOn.isNotEmpty()

    /** Ближайшее (текущее или следующее) окно, когда свет есть у обоих; null — сегодня таких больше нет. */
    fun nextBothOn(fromSlot: Int): OverlapRun? = bothOn.firstOrNull { it.endSlot > fromSlot }
}

/**
 * Сравнение двух графиков по получасам: когда свет есть у обоих, у одного или ни у кого.
 * Пригодится, чтобы понять, когда зарядиться у родителей или созвониться с теми, у кого тоже есть свет.
 */
object ScheduleOverlapCalc {
    fun compare(first: List<SlotState>, second: List<SlotState>): ScheduleOverlap {
        val a = normalizeSlots(first)
        val b = normalizeSlots(second)
        val slots = List(SLOTS_PER_DAY) { i -> stateOf(a[i], b[i]) }
        val runs = mutableListOf<OverlapRun>()
        var start = 0
        for (i in 1..SLOTS_PER_DAY) {
            if (i == SLOTS_PER_DAY || slots[i] != slots[start]) {
                runs += OverlapRun(slots[start], start, i)
                start = i
            }
        }
        return ScheduleOverlap(slots, runs)
    }

    private fun stateOf(a: SlotState, b: SlotState): OverlapState = when {
        a == SlotState.MAYBE || b == SlotState.MAYBE -> OverlapState.UNKNOWN
        a == SlotState.ON && b == SlotState.ON -> OverlapState.BOTH_ON
        a == SlotState.ON -> OverlapState.ONLY_FIRST
        b == SlotState.ON -> OverlapState.ONLY_SECOND
        else -> OverlapState.BOTH_OUT
    }
}
