package app.calendrimoi

import app.calendrimoi.data.Habit
import app.calendrimoi.data.QuickParse
import app.calendrimoi.data.withHabit
import app.calendrimoi.net.Travel
import app.calendrimoi.ui.leaveAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Référence : vendredi 4 décembre 2026, 14 h. */
class HabitTravelTest {
    private val now = LocalDateTime.of(2026, 12, 4, 14, 0)
    private fun habit(time: LocalTime?, weekdays: Map<DayOfWeek, Int>, allDay: Boolean = false) =
        Habit("Dentiste", weekdays.values.sum(), now.minusDays(7), 60, allDay, "", 1, emptyList(), time, weekdays)

    @Test fun usualTimeIsApplied() {
        val (p, from) = QuickParse.parse("Dentiste", now).withHabit(habit(LocalTime.of(9, 30), mapOf(DayOfWeek.TUESDAY to 1)), now)
        assertEquals(LocalTime.of(9, 30), p.time)
        // Un seul mardi : pas assez pour deviner le jour ; 9h30 est passé → demain
        assertEquals(LocalDate.of(2026, 12, 5), p.date)
        assertEquals(listOf("9h30"), from)
    }

    @Test fun typedTimeWins() {
        val (p, from) = QuickParse.parse("Dentiste mardi à 11h", now).withHabit(habit(LocalTime.of(9, 30), mapOf(DayOfWeek.TUESDAY to 4)), now)
        assertEquals(LocalTime.of(11, 0), p.time)
        assertEquals(LocalDate.of(2026, 12, 8), p.date)
        assertTrue(from.isEmpty())
    }

    @Test fun usualDayIsPredicted() {
        val (p, from) = QuickParse.parse("Sport", now).withHabit(habit(LocalTime.of(18, 0), mapOf(DayOfWeek.MONDAY to 5, DayOfWeek.FRIDAY to 1)), now)
        assertEquals(LocalDate.of(2026, 12, 7), p.date)
        assertEquals(LocalTime.of(18, 0), p.time)
        assertEquals(listOf("le lundi", "18h"), from)
    }

    @Test fun usualDayTodayOnlyIfNotPassed() {
        val h = habit(LocalTime.of(9, 0), mapOf(DayOfWeek.FRIDAY to 4))
        assertEquals(LocalDate.of(2026, 12, 11), QuickParse.parse("Sport", now).withHabit(h, now).first.date)
        val h2 = habit(LocalTime.of(18, 0), mapOf(DayOfWeek.FRIDAY to 4))
        assertEquals(LocalDate.of(2026, 12, 4), QuickParse.parse("Sport", now).withHabit(h2, now).first.date)
    }

    @Test fun allDayHabitKeepsAllDay() {
        val (p, _) = QuickParse.parse("Anniversaire", now).withHabit(habit(null, mapOf(DayOfWeek.MONDAY to 1), allDay = true), now)
        assertNull(p.time)
    }

    @Test fun departureTime() {
        assertEquals(LocalDateTime.of(2026, 12, 8, 12, 5), leaveAt(LocalDateTime.of(2026, 12, 8, 14, 0), 112))
    }

    @Test fun crowFliesHyeresNice() {
        val t = Travel.crowFlies(Travel.Place(43.1204, 6.1286, "Hyères"), Travel.Place(43.7102, 7.2620, "Nice"))
        // ≈ 111 km à vol d'oiseau → ≈ 145 km, ≈ 2 h
        assertTrue(t.km in 135..155)
        assertTrue(t.minutes in 110..135)
    }
}
