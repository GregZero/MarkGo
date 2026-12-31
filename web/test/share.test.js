// Partages (docs/DATA_FORMAT.md § 13) : samples-share/ est lu aussi par ShareTest.kt, avec le même résultat attendu.
"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const core = require("../js/core.js");
const share = require("../js/share.js");

const SAMPLES = path.join(__dirname, "../../samples-share");
const u = (n) => `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`;
const GREG = u(1);
const LEA = u(2);
const MAISON = u(10);

/** Dossier en mémoire : { chemin: octets }. */
function memoryFolder(files = {}) {
  const map = new Map(Object.entries(files).map(([k, v]) => [k, Buffer.from(v)]));
  return {
    name: "dossier",
    map,
    text: () => Object.fromEntries([...map].sort().map(([k, v]) => [k, v.toString("utf8")])),
    json: (p) => JSON.parse(map.get(p).toString("utf8")),
    async list(dir) {
      const prefix = dir ? `${dir}/` : "";
      const out = new Map();
      for (const k of map.keys()) {
        if (!k.startsWith(prefix)) continue;
        const [name, ...rest] = k.slice(prefix.length).split("/");
        out.set(name, { name, isDirectory: rest.length > 0 });
      }
      return [...out.values()];
    },
    readText: async (p) => (map.has(p) ? map.get(p).toString("utf8") : null),
    readBytes: async (p) => (map.has(p) ? new Uint8Array(map.get(p)) : null),
    writeText: async (p, t) => void map.set(p, Buffer.from(t)),
    writeBytes: async (p, b) => void map.set(p, Buffer.from(b)),
    delete: async (p) => void map.delete(p),
  };
}

function fromDisk(dir) {
  const files = {};
  const walk = (d, rel) => {
    for (const e of fs.readdirSync(d, { withFileTypes: true })) {
      if (e.isDirectory()) walk(path.join(d, e.name), `${rel}${e.name}/`);
      else files[rel + e.name] = fs.readFileSync(path.join(d, e.name));
    }
  };
  if (fs.existsSync(dir)) walk(dir, "");
  return memoryFolder(files);
}

async function open(mine, ...shares) {
  const folder = share.mount(mine, shares.map((s, i) => ({ key: `k${i}`, folder: s })));
  await folder.sync();
  const snapshot = await core.load(folder);
  folder.forget();
  return { folder, snapshot };
}

test("samples-share : fichiers après rapprochement, identiques sur Android", async () => {
  const mine = fromDisk(path.join(SAMPLES, "mine"));
  const maison = fromDisk(path.join(SAMPLES, "share"));
  await open(mine, maison);
  if (process.env.UPDATE_SAMPLES) {
    for (const [name, f] of [["mine", mine], ["share", maison]]) {
      for (const [p, text] of Object.entries(f.text())) {
        const target = path.join(SAMPLES, "expected", name, p);
        fs.mkdirSync(path.dirname(target), { recursive: true });
        fs.writeFileSync(target, text);
      }
    }
  }
  assert.deepEqual(mine.text(), fromDisk(path.join(SAMPLES, "expected/mine")).text());
  assert.deepEqual(maison.text(), fromDisk(path.join(SAMPLES, "expected/share")).text());
  // Une deuxième lecture ne réécrit rien.
  const before = [mine.text(), maison.text()];
  await open(mine, maison);
  assert.deepEqual([mine.text(), maison.text()], before);
});

