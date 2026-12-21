package com.santiagorodriguez.countaway.ui

import com.santiagorodriguez.countaway.model.CountdownEvent
import java.text.Normalizer
import java.util.Locale

internal object HomeEventSearch {
    private val latinMarks = Regex("(\\p{sc=Latin})\\p{M}+")
    private val spaces = Regex("[\\s\\p{Z}]+")

    fun tokens(query: String): List<String> = normalize(query).split(spaces).filter(String::isNotEmpty)

    const val UNTAGGED = ":untagged"

    fun filter(
        events: List<CountdownEvent>, tokens: List<String>,
        tags: Map<String, String> = emptyMap(), selected: String? = null, archive: Boolean = false,
    ): List<CountdownEvent> {
        if (tokens.isEmpty() && selected == null && !archive && events.none { it.archived }) return events
        val names = if (tokens.isEmpty()) emptyMap() else tags.mapValues { normalize(it.value) }
        return events.filter match@{ event ->
            if (event.archived != archive) return@match false
            if (selected == UNTAGGED && event.tagIds.isNotEmpty()) return@match false
            if (selected != null && selected != UNTAGGED && selected !in event.tagIds) return@match false
            if (tokens.isEmpty()) return@match true
            val title = normalize(event.title)
            tokens.all { token -> title.contains(token) || event.tagIds.any { names[it]?.contains(token) == true } }
        }
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(latinMarks, "$1")
            .let { Normalizer.normalize(it, Normalizer.Form.NFC) }
}
