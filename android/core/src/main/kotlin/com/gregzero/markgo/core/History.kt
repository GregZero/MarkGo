package com.gregzero.markgo.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant

/** Achat lu dans un journal `history/<deviceId>.jsonl` (DATA_FORMAT.md § 8.1). */
data class Purchase(
    val id: String,
    val at: Instant,
    val productId: String?,
    val name: String?,
    val quantity: Double?,
    val storeId: String?,
    val listId: String?,
    val itemId: String?,
    /** Achat des données de démonstration, annulé quand on les retire. */
    val demo: Boolean = false,
    /** Passage en caisse d'où vient l'achat (depuis 0.6.15), null pour un achat du journal. */
    val checkoutId: String? = null,
)

/** Utilisation d'une carte (événements `open`, DATA_FORMAT.md § 8.3) : nombre d'ouvertures et la dernière. */
data class CardUse(val count: Int, val last: Instant)

/** Historique réuni de tous les appareils, achats annulés retirés, trié par date. */
data class History(
    val purchases: List<Purchase>,
    val cancelled: Set<String>,
    val parsedLines: Int,
    val ignoredLines: Int,
    /** Ouvertures des cartes, par id de carte (depuis 0.6.11). */
    val opens: Map<String, CardUse> = emptyMap(),
) {
    /** Ajoute une ouverture de [cardId] (affichage immédiat, avant relecture). */
    fun withOpen(cardId: String, at: Instant): History {
        val use = opens[cardId]
        return copy(opens = opens + (cardId to CardUse((use?.count ?: 0) + 1, if (use == null || at.isAfter(use.last)) at else use.last)))
    }

    companion object {
        val EMPTY = History(emptyList(), emptySet(), 0, 0)
    }
}

data class Suggestion(val product: Product, val ratio: Double, val last: Instant, val intervalDays: Double)

/** Lecture des journaux et calcul des suggestions (DATA_FORMAT.md § 8 et § 9). */
object Histories {
    private const val DAY_MS = 86_400_000.0

    fun parse(texts: Collection<String>): History {
        var parsed = 0
        var ignored = 0
        val events = mutableListOf<JsonObject>()
        for (text in texts) {
            for (line in text.split('\n')) {
                if (line.isBlank()) continue
                val obj = runCatching { Codec.parseObject(line) }.getOrNull()
                val ok = obj != null && obj.string("id") != null &&
                    obj.string("at")?.let { runCatching { Timestamps.parse(it) }.isSuccess } == true
                if (!ok) {
                    ignored++
                    continue
                }
                parsed++
                events += obj!!
            }
        }
        // Un même événement peut figurer dans un journal et dans sa copie de conflit Syncthing : réunis sans doublon (§ 6.3).
        val seen = HashSet<String>()
        events.retainAll { seen.add(it.string("id")!!) }
        val cancelled = events.filter { it.string("type") == "cancel" }.mapNotNull { it.string("ref") }.toSet()
        val purchases = events
            .filter { it.string("type") == "purchase" && it.string("id") !in cancelled }
            .map {
                Purchase(
                    id = it.string("id")!!,
                    at = Timestamps.parse(it.string("at")!!),
                    productId = it.string("productId"),
                    name = it.string("name"),
                    quantity = (it["quantity"] as? JsonPrimitive)?.doubleOrNull,
                    storeId = it.string("storeId"),
                    listId = it.string("listId"),
                    itemId = it.string("itemId"),
                    demo = (it["demo"] as? JsonPrimitive)?.booleanOrNull == true,
                )
            }
            .sortedBy { it.at }
        val opens = HashMap<String, CardUse>()
        for (e in events) {
            if (e.string("type") != "open") continue
            val cardId = e.string("cardId") ?: continue
            val at = Timestamps.parse(e.string("at")!!)
            val use = opens[cardId]
            opens[cardId] = CardUse((use?.count ?: 0) + 1, if (use == null || at.isAfter(use.last)) at else use.last)
        }
        return History(purchases, cancelled, parsed, ignored, opens)
    }

    /**
     * Suggestions (§ 9), triées par ratio décroissant puis par nom.
     * [listId] retire les produits déjà présents, non cochés, dans cette liste.
     */
    fun suggestions(snapshot: Snapshot, history: History, now: Instant, listId: String? = null): List<Suggestion> {
        val byProduct = LinkedHashMap<String, MutableMap<Long, Long>>()
        for (p in purchases(snapshot, history)) {
            val productId = p.productId ?: continue
            if (snapshot.product(productId) == null) continue
            val t = p.at.toEpochMilli()
            val days = byProduct.getOrPut(productId) { HashMap() }
            val day = Math.floorDiv(t, 86_400_000L)
            val prev = days[day]
            if (prev == null || t < prev) days[day] = t
        }
        val inList = listId?.let { id -> snapshot.listItems(id).filter { !it.checked }.mapNotNull { it.productId }.toSet() }.orEmpty()
        val nowMs = now.toEpochMilli()
        val out = mutableListOf<Suggestion>()
        for ((productId, days) in byProduct) {
            if (productId in inList) continue
            val times = days.values.sorted()
            if (times.size < 2) continue
            val interval = median(times.zipWithNext { a, b -> (b - a) / DAY_MS })
            if (interval <= 0) continue
            val last = times.last()
            val ratio = (nowMs - last) / DAY_MS / interval
            if (ratio >= 0.8) out += Suggestion(snapshot.product(productId)!!, ratio, Instant.ofEpochMilli(last), interval)
        }
        val collator = java.text.Collator.getInstance(java.util.Locale.FRENCH).apply { strength = java.text.Collator.PRIMARY }
        return out.sortedWith(compareByDescending<Suggestion> { it.ratio }.thenComparator { a, b -> collator.compare(a.product.name, b.product.name) })
    }

    /**
     * Tous les achats (§ 9) : ceux des journaux (versions antérieures à 0.6.15) et les articles des passages en caisse
     * actifs (§ 4.7), triés par date.
     */
    fun purchases(snapshot: Snapshot, history: History): List<Purchase> {
        val fromCheckouts = snapshot.checkouts.values.active().flatMap { c ->
            c.items.mapIndexed { i, item ->
                Purchase("${c.id}:$i", c.at, item.productId, item.name, item.quantity, c.storeId, c.listId, null, c.demo, c.id)
            }
        }
        if (fromCheckouts.isEmpty()) return history.purchases
        return (history.purchases + fromCheckouts).sortedBy { it.at }
    }

    private fun median(values: List<Double>): Double {
        val v = values.sorted()
        val m = v.size / 2
        return if (v.size % 2 == 1) v[m] else (v[m - 1] + v[m]) / 2
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
