package com.gregzero.markgo.core

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Partages (DATA_FORMAT.md § 13) : samples-share/ est lu aussi par web/test/share.test.js, avec le même résultat attendu. */
class ShareTest {
    private val samples = Path.of(System.getProperty("markgo.samples")).resolveSibling("samples-share")
    private fun u(n: Int) = "00000000-0000-4000-8000-" + n.toString().padStart(12, '0')

    private class MemoryStore : FolderStore {
        val files = java.util.TreeMap<String, ByteArray>()
        fun text() = files.mapValues { it.value.toString(Charsets.UTF_8) }
        override fun list(dir: String): List<FolderEntry> {
            val prefix = if (dir.isEmpty()) "" else "$dir/"
            return files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
                .map { FolderEntry(it.substringBefore('/'), '/' in it) }.distinct()
        }
        override fun readBytes(path: String) = files[path]
        override fun writeBytesAtomic(path: String, bytes: ByteArray) { files[path] = bytes }
        override fun delete(path: String) { files.remove(path) }
    }

    private fun fromDisk(dir: String) = MemoryStore().also { store ->
        val root = samples.resolve(dir)
        Files.walk(root).use { s -> s.filter(Files::isRegularFile).forEach { store.files[root.relativize(it).joinToString("/")] = Files.readAllBytes(it) } }
    }

    private class Opened(val store: SharedFolderStore, val folder: MarkGoFolder, val snapshot: Snapshot)

    private fun open(mine: FolderStore, share: FolderStore): Opened {
        val store = SharedFolderStore(mine, mapOf("k" to share))
        store.sync()
        val folder = MarkGoFolder(store)
        return Opened(store, folder, folder.load())
    }

    @Test
    fun `fichiers apres rapprochement, identiques a la page web`() {
        val mine = fromDisk("mine")
        val share = fromDisk("share")
        open(mine, share)
        assertEquals(fromDisk("expected/mine").text(), mine.text())
        assertEquals(fromDisk("expected/share").text(), share.text())
        open(mine, share)
        assertEquals(fromDisk("expected/mine").text(), mine.text())
        assertEquals(fromDisk("expected/share").text(), share.text())
    }

    @Test
    fun `ce que voit Greg`() {
        val o = open(fromDisk("mine"), fromDisk("share"))
        val s = o.snapshot
        val pharmacy = s.cards.getValue(u(110)).value
        assertEquals(Origin(u(10), u(2), "read"), pharmacy.from)
        assertTrue(pharmacy.favorite)
        assertFalse(pharmacy.canEdit)
        assertEquals("Pharmacie des Halles", s.store(pharmacy.storeId)?.name)
        assertFalse(s.activeStores().any { it.id == u(51) })
        assertFalse(u(111) in s.cards)
        assertEquals(listOf("Cinéma"), s.sharing.hidden.map { it.name })
        assertEquals(listOf("Léa"), s.sharedWith(s.list(u(201))!!.shares).map { it.name })
        assertEquals(listOf("Pommes", "Lait", "Piles"), s.listItems(u(201)).map(s::itemName))
        assertEquals(setOf("Lait", "Pain"), s.activeProducts().map { it.name }.toSet())
        assertEquals(listOf("Pain"), s.listItems(u(210)).map(s::itemName))
        assertEquals(1, s.lists.getValue(u(210)).items.size)
        assertEquals(8 to 5, s.sharing.shares.single().let { it.sent to it.received })
        // Enseignes et tickets (0.8.1).
        assertTrue(s.activeStores().any { it.id == u(53) && it.from?.by == u(2) && it.address == "Place Verte" })
        assertEquals(20.0, s.checkout(u(73))?.total)
        assertFalse(s.checkout(u(73))!!.canEdit)
        assertEquals(34.75, s.checkout(u(71))?.total)
        assertEquals(12.5, s.checkout(u(72))?.total)
        assertTrue(Histories.purchases(s, o.folder.loadHistory()).none { it.checkoutId == u(73) })
    }

