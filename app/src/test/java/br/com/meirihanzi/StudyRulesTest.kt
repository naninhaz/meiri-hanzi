package br.com.meirihanzi

import org.junit.Assert.*
import org.junit.Test

class StudyRulesTest {
    @Test fun normalizationAndSynonyms() {
        assertTrue(Answers.accepts("  ÁGUA! ", listOf("água")))
        assertTrue(Answers.accepts("GENTE", listOf("pessoa", "gente")))
        assertTrue(Answers.accepts("SER   HUMANO", listOf("ser humano")))
        assertTrue(Answers.accepts("1", listOf("um", "1")))
        assertFalse(Answers.accepts("mar", listOf("água")))
    }

    @Test fun typoToleranceIsRestricted() {
        assertTrue(Answers.accepts("pesoas", listOf("pessoas")))
        assertTrue(Answers.accepts("montnha", listOf("montanha")))
        assertTrue(Answers.accepts("motnanha", listOf("montanha")))
        assertFalse(Answers.accepts("filha", listOf("folha"), setOf("filha")))
        assertFalse(Answers.accepts("comer", listOf("beber"), setOf("comer", "beber")))
        assertFalse(Answers.accepts("lua", listOf("rua")))
        assertFalse(Answers.accepts("gato", listOf("gata")))
    }

    @Test fun spacedReviewAdvancesAndRestarts() {
        assertEquals(1 to 201L, Schedule.next(0, true, 200))
        assertEquals(2 to 202L, Schedule.next(1, true, 200))
        assertEquals(4 to 207L, Schedule.next(3, true, 200))
        assertEquals(0 to 201L, Schedule.next(4, false, 200))
        assertEquals(7 to 260L, Schedule.next(7, true, 200))
    }

    @Test fun statisticsSeparateFirstGuessesAndRecall() {
        val rows = listOf(
            Attempt("1", "水", 1, "rio", "wrong", false),
            Attempt("2", "水", 2, "água", "correct", true),
            Attempt("3", "火", 3, "fogo", "correct", true),
            Attempt("4", "火", 4, "", "skip", true)
        )
        val day = DayStats(rows, 1, 2)
        assertEquals(0, percentage(day.guesses))
        assertEquals(100, percentage(day.reviews))
        assertEquals(3, day.answered.size)
        assertEquals(1, day.errors)
        assertNull(percentage(listOf(rows.last())))
    }

    @Test fun streakHandlesDisjointAndUnsortedDays() {
        assertEquals(2 to 3, streak(listOf(4, 2, 3, 9, 10, 10), 11))
        assertEquals(0 to 3, streak(listOf(4, 2, 3, 9, 10), 13))
    }
}
