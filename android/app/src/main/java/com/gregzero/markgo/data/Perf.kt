package com.gregzero.markgo.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Mesures de temps de l'appli (écran « Performances », 0.6.3) : nombre d'appels, total et maximum par opération,
 * depuis le lancement ou la dernière remise à zéro. Ne quitte jamais le téléphone.
 */
object Perf {
    class Stat(val count: Int, val totalNanos: Long, val maxNanos: Long, val lastNanos: Long) {
        val totalMs get() = totalNanos / 1e6
        val meanMs get() = if (count == 0) 0.0 else totalNanos / 1e6 / count
        val maxMs get() = maxNanos / 1e6
        val lastMs get() = lastNanos / 1e6
    }

    private val stats = ConcurrentHashMap<String, Stat>()

    fun record(name: String, nanos: Long) {
        stats.compute(name) { _, s ->
            if (s == null) Stat(1, nanos, nanos, nanos) else Stat(s.count + 1, s.totalNanos + nanos, maxOf(s.maxNanos, nanos), nanos)
        }
    }

    inline fun <T> time(name: String, block: () -> T): T {
        val start = System.nanoTime()
        try {
            return block()
        } finally {
            record(name, System.nanoTime() - start)
        }
    }

    /** Compte un événement sans durée (fichier repris de la mémoire, par exemple). */
    fun count(name: String) = record(name, 0)

    fun all(): Map<String, Stat> = stats.toSortedMap()

    fun reset() = stats.clear()
}
