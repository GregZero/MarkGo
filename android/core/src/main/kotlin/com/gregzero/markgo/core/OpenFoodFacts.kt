package com.gregzero.markgo.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Produit trouvé dans une base Open Facts ([source] : son nom), pour pré-remplir un article (0.5.1). Depuis 0.6.21 (demande
 * de Greg), aussi le Nutri-Score (« a » à « e »), le groupe NOVA (1 à 4) et les additifs (« E330 »…), affichés sur la fiche
 * de l'article sans être enregistrés dans le dossier.
 */
data class OffProduct(
    val name: String?,
    val brand: String?,
    val imageUrl: String?,
    val source: String = "Open Food Facts",
    val nutriScore: String? = null,
    val nova: Int? = null,
    val additives: List<String> = emptyList(),
)

/** Recherche d'un code-barres dans Open Food Facts (base libre, sans compte). Même règle que web/js/tools.js. */
object OpenFoodFacts {
    private val CODE_RE = Regex("^\\d{8,14}$")
    private const val FIELDS = "product_name,product_name_fr,brands,image_front_url,image_url,nutriscore_grade,nova_group,additives_tags"

    /** Bases libres de la même famille, sans compte et avec la même API, interrogées dans cet ordre (0.5.3). */
    val BASES = listOf(
        "Open Food Facts" to "world.openfoodfacts.org",
        "Open Beauty Facts" to "world.openbeautyfacts.org",
        "Open Pet Food Facts" to "world.openpetfoodfacts.org",
        "Open Products Facts" to "world.openproductsfacts.org",
    )

    /** Adresse de l'API de la base [host] pour [code], ou null si ce n'est pas un code de produit (EAN, UPC). */
    fun url(code: String, host: String = BASES[0].second): String? = code.trim().takeIf { CODE_RE.matches(it) }?.let {
        "https://$host/api/v2/product/$it.json?fields=$FIELDS"
    }

    /**
     * Cherche [code] dans chaque base tour à tour. [get] télécharge une adresse et rend null pour un 404 (code inconnu).
     * Une base en panne n'empêche pas d'essayer les suivantes ; l'erreur n'est relancée que si aucune n'a répondu.
     */
    fun lookup(code: String, get: (String) -> String?): OffProduct? {
        var error: Throwable? = null
        var answered = false
        for ((name, host) in BASES) {
            val url = url(code, host) ?: return null
            val text = try {
                get(url).also { answered = true }
            } catch (e: Exception) {
                if (error == null) error = e
                continue
            }
            text?.let(::parse)?.let { return it.copy(source = name) }
        }
        if (!answered) error?.let { throw it }
        return null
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
        val grade = str("nutriscore_grade")?.lowercase()?.takeIf { it.length == 1 && it[0] in 'a'..'e' }
        val nova = (p["nova_group"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()?.takeIf { it in 1..4 }
        val additives = (p["additives_tags"] as? kotlinx.serialization.json.JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.substringAfter(':')?.uppercase()?.takeIf { a -> a.isNotEmpty() } }
        return OffProduct(name, brand, image, nutriScore = grade, nova = nova, additives = additives)
    }
}
