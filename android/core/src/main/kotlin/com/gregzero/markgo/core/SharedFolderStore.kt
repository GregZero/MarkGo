package com.gregzero.markgo.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** Personne d'un partage : pseudo et couleur (DATA_FORMAT.md § 13.1). */
data class Person(val id: String, val name: String, val color: String? = null, /** Profil créé pour la démonstration. */ val demo: Boolean = false)

/** Partage ouvert sur cet appareil. [key] : adresse du dossier, propre à l'appareil. */
data class ShareInfo(
    val key: String,
    val id: String?,
    val name: String,
    val color: String? = null,
    val readOnly: Boolean = false,
    /** Dossier inaccessible ou qui n'est plus un partage : message pour l'utilisateur. */
    val error: String? = null,
    /** Partage que mon dossier ne connaît pas ou plus, quitté depuis un autre appareil : à rejoindre ou à oublier ici. */
    val left: Boolean = false,
    val members: List<String> = emptyList(),
    /** Fiches que j'y partage, et que j'en reçois. */
    val sent: Int = 0,
    val received: Int = 0,
)

/** Fiche reçue que j'ai masquée (§ 13.7) ; [at] : date d'un ticket, qui n'a pas de nom. */
data class HiddenItem(val id: String, val dir: String, val name: String, val by: String, val at: String? = null)

/** État des partages, pour l'affichage. */
data class Sharing(
    val me: Person? = null,
    /** Partages rejoints d'après `me.json` (id, nom), ouverts ou non sur cet appareil. */
    val joined: List<Pair<String, String>> = emptyList(),
    val people: Map<String, Person> = emptyMap(),
    val shares: List<ShareInfo> = emptyList(),
    val hidden: List<HiddenItem> = emptyList(),
)

/** Dossier choisi comme partage (§ 13.2). */
sealed interface ShareStatus {
    data object Empty : ShareStatus
    /** Dossier personnel MarkGo. */
    data object Personal : ShareStatus
    /** Dossier non vide qui n'est pas à MarkGo. */
    data object Other : ShareStatus
    data class Ready(val id: String, val name: String, val color: String?, val readOnly: Boolean) : ShareStatus
}

/** Ticket soldé par la personne qui a payé (§ 13.8). */
class SettledException : Exception("Ce ticket est soldé : seule la personne qui a payé peut le rouvrir.")

class ShareReadOnlyException : Exception("Partagé en lecture seule : seule la personne qui partage peut le modifier.")

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

/**
 * Partages (docs/DATA_FORMAT.md § 13, depuis 0.8.0). Même logique que `web/js/share.js`, vérifiée sur `samples-share/`.
 *
 * Présente le dossier [personal] et les partages ouverts ([mounted] : clé → dossier) comme un seul [FolderStore] : ce que les
 * autres partagent apparaît dans `cards/`, `lists/`, `stores/` et `checkouts/` avec un champ `from`, jamais écrit. [sync], à appeler avant chaque
 * lecture, recopie mes fiches partagées vers les partages et rapporte chez moi les changements des autres.
 */