    @Test
    fun `liste partagee entre deux personnes`() {
        val greg = MemoryStore().also { MarkGoFolder(it).initialize() }
        val lea = MemoryStore().also { MarkGoFolder(it).initialize() }
        val share = MemoryStore()
        val id = SharedFolderStore.createShare(share, "Maison")
        for ((store, name) in listOf(greg to "Greg", lea to "Léa")) SharedFolderStore(store).run { saveProfile(name, null); join(id, "Maison") }
        var t = Timestamps.now().minusSeconds(3000)
        fun next() = t.plusSeconds(1).also { t = it }

        val milk = Product(id = newId(), name = "Lait", notes = "privé", createdAt = next(), updatedAt = t)
        val list = ShoppingList(id = newId(), name = "Courses", shares = listOf(ShareRight(id, "edit")), createdAt = t, updatedAt = t)
        open(greg, share).folder.run {
            saveProduct(milk)
            saveList(list)
            saveItem(list.id, ListItem(id = newId(), productId = milk.id, createdAt = t, updatedAt = t))
        }
        open(greg, share)

        // Léa coche et paie ; Greg voit l'article acheté, sans le montant.
        var l = open(lea, share)
        val item = l.snapshot.listItems(list.id).single()
        assertEquals("Lait", l.snapshot.itemName(item))
        assertNull(l.snapshot.product(milk.id)!!.notes)
        l.folder.setChecked(newId(), History.EMPTY, list.id, l.snapshot.lists.getValue(list.id).items.getValue(item.id), true, next())
        l = open(lea, share)
        l.folder.checkout(l.snapshot, list.id, null, 12.5, false, next())
        val leaId = open(lea, share).snapshot.sharing.me!!.id
        var g = open(greg, share)
        val bought = g.snapshot.listItems(list.id).single()
        assertTrue(g.snapshot.isPaid(bought))
        assertEquals(leaId to leaId, bought.boughtBy to bought.checkedBy)
        assertEquals("Léa", g.snapshot.person(leaId).name)
        assertTrue(g.snapshot.activeCheckouts().isEmpty())
        assertFalse(share.text().values.any { "12.5" in it })

        // Passage en lecture seule : Léa ne peut plus écrire, mais garde une copie.
        g.folder.saveList(list.copy(shares = listOf(ShareRight(id, "read")), updatedAt = next()))
        open(greg, share)
        l = open(lea, share)
        assertThrows<ShareReadOnlyException> { l.folder.saveItem(list.id, bought) }
        val kept = l.folder.keepCopy(l.snapshot, MarkGoFolder.LISTS, list.id)
        l.store.saveReceived(list.id, "hidden", true)
        l = open(lea, share)
        assertEquals(setOf(kept), l.snapshot.lists.keys)
        assertEquals(listOf("Lait"), l.snapshot.activeProducts().map { it.name })
        l.store.saveReceived(list.id, "hidden", false)

        // Greg quitte le partage : la liste disparaît chez Léa.
        g = open(greg, share)
        g.store.leave(id)
        assertNull(MarkGoFolder(greg).load().list(list.id)!!.shares)
        assertEquals(setOf(kept), open(lea, share).snapshot.lists.keys)
        assertTrue(open(greg, share).snapshot.sharing.shares.single().left)
    }