test("samples-share : ce que voit Greg", async () => {
  const { folder, snapshot } = await open(fromDisk(path.join(SAMPLES, "mine")), fromDisk(path.join(SAMPLES, "share")));
  const pharmacy = snapshot.cards.get(u(110));
  assert.deepEqual(pharmacy.from, { share: MAISON, by: LEA, right: "read" });
  assert.equal(pharmacy.favorite, true);
  assert.equal(core.canEdit(pharmacy), false);
  assert.equal(core.ref(snapshot.stores, pharmacy.storeId).name, "Pharmacie des Halles");
  assert.ok(!core.active(snapshot.stores).some((s) => s.id === u(51)), "enseigne du partage absente de l'onglet Enseignes");
  assert.ok(!snapshot.cards.has(u(111)), "carte masquée");
  assert.deepEqual(folder.sharing.hidden.map((h) => h.name), ["Cinéma"]);
  assert.deepEqual(core.sharedWith(snapshot, snapshot.lists.get(u(201)).list).map((p) => p.name), ["Léa"]);
  assert.deepEqual(core.listItems(snapshot, u(201)).map((i) => core.itemName(snapshot, i)), ["Pommes", "Lait", "Piles"]);
  assert.equal(core.sortedProducts(snapshot).map((p) => p.name).join(), "Lait,Pain");
  assert.deepEqual(core.listItems(snapshot, u(210)).map((i) => core.itemName(snapshot, i)), ["Pain"]);
  assert.equal(snapshot.lists.get(u(210)).items.size, 1, "article supprimé d'une liste reçue : pas dans ma corbeille");
  const [s] = folder.sharing.shares;
  assert.equal(s.sent, 8);
  assert.equal(s.received, 5);
  // Enseignes et tickets (0.8.1).
  assert.ok(core.active(snapshot.stores).some((x) => x.id === u(53) && x.from.by === LEA && x.address === "Place Verte"));
  const ticket = snapshot.checkouts.get(u(73));
  assert.equal(ticket.total, 20);
  assert.equal(core.canEdit(ticket), false, "ticket soldé par Léa");
  assert.equal(snapshot.checkouts.get(u(71)).total, 34.75, "ticket soldé : changement de Léa refusé");
  assert.equal(snapshot.checkouts.get(u(72)).total, 12.5, "changement de Léa rapporté");
  assert.ok(!core.purchases(snapshot, { purchases: [] }).some((p) => p.checkoutId === u(73)), "pas un de mes achats");
});

/** Deux personnes, un partage : Greg partage une liste, Léa la remplit et la paie. */
async function twoPeople(right) {
  const greg = memoryFolder({ "markgo.json": '{"schemaVersion":2}' });
  const lea = memoryFolder({ "markgo.json": '{"schemaVersion":2}' });
  const maison = memoryFolder();
  const meta = await share.createShare(maison, "Maison", null);
  await share.saveProfile(greg, { name: "Greg", color: "#1976D2", shares: [{ id: meta.id, name: "Maison" }] });
  await share.saveProfile(lea, { name: "Léa", color: "#C2185B", shares: [{ id: meta.id, name: "Maison" }] });
  const G = await open(greg, maison);
  const milk = await core.save(G.folder, "products", core.create({ name: "Lait", notes: "privé" }));
  const list = await core.saveList(G.folder, core.create({ name: "Courses", shares: [{ id: meta.id, right }] }));
  const item = await core.save(G.folder, `lists/${list.id}`, core.create({ productId: milk.id }));
  await tick();
  await open(greg, maison);
  return { greg, lea, maison, meta, list, item };
}
const tick = () => new Promise((r) => setTimeout(r, 5));

test("liste en modification : ajout, coche et achat de Léa visibles chez Greg, montant gardé par Léa", async () => {
  const { greg, lea, maison, list, item } = await twoPeople("edit");
  let L = await open(lea, maison);
  assert.equal(core.itemName(L.snapshot, L.snapshot.lists.get(list.id).items.get(item.id)), "Lait");
  assert.equal(L.snapshot.products.get(item.productId ?? [...L.snapshot.products.keys()][0]).notes, undefined);
  const bread = await core.save(L.folder, "products", core.create({ name: "Pain" }));
  await core.save(L.folder, `lists/${list.id}`, core.create({ productId: bread.id }));
  L = await open(lea, maison);
  for (const i of core.listItems(L.snapshot, list.id)) await core.setChecked(L.folder, u(9), L.snapshot, { purchases: [] }, list.id, i, true);
  L = await open(lea, maison);
  await core.checkout(L.folder, L.snapshot, list.id, { total: 12.5 });
  await tick();
  const G = await open(greg, maison);
  const items = core.listItems(G.snapshot, list.id);
  assert.deepEqual(items.map((i) => core.itemName(G.snapshot, i)).sort(), ["Lait", "Pain"]);
  const leaId = JSON.parse(await lea.readText("me.json")).id;
  assert.ok(items.every((i) => core.isPaid(G.snapshot, i) && i.boughtBy === leaId && i.checkedBy === leaId));
  assert.equal(items.find((i) => core.itemName(G.snapshot, i) === "Pain").addedBy, leaId);
  assert.equal(core.person(G.snapshot, leaId).name, "Léa");
  assert.equal(core.activeCheckouts(G.snapshot).length, 0);
  assert.ok(!Object.values(maison.text()).some((t) => t.includes("12.5")), "montant absent du partage");
  // Greg décoche : l'article redevient à acheter chez Léa.
  await tick();
  await core.setChecked(G.folder, u(8), G.snapshot, { purchases: [] }, list.id, items[0], false);
  await open(greg, maison);
  L = await open(lea, maison);
  const back = L.snapshot.lists.get(list.id).items.get(items[0].id);
  assert.ok(!back.checked && !back.checkoutId && !back.boughtBy);
});