class SharedFolderStore(
    val personal: FolderStore,
    mounted: Map<String, FolderStore> = emptyMap(),
    /** Id et nom d'un partage, vus la dernière fois : à montrer tant que son dossier est illisible. */
    known: Map<String, Pair<String?, String>> = emptyMap(),
) : FolderStore {

    private class Share(val key: String, val store: FolderStore, var name: String) {
        var id: String? = null
        var color: String? = null
        var readOnly = false
        var error: String? = null
        var left = false
        var members: Map<String, JsonObject> = emptyMap()
        var sent = 0
        var received = 0
    }

    private class Received(val dir: String, val share: Share, val right: String, val by: String, val name: String, val at: String?, var state: JsonObject) {
        val hidden get() = state.flag("hidden")
        val canEdit get() = right == ShareRight.EDIT
    }

    private class Target(val share: Share, val right: String) {
        val canEdit get() = right == ShareRight.EDIT
    }


    private val shares = mounted.map { (key, store) -> Share(key, store, known[key]?.second ?: "Partage").apply { id = known[key]?.first } }
    private var me: JsonObject? = null
    private val myId: String? get() = me?.text("id")

    /** Fiches reçues, par id. */
    private var received: Map<String, Received> = emptyMap()

    /** `products/<id>` ou `stores/<id>` qui n'existe que dans un partage. */
    private var foreign: MutableMap<String, Share> = mutableMapOf()

    /** JSON déjà décodé, réutilisé tant que le stockage rend le même tableau d'octets. */
    private val parsed = java.util.concurrent.ConcurrentHashMap<Pair<FolderStore, String>, Pair<ByteArray, JsonObject?>>()

    /** Contenu enrichi rendu par [readBytes], avec les octets et l'état dont il vient : même tableau si rien n'a changé. */
    private val enriched = java.util.concurrent.ConcurrentHashMap<String, Triple<ByteArray, String, ByteArray>>()

    // --- Lecture ---

    private fun FolderStore.json(path: String): JsonObject? {
        val bytes = readBytes(path) ?: return null
        parsed[this to path]?.let { (seen, obj) -> if (seen === bytes) return obj }
        return parse(bytes).also { parsed[this to path] = bytes to it }
    }

    private fun FolderStore.ids(dir: String): List<String> =
        list(dir).filter { !it.isDirectory }.mapNotNull { JSON_NAME_RE.matchEntire(it.name)?.groupValues?.get(1) }

    private fun FolderStore.listIds(): List<String> = list(LISTS).filter { it.isDirectory && UUID_RE.matches(it.name) }.map { it.name }

    private fun FolderStore.readAll(dir: String): Map<String, JsonObject> =
        ids(dir).mapNotNull { id -> json("$dir/$id.json")?.takeIf { it.text("id") == id }?.let { id to it } }.toMap()

    private fun FolderStore.readLists(): Map<String, JsonObject> =
        listIds().mapNotNull { id -> json("$LISTS/$id/$META")?.takeIf { it.text("id") == id }?.let { id to it } }.toMap()

    private fun FolderStore.photosOf(dir: String, id: String): List<String> =
        list(dir).map { it.name }.filter { PHOTO_NAME_RE.matchEntire(it)?.groupValues?.get(1) == id }

    /** Rend les photos d'une fiche identiques dans [to]. */
    private fun copyPhotos(from: FolderStore, to: FolderStore, dir: String, id: String) {
        val source = from.photosOf(dir, id)
        val dest = to.photosOf(dir, id)
        for (name in source) {
            val bytes = from.readBytes("$dir/$name") ?: continue
            if (name !in dest || to.readBytes("$dir/$name")?.contentEquals(bytes) != true) to.writeBytesAtomic("$dir/$name", bytes)
        }
        (dest - source.toSet()).forEach { to.delete("$dir/$it") }
    }

    // --- Rapprochement (§ 13.3) ---

    private fun toCopy(obj: JsonObject, extra: Map<String, String>) = JsonObject(
        obj.filterKeys { it !in COPY_FIELDS && it !in OWN_FIELDS } + extra.mapValues { JsonPrimitive(it.value) } + ("publishedAt" to obj.getValue("updatedAt")),
    )

    private fun toOwn(copy: JsonObject, old: JsonObject?): JsonObject {
        val out = LinkedHashMap(copy.filterKeys { it !in COPY_FIELDS && it !in OWN_FIELDS })
        for (k in OWN_FIELDS) old?.get(k)?.takeUnless { it is JsonNull || it == JsonPrimitive(false) }?.let { out[k] = it }
        return JsonObject(out)
    }

    /**
     * Rapproche une fiche personnelle [mine] (nulle si absente) de ses copies. [extra] : champs ajoutés à la copie ;
     * [dir], [id] : ses photos ; [name] : nom de secours d'un article rapporté. Renvoie la fiche personnelle à jour.
     */
    private fun syncRecord(
        path: String, mine: JsonObject?, targets: List<Target>, extra: (Target) -> Map<String, String>,
        dir: String? = null, id: String? = null, name: ((JsonObject, Share) -> String?)? = null,
    ): JsonObject? {
        var current = mine
        // Un ticket soldé n'est plus modifiable par les autres, quel que soit leur droit (§ 13.8).
        fun canEdit(t: Target) = t.canEdit && mine?.has("settledAt") != true
        val copies = targets.map { it.share.store.json(path) }
        val best = targets.zip(copies)
            .mapNotNull { (t, c) -> c?.let { t to it } }
            .filter { (t, c) -> canEdit(t) && isForeign(c) && if (mine != null) time(c, "updatedAt") > time(mine, "updatedAt") else !c.has("deletedAt") }
            .maxByOrNull { (_, c) -> time(c, "updatedAt") }
        if (best != null) {
            val (target, copy) = best
            var pulled = toOwn(copy, mine)
            if (name != null && !pulled.has("name")) name(pulled, target.share)?.let { pulled = JsonObject(pulled + ("name" to JsonPrimitive(it))) }
            personal.write(path, pulled)
            current = pulled
            if (dir != null) copyPhotos(target.share.store, personal, dir, id!!)
        }
        for ((t, c) in targets.zip(copies)) {
            val store = t.share.store
            if (t.share.readOnly) continue
            if (current == null) {
                // Fiche ajoutée par quelqu'un dans une liste en lecture seule : retirée.
                if (c != null && !canEdit(t) && !c.has("publishedAt")) store.delete(path)
                continue
            }
            val altered = c != null && isForeign(c)
            if (c == null || time(current, "updatedAt") > time(c, "updatedAt") || (altered && !canEdit(t))) {
                store.write(path, toCopy(current, extra(t)))
                if (dir != null) copyPhotos(personal, store, dir, id!!)
            } else if (dir != null && c.text("updatedAt") == current.text("updatedAt") && isRecent(current)) {
                if (altered) copyPhotos(store, personal, dir, id!!) else copyPhotos(personal, store, dir, id!!)
            }
        }
        return current
    }

    /** Fin de partage (§ 13.5) : la copie devient une marque de suppression sans contenu. */
    private fun withdraw(share: Share, path: String, copy: JsonObject, mine: JsonObject, dir: String?, id: String) {
        val t = mine.getValue("updatedAt")
        val gone = LinkedHashMap<String, JsonElement>()
        for (k in listOf("id", "name", "createdAt")) copy[k]?.let { gone[k] = it }
        gone["updatedAt"] = t
        gone["deletedAt"] = t
        gone["sharedBy"] = JsonPrimitive(myId)
        gone["publishedAt"] = t
        share.store.write(path, JsonObject(gone))
        if (dir != null) share.store.photosOf(dir, id).forEach { share.store.delete("$dir/$it") }
    }

    private fun targetsOf(obj: JsonObject): List<Target> = if (obj.has("deletedAt")) emptyList() else obj.shares().mapNotNull { (id, right) ->
        shares.firstOrNull { it.error == null && it.id == id }?.let { Target(it, right) }
    }

    /** Ma copie dans [share] alors que je ne l'y partage plus ; faux si mon dossier est en retard sur elle. */
    private fun isStopped(share: Share, copy: JsonObject?, mine: JsonObject, targets: List<Target>) =
        copy != null && !copy.has("deletedAt") && copy.text("sharedBy") == myId && !share.readOnly &&
            targets.none { it.share === share } && time(mine, "updatedAt") > time(copy, "publishedAt")

    private fun origin(t: Target) = mapOf("sharedBy" to myId!!, "right" to t.right)

    /** Cartes, enseignes ou tickets d'achat : une fiche par fichier, avec ses photos. */
    private fun syncDir(dir: String, content: Map<Share, Map<String, Map<String, JsonObject>>>, linked: (Share, String, String) -> Unit): Set<String> {
        val mine = personal.readAll(dir)
        for ((id, card) in mine) {
            val path = "$dir/$id.json"
            val targets = targetsOf(card)
            for ((share, c) in content) {
                val copy = c.getValue(dir)[id]
                // Enseigne seulement citée par une carte ou un ticket (§ 13.4) : pas un partage arrêté.
                if (dir == STORES && copy?.has("right") != true) continue
                if (isStopped(share, copy, card, targets)) withdraw(share, path, copy!!, card, dir, id)
            }
            if (targets.isEmpty()) continue
            val current = syncRecord(path, card, targets, ::origin, dir, id)
            for (t in targets) {
                t.share.sent++
                current?.text("storeId")?.let { linked(t.share, STORES, it) }
            }
        }
        return mine.keys
    }

    /** Un achat mis à la corbeille ne compte plus : l'article redevient « à payer » pour tous (§ 13.6). */
    private fun releaseUnpaid(store: FolderStore, path: String, item: JsonObject?, voided: Map<String, JsonElement>): JsonObject? {
        val at = item?.text("checkoutId")?.takeIf { item.text("boughtBy") == myId }?.let(voided::get) ?: return item
        if (time(at) <= time(item, "updatedAt")) return item
        val freed = JsonObject(item.filterKeys { it !in setOf("checkoutId", "boughtBy", "boughtAt") } + ("updatedAt" to at))
        store.write(path, freed)
        return freed
    }

    private fun syncItems(id: String, targets: List<Target>, linked: (Share, String, String) -> Unit, voided: Map<String, JsonElement>) {
        val dir = "$LISTS/$id"
        val productName = { item: JsonObject, share: Share ->
            item.text("productId")?.takeIf { personal.json("$PRODUCTS/$it.json") == null }?.let { share.store.json("$PRODUCTS/$it.json")?.text("name") }
        }
        for (item in (personal.ids(dir) + targets.flatMap { it.share.store.ids(dir) }).distinct()) {
            val path = "$dir/$item.json"
            val before = releaseUnpaid(personal, path, personal.json(path), voided)
            val current = syncRecord(path, before, targets, { emptyMap() }, name = productName) ?: continue
            if (!current.has("deletedAt")) current.text("productId")?.let { p -> targets.forEach { linked(it.share, PRODUCTS, p) } }
        }
    }

    private fun syncLists(content: Map<Share, Map<String, Map<String, JsonObject>>>, linked: (Share, String, String) -> Unit, voided: Map<String, JsonElement>): Set<String> {
        val mine = personal.readLists()
        for ((id, list) in mine) {
            val path = "$LISTS/$id/$META"
            val targets = targetsOf(list)
            for ((share, c) in content) {
                val copy = c.getValue(LISTS)[id]
                if (!isStopped(share, copy, list, targets)) continue
                if (copy!!.text("right") == ShareRight.EDIT) syncItems(id, listOf(Target(share, ShareRight.EDIT)), linked, voided)
                withdraw(share, path, copy, list, null, id)
                share.store.ids("$LISTS/$id").forEach { share.store.delete("$LISTS/$id/$it.json") }
            }
            if (targets.isEmpty()) continue
            // Articles d'abord : une liste n'apparaît chez les autres qu'une fois remplie.
            syncItems(id, targets, linked, voided)
            syncRecord(path, list, targets, ::origin)
            targets.forEach { it.share.sent++ }
        }
        return mine.keys
    }

    /** Dépose dans [share] un article ou une enseigne de mon dossier, s'il n'y est pas ou s'il vient de moi (§ 13.4). */
    private fun publishLinked(share: Share, dir: String, id: String) {
        if (share.readOnly) return
        val path = "$dir/$id.json"
        val obj = personal.json(path)?.takeUnless { it.has("deletedAt") } ?: return
        if (targetsOf(obj).any { it.share === share }) return // déjà partagée en entier
        val copy = share.store.json(path)
        if (copy != null && !copy.has("deletedAt") && (copy.text("sharedBy") != myId || time(obj, "updatedAt") <= time(copy, "publishedAt"))) {
            if (copy.text("sharedBy") == myId && isRecent(obj)) copyPhotos(personal, share.store, dir, id)
            return
        }
        share.store.write(path, JsonObject(
            obj.filterKeys { it in LINKED_FIELDS.getValue(dir) } + mapOf("sharedBy" to JsonPrimitive(myId), "publishedAt" to obj.getValue("updatedAt")),
        ))
        copyPhotos(personal, share.store, dir, id)
    }

    private fun openShare(share: Share, me: JsonObject): Map<String, Map<String, JsonObject>> {
        share.sent = 0
        share.received = 0
        share.members = emptyMap()
        val status = shareStatus(share.store) as? ShareStatus.Ready ?: throw java.io.IOException("Ce dossier n'est plus un dossier partagé MarkGo.")
        share.id = status.id
        share.name = status.name
        share.color = status.color
        share.readOnly = status.readOnly
        val members = share.store.readAll(MEMBERS)
        share.members = members
        val member = members[myId]
        share.left = me.shares().none { it.first == share.id }
        if (share.left) throw java.io.IOException("Vous avez quitté ce partage, ou changé son dossier, sur un autre appareil.")
        if (!share.readOnly && (member == null || member.has("leftAt") || member.text("name") != me.text("name") || member.text("color") != me.text("color"))) {
            val t = JsonPrimitive(Timestamps.format(Timestamps.now()))
            val written = LinkedHashMap<String, JsonElement>()
            for (k in listOf("id", "name", "color", "demo")) me[k]?.let { written[k] = it }
            written["createdAt"] = member?.get("createdAt") ?: t
            written["updatedAt"] = t
            share.store.write("$MEMBERS/$myId.json", JsonObject(written))
            share.members = members + (myId!! to JsonObject(written))
        }
        return SHARED_DIRS.associateWith { if (it == LISTS) share.store.readLists() else share.store.readAll(it) }
    }

    /** Rapproche mon dossier et les partages. À appeler avant [MarkGoFolder.load]. */
    fun sync() {
        me = personal.json(ME)
        val nextReceived = LinkedHashMap<String, Received>()
        val nextForeign = LinkedHashMap<String, Share>()
        val profile = me
        if (profile != null && shares.isNotEmpty()) {
            val content = LinkedHashMap<Share, Map<String, Map<String, JsonObject>>>()
            for (share in shares) {
                share.error = null
                try {
                    content[share] = openShare(share, profile)
                } catch (_: SecurityException) {
                    share.error = "Accès au dossier perdu : choisissez-le de nouveau."
                } catch (e: Exception) {
                    share.error = e.message ?: e.toString()
                }
            }
            val wanted = LinkedHashSet<Triple<Share, String, String>>()
            val linked = { share: Share, dir: String, id: String -> wanted += Triple(share, dir, id) }
            val voided = personal.readAll(CHECKOUTS).filterValues { it.has("deletedAt") }.mapValues { it.value.getValue("deletedAt") }
            val mine = SHARED_DIRS.associateWith { if (it == LISTS) syncLists(content, linked, voided) else syncDir(it, content, linked) }
            // Ce que les autres partagent : une fiche partagée deux fois est prise là où j'ai le plus de droits.
            for ((share, c) in content) for ((dir, copies) in c) for ((id, copy) in copies) {
                val by = copy.text("sharedBy")
                if (copy.has("deletedAt") || by == null || by == myId || id in mine.getValue(dir)) continue
                if (dir == STORES && !copy.has("right")) continue // seulement citée (§ 13.4)
                val right = if (copy.text("right") == ShareRight.EDIT && !share.readOnly && !copy.has("settledAt")) ShareRight.EDIT else ShareRight.READ
                val old = nextReceived[id]
                if (old != null && (old.canEdit || right == ShareRight.READ)) continue
                nextReceived[id] = Received(dir, share, right, by, copy.text("name").orEmpty(), copy.text("at"), personal.json("$RECEIVED/$id.json") ?: JsonObject(emptyMap()))
            }
            for ((id, r) in nextReceived) {
                r.share.received++
                if (!r.canEdit) continue
                if (r.dir != LISTS) {
                    r.share.store.json("${r.dir}/$id.json")?.text("storeId")?.let { linked(r.share, STORES, it) }
                    continue
                }
                for (item in r.share.store.ids("$LISTS/$id")) {
                    val path = "$LISTS/$id/$item.json"
                    val obj = releaseUnpaid(r.share.store, path, r.share.store.json(path), voided) ?: continue
                    if (!obj.has("deletedAt")) obj.text("productId")?.let { linked(r.share, PRODUCTS, it) }
                }
            }
            wanted.forEach { (share, dir, id) -> publishLinked(share, dir, id) }
            for (dir in listOf(PRODUCTS, STORES)) {
                val own = personal.ids(dir).toSet()
                for (share in content.keys) for ((id, obj) in share.store.readAll(dir)) {
                    val shown = dir == STORES && nextReceived[id]?.hidden == false
                    if (id !in own && !obj.has("deletedAt") && !shown) nextForeign.putIfAbsent("$dir/$id", share)
                }
            }
        }
        received = nextReceived
        foreign = nextForeign
    }

    // --- FolderStore : dossier personnel et partages réunis ---

    private fun receivedAt(path: String): Received? =
        PATH_RE.find(path)?.takeIf { it.groupValues[1] in SHARED_DIRS }?.let { m ->
            // Une enseigne masquée reste citée par ses cartes et ses tickets.
            received[m.groupValues[2]]?.takeUnless { m.groupValues[1] == STORES && it.hidden }
        }

    private fun linkedAt(path: String): Share? =
        if (path.startsWith("$PRODUCTS/") || path.startsWith("$STORES/")) PATH_RE.find(path)?.let { foreign["${it.groupValues[1]}/${it.groupValues[2]}"] } else null

    /** Dossier où se trouve vraiment [path] : mon dossier ou un partage. */
    fun storeOf(path: String): FolderStore = (receivedAt(path)?.share ?: linkedAt(path))?.store ?: personal

    override fun list(dir: String): List<FolderEntry> {
        receivedAt(dir)?.takeIf { it.dir == LISTS }?.let { r ->
            // Articles supprimés d'une liste reçue et copies de conflit : pas dans ma corbeille ni parmi mes fiches.
            return r.share.store.list(dir).filter { e ->
                !CONFLICT_RE.containsMatchIn(e.name) && !(JSON_NAME_RE.matches(e.name) && r.share.store.json("$dir/${e.name}")?.has("deletedAt") == true)
            }
        }
        val entries = personal.list(dir)
        if (shares.isEmpty() || dir !in MERGED) return entries
        return entries + shares.filter { it.error == null }.flatMap { share ->
            share.store.list(dir).filter { e ->
                val id = e.name.take(36)
                val from = (if (dir in SHARED_DIRS) received[id]?.takeUnless { it.hidden }?.share else null) ?: foreign["$dir/$id"]
                from === share && !CONFLICT_RE.containsMatchIn(e.name)
            }
        }
    }

    override fun readBytes(path: String): ByteArray? {
        val r = receivedAt(path)
        val share = r?.share ?: linkedAt(path) ?: return personal.readBytes(path)
        val bytes = share.store.readBytes(path) ?: return null
        if (!path.endsWith(".json") || (r?.dir == LISTS && !path.endsWith("/$META"))) return bytes
        val favorite = r?.dir == CARDS && r.state.flag("favorite")
        val state = "${share.id} ${r?.by} ${r?.right} $favorite"
        enriched[path]?.let { (source, s, out) -> if (source === bytes && s == state) return out }
        val obj = parse(bytes) ?: return bytes
        val added = LinkedHashMap<String, JsonElement>(if (r?.dir == CARDS) obj - "favorite" else obj)
        if (r == null) added["foreign"] = JsonPrimitive(true) else {
            if (favorite) added["favorite"] = JsonPrimitive(true)
            added["from"] = JsonObject(mapOf("share" to JsonPrimitive(share.id), "by" to JsonPrimitive(r.by), "right" to JsonPrimitive(r.right)))
        }
        return encode(JsonObject(added)).toByteArray(Charsets.UTF_8).also { enriched[path] = Triple(bytes, state, it) }
    }

    /** Note ce que je préfère pour une fiche reçue (favori, masquée), dans mon dossier (§ 13.7). */
    fun saveReceived(id: String, field: String, value: Boolean) {
        val path = "$RECEIVED/$id.json"
        val t = JsonPrimitive(Timestamps.format(Timestamps.now()))
        val old = personal.json(path) ?: JsonObject(mapOf("id" to JsonPrimitive(id), "createdAt" to t))
        val state = JsonObject((old + (field to JsonPrimitive(value)) + ("updatedAt" to t)).filterValues { it != JsonPrimitive(false) })
        personal.write(path, state)
        received[id]?.state = state
    }

    /** Qui a ajouté, coché, acheté ou modifié (§ 13.6), pour une fiche partagée. */
    private fun stamp(obj: JsonObject, prev: JsonObject?, isItem: Boolean): JsonObject {
        val id = JsonPrimitive(myId)
        val out = LinkedHashMap<String, JsonElement>(obj)
        out["updatedBy"] = id
        if (!isItem) return JsonObject(out)
        if (prev == null && !obj.has("addedBy")) out["addedBy"] = id
        if (obj.flag("checked") != (prev?.flag("checked") ?: false)) if (obj.flag("checked")) out["checkedBy"] = id else out.remove("checkedBy")
        if (!obj.has("checkoutId")) {
            out.remove("boughtBy")
            out.remove("boughtAt")
        } else if (prev?.get("checkoutId") != obj["checkoutId"]) {
            out["boughtBy"] = id
            out["boughtAt"] = obj.getValue("updatedAt")
        }
        return JsonObject(out)
    }

    override fun writeBytesAtomic(path: String, bytes: ByteArray) {
        if (!path.endsWith(".json")) return writable(path).writeBytesAtomic(path, bytes)
        val linked = linkedAt(path)
        if (linked != null) {
            // Enregistrer un article ou une enseigne venu d'un partage l'ajoute à mon dossier, avec ses photos.
            val (_, dir, id) = PATH_RE.find(path)!!.groupValues
            personal.write(path, JsonObject(parse(bytes)!!.filterKeys { it !in COPY_FIELDS }))
            copyPhotos(linked.store, personal, dir, id)
            foreign.remove("$dir/$id")
            return
        }
        val record = RECORD_RE.matchEntire(path) ?: return personal.writeBytesAtomic(path, bytes)
        val listId = record.groupValues[2]
        val isItem = listId.isNotEmpty() && record.groupValues[3] != "_list"
        val parsed = parse(bytes) ?: return personal.writeBytesAtomic(path, bytes)
        val r = receivedAt(path)
        if (r == null) {
            val mine = JsonObject(parsed.filterKeys { it !in COPY_FIELDS })
            val holder = if (me == null) null else if (isItem) personal.json("$LISTS/$listId/$META") else mine
            val shared = holder?.shares()?.isNotEmpty() == true
            return personal.write(path, if (shared) stamp(mine, if (isItem) personal.json(path) else null, isItem) else mine)
        }
        val prev = r.share.store.json(path)
        var obj = JsonObject(parsed - setOf("from", "foreign"))
        if (r.dir == CARDS) {
            if (obj.flag("favorite") != r.state.flag("favorite")) saveReceived(record.groupValues[1], "favorite", obj.flag("favorite"))
            obj = JsonObject(obj - "favorite")
            // Seul le favori a changé : la carte partagée reste telle quelle.
            if (prev != null && obj - "updatedAt" == prev - setOf("updatedAt", "favorite")) return
        }
        if (prev?.has("settledAt") == true) throw SettledException()
        if (!r.canEdit || obj.has("settledAt")) throw ShareReadOnlyException()
        r.share.store.write(path, stamp(obj, prev, isItem))
    }

    private fun writable(path: String): FolderStore {
        val r = receivedAt(path) ?: return personal
        if (!r.canEdit) throw ShareReadOnlyException()
        return r.share.store
    }

    override fun delete(path: String) = writable(path).delete(path)

    // --- Affichage ---

    fun shareStore(key: String): FolderStore? = shares.firstOrNull { it.key == key || it.id == key }?.store

    /** Copies de conflit Syncthing dans les partages (§ 6.3). */
    fun conflicts(): List<SyncConflict> = shares.filter { it.error == null }.flatMap { share ->
        (SHARED_DIRS - LISTS + share.store.listIds().map { "$LISTS/$it" }).flatMap { dir ->
            share.store.list(dir).map { it.name }.filter { CONFLICT_RE.containsMatchIn(it) && it.endsWith(".json") }.map { name ->
                val original = "$dir/${name.replace(CONFLICT_RE, "")}"
                val a = share.store.json(original)
                val b = share.store.json("$dir/$name")
                val newest = when {
                    b != null && (a == null || time(b, "updatedAt") > time(a, "updatedAt")) -> ConflictNewest.COPY
                    a != null && b != null -> ConflictNewest.ORIGINAL
                    else -> ConflictNewest.UNKNOWN
                }
                SyncConflict(original, "$dir/$name", newest, share.key)
            }
        }
    }

    fun sharing(): Sharing {
        val people = LinkedHashMap<String, Person>()
        for (s in shares) for ((id, m) in s.members) people[id] = Person(id, m.text("name") ?: "?", m.text("color"))
        val self = me?.let { Person(it.text("id") ?: return@let null, it.text("name") ?: "?", it.text("color"), it.flag("demo")) }
        if (self != null) people[self.id] = self
        return Sharing(
            me = self,
            joined = (me?.get("shares") as? JsonArray).orEmpty().mapNotNull { e -> (e as? JsonObject)?.let { (it.text("id") ?: return@let null) to (it.text("name") ?: "Partage") } },
            people = people,
            shares = shares.map { s ->
                ShareInfo(s.key, s.id, s.name, s.color, s.readOnly, s.error, s.left, s.members.filterValues { !it.has("leftAt") }.keys.toList(), s.sent, s.received)
            },
            hidden = received.filterValues { it.hidden }.map { (id, r) -> HiddenItem(id, r.dir, r.name, r.by, r.at) },
        )
    }

    // --- Pseudo et partages rejoints (§ 13.1) ---

    /** Enregistre mon pseudo et ma couleur ; [demo] : profil créé pour les données de démonstration. */
    fun saveProfile(name: String, color: String?, demo: Boolean = false) = editProfile {
        it["name"] = JsonPrimitive(name)
        if (color != null) it["color"] = JsonPrimitive(color) else it.remove("color")
        if (demo) it["demo"] = JsonPrimitive(true) else it.remove("demo")
    }

    /** Ajoute un partage à ceux que j'ai rejoints ; un profil de démonstration devient définitif, sauf pour le partage de [demo]. */
    fun join(id: String, name: String, demo: Boolean = false) = editProfile { p ->
        if (!demo) p.remove("demo")
        val others = (p["shares"] as? JsonArray).orEmpty().filter { (it as? JsonObject)?.text("id") != id }
        p["shares"] = JsonArray(others + JsonObject(mapOf("id" to JsonPrimitive(id), "name" to JsonPrimitive(name))))
    }

    private fun editProfile(change: (MutableMap<String, JsonElement>) -> Unit) {
        val t = JsonPrimitive(Timestamps.format(Timestamps.now()))
        val profile = LinkedHashMap<String, JsonElement>(personal.json(ME) ?: mapOf("id" to JsonPrimitive(newId()), "createdAt" to t))
        change(profile)
        profile["updatedAt"] = t
        personal.write(ME, JsonObject(profile))
    }

    /** Efface le profil créé pour la démonstration, s'il n'a pas été modifié depuis. */
    fun deleteDemoProfile() {
        if (personal.json(ME)?.flag("demo") == true) personal.delete(ME)
    }

    /**
     * Quitte un partage (§ 13.5) : mes copies y disparaissent et je n'en suis plus membre. Avec [to] (id, nom), change ce
     * partage de dossier : mes cartes et mes listes gardent leur droit, dans le nouveau. Marche aussi si l'ancien est inaccessible.
     */
    fun leave(shareId: String, to: Pair<String, String>? = null) {
        fun drop(path: String) {
            val obj = personal.json(path) ?: return
            val shares = obj["shares"] as? JsonArray ?: return
            val old = shares.firstOrNull { (it as? JsonObject)?.text("id") == shareId } as? JsonObject ?: return
            val left = shares.filter { (it as? JsonObject)?.text("id") != shareId }.toMutableList()
            if (to != null && left.none { (it as? JsonObject)?.text("id") == to.first }) left += JsonObject(old + ("id" to JsonPrimitive(to.first)))
            val out = LinkedHashMap<String, JsonElement>(obj - "shares")
            if (left.isNotEmpty()) out["shares"] = JsonArray(left)
            out["updatedAt"] = JsonPrimitive(Timestamps.format(Timestamps.now()))
            personal.write(path, JsonObject(out))
        }
        for (dir in SHARED_DIRS - LISTS) personal.ids(dir).forEach { drop("$dir/$it.json") }
        personal.listIds().forEach { drop("$LISTS/$it/$META") }
        sync()
        shares.firstOrNull { it.id == shareId && it.error == null && !it.readOnly }?.let { share ->
            val path = "$MEMBERS/$myId.json"
            share.store.json(path)?.let { m ->
                val t = JsonPrimitive(Timestamps.format(Timestamps.now()))
                share.store.write(path, JsonObject(m + mapOf("leftAt" to t, "updatedAt" to t)))
            }
        }
        editProfile { p ->
            p["shares"] = JsonArray((p["shares"] as? JsonArray).orEmpty().filter { (it as? JsonObject)?.text("id") != shareId })
        }
        if (to != null) join(to.first, to.second, demo = me?.flag("demo") == true)
    }

    companion object {
        const val ME = "me.json"
        private const val MEMBERS = "members"
        private const val RECEIVED = "received"
        private const val CARDS = MarkGoFolder.CARDS
        private const val STORES = MarkGoFolder.STORES
        private const val PRODUCTS = MarkGoFolder.PRODUCTS
        private const val LISTS = MarkGoFolder.LISTS
        private const val CHECKOUTS = MarkGoFolder.CHECKOUTS
        private const val META = MarkGoFolder.LIST_META

        /** Dossiers dont chaque fiche se partage : un fichier par fiche, ou un dossier par liste. */
        private val SHARED_DIRS = listOf(CARDS, STORES, CHECKOUTS, LISTS)
        private val MERGED = SHARED_DIRS + PRODUCTS

        /** Champs propres à la copie déposée dans un partage, et champs qui restent dans le dossier personnel (§ 13.3). */
        private val COPY_FIELDS = setOf("sharedBy", "right", "publishedAt", "from", "foreign")
        private val OWN_FIELDS = listOf("shares", "favorite")

        /** Seuls champs recopiés d'un article ou d'une enseigne cités par une liste ou une carte partagée (§ 13.4). */
        private val LINKED_FIELDS = mapOf(
            PRODUCTS to setOf("id", "name", "brand", "barcode", "category", "defaultUnit", "color", "textColor", "bgColor", "createdAt", "updatedAt", "demo"),
            STORES to setOf("id", "name", "color", "textColor", "bgColor", "iconText", "type", "createdAt", "updatedAt", "demo"),
        )

        /** Après une modification, les photos sont comparées pendant ce délai : elles peuvent arriver après la fiche. */
        private const val PHOTO_DELAY_MS = 3_600_000L

        private const val UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
        private val UUID_RE = Regex(UUID)
        private val JSON_NAME_RE = Regex("""($UUID)\.json""")
        private val PHOTO_NAME_RE = Regex("""($UUID)\.([a-z]+)\.jpg""")
        private val PATH_RE = Regex("""^(cards|stores|products|lists|checkouts)/($UUID)(?=\.|/|$)""")
        private val RECORD_RE = Regex("""(?:(?:cards|stores|checkouts)/($UUID)|lists/($UUID)/(_list|$UUID))\.json""")
        private val CONFLICT_RE = Regex("""\.sync-conflict-\d{8}-\d{6}-[A-Za-z0-9]+""")

        private fun parse(bytes: ByteArray): JsonObject? = runCatching { Codec.parseObject(bytes.toString(Charsets.UTF_8)) }.getOrNull()
        private fun encode(obj: JsonObject): String = Codec.json.encodeToString(JsonObject.serializer(), obj) + "\n"
        private fun JsonObject.has(key: String) = this[key].let { it != null && it !is JsonNull }
        private fun JsonObject.flag(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull == true
        private fun JsonObject.shares(): List<Pair<String, String>> = (this["shares"] as? JsonArray).orEmpty()
            .mapNotNull { e -> (e as? JsonObject)?.let { (it.text("id") ?: return@let null) to (it.text("right") ?: ShareRight.READ) } }

        private fun time(value: JsonElement?): Long =
            (value as? JsonPrimitive)?.contentOrNull?.let { runCatching { Timestamps.parse(it).toEpochMilli() }.getOrNull() } ?: 0L
        private fun time(obj: JsonObject, key: String): Long = time(obj[key])

        /** Copie modifiée par quelqu'un d'autre depuis le dernier dépôt de son propriétaire. */
        private fun isForeign(copy: JsonObject) = copy.text("updatedAt") != copy.text("publishedAt")
        private fun isRecent(obj: JsonObject) = System.currentTimeMillis() - time(obj, "updatedAt") < PHOTO_DELAY_MS

        /** Clé du partage de démonstration. */
        const val DEMO_KEY = "demo"

        fun shareStatus(store: FolderStore): ShareStatus {
            val text = store.readText(MarkGoFolder.MARKGO_JSON)
                ?: return if (store.list("").any { !it.name.startsWith(".") }) ShareStatus.Other else ShareStatus.Empty
            val meta = runCatching { Codec.parseObject(text) }.getOrNull() ?: return ShareStatus.Other
            val version = (meta["schemaVersion"] as? JsonPrimitive)?.intOrNull ?: return ShareStatus.Other
            val id = meta.text("id")
            if (meta.text("kind") != "share" || id == null) return ShareStatus.Personal
            return ShareStatus.Ready(id, meta.text("name") ?: "Partage", meta.text("color"), version > SCHEMA_VERSION)
        }

        /** Écrit le `markgo.json` d'un nouveau partage dans un dossier vide (§ 13.2) ; renvoie son id. */
        fun createShare(store: FolderStore, name: String, color: String? = null, id: String = newId()): String {
            val meta = LinkedHashMap<String, JsonElement>()
            meta["schemaVersion"] = JsonPrimitive(SCHEMA_VERSION)
            meta["kind"] = JsonPrimitive("share")
            meta["id"] = JsonPrimitive(id)
            meta["name"] = JsonPrimitive(name)
            if (color != null) meta["color"] = JsonPrimitive(color)
            meta["createdAt"] = JsonPrimitive(Timestamps.format(Timestamps.now()))
            store.write(MarkGoFolder.MARKGO_JSON, JsonObject(meta))
            return id
        }

        fun renameShare(store: FolderStore, name: String) {
            val meta = store.readBytes(MarkGoFolder.MARKGO_JSON)?.let(::parse) ?: return
            store.write(MarkGoFolder.MARKGO_JSON, JsonObject(meta + ("name" to JsonPrimitive(name))))
        }

        private fun FolderStore.write(path: String, obj: JsonObject) = writeTextAtomic(path, encode(obj))
    }
}
