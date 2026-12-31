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
    /** [shareId] : partage de démonstration où déposer deux cartes, une enseigne, un ticket et la liste de la semaine. Renvoie l'id de cette liste. */
    fun add(folder: MarkGoFolder, deviceId: String? = null, now: Instant = Timestamps.now(), shareId: String? = null): String {
        fun shares(right: String) = shareId?.let { listOf(ShareRight(it, right)) }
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

        fun store(name: String, color: String?, address: String? = null, type: String? = null, shares: List<ShareRight>? = null) =
            Store(id = newId(), name = name, address = address, color = color, type = type, shares = shares, createdAt = now, updatedAt = now, demo = true)
                .also { folder.saveStore(it) }

        val supermarket = store("Supermarché du Centre", "#D32F2F", "12 rue de la Gare", "Alimentation")
        val diy = store("Brico Plus", "#9E9E9E", type = "Bricolage") // gris (0.6.10)
        val bakery = store("Boulangerie Martin", "#F57C00", type = "Boulangerie", shares = shares(ShareRight.READ))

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
            copy(barcode = Barcode("https://example.org/carte/88213", "QR_CODE"), color = "#7B1FA2", notes = "Prêt de 10 documents", type = "Culture", shares = shares(ShareRight.READ))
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
            // Deuxième favorite (0.7.0) : montre la pile des favorites du style Portefeuille.
            copy(storeId = bakery.id, cardNumber = "0815", color = "#F57C00", favorite = true, notes = "10 tampons = 1 baguette", shares = shares(ShareRight.READ))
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
        val bulbs = product("Ampoules LED", "Bricolage", "200000000104", diy, brand = "Lumi")

        fun items(list: ShoppingList, vararg items: ListItem) = items.forEachIndexed { i, item ->
            val t = list.createdAt.plusMillis(i.toLong())
            folder.saveItem(list.id, item.copy(id = newId(), createdAt = t, updatedAt = t, demo = true))
        }
        val list = ShoppingList(id = newId(), name = "Courses de la semaine", color = "#2E7D32", iconText = "7j", shares = shares(ShareRight.EDIT), createdAt = now, updatedAt = now, demo = true)
        folder.saveList(list)
        items(
            list,
            ListItem(id = "", productId = milk.id, quantity = 2.0, createdAt = now, updatedAt = now),
            ListItem(id = "", productId = apples.id, quantity = 1.5, unit = "kg", createdAt = now, updatedAt = now),
            ListItem(id = "", productId = pasta.id, checked = true, checkedAt = now, createdAt = now, updatedAt = now),
            ListItem(id = "", productId = coffee.id, notes = "Arabica", checked = true, checkedAt = now, createdAt = now, updatedAt = now),
            ListItem(id = "", name = "Piles AA", quantity = 4.0, createdAt = now, updatedAt = now),
        )
        val lastWeek = now.minus(Duration.ofDays(7))
        val old = ShoppingList(id = newId(), name = "Marché du samedi", color = "#F57C00", archived = true, createdAt = lastWeek, updatedAt = lastWeek, demo = true)
        folder.saveList(old)
        items(
            old,
            ListItem(id = "", productId = apples.id, quantity = 2.0, unit = "kg", checked = true, checkedAt = lastWeek, createdAt = lastWeek, updatedAt = lastWeek),
            ListItem(id = "", productId = bread.id, checked = true, checkedAt = lastWeek, createdAt = lastWeek, updatedAt = lastWeek),
        )

        // Passages en caisse (0.6.15) : historique des courses faites, « Derniers achats » et suggestions « À racheter ».
        fun checkout(daysAgo: Long, store: Store, total: Double?, vararg bought: Pair<Product, Double?>, list: ShoppingList? = null, otherItems: Boolean = false, more: Checkout.() -> Checkout = { this }): Checkout {
            val at = now.minus(Duration.ofDays(daysAgo)).minus(Duration.ofHours(daysAgo % 5))
            return Checkout(
                id = newId(), at = at, storeId = store.id, listId = list?.id, listName = list?.name, total = total, otherItems = otherItems,
                items = bought.map { (p, q) -> CheckoutItem(productId = p.id, name = p.name, quantity = q, unit = p.defaultUnit) },
                createdAt = at, updatedAt = at, demo = true,
            ).more().also { folder.saveCheckout(it) }
        }
        checkout(60, supermarket, 18.40, coffee to null)
        checkout(30, supermarket, 21.10, coffee to null, otherItems = true)
        checkout(28, supermarket, 6.20, milk to 2.0)
        checkout(21, supermarket, 4.75, milk to 2.0, list = list)
        checkout(14, supermarket, 12.30, milk to 2.0, pasta to null, list = list)
        checkout(9, bakery, 2.10, bread to null)
        // Partagé et soldé (0.8.1).
        val withTicket = checkout(7, supermarket, 34.75, milk to 2.0, apples to 2.0, list = list, otherItems = true) {
            copy(shares = shares(ShareRight.READ), settledAt = now.minus(Duration.ofDays(6)).takeIf { shareId != null })
        }
        folder.savePhoto(photoPath(MarkGoFolder.CHECKOUTS, withTicket.id, PhotoSlot.TICKET), java.util.Base64.getDecoder().decode(TICKET_JPEG))
        checkout(6, bakery, 2.10, bread to null)
        checkout(3, bakery, null, bread to null)
        // Article déjà payé (0.6.16) : resté coché dans la liste, relié au passage en caisse du jour.
        val today = checkout(0, diy, 8.90, bulbs to null, list = list)
        val t = now.plusMillis(10)
        folder.saveItem(list.id, ListItem(id = newId(), productId = bulbs.id, checked = true, checkedAt = now, checkoutId = today.id, createdAt = t, updatedAt = t, demo = true))

        if (deviceId != null) {
            // Ouvertures des cartes (0.6.11), pour les tris « Plus utilisées » et « Récentes ».
            fun opened(card: Card, vararg hoursAgo: Long) = hoursAgo.forEach { h ->
                folder.appendHistory(deviceId, mapOf("type" to "open", "cardId" to card.id, "demo" to true), now.minus(Duration.ofHours(h)))
            }
            opened(superCard, 340, 270, 200, 170, 120, 100, 50)
            opened(bakeryCard, 150, 125, 30)
            opened(pharmacy, 2)
            opened(library, 480)
        }
        return list.id
    }

    const val SHARE_NAME = "Maison (démo)"

    /**
     * Partage de démonstration (0.8.0), identique à celui de la page web : Léa et Tom, une carte, une liste,
     * une enseigne et un ticket qu'ils partagent, un article ajouté par Léa à ma liste [weeklyId]. [store] : dossier du partage, déjà créé.
     */
    fun fillShare(store: FolderStore, weeklyId: String, now: Instant = Timestamps.now()) {
        fun at(minutesAgo: Long) = Timestamps.format(now.minus(Duration.ofMinutes(minutesAgo)))
        fun put(path: String, minutesAgo: Long, vararg fields: Pair<String, Any?>) {
            val obj = kotlinx.serialization.json.buildJsonObject {
                for ((k, v) in fields) when (v) {
                    is String -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                    is Number -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                    is Boolean -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                    is kotlinx.serialization.json.JsonElement -> put(k, v)
                }
                put("demo", kotlinx.serialization.json.JsonPrimitive(true))
                put("createdAt", kotlinx.serialization.json.JsonPrimitive(at(minutesAgo)))
                put("updatedAt", kotlinx.serialization.json.JsonPrimitive(at(minutesAgo)))
            }
            store.writeTextAtomic(path, Codec.json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), obj) + "\n")
        }
        fun member(name: String, color: String) = newId().also { put("members/$it.json", 3000, "id" to it, "name" to name, "color" to color) }
        val lea = member("Léa", "#C2185B")
        val tom = member("Tom", "#0097A7")
        fun published(dir: String, minutesAgo: Long, vararg fields: Pair<String, Any?>): String {
            val id = newId()
            put(if (dir == "lists") "lists/$id/_list.json" else "$dir/$id.json", minutesAgo, "id" to id, *fields, "sharedBy" to lea, "publishedAt" to at(minutesAgo))
            return id
        }
        val barcode = kotlinx.serialization.json.JsonObject(
            mapOf("value" to kotlinx.serialization.json.JsonPrimitive(ean("200987654321")), "format" to kotlinx.serialization.json.JsonPrimitive("EAN_13")),
        )
        published(
            "cards", 120, "name" to "Piscine municipale", "barcode" to barcode, "cardNumber" to "2009 8765 4321", "color" to "#0288D1",
            "type" to "Sport", "notes" to "Bonnet obligatoire", "right" to ShareRight.READ,
        )
        val chocolate = published("products", 200, "name" to "Chocolat pâtissier", "category" to "Épicerie")
        val lemonade = published("products", 200, "name" to "Limonade", "brand" to "Bulle", "category" to "Boissons")
        val market = published(
            "stores", 2000, "name" to "Marché couvert", "address" to "Place Verte", "color" to "#6D4C41", "type" to "Alimentation", "right" to ShareRight.READ,
        )
        val list = published("lists", 90, "name" to "Anniversaire de Tom", "color" to "#C2185B", "iconText" to "Fête", "right" to ShareRight.EDIT)
        fun item(listId: String, minutesAgo: Long, by: String, vararg fields: Pair<String, Any?>) {
            val id = newId()
            put("lists/$listId/$id.json", minutesAgo, "id" to id, "addedBy" to by, *fields)
        }
        item(list, 89, lea, "productId" to chocolate, "quantity" to 2)
        item(list, 88, lea, "productId" to lemonade, "quantity" to 3, "checked" to true, "checkedBy" to tom, "checkedAt" to at(40))
        item(list, 87, tom, "name" to "Bougies")
        // Ticket partagé par Léa (0.8.1).
        val bought = Codec.json.parseToJsonElement("""[{"name":"Ballons"},{"name":"Nappe en papier","quantity":2}]""")
        val paid = published(
            "checkouts", 30, "at" to at(30), "storeId" to market, "listId" to list, "listName" to "Anniversaire de Tom", "total" to 15.8, "items" to bought, "right" to ShareRight.EDIT,
        )
        item(list, 86, lea, "name" to "Ballons", "checked" to true, "checkedBy" to lea, "checkedAt" to at(30), "checkoutId" to paid, "boughtBy" to lea, "boughtAt" to at(30))
        item(weeklyId, 0, lea, "name" to "Tomates grappe", "quantity" to 6)
    }

    /** Supprime (logiquement) tous les objets de démonstration encore actifs, et annule leurs achats. */
    fun remove(folder: MarkGoFolder, snapshot: Snapshot, deviceId: String? = null, now: Instant = Timestamps.now()) {
        snapshot.cards.values.filter { it.value.from == null && it.value.demo && !it.value.isDeleted }.forEach { folder.deleteCard(it, now) }
        snapshot.stores.values.filter { it.value.from == null && !it.value.foreign && it.value.demo && !it.value.isDeleted }.forEach { folder.deleteStore(it, now) }
        snapshot.products.values.filter { !it.value.foreign && it.value.demo && !it.value.isDeleted }.forEach { folder.deleteProduct(it, now) }
        snapshot.lists.values.map { it.list }.filter { it.value.from == null && it.value.demo && !it.value.isDeleted }.forEach { folder.deleteList(it, now) }
        snapshot.categories.values.filter { it.value.demo && !it.value.isDeleted }
            .forEach { folder.saveCategory(it.value.copy(deletedAt = now, updatedAt = now), it.raw) }
        snapshot.checkouts.values.filter { it.value.from == null && it.value.demo && !it.value.isDeleted }
            .forEach { folder.saveCheckout(it.value.copy(deletedAt = now, updatedAt = now), it.raw) }
        snapshot.conflicts.filter { it.device == DEMO_DEVICE }.forEach { folder.deleteConflictCopy(it) }
        if (deviceId != null) {
            folder.loadHistory().purchases.filter { it.demo }.forEach {
                folder.appendHistory(deviceId, mapOf("type" to "cancel", "ref" to it.id), now)
            }
        }
    }

    fun hasActive(snapshot: Snapshot): Boolean =
        snapshot.activeCards().any { it.demo && it.from == null } || snapshot.activeStores().any { it.demo && it.from == null } ||
            snapshot.activeProducts().any { it.demo } || snapshot.lists.values.any { it.list.value.demo && it.list.value.from == null && !it.list.value.isDeleted } ||
            snapshot.conflicts.any { it.device == DEMO_DEVICE } ||
            snapshot.categories.values.any { it.value.demo && !it.value.isDeleted } ||
            snapshot.checkouts.values.any { it.value.from == null && it.value.demo && !it.value.isDeleted }

    /** Appareil Syncthing fictif des copies de conflit de démonstration. */
    const val DEMO_DEVICE = "DEMO000"

    /** Ajoute le chiffre de contrôle EAN-8 ou EAN-13 à [digits] (7 ou 12 chiffres). */
    fun ean(digits: String): String {
        val sum = digits.reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
        return digits + ((10 - sum % 10) % 10)
    }

    /** Photo de ticket de démonstration (niveaux de gris, 240 × 420, 13 Ko). */
    private const val TICKET_JPEG =
        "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" +
        "1Pk6H6dz/VSf7U+Tofp3P9VJ/tT5Oh+nc/1Un+1Pk6H6dz/VSf7U+Tofp3P9VJ/tT5Oh+nc/1Un+1Pk6H6dz/VSf7U+Tofp3P9VJ/tT5Oh+nc/1U" +
        "n+1Pk6H6dz/VSf7U+Tofp3P9VJ/tT5Oh+nc/1Un+1Pk6H6dz/VSf7U+Tofp3P9VJ/tT5Oh+nc/1Un+1Pk6H6dz/VSf7U+Tofp3P9VJ/tT5Oh+nc/" +
        "1Un+1Pk6H6dz/VSf7VZDaxwOWRpiSMeOZ3H3EmrqVTdXcVnHzJuZp7lImfHv0g4qi34tZ3Ns1xHI4gRdRleJ0XHmCwAPwr2DilpcrIYZHYxqGZOW" +
        "2rB6ELjJHuFRtuMWd3O0MBmaRTpYG3kGk+RJXA+NWR8TtJeIyWCTA3Ma6mjwdht36dxU4L2C4uJ4IZNUluQJFwRpJ6e+r6UpSlKUpSqbm7itQplL" +
        "ZboqIzsfgATS1u4LyATW8ivGcjUO2OufKoWHEbXiUbyWcolRG0MQCN/j1q93EcbOwJCgk6VJPwA3NY4uMWct5HaBpUnkBKJJA6EgdfnAeVe23FbW" +
        "7cLbmZwSVDiCTTkdfFpx+NbaxS8WtIrt7YtK80YBdI4HfSD0+aDVkd/by3YtVdueYhNoZGUhScZORt7utZxx7hzRwOkzuLgsIgkLsW09dgM7VrtL" +
        "uC9gE1tIJIycZHn5EdqupVF/+z7n/wBpv7Gvl7lXf/w4j0AnCKWA8g+9dFGEvpor25DRrYDWV6btkf8AFe8BIXinGyxwBcAk/CuHYSypfWfGHgkV" +
        "Lm8kDSkrpKP4VHXO2D1Fd3gf7e45/wC7H+U13KUpSlKUpSqbnDpyluDBIwyrLp1bdcAgj8K+Ys0u7jgMtrZRM6m8eKeWJgGkT+JxqIGT061s9EMI" +
        "eJxJbvCi3j4BK4Xp4didx93trs2V7b38TS2snMRWKE6SNx161yOEL8o+kN/xJt44f+lhPu+cfv8A71WDJwSXh0Npd+sw3U5VoiFOzEkspG+B7Sa+" +
        "jr52BblvS7ifqssUZ5UWeZEXzt7GFWKeV6as0zKNXD/ndASH3xXC4XzkX0eaGNXkL3JRXbSG+OD/AGrv+iOk8OnbJ5z3MjTRkY5b91/AV3KV4yhl" +
        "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" +
        "WKX9iWv1ib8sVdmH9U9FfrD/AOVax+h/7zWn2/yNWKX9iWv1ib8sVdmH9U9FfrD/AOVax+h/7zWn2/yNWKX9iWv1ib8sVdmH9U9FfrD/AOVax+h/" +
        "7zWn2/yNWKX9iWv1ib8sVdmH9U9FfrD/AOVax+h/7zWn2/yNX6XSlKUpSlK+Ah/VPRX6w/8AlWsfof8AvNafb/I1Ypf2Ja/WJvyxV2Yf1T0V+sP/" +
        "AJVrH6H/ALzWn2/yNWKX9iWv1ib8sVdmH9U9FfrD/wCVax+h/wC81p9v8jVil/Ylr9Ym/LFXZh/VPRX6w/8AlWsfof8AvNafb/I1Ypf2Ja/WJvyx" +
        "V2Yf1T0V+sP/AJVrH6H/ALzWn2/yNWKX9iWv1ib8sVdmH9U9FfrD/wCVax+h/wC81p9v8jVil/Ylr9Ym/LFXZh/VPRX6w/8AlWsfof8AvNafb/I1" +
        "fpdKUpSlKUr4CH9U9FfrD/5VrH6H/vNafb/I1Ypf2Ja/WJvyxV2Yf1T0V+sP/lWsfof+81p9v8jVil/Ylr9Ym/LFXZh/VPRX6w/+Vax+h/7zWn2/" +
        "yNWKX9iWv1ib8sVdmH9U9FfrD/5VrH6H/vNafb/I1Ypf2Ja/WJvyxV2Yf1T0V+sP/lWsfof+81p9v8jVil/Ylr9Ym/LFXZh/VPRX6w/+Vax+h/7z" +
        "Wn2/yNWKX9iWv1ib8sVdmH9U9FfrD/5VrH6H/vNafb/I1fpdKUpSlKUrnrwPh6paqLfw2jFoRrbwEnJ777jvULP0e4ZY3KXFrbaJUzpbmMcZGOhP" +
        "kagfRjhDQLCbT9GjMyjmPsSAD3/lH3VcvA+Hqlqot/DaMWhGtvAScnvvuO9Qs/R7hljcpcWttolTOluYxxkY6E+RqB9GOENAsJtP0aMzKOY+xIAP" +
        "f+UfdVy8D4eqWqi38NoxaEa28BJye++471Cz9HuGWNylxa22iVM6W5jHGRjoT5GoH0Y4Q0Cwm0/RozMo5j7EgA9/5R91XLwPh6paqLfw2jFoRrbw" +
        "EnJ777jvULP0e4ZY3KXFrbaJUzpbmMcZGOhPkagfRjhDQLCbT9GjMyjmPsSAD3/lH3VcvA+Hqlqot/DaMWhGtvAScnvvuO9Qs/R7hljcpcWttolT" +
        "OluYxxkY6E+RqB9GOENAsJtP0aMzKOY+xIAPf+UfdVy8D4eqWqi38NoxaEa28BJye++471Cz9HuGWNylxa22iVM6W5jHGRjoT5GoH0Y4Q0Cwm0/R" +
        "ozMo5j7EgA9/5R91XLwPh6paqLfw2jFoRrbwEnJ777jvULP0e4ZY3KXFrbaJUzpbmMcZGOhPka6dKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlK" +
        "UpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpSlKUpX//Z"

    /** Petite photo JPEG de démonstration (pommes, 400 × 300). */
    private const val APPLES_JPEG =
        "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"
}
