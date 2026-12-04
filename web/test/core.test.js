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
    delete: (p) => fs.rm(path.join(rootDir, p), { force: true }),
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
  assert.deepEqual(await core.folderStatus(folder), { kind: "ready", schemaVersion: 1, readOnly: false });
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

  await t.test("produits", () => {
    assert.deepEqual(ids(core.active(s.products)), sorted(expected.products.active));
    assert.deepEqual(deleted(s.products), sorted(expected.products.deleted));
    const missing = core.active(s.products).filter((p) => p.photo && !s.photos.has(p.photo));
    assert.deepEqual(ids(missing), sorted(expected.products.missingPhotos));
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
  });

  await t.test("aucun fichier illisible", () => {
    assert.deepEqual(s.problems, []);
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

test("création, suppression logique, photo par empreinte", async () => {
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

  const jpeg = new Uint8Array([0xff, 0xd8, 1, 2, 3, 0xff, 0xd9]);
  const hash = await core.savePhoto(folder, jpeg);
  assert.equal(hash, await core.savePhoto(folder, jpeg));
  assert.deepEqual(await fs.readdir(path.join(dir, "photos")), [`${hash}.jpg`]);
  assert.deepEqual((await fs.readdir(path.join(dir, "cards"))).filter((n) => n.endsWith(".tmp")), []);
});

test("les photos des exemples sont nommées par leur empreinte", async () => {
  for (const name of await fs.readdir(path.join(samples, "photos"))) {
    const bytes = await fs.readFile(path.join(samples, "photos", name));
    assert.equal(await core.sha256(bytes), name.replace(/\.jpg$/, ""));
  }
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
  await tools.addDemoData(folder);
  let s = await core.load(folder);
  assert.ok(tools.hasDemoData(s));
  assert.equal(core.active(s.cards).length, 6);
  assert.equal(core.active(s.stores).length, 3);
  await tools.removeDemoData(folder, s);
  s = await core.load(folder);
  assert.ok(!tools.hasDemoData(s));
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

test("corbeille : restaurer puis vider, photos orphelines effacées", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "markgo-"));
  const folder = nodeFolder(dir);
  await core.initialize(folder);
  const shared = await core.savePhoto(folder, new Uint8Array([1, 2, 3]));
  const own = await core.savePhoto(folder, new Uint8Array([4, 5, 6]));
  const kept = await core.save(folder, "cards", core.create({ name: "Gardée", photoFront: shared }));
  const gone = await core.save(folder, "cards", core.create({ name: "Jetée", photoFront: shared, iconPhoto: own }));
  const back = await core.save(folder, "cards", core.create({ name: "Restaurée" }));
  await core.remove(folder, "cards", gone);
  await core.remove(folder, "cards", back);
  let s = await core.load(folder);
  await core.restore(folder, "cards", s.cards.get(back.id));
  s = await core.load(folder);
  assert.deepEqual(core.active(s.cards).map((c) => c.name).sort(), ["Gardée", "Restaurée"]);
  assert.equal(await core.emptyTrash(folder, s), 1);
  s = await core.load(folder);
  assert.deepEqual([...s.cards.keys()].sort(), [kept.id, back.id].sort());
  assert.deepEqual([...s.photos], [shared]);
});
