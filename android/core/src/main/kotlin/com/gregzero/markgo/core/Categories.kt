package com.gregzero.markgo.core

import java.time.Instant

/**
 * Une catégorie telle qu'affichée (DATA_FORMAT.md § 4.6) : son nom et sa fiche `categories/<id>.json`, nulle quand le
 * nom n'est porté que par des objets (catégorie créée en tapant un nom, ou venue d'un autre appareil).
 */
data class CategoryEntry(val kind: String, val name: String, val stored: Stored<Category>?) {
    /** Types de magasin d'un rayon. */
    val storeTypes: List<String> get() = stored?.value?.storeTypes.orEmpty()
}

/** Ordre d'affichage des catégories (0.7.3, demande de Greg) ; [MANUAL] : les positions écrites dans les fiches. */
enum class CategorySort { MANUAL, NAME, MODIFIED, USED }

/** Tri choisi sur cet appareil pour chaque famille, et achats par nom de catégorie pour « Les plus utilisées ». */
data class CategoryOrder(
    val sorts: Map<String, CategorySort> = emptyMap(),
    val purchases: Map<String, Map<String, Int>> = emptyMap(),
) {
    fun sort(kind: String): CategorySort = sorts[kind] ?: CategorySort.MANUAL
}

/**
 * Types de magasin et rayons (0.6.11, demande de Greg) : les objets les citent par leur nom (magasin `type`, carte
 * `type`, article `category`) ; les fiches de `categories/` donnent l'ordre et les liens rayon → types de magasin.
 */
object Categories {
    /** Type de magasin d'une carte : celui de son magasin, sinon le sien. */
    fun cardType(snapshot: Snapshot, card: Card): String? =
        snapshot.store(card.storeId)?.type?.takeIf { it.isNotBlank() } ?: card.type?.takeIf { it.isNotBlank() }