test("liste en lecture seule : aucune écriture possible, favori d'une carte gardé chez moi", async () => {
  const { lea, maison, list, item, greg, meta } = await twoPeople("read");
  const G = await open(greg, maison);
  const card = await core.save(G.folder, "cards", core.create({ name: "Carte", shares: [{ id: meta.id, right: "read" }] }));
  await open(greg, maison);
  let L = await open(lea, maison);
  const before = maison.text();
  await assert.rejects(core.save(L.folder, `lists/${list.id}`, { ...item, quantity: 3 }), /lecture seule/);
  await assert.rejects(core.savePhoto(L.folder, core.photoPath("cards", card.id, "icon"), new Uint8Array(3)), /lecture seule/);
  await assert.rejects(core.save(L.folder, "cards", { ...L.snapshot.cards.get(card.id), name: "x" }), /lecture seule/);
  await core.save(L.folder, "cards", { ...L.snapshot.cards.get(card.id), favorite: true });
  L = await open(lea, maison);
  assert.equal(L.snapshot.cards.get(card.id).favorite, true);
  assert.deepEqual(maison.text(), before);
});

test("ticket partagé, soldé puis rouvert par celui qui a payé ; enseigne partagée", async () => {
  const { greg, lea, maison, meta } = await twoPeople("edit");
  let G = await open(greg, maison);
  const shares = [{ id: meta.id, right: "edit" }];
  const store = await core.save(G.folder, "stores", core.create({ name: "Éclair", address: "1 rue du Port", shares }));
  let c = await core.save(G.folder, "checkouts", core.create({ at: new Date().toISOString(), storeId: store.id, total: 10, items: [] , shares }));
  await core.savePhoto(G.folder, core.photoPath("checkouts", c.id, "ticket"), new Uint8Array([1, 2]));
  await open(greg, maison);
  let L = await open(lea, maison);
  assert.equal(L.snapshot.stores.get(store.id).address, "1 rue du Port");
  assert.deepEqual([...(await L.folder.readBytes(core.photoPath("checkouts", c.id, "ticket")))], [1, 2]);
  await assert.rejects(core.settle(L.folder, L.snapshot.checkouts.get(c.id), true), /lecture seule/, "seul celui qui a payé peut solder");
  await tick();
  await core.save(L.folder, "checkouts", { ...L.snapshot.checkouts.get(c.id), total: 11 });
  G = await open(greg, maison);
  c = G.snapshot.checkouts.get(c.id);
  assert.equal(c.total, 11);
  await tick();
  c = await core.settle(G.folder, c, true);
  assert.equal(core.canEdit(c), false);
  // Léa n'a pas encore relu : son enregistrement est refusé une fois le ticket soldé déposé.
  await open(greg, maison);
  await assert.rejects(core.save(L.folder, "checkouts", { ...L.snapshot.checkouts.get(c.id), total: 5 }), /soldé/);
  L = await open(lea, maison);
  assert.ok(L.snapshot.checkouts.get(c.id).settledAt && !core.canEdit(L.snapshot.checkouts.get(c.id)));
  await L.folder.saveReceived(store.id, { hidden: true });
  L = await open(lea, maison);
  assert.equal(L.snapshot.stores.get(store.id).foreign, true, "enseigne masquée : encore nommée sur le ticket");
  await tick();
  await core.settle(G.folder, c, false);
  await open(greg, maison);
  L = await open(lea, maison);
  assert.ok(core.canEdit(L.snapshot.checkouts.get(c.id)));
  // Fin du partage de l'enseigne : elle reste citée par le ticket, sans son adresse.
  G = await open(greg, maison);
  await tick();
  await core.save(G.folder, "stores", { ...G.snapshot.stores.get(store.id), shares: null });
  await open(greg, maison);
  assert.equal(maison.json(`stores/${store.id}.json`).address, undefined);
  assert.equal(maison.json(`stores/${store.id}.json`).name, "Éclair");
});

