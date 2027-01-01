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

    @Test fun archivedMatchesCombineTitlesAndTagsAtTheCollectionLimit() {
        val items = List(10000) { index ->
            events.first().copy(id = index.toString(), archived = index % 2 == 0,
                tagIds = setOf("tag-" + index % 100), note = "secret")
        }
        val tags = (0 until 100).associate { "tag-$it" to if (it == 98) "Café 東京" else "Other" }
        fun archived(query: String) = HomeEventSearch.filter(items, HomeEventSearch.tokens(query), tags, archive = true)
        assertEquals(100, archived("roma cafe 東京").size)
        assertEquals(0, archived("secret").size)
        assertEquals(5000, archived("").size)
    }

    @Test fun whitespaceOnlyReturnsTheOriginalList() {
        assertSame(events, HomeEventSearch.filter(events, HomeEventSearch.tokens("　 \t")))
    }

    @Test fun combinesTagScopeWithTokensButNeverIndexesNotes() {
        val item = events.first().copy(tagIds = setOf("a", "b"), note = "private")
        val archived = item.copy(id = "archive", archived = true)
        val plain = events.last()
        val all = listOf(plain, item, archived)
        val tags = mapOf("a" to "Familía", "b" to "Viajes")
        assertEquals(listOf(item), HomeEventSearch.filter(all, listOf("roma", "familia"), tags, "b"))
        assertEquals(listOf(plain), HomeEventSearch.filter(all, emptyList(), tags, HomeEventSearch.UNTAGGED))
        assertEquals(listOf(archived), HomeEventSearch.filter(all, listOf("viajes"), tags, archive = true))
        assertEquals(emptyList<CountdownEvent>(), HomeEventSearch.filter(all, listOf("private"), tags))
    }

    private fun matches(query: String) =
        HomeEventSearch.filter(events, HomeEventSearch.tokens(query)).map { it.title }
}
