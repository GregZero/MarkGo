// Tests du lecteur web sur samples/, comparés à samples/expected.json (même contrat qu'Android).
// Lancer : node --test web/test/
"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs/promises");
const os = require("node:os");
const path = require("node:path");
const core = require("../js/core.js");
const tools = require("../js/tools.js");

/** Dossier sur disque, avec la même interface que le dossier du navigateur. */
function nodeFolder(rootDir) {
  async function writeBytes(p, bytes) {
    const target = path.join(rootDir, p);
    await fs.mkdir(path.dirname(target), { recursive: true });
    const tmp = path.join(path.dirname(target), `.${path.basename(target)}.${Date.now()}.tmp`);
    await fs.writeFile(tmp, bytes);
    await fs.rename(tmp, target);
  }
  return {
    writeBytes,
    writeText: (p, text) => writeBytes(p, Buffer.from(text, "utf8")),
    delete: (p) => fs.rm(path.join(rootDir, p), { force: true, recursive: true }),
    async readBytes(p) {
      try {
        return new Uint8Array(await fs.readFile(path.join(rootDir, p)));
      } catch (e) {
        if (e.code === "ENOENT") return null;
        throw e;
      }
    },
    async list(dir) {
      try {
        const entries = await fs.readdir(path.join(rootDir, dir), { withFileTypes: true });
        return entries.map((e) => ({ name: e.name, isDirectory: e.isDirectory() }));
      } catch (e) {
        if (e.code === "ENOENT") return [];
        throw e;
      }
    },
    async readText(p) {
      try {
        return await fs.readFile(path.join(rootDir, p), "utf8");
      } catch (e) {
        if (e.code === "ENOENT" || e.code === "EISDIR") return null;
        throw e;
      }
    },
  };
}

const samples = path.join(__dirname, "..", "..", "samples");
const sorted = (a) => [...a].sort();
const ids = (objs) => sorted(objs.map((o) => o.id));

test("samples/ correspond à expected.json", async (t) => {
  const expected = JSON.parse(await fs.readFile(path.join(samples, "expected.json"), "utf8"));
  const folder = nodeFolder(samples);
  assert.deepEqual(await core.folderStatus(folder), { kind: "ready", schemaVersion: 2, readOnly: false, needsMigration: false });
  const s = await core.load(folder);
  const deleted = (map) => ids([...map.values()].filter(core.isDeleted));

  await t.test("cartes", () => {
    assert.deepEqual(ids(core.active(s.cards)), sorted(expected.cards.active));
    assert.deepEqual(deleted(s.cards), sorted(expected.cards.deleted));
    assert.deepEqual(ids(core.active(s.cards).filter((c) => c.favorite)), sorted(expected.cards.favorites));
    assert.equal(core.sortedCards(s)[0].favorite, true);
  });

  await t.test("magasins", () => {
    assert.deepEqual(ids(core.active(s.stores)), sorted(expected.stores.active));
    assert.deepEqual(deleted(s.stores), sorted(expected.stores.deleted));
  });

  await t.test("produits", async () => {
    assert.deepEqual(ids(core.active(s.products)), sorted(expected.products.active));
    assert.deepEqual(deleted(s.products), sorted(expected.products.deleted));
    // Catégories (§ 4.6, 0.6.11) : rangées d'abord, puis les noms sans fichier par ordre alphabétique.
    assert.deepEqual(core.categoryNames(s, core.STORE_TYPE), expected.categories.storeType);
    assert.deepEqual(core.categoryNames(s, core.AISLE), expected.categories.aisle);
    assert.deepEqual(core.aisles(s, "Alimentation").linked, expected.categories.linkedToAlimentation);
    // Tris (0.7.3) : l'ordre choisi vaut partout ; l'ordre manuel ne change pas.
    const h = await core.loadHistory(folder);
    for (const [sort, key] of [["name", "aisleByName"], ["modified", "aisleByModified"], ["used", "aisleByUsed"], ["manual", "aisle"]]) {
      const ordered = core.orderCategories({ ...s }, h, { aisle: sort });
      assert.deepEqual(core.categoryNames(ordered, core.AISLE), expected.categories[key], sort);
      assert.deepEqual(core.categoryNames(ordered, core.STORE_TYPE), expected.categories.storeType);
    }
    for (const [kind, counts] of Object.entries(expected.categories.purchased)) assert.deepEqual(Object.fromEntries(core.categoriesPurchased(s, h, kind)), counts);
    // Photos à côté de leur objet ; le conflit Syncthing sur une photo est ignoré.
    assert.deepEqual([...s.photos].sort(), sorted(expected.photos));
  });

  await t.test("listes", () => {
    assert.deepEqual(ids(core.activeLists(s)), sorted(expected.lists.active));
    assert.deepEqual(ids(core.archivedLists(s)), sorted(expected.lists.archived));
    assert.deepEqual(ids([...s.lists.values()].map((l) => l.list).filter(core.isDeleted)), sorted(expected.lists.deleted));
    assert.deepEqual(sorted(s.ignoredListFolders), sorted(expected.lists.ignoredFolders));
    for (const [listId, exp] of Object.entries(expected.lists.items)) {
      const items = [...s.lists.get(listId).items.values()];
      assert.deepEqual(ids(items.filter((i) => !core.isDeleted(i))), sorted(exp.active));
      assert.deepEqual(ids(items.filter((i) => !core.isDeleted(i) && i.checked)), sorted(exp.checked));
      assert.deepEqual(ids(items.filter(core.isDeleted)), sorted(exp.deleted));
    }
  });

  await t.test("conflits", () => {
    assert.equal(s.conflicts.length, expected.conflicts.length);
    for (const e of expected.conflicts) {
      const c = s.conflicts.find((x) => x.original === e.original);
      assert.equal(c.copy, e.copy);
      assert.equal(c.newest, e.newest);
    }
    // La version affichée est la copie, plus récente.
    const id = path.basename(expected.conflicts[0].original, ".json");
    assert.match(s.cards.get(id).notes, /7 tampons/);
    // Conflit sur _list.json : la copie, plus ancienne, n'est pas affichée.
    assert.equal(s.lists.get("be91b6ea-8fed-5261-91f7-c443ca8505d3").list.name, "Courses de la semaine");
  });

  await t.test("historique et suggestions", async () => {
    const h = await core.loadHistory(folder);
    assert.equal(h.parsedLines, expected.history.parsedLines);
    assert.equal(h.ignoredLines, expected.history.ignoredLines);
    // Le journal et sa copie de conflit sont réunis sans doublon.
    assert.equal(h.purchases.length, expected.history.purchases);
    assert.deepEqual(sorted(h.cancelled), sorted(expected.history.cancelledPurchases));
    const nowMs = Date.parse(expected.suggestions.now);
    const all = core.suggestions(s, h, nowMs);
    assert.deepEqual(all.map((x) => x.product.id), expected.suggestions.order);
    for (const x of all) assert.equal(Math.round(x.ratio * 10000) / 10000, expected.suggestions.ratios[x.product.id]);
    const forList = core.suggestions(s, h, nowMs, expected.suggestions.forList.listId);
    assert.deepEqual(forList.map((x) => x.product.id), expected.suggestions.forList.order);
  });

  await t.test("fichiers illisibles signalés", () => {
    assert.deepEqual(s.problems.map((p) => p.path).sort(), sorted(expected.problems));
    for (const p of s.problems) assert.match(p.message, /abîmé/);
  });
});

