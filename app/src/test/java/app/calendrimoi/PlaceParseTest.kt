package app.calendrimoi

import app.calendrimoi.data.QuickParse
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Lieu, départ, façon d'y aller, et tournures d'heure. Référence : lundi 14 décembre 2026, 20 h. */
class PlaceParseTest {
    private val now = LocalDateTime.of(2026, 12, 14, 20, 0)
    private fun p(s: String) = QuickParse.parse(s, now)

    @Test fun lieuEtDepart() {
        val r = p("Réunion à Nice jeudi 9h depuis Hyères")
        assertEquals("Réunion", r.title); assertEquals("Nice", r.location); assertEquals("Hyères", r.departure)
        assertEquals(LocalDate.of(2026, 12, 17), r.date); assertEquals(LocalTime.of(9, 0), r.time)
    }

    @Test fun nomsComposes() {
        val r = p("Mariage à Aix-en-Provence samedi 15h en partant de La Seyne-sur-Mer")
        assertEquals("Aix-en-Provence", r.location); assertEquals("La Seyne-sur-Mer", r.departure); assertEquals("Mariage", r.title)
    }

    @Test fun departEnMinuscules() {
        val r = p("Rendez-vous le 18 décembre a 14h30 a Marseille depuis hyeres")
        assertEquals("Marseille", r.location); assertEquals("hyeres", r.departure); assertEquals("Rendez-vous", r.title)
    }

    @Test fun depuisIci() = assertEquals("Ma position", p("Rdv à Toulon mardi 10h depuis ici").departure)

    @Test fun modes() {
        assertEquals("bike", p("Kiné à vélo mardi 18h à Toulon").travelMode)
        assertEquals("foot", p("Boulangerie à pied à Hyères").travelMode)
        // Sans lieu ni départ, « à pied » fait partie du titre
        val r = p("Course à pied dimanche 9h")
        assertEquals("Course à pied", r.title); assertEquals("", r.travelMode)
    }

    @Test fun feteNestPasUnLieu() {
        val r = p("Repas à Noël")
        assertEquals("", r.location); assertEquals(LocalDate.of(2026, 12, 25), r.date)
    }

    @Test fun chezQuelquUn() = assertEquals("Dîner chez Paul", p("Dîner chez Paul à Nice samedi 20h").title)

    @Test fun heuresEnToutesLettres() {
        assertEquals(LocalTime.of(15, 0), p("Rendez-vous vendredi à 15 heures").time)
        val r = p("Dentiste à 9 heures 30 mardi")
        assertEquals(LocalTime.of(9, 30), r.time); assertEquals("Dentiste", r.title)
    }

    @Test fun dateAvecTiret() {
        val r = p("Rdv 16-12 10h")
        assertEquals(LocalDate.of(2026, 12, 16), r.date); assertEquals("Rdv", r.title)
    }
}