    @Test
    fun `ticket partage, solde puis rouvert`() {
        val (greg, lea, maison) = List(3) { MemoryStore() }
        val id = SharedFolderStore.createShare(maison, "Maison")
        for ((mine, name) in listOf(greg to "Greg", lea to "Léa")) {
            MarkGoFolder(mine).initialize()
            SharedFolderStore(mine).run { sync(); saveProfile(name, null); join(id, "Maison") }
        }
        var g = open(greg, maison)
        val t0 = Timestamps.now().minusSeconds(100)
        val shares = listOf(ShareRight(id, "edit"))
        val store = Store(newId(), "Éclair", address = "1 rue du Port", shares = shares, createdAt = t0, updatedAt = t0)
        g.folder.saveStore(store)
        val c = Checkout(newId(), t0, storeId = store.id, total = 10.0, shares = shares, createdAt = t0, updatedAt = t0)
        g.folder.saveCheckout(c)
        open(greg, maison)
        var l = open(lea, maison)
        assertEquals("1 rue du Port", l.snapshot.store(store.id)?.address)
        val got = l.snapshot.checkouts.getValue(c.id)
        assertThrows<ShareReadOnlyException> { l.folder.settle(got, true) }
        l.folder.saveCheckout(got.value.copy(total = 11.0, updatedAt = t0.plusSeconds(10)), got.raw)
        g = open(greg, maison)
        val mine = g.snapshot.checkouts.getValue(c.id)
        assertEquals(11.0, mine.value.total)
        g.folder.settle(mine, true, t0.plusSeconds(20))
        open(greg, maison)
        assertThrows<SettledException> { l.folder.saveCheckout(got.value.copy(total = 5.0), got.raw) }
        l = open(lea, maison)
        assertTrue(l.snapshot.checkout(c.id)!!.let { it.isSettled && !it.canEdit })
        l.store.saveReceived(store.id, "hidden", true)
        assertTrue(open(lea, maison).snapshot.store(store.id)!!.foreign)
        g = open(greg, maison)
        g.folder.settle(g.snapshot.checkouts.getValue(c.id), false, t0.plusSeconds(30))
        open(greg, maison)
        assertTrue(open(lea, maison).snapshot.checkout(c.id)!!.canEdit)
        val s = g.snapshot.stores.getValue(store.id)
        g.folder.saveStore(s.value.copy(shares = null, updatedAt = t0.plusSeconds(40)), s.raw)
        open(greg, maison)
        assertFalse("rue du Port" in maison.text().getValue("stores/${store.id}.json"))
        assertTrue("Éclair" in maison.text().getValue("stores/${store.id}.json"))
    }

    @Test
    fun `changer un partage de dossier garde ce qui est partage`() {
        val (greg, old, new) = List(3) { MemoryStore() }
        MarkGoFolder(greg).initialize()
        val id = SharedFolderStore.createShare(old, "Maison")
        SharedFolderStore(greg).run { saveProfile("Greg", null); join(id, "Maison") }
        val card = Card.create("Piscine", Timestamps.now().minusSeconds(10)).copy(shares = listOf(ShareRight(id, "read")))
        MarkGoFolder(greg).saveCard(card)
        val g = open(greg, old)
        assertEquals(1, g.snapshot.sharing.shares.single().sent)
        val to = SharedFolderStore.createShare(new, "Nouveau")
        g.store.leave(id, to to "Nouveau")
        assertEquals(listOf(ShareRight(to, "read")), MarkGoFolder(greg).load().cards.getValue(card.id).value.shares)
        val after = open(greg, new).snapshot.sharing
        assertEquals(listOf(to to "Nouveau"), after.joined)
        assertEquals(null to 1, after.shares.single().error to after.shares.single().sent)
        assertTrue(open(greg, old).snapshot.sharing.shares.single().left)
        assertTrue("deletedAt" in old.text().getValue("cards/${card.id}.json"))
    }

    @Test
    fun `un partage ne s'ouvre pas comme dossier personnel`() {
        assertEquals(FolderStatus.Share("Maison"), MarkGoFolder(fromDisk("share")).status())
        assertEquals(ShareStatus.Personal, SharedFolderStore.shareStatus(fromDisk("mine")))
        assertEquals(ShareStatus.Empty, SharedFolderStore.shareStatus(MemoryStore()))
    }

    @Test
    fun `ordre alphabetique sans tenir compte des accents`() {
        assertEquals(listOf("À compléter", "Eau", "Éponges", "zèbre"), listOf("zèbre", "Éponges", "À compléter", "Eau").sortedWith(FrenchOrder))
    }
}
