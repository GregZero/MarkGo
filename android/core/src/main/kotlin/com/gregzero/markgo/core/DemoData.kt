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
        fun store(name: String, color: String?, address: String? = null) =
            Store(id = newId(), name = name, address = address, color = color, createdAt = now, updatedAt = now, demo = true)
                .also { folder.saveStore(it) }

        val supermarket = store("Supermarché du Centre", "#D32F2F", "12 rue de la Gare")
        val diy = store("Brico Plus", "#1976D2")
        val bakery = store("Boulangerie Martin", "#F57C00")

        fun card(name: String, build: Card.() -> Card) =
            Card(id = newId(), name = name, createdAt = now, updatedAt = now, demo = true).build().also { folder.saveCard(it) }

        card("Carte Supermarché du Centre") {
            copy(
                storeId = supermarket.id,
                barcode = Barcode(ean("200123456789"), "EAN_13"),
                cardNumber = "2001 2345 6789",
                account = Account(login = "demo@example.org", url = "https://example.org/compte"),
                color = "#D32F2F",
                favorite = true,
                notes = "Bon de réduction tous les 500 points",
            )
        }
        card("Brico Plus") {
            copy(storeId = diy.id, barcode = Barcode("BP-0042-7781", "CODE_128"), color = "#1976D2")
        }
        val library = card("Médiathèque") {
            copy(barcode = Barcode("https://example.org/carte/88213", "QR_CODE"), color = "#7B1FA2", notes = "Prêt de 10 documents")
        }
        // Conflit Syncthing simulé (0.6.0) : la même carte modifiée sur un « autre appareil », pour essayer l'écran
        // « Problèmes du dossier ». Copie plus ancienne d'une heure : la version d'origine reste affichée.
        val earlier = now.minus(Duration.ofHours(1))
        folder.saveDemoConflictCopy(library.copy(notes = "Prêt de 15 documents", color = "#00838F", updatedAt = earlier), earlier)
        card("Pharmacie des Halles") {
            copy(barcode = Barcode(ean("9638507"), "EAN_8"), color = "#388E3C")
        }
        card("Boulangerie Martin") {
            copy(storeId = bakery.id, cardNumber = "0815", color = "#F57C00", notes = "10 tampons = 1 baguette")
        }

        // Articles, listes et historique (0.5.0, complétés en 0.5.1) : tous les modules ont des exemples.
        fun product(name: String, category: String, barcode: String? = null, store: Store? = null, unit: String? = null, brand: String? = null) =
            Product(
                id = newId(), name = name, brand = brand, category = category, barcode = barcode?.let { Barcode(ean(it), "EAN_13") },
                storeId = store?.id, defaultUnit = unit, createdAt = now, updatedAt = now, demo = true,
            ).also { folder.saveProduct(it) }

        val milk = product("Lait demi-écrémé", "Crèmerie", "200000000101", supermarket, brand = "Ferme du Val")
        val pasta = product("Pâtes", "Épicerie", "200000000102", supermarket, brand = "Grano")
        val coffee = product("Café moulu", "Épicerie", "200000000103", brand = "Arabica d'or")
        val apples = product("Pommes", "Fruits et légumes", store = supermarket, unit = "kg")
        val bread = product("Pain de mie", "Boulangerie", store = bakery)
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
        }
    }

    /** Supprime (logiquement) tous les objets de démonstration encore actifs, et annule leurs achats. */
    fun remove(folder: MarkGoFolder, snapshot: Snapshot, deviceId: String? = null, now: Instant = Timestamps.now()) {
        snapshot.cards.values.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteCard(it, now) }
        snapshot.stores.values.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteStore(it, now) }
        snapshot.products.values.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteProduct(it, now) }
        snapshot.lists.values.map { it.list }.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteList(it, now) }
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
            snapshot.conflicts.any { it.device == DEMO_DEVICE }

    /** Appareil Syncthing fictif des copies de conflit de démonstration. */
    const val DEMO_DEVICE = "DEMO000"

    /** Ajoute le chiffre de contrôle EAN-8 ou EAN-13 à [digits] (7 ou 12 chiffres). */
    fun ean(digits: String): String {
        val sum = digits.reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
        return digits + ((10 - sum % 10) % 10)
    }
}
