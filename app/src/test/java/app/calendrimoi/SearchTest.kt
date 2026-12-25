package app.calendrimoi

import app.calendrimoi.data.Event
import app.calendrimoi.data.Holidays
import app.calendrimoi.data.matches
import app.calendrimoi.data.searchWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class SearchTest {
    private val start = LocalDateTime.of(2026, 12, 29, 9, 0)
    private fun e(title: String, location: String = "", notes: String = "") = Event(calendarId = 1, title = title, location = location, notes = notes, start = start, end = start.plusHours(1))
    private fun found(q: String, e: Event) = searchWords(q).let { it.isNotEmpty() && e.matches(it) }

    /** Chaque jour férié se trouve par son nom entier, par son début, sans accents, et avec l'apostrophe du clavier. */
    @Test fun joursFeries() {
        for ((_, name) in Holidays.of(2027)) {
            val h = e(name)
            for (q in listOf(name, name.take(3), name.uppercase(), name.replace('\'', '’'), " $name ", name.replace("é", "e").replace("ë", "e").replace("â", "a").replace("ô", "o")))
                assertTrue("« $q » doit trouver « $name »", found(q, h))
        }
        assertTrue(found("Jou", e("Jour de l'an"))); assertTrue(found("jour de lan".replace("lan", "l an"), e("Jour de l'an")))
        assertFalse(found("Jour de l'an", e("Noël")))
    }

    @Test fun rendezVous() {
        val d = e("Dentiste", "Nice", "Apporter la radio")
        for (q in listOf("den", "DENTISTE", "nice", "dentiste nice", "nice dentiste", "radio", "Dentiste, Nice")) assertTrue(q, found(q, d))
        for (q in listOf("", "d", "'", "dentiste lyon")) assertFalse(q, found(q, d))
        assertEquals(listOf("jour", "de", "l", "an"), searchWords("Jour de l’an"))
    }
}
