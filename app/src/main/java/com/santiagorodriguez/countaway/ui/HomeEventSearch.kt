package com.santiagorodriguez.countaway.ui

import com.santiagorodriguez.countaway.model.CountdownEvent
import java.text.Normalizer
import java.util.Locale

internal object HomeEventSearch {
    private val latinMarks = Regex("(\\p{sc=Latin})\\p{M}+")
    private val spaces = Regex("[\\s\\p{Z}]+")

    fun tokens(query: String): List<String> = normalize(query).split(spaces).filter(String::isNotEmpty)

    fun filter(events: List<CountdownEvent>, tokens: List<String>): List<CountdownEvent> {
        if (tokens.isEmpty()) return events
        return events.filter { event ->
            val title = normalize(event.title)
            tokens.all { title.contains(it) }
        }
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(latinMarks, "$1")
            .let { Normalizer.normalize(it, Normalizer.Form.NFC) }
}
