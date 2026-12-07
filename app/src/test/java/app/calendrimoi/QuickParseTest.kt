package app.calendrimoi

import app.calendrimoi.data.Holidays
import app.calendrimoi.data.Event
import app.calendrimoi.data.Ics
import app.calendrimoi.data.QuickParse
import app.calendrimoi.data.Rrule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Référence : vendredi 4 décembre 2026, 14 h. */
class QuickParseTest {
    private val now = LocalDateTime.of(2026, 12, 4, 14, 0)
    private fun p(s: String) = QuickParse.parse(s, now)
    private fun d(m: Int, day: Int, y: Int = 2026) = LocalDate.of(y, m, day)

    // ---- Les exemples de la demande ----
    @Test fun dentisteLundi() {
        val r = p("Allez au dentiste Lundi")
        assertEquals("Allez au dentiste", r.title)
        assertEquals(d(12, 7), r.date)
        assertNull(r.time)
    }
    @Test fun mardiNeufTrente() {
        val r = p("Mardi à 9h30")
        assertEquals(d(12, 8), r.date)
        assertEquals(LocalTime.of(9, 30), r.time)
        assertEquals("", r.title)
    }
    @Test fun dentisteMardiNeufTrente() {
        val r = p("dentiste mardi à 9h30")
        assertEquals("Dentiste", r.title); assertEquals(d(12, 8), r.date); assertEquals(LocalTime.of(9, 30), r.time)
    }
    @Test fun mardi22CeMois() {
        val r = p("Dentiste Mardi 22")
        assertEquals(d(12, 22), r.date)
        assertEquals("Dentiste", r.title)
    }
    @Test fun vendredi22MoisProchainPrecise() {
        val r = p("Coiffeur vendredi 22")
        assertEquals(d(1, 22, 2027), r.date)
        assertTrue("doit préciser que c'est le mois prochain : ${r.hints}", r.hints.any { "janvier" in it.lowercase() })
    }
    @Test fun lundi22() {
        assertEquals(d(2, 22, 2027), p("Réunion lundi 22").date)
    }
    @Test fun rendezVousLeLundi() {
        for (s in listOf("Rendez-vous le lundi", "Rendez-vous lundi", "rendez-vous ce lundi", "Rendez-vous lundi prochain")) {
            val r = p(s)
            assertEquals(s, d(12, 7), r.date)
            assertEquals(s, "Rendez-vous", r.title)
        }
    }
    @Test fun rendezVousDate() {
        assertEquals(d(12, 15), p("rendez-vous 15/12").date)
        assertEquals(d(12, 15), p("rendez-vous le 15 décembre").date)
        assertEquals(d(1, 3, 2027), p("rendez-vous le 3 janvier").date)
        assertEquals(d(12, 22), p("rendez-vous le 22").date)
        assertEquals(d(1, 2, 2027), p("rendez-vous le 2").date)
    }

