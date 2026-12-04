package com.gregzero.markgo.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** Produit trouvé dans Open Food Facts, pour pré-remplir un article (0.5.1). */
data class OffProduct(val name: String?, val brand: String?, val imageUrl: String?)

/** Recherche d'un code-barres dans Open Food Facts (base libre, sans compte). Même règle que web/js/tools.js. */
object OpenFoodFacts {
    private val CODE_RE = Regex("^\\d{8,14}$")

    /** Adresse de l'API pour [code], ou null si ce n'est pas un code de produit (EAN, UPC). */
    fun url(code: String): String? = code.trim().takeIf { CODE_RE.matches(it) }?.let {
        "https://world.openfoodfacts.org/api/v2/product/$it.json?fields=product_name,product_name_fr,brands,image_front_url,image_url"
    }

    /** Lit la réponse de l'API ; null si le produit est inconnu. */
    fun parse(text: String): OffProduct? {
        val root = runCatching { Codec.parseObject(text) }.getOrNull() ?: return null
        if ((root["status"] as? JsonPrimitive)?.intOrNull != 1) return null
        val p = root["product"] as? JsonObject ?: return null
        fun str(key: String) = (p[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val name = str("product_name_fr") ?: str("product_name")
        val brand = str("brands")?.split(',')?.first()?.trim()?.takeIf { it.isNotEmpty() }
        val image = str("image_front_url") ?: str("image_url")
        if (name == null && brand == null && image == null) return null
        return OffProduct(name, brand, image)
    }
}