test("dossier vide, dossier étranger, schéma plus récent", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  assert.deepEqual(await core.folderStatus(nodeFolder(dir)), { kind: "empty" });
  await fs.writeFile(path.join(dir, "notes.txt"), "autre chose");
  assert.deepEqual(await core.folderStatus(nodeFolder(dir)), { kind: "notMarkGo" });
  await fs.writeFile(path.join(dir, "markgo.json"), JSON.stringify({ schemaVersion: core.SCHEMA_VERSION + 1 }));
  assert.deepEqual(await core.folderStatus(nodeFolder(dir)), {
    kind: "ready",
    schemaVersion: core.SCHEMA_VERSION + 1,
    readOnly: true,
    needsMigration: false,
  });
});

test("fichier invalide signalé sans bloquer la lecture", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  await fs.mkdir(path.join(dir, "cards"));
  const id = "11111111-2222-4333-8444-555555555555";
  await fs.writeFile(path.join(dir, "cards", `${id}.json`), "{ pas du json");
  const s = await core.load(nodeFolder(dir));
  assert.equal(s.cards.size, 0);
  assert.equal(s.problems.length, 1);
});

async function copyOfSamples() {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  await fs.cp(samples, dir, { recursive: true });
  return dir;
}

test("réécriture : champs inconnus conservés, champs vidés retirés", async () => {
  const dir = await copyOfSamples();
  const folder = nodeFolder(dir);
  const s = await core.load(folder);
  const brico = [...s.cards.values()].find((c) => c.loyaltyTier === "gold");
  await core.save(folder, "cards", { ...brico, name: "Brico Plus (pro)" });
  const raw = JSON.parse(await fs.readFile(path.join(dir, "cards", `${brico.id}.json`), "utf8"));
  assert.equal(raw.loyaltyTier, "gold");
  assert.equal(raw.name, "Brico Plus (pro)");
  assert.equal(raw.barcode.format, "CODE_128");
  assert.match(raw.updatedAt, /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z$/);

  const withAccount = [...s.cards.values()].find((c) => c.account);
  await core.save(folder, "cards", { ...withAccount, account: null, notes: "", favorite: false });
  const raw2 = JSON.parse(await fs.readFile(path.join(dir, "cards", `${withAccount.id}.json`), "utf8"));
  assert.ok(!("account" in raw2) && !("notes" in raw2) && !("favorite" in raw2));
});

test("création, suppression logique, photos à côté de la fiche", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  const card = await core.save(folder, "cards", core.create({ name: "Carte test", barcode: { value: "1234", format: "CODE_128" } }));
  let s = await core.load(folder);
  assert.equal(core.active(s.cards).length, 1);
  await core.remove(folder, "cards", s.cards.get(card.id));
  s = await core.load(folder);
  assert.equal(core.active(s.cards).length, 0);
  assert.ok(s.cards.get(card.id).deletedAt);

  const p = core.photoPath("cards", card.id, "back");
  await core.savePhoto(folder, p, new Uint8Array([1, 2]));
  await core.savePhoto(folder, p, new Uint8Array([3, 4]));
  assert.deepEqual([...(await folder.readBytes(p))], [3, 4]);
  s = await core.load(folder);
  assert.equal(core.photo(s, "cards", card.id, "back"), p);
  assert.deepEqual((await fs.readdir(path.join(dir, "cards"))).sort(), [`${card.id}.back.jpg`, `${card.id}.json`].sort());
  await core.deletePhoto(folder, p);
  assert.equal(core.photo(await core.load(folder), "cards", card.id, "back"), null);
  await assert.rejects(core.savePhoto(folder, "cards/x.jpg", new Uint8Array([1])));
});

