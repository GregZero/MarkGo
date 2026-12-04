package com.gregzero.markgo.core

import kotlin.test.Test
import kotlin.test.assertEquals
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
            "https://world.openfoodfacts.org/api/v2/product/3000000000017.json?fields=product_name,product_name_fr,brands,image_front_url,image_url",
            OpenFoodFacts.url(" 3000000000017 "),
        )
    }
}
