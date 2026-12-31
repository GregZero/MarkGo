@file:UseSerializers(InstantSerializer::class)

package com.gregzero.markgo.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Instant
import java.util.UUID

/** Champs communs à tout objet du dossier (DATA_FORMAT.md § 3.1). */
interface Entity {
    val id: String
    val createdAt: Instant
    val updatedAt: Instant
    val deletedAt: Instant?
    /** Objet de démonstration (DATA_FORMAT.md § 3.1). */
    val demo: Boolean
    val isDeleted: Boolean get() = deletedAt != null
    /** Origine d'une fiche reçue d'un partage, nulle si elle est à moi (§ 13). */
    val from: Origin? get() = null
    /** Article ou enseigne qui n'existe que dans un partage (§ 13.4). */
    val foreign: Boolean get() = false
    /** Droit de modifier : faux pour une fiche reçue en lecture seule. */
    val canEdit: Boolean get() = from.let { it == null || it.right == ShareRight.EDIT }
}

/** Partage d'une fiche : `id` du partage et droit donné aux autres, [READ] ou [EDIT] (§ 13.3). */
@Serializable
data class ShareRight(val id: String, val right: String) {
    companion object {
        const val READ = "read"
        const val EDIT = "edit"
    }
}

/** D'où vient une fiche reçue : partage, personne qui partage, droit que j'ai dessus. */
@Serializable
data class Origin(val share: String, val by: String, val right: String)

fun newId(): String = UUID.randomUUID().toString()

/** Formats de code-barres (noms ZXing), DATA_FORMAT.md § 3.2. Gardés en chaîne pour accepter un format inconnu. */
object BarcodeFormats {
    val ALL = listOf(
        "QR_CODE", "EAN_13", "EAN_8", "UPC_A", "UPC_E", "CODE_128", "CODE_39",
        "CODE_93", "CODABAR", "ITF", "DATA_MATRIX", "PDF_417", "AZTEC",
    )
    fun isKnown(format: String) = format in ALL
}

@Serializable
data class Barcode(val value: String, val format: String)

@Serializable
data class Account(
    val login: String? = null,
    val url: String? = null,
    val notes: String? = null,
) {
    val isEmpty: Boolean get() = login.isNullOrBlank() && url.isNullOrBlank() && notes.isNullOrBlank()
}