test("migration du schéma 1 : photos rangées à côté de leur objet", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  const folder = nodeFolder(dir);
  const cardId = "d923744d-ed0a-5777-9cd6-a5b4c12afb85";
  const storeId = "0a8dd64f-b1fe-538c-951f-86aeaa218bd2";
  const front = new Uint8Array([1, 1]);
  const icon = new Uint8Array([2, 2]);
  const hFront = await core.sha256(front);
  const hIcon = await core.sha256(icon);
  await folder.writeText("markgo.json", '{ "schemaVersion": 1 }');
  await folder.writeBytes(`photos/${hFront}.jpg`, front);
  await folder.writeBytes(`photos/${hIcon}.jpg`, icon);
  await folder.writeBytes(`photos/${"a".repeat(64)}.jpg`, new Uint8Array([9]));
  const t = "2026-10-01T08:00:00Z";
  await folder.writeText(`cards/${cardId}.json`, JSON.stringify({ id: cardId, name: "Carte", photoFront: hFront, photoBack: "0".repeat(64), loyaltyTier: "gold", createdAt: t, updatedAt: t }));
  await folder.writeText(`stores/${storeId}.json`, JSON.stringify({ id: storeId, name: "Magasin", iconPhoto: hIcon, createdAt: t, updatedAt: t }));

  assert.equal((await core.folderStatus(folder)).needsMigration, true);
  assert.equal(await core.migrate(folder), 2);
  assert.deepEqual(await core.folderStatus(folder), { kind: "ready", schemaVersion: 2, readOnly: false, needsMigration: false });
  const s = await core.load(folder);
  assert.deepEqual([...s.photos].sort(), [`cards/${cardId}.front.jpg`, `stores/${storeId}.icon.jpg`]);
  assert.deepEqual([...(await folder.readBytes(`cards/${cardId}.front.jpg`))], [1, 1]);
  const raw = JSON.parse(await fs.readFile(path.join(dir, "cards", `${cardId}.json`), "utf8"));
  assert.ok(!("photoFront" in raw) && !("photoBack" in raw));
  assert.equal(raw.loyaltyTier, "gold");
  assert.equal(raw.updatedAt, t);
  assert.deepEqual(await fs.readdir(path.join(dir, "photos")), [`${"a".repeat(64)}.jpg`]);
  assert.equal(await core.migrate(folder), 0);
});

// Mêmes valeurs inventées que LoyaltyCardImportTest.kt : ne jamais mettre de vrai numéro de carte dans le dépôt.
const LOYALTY_CSV =
  "\uFEFF_id,store,note,cardid,headercolor,headertextcolor,barcodetype\r\n" +
  "1,Supermarché Exemple ,,2001234567893,-769226,-1,EAN_13\r\n" +
  '2,Brico Test,"Note avec, virgule\net retour à la ligne",BT-000-111,-14575885,-1,CODE_128\r\n' +
  "3,Médiathèque,,https://example.org/m/1,-26624,-1,QR_CODE\r\n" +
  "4,Carte sans code,,0815,-1,-16777216,\r\n" +
  "5,,,999,-1,-1,CODE_39\r\n" +
  '6,"Club ""Pingouin""",,🐧,-1784274,-1,QR_CODE\r\n';

test("import Loyalty Card", async () => {
  assert.ok(tools.acceptsLoyaltyCard(LOYALTY_CSV));
  assert.ok(!tools.acceptsLoyaltyCard("nom;numéro\nA;1\n"));
  const { cards, invalid } = tools.parseLoyaltyCard(LOYALTY_CSV);
  assert.equal(invalid, 1);
  assert.deepEqual(cards.map((c) => c.name), ["Supermarché Exemple", "Brico Test", "Médiathèque", "Carte sans code", 'Club "Pingouin"']);
  assert.deepEqual(cards[0].barcode, { value: "2001234567893", format: "EAN_13" });
  assert.equal(cards[0].color, "#F44336");
  assert.equal(cards[1].notes, "Note avec, virgule\net retour à la ligne");
  assert.equal(cards[3].barcode, null);
  assert.equal(cards[3].cardNumber, "0815");
  assert.equal(cards[3].color, "#FFFFFF");
  assert.equal(cards[4].barcode.value, "🐧");

  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  assert.deepEqual(await tools.importLoyaltyCard(folder, await core.load(folder), LOYALTY_CSV), { imported: 5, duplicates: 0, invalid: 1 });
  assert.deepEqual(await tools.importLoyaltyCard(folder, await core.load(folder), LOYALTY_CSV), { imported: 0, duplicates: 5, invalid: 1 });
});

