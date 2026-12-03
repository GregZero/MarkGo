package com.gregzero.markgo.core

import java.time.Instant

/**
 * Import de l'export CSV de l'application Loyalty Card Keychain.
 *
 * Colonnes attendues : `_id, store, note, cardid, headercolor, headertextcolor, barcodetype`.
 * Correspondance détaillée dans docs/IMPORT.md.
 */
object LoyaltyCardImport {

    data class Result(val imported: Int, val duplicates: Int, val invalid: Int)

    private val REQUIRED = listOf("store", "cardid")

    /** Vrai si [text] ressemble à un export Loyalty Card Keychain. */
    fun accepts(text: String): Boolean {
        val header = Csv.parse(text).firstOrNull()?.map { it.trim() } ?: return false
        return REQUIRED.all { it in header }
    }

    /** Convertit l'export en cartes (non enregistrées). Les lignes sans nom ni numéro sont comptées dans [invalid]. */
    fun parse(text: String, now: Instant = Timestamps.now()): Pair<List<Card>, Int> {
        val rows = Csv.parse(text)
        val header = rows.firstOrNull()?.map { it.trim() } ?: return emptyList<Card>() to 0
        require(REQUIRED.all { it in header }) { "Ce fichier n'est pas un export Loyalty Card (colonnes store et cardid absentes)." }
        val col = header.withIndex().associate { (i, name) -> name to i }
        fun List<String>.get(name: String) = col[name]?.let { getOrNull(it) }?.takeIf { it.isNotBlank() }

        var invalid = 0
        val cards = rows.drop(1).filter { row -> row.any { it.isNotBlank() } }.mapNotNull { row ->
            val name = row.get("store")?.trim()
            val number = row.get("cardid")?.trim()
            if (name == null || number == null) {
                invalid++
                return@mapNotNull null
            }
            val format = row.get("barcodetype")?.trim()
            Card(
                id = newId(),
                name = name,
                barcode = format?.let { Barcode(number, it) },
                cardNumber = if (format == null) number else null,
                color = row.get("headercolor")?.trim()?.toLongOrNull()?.let(::argbToHex),
                notes = row.get("note")?.trim(),
                createdAt = now,
                updatedAt = now,
            )
        }
        return cards to invalid
    }

    /** Importe [text] dans [folder], sans recréer une carte déjà présente (même nom et même numéro). */
    fun import(folder: MarkGoFolder, text: String, now: Instant = Timestamps.now()): Result {
        val (cards, invalid) = parse(text, now)
        val existing = folder.load().activeCards().map { key(it) }.toMutableSet()
        var imported = 0
        var duplicates = 0
        for (card in cards) {
            if (!existing.add(key(card))) {
                duplicates++
                continue
            }
            folder.saveCard(card)
            imported++
        }
        return Result(imported, duplicates, invalid)
    }

    private fun key(card: Card) = card.name.trim().lowercase() to (card.barcode?.value ?: card.cardNumber)

    /** Entier ARGB signé d'Android (`-769226`) vers `#RRGGBB` ; la transparence est ignorée. */
    fun argbToHex(argb: Long): String = "#%06X".format(argb and 0xFFFFFF)
}

/** Lecteur CSV minimal (RFC 4180) : virgules, guillemets doublés, retours à la ligne dans les champs, BOM. */
internal object Csv {
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = if (text.startsWith('﻿')) 1 else 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                quoted -> field.append(c)
                c == ',' -> { row += field.toString(); field.clear() }
                c == '\n' || c == '\r' -> {
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    row += field.toString(); field.clear()
                    rows += row; row = mutableListOf()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row += field.toString()
            rows += row
        }
        return rows
    }
}
