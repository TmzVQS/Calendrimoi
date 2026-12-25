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

    /** Mêmes cas que `phrase.rs` de DomoTech (ordinateur) : phrase, titre, départ, lieu. */
    @Test fun deVilleAVille() {
        for ((s, title, from, to) in listOf(
            listOf("Dentiste de Lyon à Paris de 8h à 10h", "Dentiste", "Lyon", "Paris"),
            listOf("dentiste de lyon à paris de 8h à 10h", "Dentiste", "Lyon", "Paris"),
            listOf("Dentiste de 8h à 10h de Lyon à Paris", "Dentiste", "Lyon", "Paris"),
            listOf("Dentiste mardi 8h-10h de La Seyne-sur-Mer à Aix-en-Provence", "Dentiste", "La Seyne-sur-Mer", "Aix-en-Provence"),
            listOf("rdv d'aix en provence a nice demain 9h", "Rdv", "Aix en Provence", "Nice"),
            listOf("Réunion du Mans au Havre jeudi 9h", "Réunion", "Le Mans", "Le Havre"),
            listOf("Réunion de Lyon jusqu'à Paris demain", "Réunion", "Lyon", "Paris"),
            listOf("Dentiste de Belgentier-sur-Gapeau à Toulon", "Dentiste", "Belgentier-sur-Gapeau", "Toulon"),
            listOf("Train de Trifouilly à Paris demain 8h", "Train", "Trifouilly", "Paris"),
            listOf("Dentiste de Lyon à Paris en voiture mardi 9h", "Dentiste", "Lyon", "Paris"),
            listOf("Dentiste de chez moi à Nice mardi 9h", "Dentiste", "", "Nice"),
            listOf("dentiste à toulon mardi 9h", "Dentiste", "", "Toulon"),
            listOf("Anniversaire de Paul à Nice samedi", "Anniversaire de Paul", "", "Nice"),
            listOf("Anniversaire de Nancy à Paris samedi", "Anniversaire de Nancy", "", "Paris"),
            listOf("Rendez-vous Gare de Lyon à Paris 9h", "Rendez-vous Gare de Lyon", "", "Paris"),
            listOf("Appel avec l'équipe de Lyon à Paris 9h", "Appel avec l'équipe de Lyon", "", "Paris"),
            listOf("cours de piano à domicile mardi 10h", "Cours de piano à domicile", "", ""),
            listOf("circulation à sens unique mardi", "Circulation à sens unique", "", ""),
        )) {
            val r = p(s)
            assertEquals(s, listOf(title, from, to), listOf(r.title, r.departure, r.location))
        }
        val r = p("Dentiste de Lyon à Paris de 8h à 10h")
        assertEquals(LocalTime.of(8, 0), r.time); assertEquals(LocalTime.of(10, 0), r.endTime)
        assertEquals("car", p("Dentiste de Lyon à Paris en voiture mardi 9h").travelMode)
    }

    @Test fun ceSoirPourLaFinAussi() {
        val r = p("Cinéma de 8h à 10h ce soir")
        assertEquals(LocalTime.of(20, 0), r.time); assertEquals(LocalTime.of(22, 0), r.endTime)
    }
}