test("données de démonstration : ajout puis retrait", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  const mine = await core.save(folder, "cards", core.create({ name: "Ma vraie carte" }));
  const device = "11111111-2222-4333-8444-555555555555";
  await tools.addDemoData(folder, device);
  let s = await core.load(folder);
  const h = await core.loadHistory(folder);
  // Passages en caisse (0.6.15) : neuf, dont un avec la photo du ticket.
  assert.equal(core.activeCheckouts(s).length, 10); // dont un du jour, relié à un article payé (0.6.16)
  assert.equal(core.activeCheckouts(s).filter((c) => core.photo(s, "checkouts", c.id, "ticket")).length, 1);
  assert.equal(core.purchases(s, h).length, 12);
  assert.equal(core.archivedLists(s).length, 1);
  const sug = core.suggestions(s, h, Date.now()).map((x) => x.product.name);
  assert.ok(sug.includes("Pain de mie") && sug.includes("Café moulu") && sug.includes("Lait demi-écrémé"));
  assert.ok(!core.suggestions(s, h, Date.now(), core.activeLists(s)[0].id).some((x) => x.product.name === "Lait demi-écrémé"));
  assert.ok(tools.hasDemoData(s));
  assert.ok(core.photo(s, "products", [...s.products.values()].find((p) => p.name === "Pommes").id, "photo"));
  assert.equal(s.conflicts.length, 1);
  assert.equal(core.conflictOrigin(s.conflicts[0]).device, "DEMO000");
  assert.equal(s.conflicts[0].newest, "original");
  assert.equal(core.active(s.cards).length, 6);
  assert.equal(core.active(s.stores).length, 3);
  assert.equal(core.active(s.products).length, 6);
  assert.equal(core.activeLists(s).length, 1);
  assert.equal(core.listItems(s, core.activeLists(s)[0].id).length, 6);
  assert.equal(core.listItems(s, core.activeLists(s)[0].id).filter((i) => core.isPaid(s, i)).length, 1);
  await tools.removeDemoData(folder, s, device);
  s = await core.load(folder);
  assert.equal(core.purchases(s, await core.loadHistory(folder)).length, 0);
  assert.ok(!tools.hasDemoData(s));
  assert.equal(core.activeLists(s).length, 0);
  assert.equal(s.conflicts.length, 0);
  assert.deepEqual(core.active(s.cards).map((c) => c.id), [mine.id]);
  assert.equal(tools.ean("400638133393"), "4006381333931");
  assert.equal(tools.ean("9638507"), "96385074");
});

test("icône : initiale par défaut, emoji entier, texte libre coupé", () => {
  assert.equal(core.iconLabel("  carrefour", null), "C");
  assert.equal(core.iconLabel("carrefour", "   "), "C");
  assert.equal(core.iconLabel("", null), "?");
  assert.equal(core.iconLabel("🐧\n🐧", null), "🐧");
  assert.equal(core.iconLabel("Lidl", " LIDL "), "LIDL");
  assert.equal(core.iconLabel("x", "ABCDEFGH"), "ABCDEF");
});

test("corbeille : restaurer puis vider, avec les photos", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  const kept = await core.save(folder, "cards", core.create({ name: "Gardée" }));
  const gone = await core.save(folder, "cards", core.create({ name: "Jetée" }));
  const back = await core.save(folder, "cards", core.create({ name: "Restaurée" }));
  await core.savePhoto(folder, core.photoPath("cards", kept.id, "front"), new Uint8Array([1]));
  await core.savePhoto(folder, core.photoPath("cards", gone.id, "front"), new Uint8Array([1]));
  await core.savePhoto(folder, core.photoPath("cards", gone.id, "icon"), new Uint8Array([2]));
  await core.remove(folder, "cards", gone);
  await core.remove(folder, "cards", back);
  let s = await core.load(folder);
  await core.restore(folder, "cards", s.cards.get(back.id));
  s = await core.load(folder);
  assert.deepEqual(core.active(s.cards).map((c) => c.name).sort(), ["Gardée", "Restaurée"]);
  assert.equal(await core.emptyTrash(folder, s), 1);
  s = await core.load(folder);
  assert.deepEqual([...s.cards.keys()].sort(), [kept.id, back.id].sort());
  assert.deepEqual([...s.photos], [core.photoPath("cards", kept.id, "front")]);
});

test("courses : cocher, décocher, scanner, refaire une liste, corbeille", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  const device = "11111111-2222-4333-8444-555555555555";
  const store = await core.save(folder, "stores", core.create({ name: "Épicerie" }));
  const milk = await core.save(folder, "products", core.create({ name: "Lait", barcode: { value: "3000000000017", format: "EAN_13" }, storeId: store.id }));
  const list = await core.saveList(folder, core.create({ name: "Samedi" }));
  const item = await core.save(folder, `lists/${list.id}`, core.create({ productId: milk.id, quantity: 2 }));
  await core.save(folder, `lists/${list.id}`, core.create({ name: "Fleurs" }));

  let s = await core.load(folder);
  assert.equal(core.productByBarcode(s, "3000000000017").id, milk.id);
  assert.equal(core.productByBarcode(s, "999"), null);
  assert.equal(core.quantityInList(s, list.id, milk.id), 2);
  let h = await core.loadHistory(folder);
  // Cocher met dans le panier sans rien écrire dans l'historique (0.6.15).
  await core.setChecked(folder, device, s, h, list.id, s.lists.get(list.id).items.get(item.id), true);
  s = await core.load(folder);
  assert.equal((await core.loadHistory(folder)).purchases.length, 0);
  assert.equal(core.listItems(s, list.id).pop().id, item.id); // coché : en bas
  // Achat écrit par une version précédente : décocher l'annule encore.
  await core.appendHistory(folder, device, { type: "purchase", productId: milk.id, itemId: item.id });
  h = await core.loadHistory(folder);
  await core.setChecked(folder, device, s, h, list.id, s.lists.get(list.id).items.get(item.id), false);
  h = await core.loadHistory(folder);
  assert.equal(h.purchases.length, 0);
  assert.equal(h.cancelled.size, 1);
  const lines = (await folder.readText(`history/${device}.jsonl`)).trim().split("\n");
  assert.equal(lines.length, 2);

  s = await core.load(folder);
  // Couleurs et texte de l'icône repris (0.7.3) ; l'enseigne d'une liste d'avant 0.7.3 ne l'est pas, mais reste dans son fichier.
  await core.saveList(folder, { ...s.lists.get(list.id).list, storeId: core.create({}).id, color: "#1976D2", iconText: "S" });
  s = await core.load(folder);
  assert.ok(s.lists.get(list.id).list.storeId);
  const again = await core.copyList(folder, s, list.id, "Samedi suivant");
  assert.deepEqual([again.color, again.iconText, again.storeId], ["#1976D2", "S", undefined]);
  s = await core.load(folder);
  assert.deepEqual(core.listItems(s, again.id).map((i) => core.itemName(s, i)).sort(), ["Fleurs", "Lait"]);
  assert.ok(core.listItems(s, again.id).every((i) => !i.checked));

  await core.remove(folder, `lists/${list.id}`, s.lists.get(list.id).items.get(item.id));
  await core.remove(folder, "products", milk);
  s = await core.load(folder);
  await core.saveList(folder, { ...s.lists.get(again.id).list, deletedAt: core.now() });
  s = await core.load(folder);
  assert.equal(core.activeLists(s).length, 1);
  assert.equal(await core.emptyTrash(folder, s), 2); // l'article Lait et la liste « Samedi suivant »
  s = await core.load(folder);
  assert.deepEqual([...s.lists.keys()], [list.id]);
  assert.equal(s.lists.get(list.id).items.size, 1);
  assert.equal(s.products.size, 0);
});

