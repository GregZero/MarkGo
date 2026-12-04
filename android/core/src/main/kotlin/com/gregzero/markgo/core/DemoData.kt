package com.gregzero.markgo.core

import java.time.Instant

/**
 * Données de démonstration pour essayer l'application sans saisir de vraies cartes.
 * Chaque objet créé porte `demo: true` (DATA_FORMAT.md § 3.1) et peut être retiré d'un coup.
 * À compléter à chaque nouvelle fonction.
 */
object DemoData {

    fun add(folder: MarkGoFolder, now: Instant = Timestamps.now()) {
        fun store(name: String, color: String?, address: String? = null) =
            Store(id = newId(), name = name, address = address, color = color, createdAt = now, updatedAt = now, demo = true)
                .also { folder.saveStore(it) }

        val supermarket = store("Supermarché du Centre", "#D32F2F", "12 rue de la Gare")
        val diy = store("Brico Plus", "#1976D2")
        val bakery = store("Boulangerie Martin", "#F57C00")

        fun card(name: String, build: Card.() -> Card) =
            folder.saveCard(Card(id = newId(), name = name, createdAt = now, updatedAt = now, demo = true).build())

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
        card("Médiathèque") {
            copy(barcode = Barcode("https://example.org/carte/88213", "QR_CODE"), color = "#7B1FA2", notes = "Prêt de 10 documents")
        }
        card("Pharmacie des Halles") {
            copy(barcode = Barcode(ean("9638507"), "EAN_8"), color = "#388E3C")
        }
        card("Boulangerie Martin") {
            copy(storeId = bakery.id, cardNumber = "0815", color = "#F57C00", notes = "10 tampons = 1 baguette")
        }

        // Articles et liste de courses (0.5.0).
        fun product(name: String, category: String, barcode: String? = null, store: Store? = null, unit: String? = null) =
            Product(
                id = newId(), name = name, category = category, barcode = barcode?.let { Barcode(ean(it), "EAN_13") },
                storeId = store?.id, defaultUnit = unit, createdAt = now, updatedAt = now, demo = true,
            ).also { folder.saveProduct(it) }

        val milk = product("Lait demi-écrémé", "Crèmerie", "200000000101", supermarket)
        val pasta = product("Pâtes", "Épicerie", "200000000102", supermarket)
        val coffee = product("Café moulu", "Épicerie", "200000000103")
        val apples = product("Pommes", "Fruits et légumes", store = supermarket, unit = "kg")
        product("Pain de mie", "Boulangerie", store = bakery)
        product("Ampoules LED", "Bricolage", "200000000104", diy)
        val list = ShoppingList(id = newId(), name = "Courses de la semaine", storeId = supermarket.id, createdAt = now, updatedAt = now, demo = true)
        folder.saveList(list)
        listOf(
            ListItem(id = "", productId = milk.id, quantity = 2.0, createdAt = now, updatedAt = now),
            ListItem(id = "", productId = apples.id, quantity = 1.5, unit = "kg", createdAt = now, updatedAt = now),
            ListItem(id = "", productId = pasta.id, createdAt = now, updatedAt = now),
            ListItem(id = "", productId = coffee.id, notes = "Arabica", createdAt = now, updatedAt = now),
            ListItem(id = "", name = "Piles AA", quantity = 4.0, createdAt = now, updatedAt = now),
        ).forEachIndexed { i, item ->
            val t = now.plusMillis(i.toLong())
            folder.saveItem(list.id, item.copy(id = newId(), createdAt = t, updatedAt = t, demo = true))
        }
    }

    /** Supprime (logiquement) tous les objets de démonstration encore actifs. */
    fun remove(folder: MarkGoFolder, snapshot: Snapshot, now: Instant = Timestamps.now()) {
        snapshot.cards.values.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteCard(it, now) }
        snapshot.stores.values.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteStore(it, now) }
        snapshot.products.values.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteProduct(it, now) }
        snapshot.lists.values.map { it.list }.filter { it.value.demo && !it.value.isDeleted }.forEach { folder.deleteList(it, now) }
    }

    fun hasActive(snapshot: Snapshot): Boolean =
        snapshot.activeCards().any { it.demo } || snapshot.activeStores().any { it.demo } ||
            snapshot.activeProducts().any { it.demo } || snapshot.lists.values.any { it.list.value.demo && !it.list.value.isDeleted }

    /** Ajoute le chiffre de contrôle EAN-8 ou EAN-13 à [digits] (7 ou 12 chiffres). */
    fun ean(digits: String): String {
        val sum = digits.reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
        return digits + ((10 - sum % 10) % 10)
    }
}