test("garder une copie, masquer, quitter", async () => {
  const { greg, lea, maison, list, meta } = await twoPeople("edit");
  let L = await open(lea, maison);
  const kept = await core.keepCopy(L.folder, L.snapshot, "lists", list.id);
  await L.folder.saveReceived(list.id, { hidden: true });
  L = await open(lea, maison);
  assert.ok(L.snapshot.lists.has(kept.id) && !L.snapshot.lists.has(list.id));
  assert.deepEqual(core.sortedProducts(L.snapshot).map((p) => p.name), ["Lait"], "article ajouté à mon catalogue");
  assert.deepEqual(core.listItems(L.snapshot, kept.id).map((i) => core.itemName(L.snapshot, i)), ["Lait"]);
  await L.folder.saveReceived(list.id, { hidden: false });
  L = await open(lea, maison);
  assert.ok(L.snapshot.lists.has(list.id));

  const G = await open(greg, maison);
  await tick();
  await share.leaveShare(G.folder, meta.id);
  assert.equal(JSON.parse(await greg.readText(`lists/${list.id}/_list.json`)).shares, undefined);
  L = await open(lea, maison);
  assert.ok(!L.snapshot.lists.has(list.id), "liste disparue chez Léa");
  assert.equal((await maison.list(`lists/${list.id}`)).length, 1, "articles effacés du partage");
  assert.equal(L.folder.sharing.shares[0].members.length, 1);
  // Sur un autre appareil de Greg, le partage encore ouvert se signale comme quitté.
  assert.equal((await open(greg, maison)).folder.sharing.shares[0].left, true);
});

test("changer un partage de dossier garde ce qui est partagé", async () => {
  const { greg, lea, maison, list, meta } = await twoPeople("edit");
  let G = await open(greg, maison);
  await tick();
  const nouveau = memoryFolder();
  const to = { id: (await share.createShare(nouveau, "Commun")).id, name: "Commun" };
  await share.leaveShare(G.folder, meta.id, to);
  assert.deepEqual(JSON.parse(await greg.readText(`lists/${list.id}/_list.json`)).shares, [{ id: to.id, right: "edit" }]);
  assert.deepEqual(JSON.parse(await greg.readText("me.json")).shares, [to]);
  assert.ok(!(await open(lea, maison)).snapshot.lists.has(list.id), "ancien dossier vidé");
  G = await open(greg, nouveau);
  assert.equal(G.folder.sharing.shares[0].error, null);
  assert.equal(G.folder.sharing.shares[0].sent, 1);
  assert.equal((await nouveau.list(`lists/${list.id}`)).length, 2);

  // Ancien dossier inaccessible : le changement aboutit quand même.
  const broken = { name: "Perdu", list: async () => { throw new Error("accès refusé"); }, readText: async () => { throw new Error("accès refusé"); } };
  G = await open(greg, broken);
  await share.leaveShare(G.folder, to.id, { id: meta.id, name: "Commun" });
  assert.deepEqual(JSON.parse(await greg.readText(`lists/${list.id}/_list.json`)).shares.map((s) => s.id), [meta.id]);
});

test("dossier choisi comme partage", async () => {
  assert.equal((await share.shareStatus(memoryFolder())).kind, "empty");
  assert.equal((await share.shareStatus(memoryFolder({ "a.txt": "" }))).kind, "other");
  assert.equal((await share.shareStatus(fromDisk(path.join(SAMPLES, "mine")))).kind, "personal");
  const s = await share.shareStatus(fromDisk(path.join(SAMPLES, "share")));
  assert.deepEqual([s.kind, s.id, s.name], ["share", MAISON, "Maison"]);
  // Un partage ne s'ouvre pas comme dossier personnel.
  assert.equal((await core.folderStatus(fromDisk(path.join(SAMPLES, "share")))).kind, "share");
});

test("sans partage, tout passe tel quel et un dossier inaccessible n'arrête rien", async () => {
  const mine = fromDisk(path.join(SAMPLES, "mine"));
  const before = mine.text();
  const broken = { name: "Perdu", list: async () => { throw new Error("accès refusé"); }, readText: async () => { throw new Error("accès refusé"); } };
  const { folder, snapshot } = await open(mine, broken);
  assert.deepEqual(mine.text(), before);
  assert.equal(folder.sharing.shares[0].error, "accès refusé");
  assert.ok(snapshot.cards.has(u(101)));
  assert.equal(GREG, folder.sharing.me.id);
});