test("Open Facts : nom, marque et photo, ou null", async () => {
  const reply = (body, ok = true, status = ok ? 200 : 404) => async (url) => {
    assert.match(url, /^https:\/\/world\.openfoodfacts\.org\/api\/v2\/product\/3000000000017\.json\?fields=/);
    return { ok, status, json: async () => body };
  };
  // Seule la première base connaît le produit.
  const food = (body, ok, status) => async (url) => (url.includes("openfoodfacts") ? reply(body, ok, status)(url) : { ok: false, status: 404, json: async () => ({}) });
  const found = await tools.lookupOpenFacts("3000000000017", food({ status: 1, product: { product_name: "Choco", product_name_fr: "Pâte à tartiner", brands: "Marque A, Marque B", image_front_url: "https://images.example/x.jpg" } }));
  assert.deepEqual(found, { name: "Pâte à tartiner", brand: "Marque A", imageUrl: "https://images.example/x.jpg", nutriScore: null, nova: null, additives: [], source: "Open Food Facts" });
  // Nutri-Score, NOVA et additifs (0.6.21).
  const facts = await tools.lookupFacts("3000000000017", food({ status: 1, product: { product_name: "Biscuits", nutriscore_grade: "D", nova_group: 4, additives_tags: ["en:e322", "en:e500ii"] } }));
  assert.deepEqual([facts.nutriScore, facts.nova, facts.additives], ["d", 4, ["E322", "E500II"]]);
  assert.equal(await tools.lookupOpenFacts("3000000000017", food({ status: 0 })), null);
  assert.equal(await tools.lookupOpenFacts("3000000000017", food({}, false)), null);
  assert.equal(await tools.lookupOpenFacts("BP-0042", food({})), null);
});

test("Open Facts : un code inconnu de l'alimentaire est cherché dans les autres bases", async () => {
  const asked = [];
  const fetchFn = async (url) => {
    asked.push(new URL(url).host);
    if (url.includes("openbeautyfacts")) throw new Error("réseau");
    if (url.includes("openpetfoodfacts")) return { ok: true, status: 200, json: async () => ({ status: 1, product: { product_name: "Croquettes", brands: "Chat" } }) };
    return { ok: false, status: 404, json: async () => ({ status: 0 }) };
  };
  const found = await tools.lookupOpenFacts("3000000000017", fetchFn);
  assert.deepEqual(found, { name: "Croquettes", brand: "Chat", imageUrl: null, nutriScore: null, nova: null, additives: [], source: "Open Pet Food Facts" });
  assert.deepEqual(asked, ["world.openfoodfacts.org", "world.openbeautyfacts.org", "world.openpetfoodfacts.org"]);
  // Toutes les bases en panne : l'erreur remonte.
  await assert.rejects(tools.lookupOpenFacts("3000000000017", async () => ({ ok: false, status: 503 })), /HTTP 503/);
});

