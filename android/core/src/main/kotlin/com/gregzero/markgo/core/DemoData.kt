package com.gregzero.markgo.core

import java.time.Duration
import java.time.Instant

/**
 * Données de démonstration pour essayer l'application sans saisir de vraies cartes.
 * Chaque objet créé porte `demo: true` (DATA_FORMAT.md § 3.1) et peut être retiré d'un coup.
 * À compléter à chaque nouvelle fonction.
 */
object DemoData {

    /** [deviceId] : journal où écrire les achats de démonstration (aucun s'il est nul). */
    fun add(folder: MarkGoFolder, deviceId: String? = null, now: Instant = Timestamps.now()) {
        // Types de magasin et rayons (0.6.11) : ordre du parcours en magasin, rayons liés aux types où on les trouve.
        fun category(kind: String, name: String, order: Int, vararg storeTypes: String) = folder.saveCategory(
            Category(newId(), kind, name, order.toDouble(), storeTypes.toList().takeIf { it.isNotEmpty() }, now, now, demo = true),
        )
        listOf("Alimentation", "Bricolage", "Boulangerie", "Santé", "Culture").forEachIndexed { i, n -> category(CategoryKind.STORE_TYPE, n, i) }
        category(CategoryKind.AISLE, "Fruits et légumes", 0, "Alimentation")
        category(CategoryKind.AISLE, "Boulangerie", 1, "Alimentation", "Boulangerie")
        category(CategoryKind.AISLE, "Crèmerie", 2, "Alimentation")
        category(CategoryKind.AISLE, "Épicerie", 3, "Alimentation")
        category(CategoryKind.AISLE, "Bricolage", 4, "Bricolage")

        fun store(name: String, color: String?, address: String? = null, type: String? = null) =
            Store(id = newId(), name = name, address = address, color = color, type = type, createdAt = now, updatedAt = now, demo = true)
                .also { folder.saveStore(it) }

        val supermarket = store("Supermarché du Centre", "#D32F2F", "12 rue de la Gare", "Alimentation")
        val diy = store("Brico Plus", "#9E9E9E", type = "Bricolage") // gris (0.6.10)
        val bakery = store("Boulangerie Martin", "#F57C00", type = "Boulangerie")

        fun card(name: String, build: Card.() -> Card) =
            Card(id = newId(), name = name, createdAt = now, updatedAt = now, demo = true).build().also { folder.saveCard(it) }

        val superCard = card("Carte Supermarché du Centre") {
            copy(
                storeId = supermarket.id,
                barcode = Barcode(ean("200123456789"), "EAN_13"),
                cardNumber = "2001 2345 6789",
                account = Account(url = "https://example.org/compte"),
                color = "#D32F2F",
                favorite = true,
                notes = "Bon de réduction tous les 500 points",
            )
        }
        card("Brico Plus") {
            copy(storeId = diy.id, barcode = Barcode("BP-0042-7781", "CODE_128"), color = "#1976D2")
        }
        val library = card("Médiathèque") {
            // Carte sans magasin : son propre type (0.6.11).
            copy(barcode = Barcode("https://example.org/carte/88213", "QR_CODE"), color = "#7B1FA2", notes = "Prêt de 10 documents", type = "Culture")
        }
        // Conflit Syncthing simulé (0.6.0) : la même carte modifiée sur un « autre appareil », pour essayer l'écran
        // « Problèmes du dossier ». Copie plus ancienne d'une heure : la version d'origine reste affichée.
        val earlier = now.minus(Duration.ofHours(1))
        folder.saveDemoConflictCopy(library.copy(notes = "Prêt de 15 documents", color = "#00838F", updatedAt = earlier), earlier)
        val pharmacy = card("Pharmacie des Halles") {
            // Contour blanc sur fond vert (0.6.10).
            copy(barcode = Barcode(ean("9638507"), "EAN_8"), color = "#FFFFFF", bgColor = "#388E3C", type = "Santé")
        }
        val bakeryCard = card("Boulangerie Martin") {
            copy(storeId = bakery.id, cardNumber = "0815", color = "#F57C00", notes = "10 tampons = 1 baguette")
        }

        // Articles, listes et historique (0.5.0, complétés en 0.5.1) : tous les modules ont des exemples.
        fun product(name: String, category: String, barcode: String? = null, store: Store? = null, unit: String? = null, brand: String? = null, color: String? = null, bgColor: String? = null) =
            Product(
                id = newId(), name = name, brand = brand, category = category, barcode = barcode?.let { Barcode(ean(it), "EAN_13") },
                storeId = store?.id, defaultUnit = unit, color = color, bgColor = bgColor, createdAt = now, updatedAt = now, demo = true,
            ).also { folder.saveProduct(it) }

        val milk = product("Lait demi-écrémé", "Crèmerie", "200000000101", supermarket, brand = "Ferme du Val")
        val pasta = product("Pâtes", "Épicerie", "200000000102", supermarket, brand = "Grano")
        val coffee = product("Café moulu", "Épicerie", "200000000103", brand = "Arabica d'or")
        val apples = product("Pommes", "Fruits et légumes", store = supermarket, unit = "kg")
        // Photo d'article (0.6.4), pour essayer l'affichage en grand.
        folder.savePhoto(photoPath(MarkGoFolder.PRODUCTS, apples.id, PhotoSlot.PHOTO), java.util.Base64.getDecoder().decode(APPLES_JPEG))
        // Icône en couleurs (0.6.13) : contour orange, fond blanc.
        val bread = product("Pain de mie", "Boulangerie", store = bakery, color = "#F57C00", bgColor = "#FFFFFF")
        product("Ampoules LED", "Bricolage", "200000000104", diy, brand = "Lumi")

        fun items(list: ShoppingList, vararg items: ListItem) = items.forEachIndexed { i, item ->
            val t = list.createdAt.plusMillis(i.toLong())
            folder.saveItem(list.id, item.copy(id = newId(), createdAt = t, updatedAt = t, demo = true))
        }
        val list = ShoppingList(id = newId(), name = "Courses de la semaine", storeId = supermarket.id, createdAt = now, updatedAt = now, demo = true)
        folder.saveList(list)
        items(
            list,
            ListItem(id = "", productId = milk.id, quantity = 2.0, createdAt = now, updatedAt = now),
            ListItem(id = "", productId = apples.id, quantity = 1.5, unit = "kg", createdAt = now, updatedAt = now),
            ListItem(id = "", productId = pasta.id, createdAt = now, updatedAt = now),
            ListItem(id = "", productId = coffee.id, notes = "Arabica", checked = true, checkedAt = now, createdAt = now, updatedAt = now),
            ListItem(id = "", name = "Piles AA", quantity = 4.0, createdAt = now, updatedAt = now),
        )
        val lastWeek = now.minus(Duration.ofDays(7))
        val old = ShoppingList(id = newId(), name = "Marché du samedi", archived = true, createdAt = lastWeek, updatedAt = lastWeek, demo = true)
        folder.saveList(old)
        items(
            old,
            ListItem(id = "", productId = apples.id, quantity = 2.0, unit = "kg", checked = true, checkedAt = lastWeek, createdAt = lastWeek, updatedAt = lastWeek),
            ListItem(id = "", productId = bread.id, checked = true, checkedAt = lastWeek, createdAt = lastWeek, updatedAt = lastWeek),
        )

        // Historique : achats réguliers, pour l'écran Historique et les suggestions « À racheter ».
        if (deviceId != null) {
            fun bought(product: Product, store: Store?, vararg daysAgo: Long) = daysAgo.forEach { d ->
                folder.appendHistory(
                    deviceId,
                    mapOf("type" to "purchase", "productId" to product.id, "name" to product.name, "storeId" to store?.id, "demo" to true),
                    now.minus(Duration.ofDays(d)),
                )
            }
            bought(milk, supermarket, 28, 21, 14, 7)
            bought(bread, bakery, 9, 6, 3)
            bought(coffee, supermarket, 60, 30)
            bought(apples, null, 7)
            // Ouvertures des cartes (0.6.11), pour les tris « Plus utilisées » et « Récentes ».
            fun opened(card: Card, vararg hoursAgo: Long) = hoursAgo.forEach { h ->
                folder.appendHistory(deviceId, mapOf("type" to "open", "cardId" to card.id, "demo" to true), now.minus(Duration.ofHours(h)))
            }
            opened(superCard, 340, 270, 200, 170, 120, 100, 50)
            opened(bakeryCard, 150, 125, 30)
            opened(pharmacy, 2)
            opened(library, 480)
        }
    }

