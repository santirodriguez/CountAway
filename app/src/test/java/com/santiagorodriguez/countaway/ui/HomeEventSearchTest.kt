package com.santiagorodriguez.countaway.ui

import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HomeEventSearchTest {
    private val events = listOf("Viaje a Roma", "Cumpleaños", "Viaje a Lima", "ガイド", "ガラス", "Galería Roma")
        .mapIndexed { index, title ->
            CountdownEvent(index.toString(), title, LocalDate.of(2026, 12, 16), EventType.EVENT, createdAt = Instant.EPOCH)
        }

    @Test fun matchesAllWordsInAnyOrderWithoutChangingEventOrder() {
        assertEquals(listOf("Viaje a Roma"), matches("Roma   via"))
        assertEquals(listOf("Viaje a Roma", "Galería Roma"), matches("roma"))
        assertEquals(listOf("Cumpleaños"), matches("CUMPLEANOS"))
    }

    @Test fun preservesMeaningfulJapaneseVoicingMarks() {
        assertEquals(listOf("ガイド", "ガラス"), matches("カ\u3099"))
        assertEquals(emptyList<String>(), matches("カ"))
    }

    @Test fun whitespaceOnlyReturnsTheOriginalList() {
        assertSame(events, HomeEventSearch.filter(events, HomeEventSearch.tokens("　 \t")))
    }

    private fun matches(query: String) =
        HomeEventSearch.filter(events, HomeEventSearch.tokens(query)).map { it.title }
}