test("conflits : différences, garder la copie ou l'original, fichiers abîmés", async () => {
  const dir = await copyOfSamples();
  const folder = nodeFolder(dir);
  let s = await core.load(folder);
  const card = s.conflicts.find((c) => c.original.startsWith("cards/"));
  assert.deepEqual(core.conflictOrigin(card), { device: "ABCDEFG", date: "2026-12-01 09:15" });
  const detail = await core.conflictDetail(folder, card);
  assert.ok(detail.original && detail.copy);
  assert.ok(detail.differences.some((d) => d.field === "notes" && /7 tampons/.test(d.copy)));
  assert.ok(!detail.differences.some((d) => d.field === "updatedAt"));

  // Garder la copie : réécrite sous le nom d'origine, avec un updatedAt neuf, et la copie effacée.
  const before = Date.now();
  await core.resolveConflict(folder, card, true);
  const raw = JSON.parse(await fs.readFile(path.join(dir, card.original), "utf8"));
  assert.match(raw.notes, /7 tampons/);
  assert.ok(Date.parse(raw.updatedAt) >= before - 1000);
  await assert.rejects(fs.stat(path.join(dir, card.copy)));

  // Garder l'original de la liste.
  const list = s.conflicts.find((c) => c.original.endsWith("_list.json"));
  await core.resolveConflict(folder, list, false);
  s = await core.load(folder);
  assert.equal(s.conflicts.length, 0);
  assert.equal(s.lists.get("be91b6ea-8fed-5261-91f7-c443ca8505d3").list.name, "Courses de la semaine");

  // Copie illisible : on ne peut pas la garder.
  const id = "11111111-2222-4333-8444-555555555555";
  await fs.writeFile(path.join(dir, "cards", `${id}.json`), JSON.stringify(core.create({ name: "A" })).replace(/"id":"[^"]+"/, `"id":"${id}"`));
  await fs.writeFile(path.join(dir, "cards", `${id}.sync-conflict-20261201-091500-XYZ.json`), "");
  s = await core.load(folder);
  const bad = s.conflicts.find((c) => c.original === `cards/${id}.json`);
  assert.equal(bad.newest, "unknown");
  await assert.rejects(core.resolveConflict(folder, bad, true), /illisible/);
  assert.ok(s.problems.some((p) => p.path === bad.copy && /vide/.test(p.message)));

  // Fichier abîmé effacé sur demande ; les chemins hors des fiches sont refusés.
  const problem = s.problems.find((p) => p.path.startsWith("stores/"));
  await core.deleteProblemFile(folder, problem);
  await assert.rejects(core.deleteProblemFile(folder, { path: "markgo.json" }), /inattendu/);
  s = await core.load(folder);
  assert.ok(!s.problems.some((p) => p.path === problem.path));
});

test("export zip : tout le dossier sauf les fichiers temporaires", async () => {
  const dir = await copyOfSamples();
  const { bytes, count } = await core.exportZip(nodeFolder(dir));
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const end = bytes.length - 22;
  assert.equal(view.getUint32(end, true), 0x06054b50);
  assert.equal(view.getUint16(end + 10, true), count);
  // Lecture du répertoire central : noms et CRC.
  const names = [];
  let pos = view.getUint32(end + 16, true);
  for (let i = 0; i < count; i++) {
    assert.equal(view.getUint32(pos, true), 0x02014b50);
    const nameLen = view.getUint16(pos + 28, true);
    const offset = view.getUint32(pos + 42, true);
    const name = new TextDecoder().decode(bytes.subarray(pos + 46, pos + 46 + nameLen));
    const size = view.getUint32(offset + 18, true);
    const data = bytes.subarray(offset + 30 + nameLen, offset + 30 + nameLen + size);
    assert.equal(core.crc32(data), view.getUint32(pos + 16, true));
    names.push(name);
    pos += 46 + nameLen;
  }
  assert.ok(names.includes("MarkGo/markgo.json"));
  assert.ok(names.includes("MarkGo/cards/d923744d-ed0a-5777-9cd6-a5b4c12afb85.front.jpg"));
  assert.ok(names.some((n) => n.startsWith("MarkGo/history/")));
  assert.ok(!names.some((n) => n.endsWith(".tmp")));
  assert.match(core.exportFileName(new Date(2026, 11, 6)), /^MarkGo-2026-12-06\.zip$/);
});

test("rayons : un article sans rayon est dans « À compléter », après les autres rayons", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-aisle-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  await core.save(folder, "products", core.create({ name: "Piles" }));
  await core.save(folder, "products", core.create({ name: "Colle", category: " " }));
  await core.save(folder, "products", core.create({ name: "Zeste", category: "Épicerie" }));
  let s = await core.load(folder);
  assert.deepEqual(core.categoryNames(s, core.AISLE), ["Épicerie", core.AISLE_TO_COMPLETE]);
  assert.equal(core.categoriesUsed(s, core.AISLE).get(core.AISLE_TO_COMPLETE), 2);
  assert.ok(!core.active(s.products).find((p) => p.name === "Piles").category);
  assert.equal(core.aisleOf(null), core.AISLE_TO_COMPLETE);
  await core.deleteCategory(folder, s, core.AISLE, "Épicerie");
  s = await core.load(folder);
  assert.deepEqual(core.categoryNames(s, core.AISLE), [core.AISLE_TO_COMPLETE]);
});

