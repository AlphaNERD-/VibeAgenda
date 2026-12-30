package com.example.ai_agenda_widget

import java.util.Calendar

fun main() {
    val today = Calendar.getInstance().apply { set(2026, Calendar.MARCH, 2) }
    fun event(name: String, from: Int, to: Int) = mapOf(
        "eventId" to 42L, "begin" to from.toLong(), "end" to to.toLong(),
        "title" to name, "from" to "2026-03-0$from", "to" to "2026-03-0$to",
        "time" to "09:00", "color" to 123
    )
    val events = listOf(event("Vorbei", 1, 1), event("Reise", 1, 4), event("Heute", 2, 2),
        event("Kurs", 3, 5), event("Treffen", 4, 4), event("Danach", 6, 6), event("Später", 7, 7))
    val rows = agendaRows(events, 5, today)
    check(rows.filter { it.time.isNotEmpty() }.map { it.title } == listOf(
        "Reise", "Heute", "Kurs", "Treffen", "Danach"))
    check(rows.filter { it.range.isNotEmpty() }.map { it.range } ==
        listOf("01.03. – 04.03.", "03.03. – 05.03."))
    check(rows.all { it.position == Position.SINGLE })
    val group = agendaRows(List(3) { event("Termin $it", 2, 2) }, 1, today)
    check(group.drop(1).map { it.position } == listOf(Position.FIRST, Position.MIDDLE, Position.LAST))
    check(rows.mapNotNull { it.occurrence }.map { it.begin } == listOf(1L, 2L, 3L, 4L, 6L))
    check(rows.count { it.title == "Mehrtägig" } == 2)
    check(agendaRows(List(150) { event("Termin $it", 2, 2) }, 1, today).last().title == "Termin 149")
    check(agendaRows(emptyList(), 1, today).single().title == "Keine anstehenden Termine")
}