@Serializable
data class Card(
    override val id: String,
    val name: String,
    val storeId: String? = null,
    val barcode: Barcode? = null,
    val cardNumber: String? = null,
    val account: Account? = null,
    val color: String? = null,
    /** Couleur de l'initiale dans l'icône ; nulle : celle de [color]. */
    val textColor: String? = null,
    /** Couleur de fond de l'icône ; nulle : transparent. */
    val bgColor: String? = null,
    /** Texte court affiché dans l'icône à la place de l'initiale (DATA_FORMAT.md § 4.1). */
    val iconText: String? = null,
    val notes: String? = null,
    val favorite: Boolean = false,
    /** Type de magasin d'une carte sans magasin (depuis 0.6.11) ; sinon celui du magasin (DATA_FORMAT.md § 4.1). */
    val type: String? = null,
    /** Partages où la carte est déposée (depuis 0.8.0, § 13.3). */
    val shares: List<ShareRight>? = null,
    /** Carte reçue d'un partage ; posé à la lecture, jamais écrit (§ 13.7). */
    override val from: Origin? = null,
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity {
    companion object {
        fun create(name: String, now: Instant = Timestamps.now()) =
            Card(id = newId(), name = name, createdAt = now, updatedAt = now)
    }
}

@Serializable
data class Store(
    override val id: String,
    val name: String,
    val address: String? = null,
    val color: String? = null,
    /** Couleur de l'initiale dans l'icône ; nulle : celle de [color]. */
    val textColor: String? = null,
    /** Couleur de fond de l'icône ; nulle : transparent. */
    val bgColor: String? = null,
    /** Texte court affiché dans l'icône à la place de l'initiale (DATA_FORMAT.md § 4.1). */
    val iconText: String? = null,
    val notes: String? = null,
    /** Type de magasin (Alimentation, Bricolage…), nom d'une catégorie `storeType` (depuis 0.6.11). */
    val type: String? = null,
    /** Partages où la fiche est déposée, et origine d'une fiche reçue (depuis 0.8.1, § 13). */
    val shares: List<ShareRight>? = null,
    override val from: Origin? = null,
    /** N'existe que dans un partage : montré par une carte ou une liste, absent des onglets (§ 13.4) ; jamais écrit. */
    override val foreign: Boolean = false,
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity

@Serializable
data class Product(
    override val id: String,
    val name: String,
    /** Marque (depuis 0.5.1). */
    val brand: String? = null,
    val barcode: Barcode? = null,
    val category: String? = null,
    val defaultUnit: String? = null,
    /** Magasin habituel (depuis 0.5.0). */
    val storeId: String? = null,
    val notes: String? = null,
    /** Couleurs de l'icône, comme les cartes et les magasins (depuis 0.6.13). */
    val color: String? = null,
    val textColor: String? = null,
    val bgColor: String? = null,
    /** N'existe que dans un partage : montré par une carte ou une liste, absent des onglets (§ 13.4) ; jamais écrit. */
    override val foreign: Boolean = false,
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity

@Serializable
data class ShoppingList(
    override val id: String,
    val name: String,
    /** Couleurs et texte de l'icône, comme les cartes (depuis 0.7.3). `storeId`, d'avant 0.7.3, n'est plus lu (§ 4.4). */
    val color: String? = null,
    val textColor: String? = null,
    val bgColor: String? = null,
    val iconText: String? = null,
    val archived: Boolean = false,
    /** Partages où la liste est déposée, et origine d'une liste reçue (depuis 0.8.0, § 13). */
    val shares: List<ShareRight>? = null,
    override val from: Origin? = null,
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity

@Serializable
data class ListItem(
    override val id: String,
    val productId: String? = null,
    val name: String? = null,
    val quantity: Double? = null,
    val unit: String? = null,
    val checked: Boolean = false,
    val checkedAt: Instant? = null,
    val notes: String? = null,
    /** Passage en caisse qui a emporté cet article (depuis 0.6.15, DATA_FORMAT.md § 4.7) ; posé avec `deletedAt`. */
    val checkoutId: String? = null,
    /** Personnes d'une liste partagée : qui a ajouté, coché, acheté l'article (depuis 0.8.0, § 13.6). */
    val addedBy: String? = null,
    val checkedBy: String? = null,
    val boughtBy: String? = null,
    val boughtAt: Instant? = null,
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity

/** Article acheté lors d'un passage en caisse (DATA_FORMAT.md § 4.7). */
@Serializable
data class CheckoutItem(
    val productId: String? = null,
    val name: String? = null,
    val quantity: Double? = null,
    val unit: String? = null,
    val notes: String? = null,
)

/** Rayon par défaut (§ 4.6) : articles créés depuis un passage en caisse (0.6.16) et articles sans rayon (0.7.2, choix de Greg). */
const val AISLE_TO_COMPLETE = "À compléter"

/** Rayon d'un article du catalogue ; [AISLE_TO_COMPLETE] s'il n'en a pas (ou si l'article est nul). */
val Product?.aisle: String get() = this?.category?.trim()?.ifEmpty { null } ?: AISLE_TO_COMPLETE

/**
 * Articles tapés à la main dans un passage en caisse (sans `productId`) : reliés à l'article du catalogue de même nom,
 * ou à un nouvel article rangé dans le rayon [AISLE_TO_COMPLETE] (§ 4.7, 0.6.16). Renvoie les articles du passage
 * et les articles du catalogue à créer.
 */
fun linkFreeItems(snapshot: Snapshot, items: List<CheckoutItem>, now: java.time.Instant): Pair<List<CheckoutItem>, List<Product>> {
    val created = mutableListOf<Product>()
    val linked = items.map { item ->
        val name = item.name?.trim()
        if (item.productId != null || name.isNullOrEmpty()) return@map item
        val product = (snapshot.activeProducts() + created).firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
            ?: Product(id = newId(), name = name, category = AISLE_TO_COMPLETE, createdAt = now, updatedAt = now).also { created += it }
        item.copy(productId = product.id, name = product.name)
    }
    return linked to created
}

/** Passage en caisse (`checkouts/<id>.json`, depuis 0.6.15) : courses faites, modifiables ensuite. */
@Serializable
data class Checkout(
    override val id: String,
    /** Moment du passage en caisse. */
    val at: Instant,
    val storeId: String? = null,
    val listId: String? = null,
    /** Nom de la liste au moment du passage, gardé si elle est supprimée. */
    val listName: String? = null,
    /** Montant payé en euros, saisi à la main. */
    val total: Double? = null,
    /** Le ticket contient aussi des articles hors liste. */
    val otherItems: Boolean = false,
    val items: List<CheckoutItem> = emptyList(),
    val notes: String? = null,
    /** Comptes réglés (depuis 0.8.1, § 13.8) : le ticket n'est plus modifiable, sauf à être rouvert par la personne qui a payé. */
    val settledAt: Instant? = null,
    /** Partages où la fiche est déposée, et origine d'une fiche reçue (depuis 0.8.1, § 13). */
    val shares: List<ShareRight>? = null,
    override val from: Origin? = null,
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity {
    val isSettled: Boolean get() = settledAt != null
    /** Un ticket soldé se rouvre avant d'être modifié. */
    override val canEdit: Boolean get() = !isSettled && super.canEdit
}

/** Familles de catégories (DATA_FORMAT.md § 4.6). */
object CategoryKind {
    /** Type de magasin : porté par les magasins, et par les cartes sans magasin. */
    const val STORE_TYPE = "storeType"
    /** Rayon d'article : porté par les articles du catalogue (champ `category`). */
    const val AISLE = "aisle"
}

/** Catégorie (`categories/<id>.json`, depuis 0.6.11) : nom, position, et pour un rayon les types de magasin où il se trouve. */
@Serializable
data class Category(
    override val id: String,
    val kind: String,
    val name: String,
    val order: Double? = null,
    val storeTypes: List<String>? = null,
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity
