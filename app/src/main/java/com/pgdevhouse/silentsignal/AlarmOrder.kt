package com.pgdevhouse.silentsignal

/** Display order is deliberately independent of alarm IDs, deadlines, and scheduler state. */
internal fun normalizedAlarmOrder(saved: List<Int>, current: List<Int>): List<Int> {
    val remaining = current.toMutableSet()
    return saved.filter { remaining.remove(it) } + remaining.sorted()
}

internal fun moveAlarmToIndex(order: List<Int>, id: Int, targetIndex: Int): List<Int> {
    if (id !in order) return order
    val result = order.filterNot { it == id }.toMutableList()
    result.add(targetIndex.coerceIn(0, result.size), id)
    return result
}

internal fun dragTargetIndex(order: List<Int>, draggedId: Int, draggedCenter: Float,
                             cardCenters: Map<Int, Float>): Int =
    order.filterNot { it == draggedId }.count { id ->
        cardCenters[id]?.let { it < draggedCenter } == true
    }

/** Android Calendar recurrence bits remain Sunday=0 through Saturday=6.
 * Only presentation order changes; no saved weekday mask needs migration.
 */
internal data class RepeatDay(val shortName: String, val fullName: String, val bit: Int)
internal val repeatDayRows = listOf(
    listOf(RepeatDay("Mon", "Monday", 1 shl 1), RepeatDay("Tue", "Tuesday", 1 shl 2),
        RepeatDay("Wed", "Wednesday", 1 shl 3), RepeatDay("Thu", "Thursday", 1 shl 4),
        RepeatDay("Fri", "Friday", 1 shl 5)),
    listOf(RepeatDay("Sat", "Saturday", 1 shl 6), RepeatDay("Sun", "Sunday", 1 shl 0))
)