test("catégories : ordre, rayons liés au type, renommer, fusionner, supprimer ; ouvertures de cartes", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-cat-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  const deviceId = "0b0b0b0b-0000-4000-8000-000000000001";
  await tools.addDemoData(folder, deviceId);
  let s = await core.load(folder);
  assert.deepEqual(core.categoryNames(s, core.STORE_TYPE), ["Alimentation", "Bricolage", "Boulangerie", "Santé", "Culture"]);
  const { linked, others } = core.aisles(s, "Boulangerie");
  assert.deepEqual(linked, ["Boulangerie"]);
  assert.ok(others.includes("Fruits et légumes"));
  const rank = core.aisleRank(s, "Boulangerie");
  assert.ok(rank("Boulangerie") < rank("Fruits et légumes"));
  assert.equal(rank(null), Number.MAX_SAFE_INTEGER);
  const library = [...s.cards.values()].find((c) => c.name === "Médiathèque");
  assert.equal(core.cardType(s, library), "Culture");
  const h = await core.loadHistory(folder);
  assert.equal(Math.max(...[...h.opens.values()].map((u) => u.count)), 7);

  await core.renameCategory(folder, s, core.STORE_TYPE, "Santé", "Pharmacie");
  s = await core.load(folder);
  assert.ok(core.categoryNames(s, core.STORE_TYPE).includes("Pharmacie"));
  assert.ok(core.active(s.cards).some((x) => x.type === "Pharmacie"));
  await core.moveCategory(folder, s, core.STORE_TYPE, "Culture", -1);
  s = await core.load(folder);
  assert.deepEqual(core.categoryNames(s, core.STORE_TYPE).slice(-2), ["Culture", "Pharmacie"]);
  await core.mergeCategory(folder, s, core.AISLE, "Crèmerie", "Épicerie");
  s = await core.load(folder);
  assert.ok(!core.categoryNames(s, core.AISLE).includes("Crèmerie"));
  assert.ok(core.active(s.products).some((p) => p.name === "Lait demi-écrémé" && p.category === "Épicerie"));
  await core.deleteCategory(folder, s, core.STORE_TYPE, "Bricolage");
  s = await core.load(folder);
  assert.ok(!core.categoryNames(s, core.STORE_TYPE).includes("Bricolage"));
  assert.ok(!core.categoryList(s, core.AISLE).some((e) => e.storeTypes.includes("Bricolage")));

  await core.appendHistory(folder, deviceId, { type: "open", cardId: library.id });
  const h2 = await core.loadHistory(folder);
  assert.equal(h2.opens.get(library.id).count, h.opens.get(library.id).count + 1);

  await tools.removeDemoData(folder, s, deviceId);
  s = await core.load(folder);
  assert.equal(core.active(s.categories).length, 0);
});

test("affichage : temps écoulé, numéro raccourci, couleurs d'une photo", () => {
  const now = Date.UTC(2026, 11, 19, 12);
  assert.equal(core.ago(now - 30 * 1000, now), "à l'instant");
  assert.equal(core.ago(now - 5 * 60000, now), "il y a 5 min");
  assert.equal(core.ago(now - 3 * 3600000, now), "il y a 3 h");
  assert.equal(core.ago(now - 30 * 3600000, now), "hier");
  assert.equal(core.ago(now - 2 * 86400000, now), "il y a 2 jours");
  assert.equal(core.ago(now - 20 * 86400000, now), "il y a 2 semaines");
  assert.equal(core.ago(now - 90 * 86400000, now), "il y a 3 mois");
  assert.equal(core.ago(now - 800 * 86400000, now), "il y a 2 ans");
  assert.equal(core.shortNumber("12345678"), "12345678");
  assert.equal(core.shortNumber("1234567890"), "…567890");
  assert.equal(core.shortNumber("  "), null);
  const px = (r, g, b, n) => Array.from({ length: n }, () => [r, g, b, 255]).flat();
  const found = core.photoColors(new Uint8ClampedArray([...px(250, 250, 250, 10), ...px(200, 30, 30, 5), ...px(20, 20, 20, 2)]), ["#D32F2F", "#212121", "#FFFFFF"]);
  assert.deepEqual(found, { outline: "#D32F2F", letter: "#212121", background: "#FFFFFF", dominant: ["#FFFFFF", "#D32F2F", "#212121"] });
  assert.equal(core.photoColors(new Uint8ClampedArray([0, 0, 0, 0]), ["#FFFFFF"]), null);
});

test("import zip : fusionner (le plus récent gagne) ou remplacer (le reste à la corbeille)", async () => {
  const source = await copyOfSamples();
  const { bytes } = await core.exportZip(nodeFolder(source));
  const src = await core.load(nodeFolder(source));
  const activeCards = core.active(src.cards).map((c) => c.id).sort();

  // Dossier vide : tout arrive, photos et historique compris.
  const emptyDir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-imp-"));
  const empty = nodeFolder(emptyDir);
  await core.initialize(empty);
  await core.importZip(empty, bytes, "merge");
  let s = await core.load(empty);
  assert.deepEqual(core.active(s.cards).map((c) => c.id).sort(), activeCards);
  assert.deepEqual([...s.photos].sort(), [...src.photos].sort());
  assert.equal((await core.loadHistory(empty)).purchases.length, (await core.loadHistory(nodeFolder(source))).purchases.length);

  // Fusion : une fiche locale plus récente est gardée ; une fiche locale en plus reste ; l'historique n'est pas doublé.
  const card = core.active(s.cards)[0];
  const newer = await core.save(empty, "cards", { ...card, name: "Renommée ici" });
  const extra = await core.save(empty, "stores", core.create({ name: "Magasin local" }));
  const purchasesBefore = (await core.loadHistory(empty)).purchases.length;
  await core.importZip(empty, bytes, "merge");
  s = await core.load(empty);
  assert.equal(s.cards.get(card.id).name, "Renommée ici");
  assert.equal(s.cards.get(card.id).updatedAt, newer.updatedAt);
  assert.ok(!core.isDeleted(s.stores.get(extra.id)));
  assert.equal((await core.loadHistory(empty)).purchases.length, purchasesBefore);

  // Remplacer : le zip l'emporte, le magasin local part à la corbeille.
  const res = await core.importZip(empty, bytes, "replace");
  s = await core.load(empty);
  assert.equal(s.cards.get(card.id).name, src.cards.get(card.id).name);
  assert.ok(core.isDeleted(s.stores.get(extra.id)));
  assert.ok(res.deleted >= 1);

  await assert.rejects(core.importZip(empty, core.zip([{ name: "a.txt", bytes: new Uint8Array([1]) }]), "merge"), /markgo\.json absent/);
});

