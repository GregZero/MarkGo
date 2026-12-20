package com.gregzero.markgo.core

import kotlin.test.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class OpenFoodFactsTest {
    @Test
    fun parsesNameBrandAndPhoto() {
        val text = """{"status":1,"product":{"product_name":"Choco","product_name_fr":"Pâte à tartiner","brands":"Marque A, Marque B","image_front_url":"https://images.example/x.jpg"}}"""
        assertEquals(OffProduct("Pâte à tartiner", "Marque A", "https://images.example/x.jpg"), OpenFoodFacts.parse(text))
        assertNull(OpenFoodFacts.parse("""{"status":0}"""))
        assertNull(OpenFoodFacts.parse("pas du json"))
        assertNull(OpenFoodFacts.url("BP-0042"))
        assertEquals(
            "https://world.openfoodfacts.org/api/v2/product/3000000000017.json?fields=product_name,product_name_fr,brands,image_front_url,image_url,nutriscore_grade,nova_group,additives_tags",
            OpenFoodFacts.url(" 3000000000017 "),
        )
    }

    @Test
    fun parsesNutriScoreNovaAndAdditives() {
        val text = """{"status":1,"product":{"product_name":"Biscuits","nutriscore_grade":"D","nova_group":4,"additives_tags":["en:e322","en:e500ii"]}}"""
        val p = OpenFoodFacts.parse(text)!!
        assertEquals("d", p.nutriScore)
        assertEquals(4, p.nova)
        assertEquals(listOf("E322", "E500II"), p.additives)
        val none = OpenFoodFacts.parse("""{"status":1,"product":{"product_name":"Eau","nutriscore_grade":"not-applicable"}}""")!!
        assertNull(none.nutriScore)
    }

    @Test
    fun triesTheOtherBasesInOrder() {
        val asked = mutableListOf<String>()
        val found = OpenFoodFacts.lookup("3000000000017") { url ->
            asked += java.net.URI(url).host
            when {
                "openbeautyfacts" in url -> throw IOException("réseau")
                "openpetfoodfacts" in url -> """{"status":1,"product":{"product_name":"Croquettes","brands":"Chat"}}"""
                else -> null
            }
        }
        assertEquals(OffProduct("Croquettes", "Chat", null, "Open Pet Food Facts"), found)
        assertEquals(listOf("world.openfoodfacts.org", "world.openbeautyfacts.org", "world.openpetfoodfacts.org"), asked)
        assertNull(OpenFoodFacts.lookup("3000000000017") { null })
        assertFailsWith<IOException> { OpenFoodFacts.lookup("3000000000017") { throw IOException("HTTP 503") } }
    }
}
