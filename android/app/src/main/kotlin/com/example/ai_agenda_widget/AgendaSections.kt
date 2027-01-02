package com.example.ai_agenda_widget

import java.text.SimpleDateFormat
import java.util.*

internal data class Occurrence(val id: Long, val begin: Long, val end: Long)

private fun occurrence(event: Map<String, Any>) = Occurrence(
    event["eventId"] as Long, event["begin"] as Long, event["end"] as Long
)

internal enum class Position { SINGLE, FIRST, MIDDLE, LAST }

internal data class Row(
    val title: String,
    val time: String = "",
    val color: Int = 0,
    val occurrence: Occurrence? = null,
    val range: String = "",
    val position: Position = Position.SINGLE,
    val heading: Boolean = false
)

internal fun agendaRows(events: List<Map<String, Any>>, days: Int,
                        today: Calendar = Calendar.getInstance()): List<Row> = buildList {
    val date = today.clone() as Calendar
    val iso = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    val label = SimpleDateFormat("EEE, d. MMM", Locale.GERMAN)
    val short = SimpleDateFormat("dd.MM.", Locale.GERMAN)
    val first = iso.format(date.time)
    // Ongoing events appear once under today, retaining their original date range.
    val byDay = events.filter { it["to"].toString() >= first }
        .groupBy { maxOf(first, it["from"].toString()) }
    repeat(days) { index ->
        val entries = byDay[iso.format(date.time)].orEmpty()
        if (entries.isNotEmpty()) {
            add(Row((if (index == 0) "Heute · " else "") + label.format(date.time), heading = index != 0))
            val (multi, single) = entries.partition { it["from"] != it["to"] }
            for (group in listOf(multi, single)) {
                if (group.isEmpty()) continue
                val extended = group === multi
                if (extended) add(Row("Mehrtägig", heading = true))
                group.forEachIndexed { i, event ->
                    val range = if (!extended) "" else listOf("from", "to").joinToString(" – ") {
                        short.format(iso.parse(event[it].toString())!!)
                    }
                    val position = when {
                        group.size == 1 -> Position.SINGLE
                        i == 0 -> Position.FIRST
                        i == group.lastIndex -> Position.LAST
                        else -> Position.MIDDLE
                    }
                    add(Row(event["title"].toString(), event["time"].toString(),
                        event["color"] as Int, occurrence(event), range, position))
                }
            }
        }
        date.add(Calendar.DATE, 1)
    }
    if (isEmpty()) add(Row("Keine anstehenden Termine"))
}

// Android can stop collecting RemoteViews once their combined parcel is full.
// Switch the whole list together so typography stays consistent while scrolling.
internal fun List<Row>.needsCompactText(): Boolean = size > 40

// Advance the local date, including days that are 23 or 25 hours long.
internal fun nextMidnight(now: Calendar): Long = (now.clone() as Calendar).apply {
    add(Calendar.DATE, 1)
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

internal fun dayKey(now: Calendar = Calendar.getInstance()) =
    "${now.timeZone.id}/${now.get(Calendar.YEAR)}/${now.get(Calendar.DAY_OF_YEAR)}"
