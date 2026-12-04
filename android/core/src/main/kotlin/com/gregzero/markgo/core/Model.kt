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
}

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
    val photoFront: String? = null,
    val photoBack: String? = null,
    val color: String? = null,
    /** Couleur de l'initiale dans l'icône ; nulle : celle de [color]. */
    val textColor: String? = null,
    /** Couleur de fond de l'icône ; nulle : transparent. */
    val bgColor: String? = null,
    /** Texte court affiché dans l'icône à la place de l'initiale (DATA_FORMAT.md § 4.1). */
    val iconText: String? = null,
    /** Petite photo affichée dans l'icône (empreinte, § 7). */
    val iconPhoto: String? = null,
    val notes: String? = null,
    val favorite: Boolean = false,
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
    /** Petite photo affichée dans l'icône (empreinte, § 7). */
    val iconPhoto: String? = null,
    val notes: String? = null,
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity

@Serializable
data class Product(
    override val id: String,
    val name: String,
    val barcode: Barcode? = null,
    val photo: String? = null,
    val category: String? = null,
    val defaultUnit: String? = null,
    val notes: String? = null,
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity

@Serializable
data class ShoppingList(
    override val id: String,
    val name: String,
    val storeId: String? = null,
    val archived: Boolean = false,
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
    override val createdAt: Instant,
    override val updatedAt: Instant,
    override val deletedAt: Instant? = null,
    override val demo: Boolean = false,
) : Entity
