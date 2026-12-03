// Tests du lecteur web sur samples/, comparés à samples/expected.json (même contrat qu'Android).
// Lancer : node --test web/test/
"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs/promises");
const os = require("node:os");
const path = require("node:path");
const core = require("../js/core.js");

/** Dossier sur disque, avec la même interface que le dossier du navigateur. */
function nodeFolder(rootDir) {
  return {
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
