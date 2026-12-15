package app.calendrimoi

import app.calendrimoi.data.Fmt
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class RelativeTimeTest {
    private val start = LocalDateTime.of(2026, 12, 15, 8, 55)
    private val end = start.plusHours(1)
    private fun rel(now: LocalDateTime) = Fmt.relative(start, end, false, now)

    @Test fun reminderFiredJustAfterTheMinuteReadsFiveMinutes() {
        // Le rappel « 5 min avant » part à 8h50:00 plus quelques ms
        assertEquals("Dans 5 min", rel(LocalDateTime.of(2026, 12, 15, 8, 50, 0, 3_000_000)))
        assertEquals("Dans 5 min", rel(LocalDateTime.of(2026, 12, 15, 8, 50, 3)))
    }

    @Test fun roundsUpPartialMinutes() {
        assertEquals("Dans 15 min", rel(LocalDateTime.of(2026, 12, 15, 8, 40)))
        assertEquals("Dans 1 min", rel(LocalDateTime.of(2026, 12, 15, 8, 54, 20)))
        assertEquals("Maintenant", rel(LocalDateTime.of(2026, 12, 15, 8, 54, 45)))
        assertEquals("En cours", rel(start))
    }

    @Test fun hours() {
        assertEquals("Dans 1 h", rel(LocalDateTime.of(2026, 12, 15, 7, 55)))
        assertEquals("Dans 1 h", rel(LocalDateTime.of(2026, 12, 15, 7, 55, 30)))
        assertEquals("Dans 1 h 30", rel(LocalDateTime.of(2026, 12, 15, 7, 25)))
    }
}