    // ---- Autres formes ----
    @Test fun relatifs() {
        assertEquals(d(12, 5), p("Appeler maman demain").date)
        assertEquals(d(12, 6), p("Courses après-demain").date)
        assertEquals(d(12, 14), p("Bilan dans 10 jours").date)
        val soir = p("Appeler maman demain soir")
        assertEquals(d(12, 5), soir.date); assertNotNull(soir.time)
    }
    @Test fun momentEtHeure() {
        val a = p("Cinéma ce soir 20h45")
        assertEquals("Cinéma", a.title); assertEquals(d(12, 4), a.date); assertEquals(LocalTime.of(20, 45), a.time)
        val b = p("Dîner ce soir à 8h")
        assertEquals("Dîner", b.title); assertEquals(LocalTime.of(20, 0), b.time)
        val c = p("Réunion demain matin 9h")
        assertEquals("Réunion", c.title); assertEquals(d(12, 5), c.date); assertEquals(LocalTime.of(9, 0), c.time)
    }
    @Test fun corrections() {
        val a = p("Déjeuner avec Marc vendredi midi")
        assertEquals("Déjeuner avec Marc", a.title); assertEquals(d(12, 11), a.date); assertEquals(LocalTime.NOON, a.time)
        val k = p("Kiné lundi et jeudi à 8h")
        assertEquals("Kiné", k.title); assertEquals(d(12, 7), k.date); assertTrue(k.hints.isNotEmpty())
        val g = p("Garde alternée un week-end sur deux")
        assertEquals("Garde alternée", g.title); assertEquals(d(12, 5), g.date); assertEquals(d(12, 6), g.endDate)
        assertEquals("FREQ=WEEKLY;INTERVAL=2", g.rrule?.format())
    }
    @Test fun heuresSansDate() {
        val r = p("Réunion à 16h")
        assertEquals(d(12, 4), r.date); assertEquals(LocalTime.of(16, 0), r.time)
        assertEquals(d(12, 5), p("Réveil à 8h").date) // déjà passé : demain
    }
    @Test fun plage() {
        val r = p("Sport mardi de 18h à 19h30")
        assertEquals(LocalTime.of(18, 0), r.time); assertEquals(LocalTime.of(19, 30), r.endTime); assertEquals("Sport", r.title)
    }
    @Test fun repetition() {
        val r = p("Sport tous les lundis 18h")
        assertNotNull(r.rrule); assertEquals(LocalTime.of(18, 0), r.time); assertEquals("Sport", r.title)
        assertEquals(d(12, 7), r.date)
    }
    @Test fun plusieursJours() {
        val r = p("Vacances du 21 au 27 décembre")
        assertEquals(d(12, 21), r.date); assertEquals(d(12, 27), r.endDate); assertEquals("Vacances", r.title)
    }
    @Test fun lieu() {
        val r = p("Réunion jeudi 10h @ Salle B")
        assertEquals("Salle B", r.location); assertEquals(d(12, 10), r.date); assertEquals("Réunion", r.title)
    }
    @Test fun sansDateResteTitre() {
        val r = p("Acheter du pain")
        assertEquals("Acheter du pain", r.title); assertNull(r.date)
    }
    @Test fun noel() { assertEquals(d(12, 25), p("Repas de Noël").date.let { it ?: p("Repas à noël").date }) }

    // ---- Répétitions, fériés, iCal ----
    @Test fun rruleHebdo() {
        val r = Rrule.parse("FREQ=WEEKLY;BYDAY=MO,WE")!!
        val ds = r.dates(d(12, 7), d(12, 1), d(12, 20))
        assertEquals(listOf(d(12, 7), d(12, 9), d(12, 14), d(12, 16)), ds)
        assertEquals("FREQ=WEEKLY;BYDAY=MO,WE", r.format())
    }
    @Test fun rruleMensuelDernierVendredi() {
        val r = Rrule.parse("FREQ=MONTHLY;BYDAY=-1FR;COUNT=3")!!
        assertEquals(listOf(d(12, 25), d(1, 29, 2027), d(2, 26, 2027)), r.dates(d(12, 25), d(12, 1), d(12, 31, 2027)))
    }
    @Test fun paques() {
        assertEquals(LocalDate.of(2027, 3, 28), Holidays.easter(2027))
        assertEquals(11, Holidays.of(2027).size)
    }
    @Test fun icsAllerRetour() {
        val zone = ZoneId.of("Europe/Paris")
        val e = Event(calendarId = 1, title = "Dentiste, contrôle ; détartrage", location = "Cabinet", start = LocalDateTime.of(2026, 12, 8, 9, 30),
            end = LocalDateTime.of(2026, 12, 8, 10, 0), rrule = "FREQ=WEEKLY;COUNT=4", exdates = setOf(d(12, 15)), reminders = listOf(30))
        val all = Event(calendarId = 1, title = "Vacances", allDay = true, start = d(12, 21).atStartOfDay(), end = d(12, 28).atStartOfDay())
        val text = Ics.write("Test", listOf(e, all), zone)
        val back = Ics.parse(text, zone)
        assertEquals("Test", back.name)
        assertEquals(2, back.events.size)
        val e2 = back.events.first { !it.allDay }
        assertEquals(e.title, e2.title); assertEquals(e.start, e2.start); assertEquals(e.end, e2.end)
        assertEquals(e.uid, e2.uid); assertEquals(e.exdates, e2.exdates); assertEquals(listOf(30), e2.reminders)
        assertEquals("FREQ=WEEKLY;COUNT=4", e2.rrule)
        val a2 = back.events.first { it.allDay }
        assertEquals(all.start, a2.start); assertEquals(all.end, a2.end)
    }
}
