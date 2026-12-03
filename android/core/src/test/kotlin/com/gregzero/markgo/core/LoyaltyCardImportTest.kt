package com.gregzero.markgo.core

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Valeurs inventées : ne jamais mettre de vrai numéro de carte dans le dépôt. */
class LoyaltyCardImportTest {
    private val csv = "﻿_id,store,note,cardid,headercolor,headertextcolor,barcodetype\r\n" +
        "1,Supermarché Exemple ,,2001234567893,-769226,-1,EAN_13\r\n" +
        "2,Brico Test,\"Note avec, virgule\net retour à la ligne\",BT-000-111,-14575885,-1,CODE_128\r\n" +
        "3,Médiathèque,,https://example.org/m/1,-26624,-1,QR_CODE\r\n" +
        "4,Carte sans code,,0815,-1,-16777216,\r\n" +
        "5,,,999,-1,-1,CODE_39\r\n" +
        "6,\"Club \"\"Pingouin\"\"\",,🐧,-1784274,-1,QR_CODE\r\n"

    @Test
    fun parse() {
        assertTrue(LoyaltyCardImport.accepts(csv))
        val (cards, invalid) = LoyaltyCardImport.parse(csv)
        assertEquals(1, invalid)
        assertEquals(listOf("Supermarché Exemple", "Brico Test", "Médiathèque", "Carte sans code", "Club \"Pingouin\""), cards.map { it.name })

        val first = cards[0]
        assertEquals(Barcode("2001234567893", "EAN_13"), first.barcode)
        assertEquals("#F44336", first.color)
        assertNull(first.cardNumber)

        assertEquals("Note avec, virgule\net retour à la ligne", cards[1].notes)
        assertEquals("CODE_128", cards[1].barcode!!.format)

        val noCode = cards[3]
        assertNull(noCode.barcode)
        assertEquals("0815", noCode.cardNumber)
        assertEquals("#FFFFFF", noCode.color)

        assertEquals("🐧", cards[4].barcode!!.value)
    }

    @Test
    fun importSkipsDuplicates() {
        val folder = MarkGoFolder(LocalFolderStore(Files.createTempDirectory("markgo")))
        folder.initialize()
        assertEquals(LoyaltyCardImport.Result(imported = 5, duplicates = 0, invalid = 1), LoyaltyCardImport.import(folder, csv))
        assertEquals(LoyaltyCardImport.Result(imported = 0, duplicates = 5, invalid = 1), LoyaltyCardImport.import(folder, csv))
        assertEquals(5, folder.load().activeCards().size)
    }

    @Test
    fun rejectsOtherFiles() {
        assertFalse(LoyaltyCardImport.accepts("nom;numéro\nA;1\n"))
    }
}