    /** Noms utilisés par les objets actifs. */
    fun used(snapshot: Snapshot, kind: String): Map<String, Int> {
        val names = when (kind) {
            CategoryKind.STORE_TYPE -> snapshot.activeStores().mapNotNull { it.type } +
                snapshot.activeCards().filter { snapshot.store(it.storeId) == null }.mapNotNull { it.type }
            else -> snapshot.activeProducts().map { it.aisle }
        }
        return names.map { it.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
    }

    /** Fiche active d'une catégorie par nom (la plus récente si deux appareils ont créé le même nom). */
    fun stored(snapshot: Snapshot, kind: String, name: String): Stored<Category>? =
        snapshot.categories.values.filter { !it.value.isDeleted && it.value.kind == kind && it.value.name == name }
            .maxByOrNull { it.value.updatedAt }

    /**
     * Achats par catégorie (§ 4.6) : pour un rayon, le nombre d'articles achetés ; pour un type de magasin, le nombre
     * de passages en caisse (dans les anciens journaux, un magasin compte une fois par jour).
     */
    fun purchased(snapshot: Snapshot, history: History, kind: String): Map<String, Int> {
        if (kind == CategoryKind.AISLE) {
            return Histories.purchases(snapshot, history).mapNotNull { snapshot.product(it.productId)?.aisle }.groupingBy { it }.eachCount()
        }
        val days = history.purchases.filter { it.storeId != null }.distinctBy { it.storeId to Math.floorDiv(it.at.toEpochMilli(), 86_400_000L) }.map { it.storeId }
        return (days + snapshot.activeCheckouts().filter { it.from == null }.map { it.storeId })
            .mapNotNull { snapshot.store(it)?.type?.trim()?.ifEmpty { null } }.groupingBy { it }.eachCount()
    }

    /** [snapshot] où les catégories s'affichent partout dans l'ordre choisi ([sorts], par famille). */
    fun ordered(snapshot: Snapshot, history: History, sorts: Map<String, CategorySort>): Snapshot =
        snapshot.copy(categoryOrder = CategoryOrder(sorts, sorts.filterValues { it == CategorySort.USED }.mapValues { (kind, _) -> purchased(snapshot, history, kind) }))

    /**
     * Toutes les catégories d'une famille, dans l'ordre [sort] (par défaut celui choisi pour l'affichage). Manuel : par
     * position, puis par nom, celles sans position à la fin. Alphabétique : sans tenir compte des accents, « À compléter » avec les A (0.7.4, demande
     * de Greg). Autres tris : « À compléter » reste à la fin.
     */
    fun list(snapshot: Snapshot, kind: String, sort: CategorySort = snapshot.categoryOrder.sort(kind)): List<CategoryEntry> {
        val files = snapshot.categories.values.filter { !it.value.isDeleted && it.value.kind == kind && it.value.name.isNotBlank() }
            .groupBy { it.value.name }.mapValues { (_, v) -> v.maxBy { it.value.updatedAt } }
        val names = files.keys + used(snapshot, kind).keys
        val entries = names.map { CategoryEntry(kind, it, files[it]) }
        if (sort != CategorySort.MANUAL) {
            val bought = snapshot.categoryOrder.purchases[kind].orEmpty()
            return entries.sortedWith(
                compareBy<CategoryEntry> { sort != CategorySort.NAME && kind == CategoryKind.AISLE && it.name == AISLE_TO_COMPLETE }
                    .thenByDescending {
                        when (sort) {
                            // Sans fiche : pas de date de modification, donc après les autres.
                            CategorySort.MODIFIED -> it.stored?.value?.updatedAt?.toEpochMilli() ?: Long.MIN_VALUE
                            CategorySort.USED -> (bought[it.name] ?: 0).toLong()
                            else -> 0L
                        }
                    }
                    .thenComparator { a, b -> FrenchOrder.compare(a.name, b.name) },
            )
        }
        return entries.sortedWith { a, b ->
            val oa = a.stored?.value?.order
            val ob = b.stored?.value?.order
            when {
                oa != null && ob != null && oa != ob -> oa.compareTo(ob)
                oa != null && ob == null -> -1
                oa == null && ob != null -> 1
                // « À compléter » non rangé : après les autres rayons, comme les articles sans rayon avant 0.7.2.
                kind == CategoryKind.AISLE && (a.name == AISLE_TO_COMPLETE) != (b.name == AISLE_TO_COMPLETE) -> if (a.name == AISLE_TO_COMPLETE) 1 else -1
                else -> FrenchOrder.compare(a.name, b.name)
            }
        }
    }

    fun names(snapshot: Snapshot, kind: String): List<String> = list(snapshot, kind).map { it.name }

    /**
     * Rayons dans l'ordre, ceux liés au type de magasin [storeType] d'abord (liste qui porte le nom d'un magasin), puis
     * les autres. Sans type, la première liste est vide.
     */
    fun aisles(snapshot: Snapshot, storeType: String?): Pair<List<String>, List<String>> {
        val all = list(snapshot, CategoryKind.AISLE)
        if (storeType.isNullOrBlank()) return emptyList<String>() to all.map { it.name }
        val (linked, others) = all.partition { storeType in it.storeTypes }
        return linked.map { it.name } to others.map { it.name }
    }

    /** Position d'un rayon pour trier les articles (rayons liés d'abord), un nom inconnu à la fin. */
    fun aisleRank(snapshot: Snapshot, storeType: String?): (String?) -> Int {
        val (linked, others) = aisles(snapshot, storeType)
        val rank = (linked + others).withIndex().associate { (i, n) -> n to i }
        return { name -> name?.takeIf { it.isNotBlank() }?.let { rank[it] } ?: Int.MAX_VALUE }
    }

    // --- Modifications (Réglages › Catégories) ---

    /** Renomme [old] en [new] partout ; un nom déjà pris revient à fusionner. */
    fun rename(folder: MarkGoFolder, snapshot: Snapshot, kind: String, old: String, new: String, now: Instant = Timestamps.now()) {
        val target = new.trim()
        if (target.isEmpty() || target == old) return
        if (list(snapshot, kind).any { it.name == target }) return merge(folder, snapshot, kind, old, target, now)
        replaceReferences(folder, snapshot, kind, old, target, now)
        val file = stored(snapshot, kind, old)
        if (file != null) folder.saveCategory(file.value.copy(name = target, updatedAt = now), file.raw)
    }

    /** Fusionne [from] dans [into] : les objets de [from] passent dans [into], et [from] disparaît. */
    fun merge(folder: MarkGoFolder, snapshot: Snapshot, kind: String, from: String, into: String, now: Instant = Timestamps.now()) {
        if (from == into) return
        replaceReferences(folder, snapshot, kind, from, into, now)
        val source = stored(snapshot, kind, from)
        if (kind == CategoryKind.AISLE && source != null && source.value.storeTypes.orEmpty().isNotEmpty()) {
            // Le rayon fusionné garde les types de magasin des deux.
            val dest = stored(snapshot, kind, into)
            val links = (dest?.value?.storeTypes.orEmpty() + source.value.storeTypes.orEmpty()).distinct()
            if (dest != null) folder.saveCategory(dest.value.copy(storeTypes = links, updatedAt = now), dest.raw)
            else folder.saveCategory(Category(newId(), kind, into, storeTypes = links, createdAt = now, updatedAt = now))
        }
        if (source != null) folder.saveCategory(source.value.copy(deletedAt = now, updatedAt = now), source.raw)
    }

    /** Supprime une catégorie : les objets qui la portaient n'en ont plus, un article passe donc dans « À compléter » (DATA_FORMAT.md § 4.6). */
    fun delete(folder: MarkGoFolder, snapshot: Snapshot, kind: String, name: String, now: Instant = Timestamps.now()) {
        replaceReferences(folder, snapshot, kind, name, null, now)
        snapshot.categories.values.filter { !it.value.isDeleted && it.value.kind == kind && it.value.name == name }
            .forEach { folder.saveCategory(it.value.copy(deletedAt = now, updatedAt = now), it.raw) }
    }

    /** Déplace [name] de [delta] places dans l'ordre manuel ; toutes les catégories de la famille reçoivent leur position. */
    fun move(folder: MarkGoFolder, snapshot: Snapshot, kind: String, name: String, delta: Int, now: Instant = Timestamps.now()) {
        val entries = list(snapshot, kind, CategorySort.MANUAL).toMutableList()
        val i = entries.indexOfFirst { it.name == name }
        val j = i + delta
        if (i < 0 || j !in entries.indices) return
        entries.add(j, entries.removeAt(i))
        writeOrder(folder, entries, now)
    }

    /** Écrit la position de chaque catégorie (créant les fiches manquantes) quand elle change. */
    fun writeOrder(folder: MarkGoFolder, entries: List<CategoryEntry>, now: Instant = Timestamps.now()) {
        entries.forEachIndexed { index, e ->
            val order = index.toDouble()
            val s = e.stored
            if (s == null) folder.saveCategory(Category(newId(), e.kind, e.name, order = order, createdAt = now, updatedAt = now))
            else if (s.value.order != order) folder.saveCategory(s.value.copy(order = order, updatedAt = now), s.raw)
        }
    }

    /** Crée une catégorie (à la fin) si elle n'existe pas encore ; [storeTypes] pour un rayon. */
    fun create(folder: MarkGoFolder, snapshot: Snapshot, kind: String, name: String, storeTypes: List<String>? = null, now: Instant = Timestamps.now()) {
        val n = name.trim()
        if (n.isEmpty() || stored(snapshot, kind, n) != null) return
        val last = list(snapshot, kind).mapNotNull { it.stored?.value?.order }.maxOrNull() ?: -1.0
        folder.saveCategory(Category(newId(), kind, n, order = last + 1, storeTypes = storeTypes?.takeIf { it.isNotEmpty() }, createdAt = now, updatedAt = now))
    }

    /** Types de magasin où l'on trouve le rayon [aisle]. */
    fun setStoreTypes(folder: MarkGoFolder, snapshot: Snapshot, aisle: String, types: List<String>, now: Instant = Timestamps.now()) {
        val s = stored(snapshot, CategoryKind.AISLE, aisle)
        val links = types.distinct().takeIf { it.isNotEmpty() }
        if (s != null) folder.saveCategory(s.value.copy(storeTypes = links, updatedAt = now), s.raw)
        else {
            val last = list(snapshot, CategoryKind.AISLE).mapNotNull { it.stored?.value?.order }.maxOrNull()
            folder.saveCategory(Category(newId(), CategoryKind.AISLE, aisle, order = last?.plus(1), storeTypes = links, createdAt = now, updatedAt = now))
        }
    }

    /** Ni supprimé, ni venu d'un partage : le type d'une fiche reçue reste celui choisi par la personne qui la partage. */
    private val Entity.isMine get() = !isDeleted && from == null && !foreign

    /** Remplace le nom [old] par [new] (null : retire) dans tous les objets qui le citent. */
    private fun replaceReferences(folder: MarkGoFolder, snapshot: Snapshot, kind: String, old: String, new: String?, now: Instant) {
        if (kind == CategoryKind.STORE_TYPE) {
            snapshot.stores.values.filter { it.value.isMine && it.value.type == old }
                .forEach { folder.saveStore(it.value.copy(type = new, updatedAt = now), it.raw) }
            snapshot.cards.values.filter { it.value.isMine && it.value.type == old }
                .forEach { folder.saveCard(it.value.copy(type = new, updatedAt = now), it.raw) }
            // Les rayons liés à ce type suivent.
            snapshot.categories.values.filter { !it.value.isDeleted && it.value.kind == CategoryKind.AISLE && old in it.value.storeTypes.orEmpty() }
                .forEach { s ->
                    val links = s.value.storeTypes.orEmpty().map { if (it == old) new else it }.filterNotNull().distinct()
                    folder.saveCategory(s.value.copy(storeTypes = links.takeIf { it.isNotEmpty() }, updatedAt = now), s.raw)
                }
        } else {
            snapshot.products.values.filter { it.value.isMine && it.value.aisle == old }
                .forEach { folder.saveProduct(it.value.copy(category = new, updatedAt = now), it.raw) }
        }
    }
}
