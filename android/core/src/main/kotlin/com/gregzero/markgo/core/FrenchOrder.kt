package com.gregzero.markgo.core

import java.text.Collator
import java.util.Locale

/** Ordre alphabétique français, sans tenir compte des accents ni des majuscules : « Éponges » avec les E (0.8.0). */
object FrenchOrder : Comparator<String> {
    private val collator = Collator.getInstance(Locale.FRENCH).apply { strength = Collator.PRIMARY }

    override fun compare(a: String, b: String): Int = collator.compare(a, b)

    fun <T> by(name: (T) -> String): Comparator<T> = Comparator { a, b -> compare(name(a), name(b)) }
}