test("passer en caisse : seuls les articles cochés partent dans l'historique", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  const store = await core.save(folder, "stores", core.create({ name: "Épicerie" }));
  const milk = await core.save(folder, "products", core.create({ name: "Lait" }));
  const list = await core.saveList(folder, core.create({ name: "Lundi" }));
  await core.save(folder, `lists/${list.id}`, core.create({ productId: milk.id, quantity: 2, checked: true }));
  await core.save(folder, `lists/${list.id}`, core.create({ name: "Fleurs" }));
  let s = await core.load(folder);
  const c = await core.checkout(folder, s, list.id, { storeId: store.id, total: 12.5, otherItems: true });
  s = await core.load(folder);
  // L'article payé reste dans la liste, coché, relié au passage (0.6.16).
  assert.deepEqual(core.listItems(s, list.id).map((i) => core.itemName(s, i)), ["Fleurs", "Lait"]);
  const paid = core.listItems(s, list.id)[1];
  assert.ok(paid.checked && paid.checkoutId === c.id && core.isPaid(s, paid));
  assert.equal(core.quantityInList(s, list.id, milk.id), 0);
  const saved = s.checkouts.get(c.id);
  assert.deepEqual(saved.items, [{ productId: milk.id, name: "Lait", quantity: 2 }]);
  assert.equal(saved.total, 12.5);
  assert.equal(saved.listName, "Lundi");
  const bought = core.purchases(s, await core.loadHistory(folder));
  assert.deepEqual(bought.map((p) => [p.productId, p.storeId]), [[milk.id, store.id]]);
  assert.equal((await core.checkout(folder, s, list.id, {})).items.length, 0);
  await core.savePhoto(folder, core.photoPath("checkouts", c.id, "ticket"), new Uint8Array([1, 2, 3]));
  await core.remove(folder, "checkouts", saved);
  s = await core.load(folder);
  assert.equal(core.purchases(s, await core.loadHistory(folder)).length, 0);
  // Passage supprimé : l'article revient dans le panier ; le décocher retire le lien.
  const back = core.listItems(s, list.id)[1];
  assert.ok(!core.isPaid(s, back));
  assert.equal(core.quantityInList(s, list.id, milk.id), 2);
  const unchecked = await core.setChecked(folder, "d", s, await core.loadHistory(folder), list.id, back, false);
  assert.equal(unchecked.checkoutId, undefined);
  await core.emptyTrash(folder, s);
  const left = await fs.readdir(path.join(dir, "checkouts"));
  assert.ok(!left.some((n) => n.startsWith(c.id)));
});

test("exemples : passages en caisse", async () => {
  const expected = JSON.parse(await fs.readFile(path.join(samples, "expected.json"), "utf8"));
  const folder = nodeFolder(samples);
  const s = await core.load(folder);
  assert.deepEqual(core.activeCheckouts(s).map((c) => c.id).sort(), sorted(expected.checkouts.active));
  assert.deepEqual([...s.checkouts.values()].filter((c) => c.deletedAt).map((c) => c.id).sort(), sorted(expected.checkouts.deleted));
  const c = core.activeCheckouts(s)[0];
  assert.equal(c.total, 23.45);
  assert.deepEqual(c.items.map((i) => i.name), ["Pommes", "Éponges", "Bougies"]);
  const fromCheckouts = core.purchases(s, await core.loadHistory(folder)).filter((p) => p.checkoutId);
  assert.equal(fromCheckouts.length, expected.checkouts.purchases);
});

test("passage en caisse : un article tapé à la main va au catalogue, rayon « À compléter »", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  const milk = await core.save(folder, "products", core.create({ name: "Lait" }));
  const s = await core.load(folder);
  const items = await core.linkFreeItems(folder, s, [{ name: " lait " }, { name: "Bougies" }, { name: "bougies", quantity: 2 }, { productId: milk.id }]);
  const after = await core.load(folder);
  const created = core.active(after.products).filter((p) => p.name === "Bougies");
  assert.equal(created.length, 1);
  assert.equal(created[0].category, core.AISLE_TO_COMPLETE);
  assert.deepEqual(items.map((i) => i.productId), [milk.id, created[0].id, created[0].id, milk.id]);
  assert.equal(items[2].quantity, 2);
});

test("couleurs pleines d'une carte (style Portefeuille)", () => {
  assert.deepEqual(core.filledColors({}), { fill: null, ink: null });
  assert.deepEqual(core.filledColors({ color: "#D32F2F" }), { fill: "#D32F2F", ink: "#FFFFFF" });
  // Lettre de la couleur du fond : illisible, remplacée.
  assert.deepEqual(core.filledColors({ color: "#D32F2F", textColor: "#D32F2F" }), { fill: "#D32F2F", ink: "#FFFFFF" });
  // Fond choisi : la lettre prend le contour s'il se lit dessus.
  assert.deepEqual(core.filledColors({ color: "#FFFFFF", bgColor: "#388E3C" }), { fill: "#388E3C", ink: "#FFFFFF" });
  assert.deepEqual(core.filledColors({ color: "#1976D2", bgColor: "#FFFFFF" }), { fill: "#FFFFFF", ink: "#1976D2" });
  assert.deepEqual(core.filledColors({ color: "#AFB42B" }), { fill: "#AFB42B", ink: "#212121" });
});