    /** Supprime (logiquement) tous les objets de démonstration encore actifs, et annule leurs achats. */
    fun remove(folder: MarkGoFolder, snapshot: Snapshot, deviceId: String? = null, now: Instant = Timestamps.now()) {
        snapshot.cards.values.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteCard(it, now) }
        snapshot.stores.values.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteStore(it, now) }
        snapshot.products.values.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteProduct(it, now) }
        snapshot.lists.values.map { it.list }.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteList(it, now) }
        snapshot.categories.values.filter { it.value.demo && !it.value.isDeleted }
            .forEach { folder.saveCategory(it.value.copy(deletedAt = now, updatedAt = now), it.raw) }
        snapshot.conflicts.filter { it.device == DEMO_DEVICE }.forEach { folder.deleteConflictCopy(it) }
        if (deviceId != null) {
            folder.loadHistory().purchases.filter { it.demo }.forEach {
                folder.appendHistory(deviceId, mapOf("type" to "cancel", "ref" to it.id), now)
            }
        }
    }

    fun hasActive(snapshot: Snapshot): Boolean =
        snapshot.activeCards().any { it.demo } || snapshot.activeStores().any { it.demo } ||
            snapshot.activeProducts().any { it.demo } || snapshot.lists.values.any { it.list.value.demo && !it.list.value.isDeleted } ||
            snapshot.conflicts.any { it.device == DEMO_DEVICE } ||
            snapshot.categories.values.any { it.value.demo && !it.value.isDeleted }

    /** Appareil Syncthing fictif des copies de conflit de démonstration. */
    const val DEMO_DEVICE = "DEMO000"

    /** Ajoute le chiffre de contrôle EAN-8 ou EAN-13 à [digits] (7 ou 12 chiffres). */
    fun ean(digits: String): String {
        val sum = digits.reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
        return digits + ((10 - sum % 10) % 10)
    }

    /** Petite photo JPEG de démonstration (pommes, 400 × 300). */
    private const val APPLES_JPEG =
        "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"
}
