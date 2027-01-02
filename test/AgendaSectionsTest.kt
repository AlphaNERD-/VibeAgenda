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
    check(rows.first().title.startsWith("Heute · ") && !rows.first().heading)
    check(rows.drop(1).filter { it.occurrence == null }.all { it.heading })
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

    // Reproduce the long scroll from December 2026 into autumn 2027.
    val start = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 31) }
    fun holiday(name: String, from: String, to: String = from) =
        event(name, 1, 1) + mapOf("from" to from, "to" to to, "time" to "Ganztägig")
    val holidays = List(150) { holiday("Termin $it", "2026-12-31") } + listOf(
        holiday("Ferien", "2027-10-23", "2027-11-06"),
        holiday("Reformationstag (§)", "2027-10-31"),
        holiday("Allerheiligen (§)", "2027-11-01")
    )
    val tail = agendaRows(holidays, 365, start).takeLast(4)
    check(tail[0].title.contains("31. Okt") && tail[0].time.isEmpty())
    check(tail[1].title == "Reformationstag (§)" && tail[1].time == "Ganztägig")
    check(tail[2].title.contains("1. Nov") && tail[2].time.isEmpty())
    check(tail[3].title == "Allerheiligen (§)" && tail[3].time == "Ganztägig")

    val dates = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT)
    val day = start.clone() as Calendar
    val year = List(366) { i ->
        holiday("Tag $i", dates.format(day.time)).also { day.add(Calendar.DATE, 1) }
    }
    val complete = agendaRows(year, 365, start)
    check(complete.needsCompactText())
    check(!complete.take(10).needsCompactText())
    check(complete.mapNotNull { if (it.occurrence != null) it.title else null } ==
        List(365) { "Tag $it" })

    val berlin = java.util.TimeZone.getTimeZone("Europe/Berlin")
    fun midnight(month: Int, date: Int) = Calendar.getInstance(berlin).apply {
        clear()
        set(2027, month, date, 0, 0)
    }
    for ((day, hours) in listOf(midnight(Calendar.MARCH, 28) to 23,
                               midnight(Calendar.OCTOBER, 31) to 25,
                               midnight(Calendar.DECEMBER, 31) to 24)) {
        val next = nextMidnight(day)
        check(next - day.timeInMillis == hours * 3600000L)
        val tomorrow = Calendar.getInstance(berlin).apply { timeInMillis = next }
        check(dayKey(day) != dayKey(tomorrow))
        check(tomorrow.get(Calendar.HOUR_OF_DAY) == 0)
    }
}
