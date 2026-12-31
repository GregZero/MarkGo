/*
 * MarkGo — lecture d'un dossier MarkGo (docs/DATA_FORMAT.md), côté web.
 *
 * Script classique (pas de module ES) pour que la page fonctionne ouverte directement
 * depuis le disque (file://), où Chrome refuse de charger des modules.
 * Utilisable aussi dans Node pour les tests : module.exports.
 *
 * Un « dossier » est un objet avec deux méthodes asynchrones :
 *   list(dir)      -> [{ name, isDirectory }]  (liste vide si le dossier n'existe pas ; "" = racine)
 *   readText(path) -> chaîne, ou null si le fichier n'existe pas
 */
(function (root) {
  "use strict";

  const SCHEMA_VERSION = 2;
  const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
  const CONFLICT_RE = /\.sync-conflict-\d{8}-\d{6}-[A-Za-z0-9]+/;
  const CONFLICT_NAME_RE = /\.sync-conflict-(\d{8})-(\d{6})-([A-Za-z0-9]+)/;
  const JSON_PATH_RE = /^(cards|stores|products|categories|checkouts|lists\/[0-9a-f-]{36})\/[^/]+\.json$/;
  const READ_ONLY = "Dossier en lecture seule : il a été créé par une version plus récente de MarkGo.";
  const PHOTO_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.[a-z]+\.jpg$/;
  const HASH_RE = /^[0-9a-f]{64}$/;
  const BARCODE_FORMATS = [
    "QR_CODE", "EAN_13", "EAN_8", "UPC_A", "UPC_E", "CODE_128", "CODE_39",
    "CODE_93", "CODABAR", "ITF", "DATA_MATRIX", "PDF_417", "AZTEC",
  ];

  /** État du dossier avant lecture (§ 2.2). */
  async function folderStatus(folder) {
    const text = await folder.readText("markgo.json");
    if (text === null) {
      const visible = (await folder.list("")).filter((e) => !e.name.startsWith("."));
      return { kind: visible.length === 0 ? "empty" : "notMarkGo" };
    }
    let version;
    try {
      const meta = JSON.parse(text);
      if (meta.kind === "share") return { kind: "share", name: meta.name || "Partage" }; // un partage n'est pas un dossier personnel (§ 13.2)
      version = meta.schemaVersion;
    } catch (e) {
      return { kind: "invalid", message: "markgo.json illisible : " + e.message };
    }
    if (!Number.isInteger(version)) return { kind: "invalid", message: "markgo.json ne contient pas de schemaVersion valide" };
    return { kind: "ready", schemaVersion: version, readOnly: version > SCHEMA_VERSION, needsMigration: version < SCHEMA_VERSION };
  }

  function time(value) {
    const t = Date.parse(value);
    return Number.isNaN(t) ? null : t;
  }

  function isDeleted(obj) {
    return obj.deletedAt != null;
  }

  /** Vérifie les champs obligatoires communs (§ 3.1) ; renvoie un message d'erreur ou null. */
  function checkEntity(obj, requireName) {
    if (obj === null || typeof obj !== "object" || Array.isArray(obj)) return "pas un objet JSON";
    if (typeof obj.id !== "string") return "id manquant";
    if (time(obj.createdAt) === null || time(obj.updatedAt) === null) return "createdAt ou updatedAt invalide";
    if (requireName && typeof obj.name !== "string") return "name manquant";
    return null;
  }

  /** Lit un objet ; un fichier abîmé est noté dans `problems` avec un message clair (§ 6.4), sans bloquer la lecture. */
  async function readObject(folder, path, requireName, problems) {
    let text;
    try {
      text = await folder.readText(path);
    } catch (e) {
      problems.push({ path, message: "Fichier impossible à lire (accès refusé ou fichier en cours d'écriture).", detail: e.message });
      return null;
    }
    if (text === null) return null;
    if (!text.trim()) {
      problems.push({ path, message: "Fichier vide : la synchronisation est peut-être incomplète." });
      return null;
    }
    let obj;
    try {
      obj = JSON.parse(text);
    } catch (e) {
      problems.push({ path, message: "Contenu abîmé ou incomplet : ce n'est pas un objet JSON valide.", detail: e.message });
      return null;
    }
    const error = checkEntity(obj, requireName);
    if (error) {
      problems.push({ path, message: "Champ obligatoire manquant ou invalide (id, name, createdAt, updatedAt…).", detail: error });
      return null;
    }
    return obj;
  }

  function newest(original, copy) {
    if (!original && copy) return "copy";
    if (!original || !copy) return "unknown";
    return time(copy.updatedAt) > time(original.updatedAt) ? "copy" : "original";
  }

  /** Lit un dossier d'objets (`cards/`, `stores/`…) : un fichier `<uuid>.json` par objet. */
  /**
   * Applique `fn` à chaque élément, au plus `limit` à la fois, et renvoie les résultats dans l'ordre (0.6.18) :
   * lire les fichiers en parallèle divise le temps de chargement, surtout sur Chrome Android.
   */
  async function mapLimit(items, limit, fn) {
    const out = new Array(items.length);
    let next = 0;
    const worker = async () => {
      while (next < items.length) {
        const i = next++;
        out[i] = await fn(items[i], i);
      }
    };
    await Promise.all(Array.from({ length: Math.min(limit, items.length) }, worker));
    return out;
  }
  const PARALLEL_READS = 16;

  async function loadDir(folder, dir, requireName, conflicts, problems, skip, photos) {
    const result = new Map();
    const copies = [];
    const toRead = [];
    for (const entry of await folder.list(dir)) {
      const name = entry.name;
      if (entry.isDirectory || name.startsWith(".") || name.endsWith(".tmp") || (skip && skip.has(name))) continue;
      if (CONFLICT_RE.test(name)) {
        // Les conflits sur une photo sont ignorés (§ 7) ; ceux de `_list.json` sont lus par load().
        const originalName = name.replace(CONFLICT_RE, "");
        if (name.endsWith(".json") && !(skip && skip.has(originalName))) copies.push([originalName, name]);
        continue;
      }
      if (photos && PHOTO_RE.test(name)) {
        photos.add(`${dir}/${name}`);
        continue;
      }
      if (!name.endsWith(".json")) continue;
      const id = name.slice(0, -5);
      if (!UUID_RE.test(id)) continue;
      toRead.push([id, name]);
    }
    const objects = await mapLimit(toRead, PARALLEL_READS, ([, name]) => readObject(folder, `${dir}/${name}`, requireName, problems));
    toRead.forEach(([id, name], i) => {
      const obj = objects[i];
      if (!obj) return;
      if (obj.id !== id) {
        problems.push({ path: `${dir}/${name}`, message: "l'id ne correspond pas au nom du fichier" });
        return;
      }
      result.set(id, obj);
    });
    for (const [originalName, copyName] of copies) {
      const id = originalName.replace(/\.json$/, "");
      const original = result.get(id) || null;
      const copy = await readObject(folder, `${dir}/${copyName}`, requireName, problems);
      const n = newest(original, copy);
      // Affichage : la version la plus récente, copie de conflit comprise (§ 6.3).
      if (n === "copy" && copy.id === id) result.set(id, copy);
      conflicts.push({ original: `${dir}/${originalName}`, copy: `${dir}/${copyName}`, newest: n });
    }
    return result;
  }

  /** Lit tout le dossier en mémoire. Les objets supprimés sont inclus ; voir les fonctions active*. */
  async function load(folder) {
    const conflicts = [];
    const problems = [];
    const photos = new Set(); // chemins, par exemple cards/<id>.front.jpg (§ 7)
    // Dossiers lus en même temps (0.6.18) ; l'ordre des problèmes et conflits peut varier, sans effet sur les données.
    const [cards, stores, products, categories, checkouts, listEntries] = await Promise.all([
      loadDir(folder, "cards", true, conflicts, problems, null, photos),
      loadDir(folder, "stores", true, conflicts, problems, null, photos),
      loadDir(folder, "products", true, conflicts, problems, null, photos),
      loadDir(folder, "categories", true, conflicts, problems, null, null),
      loadDir(folder, "checkouts", false, conflicts, problems, null, photos),
      folder.list("lists"),
    ]);

    const lists = new Map();
    const ignoredListFolders = [];
    const loaded = await mapLimit(listEntries.filter((e) => e.isDirectory && UUID_RE.test(e.name)), 4, (entry) => loadList(entry));
    for (const [entry, result] of loaded) {
      if (result === null) ignoredListFolders.push(entry.name);
      else if (result) lists.set(entry.name, result);
    }
    // Partages (§ 13, 0.8.0) : personnes, partages ouverts et copies de conflit qui s'y trouvent.
    if (folder.conflicts) conflicts.push(...(await folder.conflicts()));
    return { cards, stores, products, categories, checkouts, lists, ignoredListFolders, photos, conflicts, problems, sharing: folder.sharing || null };

    async function loadList(entry) {
      const dir = `lists/${entry.name}`;
      let meta = await readObject(folder, `${dir}/_list.json`, true, problems);
      // Conflit sur `_list.json` lui-même : même règle que pour les autres objets (§ 6.3).
      for (const e of await folder.list(dir)) {
        if (!CONFLICT_RE.test(e.name) || e.name.replace(CONFLICT_RE, "") !== "_list.json") continue;
        const copy = await readObject(folder, `${dir}/${e.name}`, true, problems);
        const n = newest(meta, copy);
        if (n === "copy" && copy.id === entry.name) meta = copy;
        conflicts.push({ original: `${dir}/_list.json`, copy: `${dir}/${e.name}`, newest: n });
      }
      if (!meta) return [entry, null];
      if (meta.id !== entry.name) {
        problems.push({ path: `${dir}/_list.json`, message: "l'id ne correspond pas au nom du dossier" });
        return [entry, false];
      }
      const items = await loadDir(folder, dir, false, conflicts, problems, new Set(["_list.json"]));
      return [entry, { list: meta, items }];
    }
  }

  /** Objets non supprimés ; sans les articles et enseignes qui n'existent que dans un partage (`foreign`, § 13.4). */
  const active = (map) => [...map.values()].filter((o) => !isDeleted(o) && !o.foreign);

  function activeLists(snapshot) {
    return [...snapshot.lists.values()].map((l) => l.list).filter((l) => !isDeleted(l) && !l.archived);
  }

  function archivedLists(snapshot) {
    return [...snapshot.lists.values()].map((l) => l.list).filter((l) => !isDeleted(l) && l.archived);
  }

  /** Objet actif par id, ou null (référence vide ou vers un objet supprimé, § 5). */
  function ref(map, id) {
    if (!id) return null;
    const obj = map.get(id);
    return obj && !isDeleted(obj) ? obj : null;
  }

  /** Cartes actives : favorites d'abord, puis par nom. */
  function sortedCards(snapshot) {
    return active(snapshot.cards).sort(
      (a, b) => (b.favorite === true) - (a.favorite === true) || a.name.localeCompare(b.name, "fr", { sensitivity: "base" }),
    );
  }

  /** Nom affiché d'un article : son nom libre, sinon celui du produit (§ 4.5). */
  function itemName(snapshot, item) {
    if (item.name) return item.name;
    const product = ref(snapshot.products, item.productId);
    return product ? product.name : "?";
  }

  /** Articles actifs, par nom. */
  function sortedProducts(snapshot) {
    return active(snapshot.products).sort((a, b) => a.name.localeCompare(b.name, "fr", { sensitivity: "base" }));
  }

  /**
   * Article déjà payé (§ 4.5, 0.6.16) : coché et passé en caisse (`checkoutId`). Si le passage a été supprimé (ou
   * n'est pas encore synchronisé), l'article revient dans le panier. Acheté par quelqu'un d'autre (`boughtBy`, § 13.6) :
   * payé aussi, son passage en caisse restant dans son dossier.
   */
  function isPaid(snapshot, item) {
    if (!item.checked || !item.checkoutId) return false;
    const me = snapshot.sharing && snapshot.sharing.me;
    if (item.boughtBy && !(me && me.id === item.boughtBy)) return true;
    const c = snapshot.checkouts && snapshot.checkouts.get(item.checkoutId);
    return !!c && !c.deletedAt;
  }

  /** Articles actifs d'une liste (§ 4.5) : à acheter, dans le panier, puis déjà payés ; par ordre de création. */
  function listItems(snapshot, listId) {
    const folder = snapshot.lists.get(listId);
    if (!folder) return [];
    return active(folder.items).sort(
      (a, b) =>
        (a.checked === true) - (b.checked === true) ||
        isPaid(snapshot, a) - isPaid(snapshot, b) ||
        time(a.createdAt) - time(b.createdAt),
    );
  }

  /** Quantité d'un article du catalogue dans une liste : somme de ses lignes pas encore payées, 0 si absent. */
  function quantityInList(snapshot, listId, productId) {
    return listItems(snapshot, listId)
      .filter((i) => i.productId === productId && !isPaid(snapshot, i))
      .reduce((sum, i) => sum + (i.quantity == null ? 1 : i.quantity), 0);
  }

  /** Passages en caisse actifs (§ 4.7), du plus récent au plus ancien. */
  function activeCheckouts(snapshot) {
    return active(snapshot.checkouts || new Map()).sort((a, b) => time(b.at) - time(a.at));
  }

  /**
   * Tous les achats (§ 9) : ceux des journaux (versions antérieures à 0.6.15) et les articles des passages en caisse
   * actifs (§ 4.7), triés par date.
   */
  function purchases(snapshot, history) {
    const out = [...history.purchases];
    for (const c of activeCheckouts(snapshot)) {
      if (c.from) continue; // ticket reçu d'un partage : pas un de mes achats (§ 13.8)
      (c.items || []).forEach((item, i) =>
        out.push({ id: `${c.id}:${i}`, at: c.at, productId: item.productId, name: item.name, quantity: item.quantity, storeId: c.storeId, listId: c.listId, checkoutId: c.id, demo: c.demo }),
      );
    }
    return out.sort((a, b) => time(a.at) - time(b.at));
  }

  /**
   * Passer en caisse (§ 4.7) : enregistre les articles du panier (cochés, pas encore payés) dans un nouveau passage en
   * caisse, puis les note payés (`checkoutId`) ; ils restent cochés dans la liste (0.6.16). Renvoie le passage écrit.
   */
  async function checkout(folder, snapshot, listId, { storeId, total, otherItems } = {}) {
    const list = snapshot.lists.get(listId).list;
    const taken = listItems(snapshot, listId).filter((i) => i.checked && !isPaid(snapshot, i));
    const at = now();
    const written = await save(folder, "checkouts", {
      ...create({}),
      at,
      storeId,
      listId,
      listName: list.name,
      total,
      otherItems,
      items: taken.map((i) => clean({ productId: i.productId, name: i.name || itemName(snapshot, i), quantity: i.quantity, unit: i.unit, notes: i.notes })),
    });
    for (const item of taken) await save(folder, `lists/${listId}`, { ...item, checkoutId: written.id });
    return written;
  }

  /** Premier article actif dont le code-barres vaut `value`, ou null. */
  function productByBarcode(snapshot, value) {
    const v = (value || "").trim();
    if (!v) return null;
    return active(snapshot.products).find((p) => p.barcode && p.barcode.value === v) || null;
  }

  // --- Historique d'achat (§ 8) et suggestions (§ 9) ---

  /** Lit tous les journaux history/*.jsonl. */
  async function loadHistory(folder) {
    const events = [];
    let parsedLines = 0;
    let ignoredLines = 0;
    const seen = new Set();
    for (const entry of await folder.list("history")) {
      const name = entry.name;
      // Les copies de conflit d'un journal sont lues aussi ; les événements sont réunis sans doublon (§ 6.3).
      if (entry.isDirectory || !name.endsWith(".jsonl") || name.startsWith(".")) continue;
      const text = await folder.readText(`history/${name}`);
      if (text === null) continue;
      for (const line of text.split("\n")) {
        if (!line.trim()) continue;
        let ev;
        try {
          ev = JSON.parse(line);
        } catch (e) {
          ignoredLines++;
          continue;
        }
        if (!ev || typeof ev !== "object" || typeof ev.id !== "string" || time(ev.at) === null) {
          ignoredLines++;
          continue;
        }
        parsedLines++;
        if (seen.has(ev.id)) continue;
        seen.add(ev.id);
        events.push(ev);
      }
    }
    const cancelled = new Set(events.filter((e) => e.type === "cancel" && e.ref).map((e) => e.ref));
    const purchases = events
      .filter((e) => e.type === "purchase" && !cancelled.has(e.id))
      .sort((a, b) => time(a.at) - time(b.at));
    // Ouvertures des cartes (§ 8.3, depuis 0.6.11) : nombre et dernière, par carte.
    const opens = new Map();
    for (const e of events) {
      if (e.type !== "open" || typeof e.cardId !== "string") continue;
      addOpen(opens, e.cardId, time(e.at));
    }
    return { purchases, cancelled, parsedLines, ignoredLines, opens };
  }

  /** Compte une ouverture de carte dans `opens` (Map cardId → { count, last } en millisecondes). */
  function addOpen(opens, cardId, at) {
    const use = opens.get(cardId);
    opens.set(cardId, { count: (use ? use.count : 0) + 1, last: use && use.last > at ? use.last : at });
  }

  const DAY = 86400000;

  function median(values) {
    const v = [...values].sort((a, b) => a - b);
    const m = Math.floor(v.length / 2);
    return v.length % 2 ? v[m] : (v[m - 1] + v[m]) / 2;
  }

  /**
   * Suggestions (§ 9) : [{ product, ratio, last, interval }] triées par ratio décroissant puis par nom.
   * `listId` retire les produits déjà présents, non cochés, dans cette liste.
   */
  function suggestions(snapshot, history, nowMs, listId) {
    const byProduct = new Map();
    for (const p of purchases(snapshot, history)) {
      if (!p.productId || !ref(snapshot.products, p.productId)) continue;
      const t = time(p.at);
      const days = byProduct.get(p.productId) || new Map();
      const day = Math.floor(t / DAY);
      if (!days.has(day) || t < days.get(day)) days.set(day, t);
      byProduct.set(p.productId, days);
    }
    const inList = new Set(
      listId ? listItems(snapshot, listId).filter((i) => !i.checked && i.productId).map((i) => i.productId) : [],
    );
    const out = [];
    for (const [productId, days] of byProduct) {
      const times = [...days.values()].sort((a, b) => a - b);
      if (times.length < 2 || inList.has(productId)) continue;
      const interval = median(times.slice(1).map((t, i) => (t - times[i]) / DAY));
      if (interval <= 0) continue;
      const last = times[times.length - 1];
      const ratio = (nowMs - last) / DAY / interval;
      if (ratio >= 0.8) out.push({ product: snapshot.products.get(productId), ratio, last, interval });
    }
    return out.sort(
      (a, b) => b.ratio - a.ratio || a.product.name.localeCompare(b.product.name, "fr", { sensitivity: "base" }),
    );
  }

  /** Ajoute un événement au journal de cet appareil (§ 8), en ajout seul. */
  async function appendHistory(folder, deviceId, event) {
    if (!UUID_RE.test(deviceId)) throw new Error("identifiant d'appareil invalide");
    const p = `history/${deviceId}.jsonl`;
    let text = (await folder.readText(p)) || "";
    if (text && !text.endsWith("\n")) text += "\n";
    const ev = clean({ id: newId(), at: now(), ...event });
    await folder.writeText(p, text + JSON.stringify(ev) + "\n");
    return ev;
  }

  /** Rayon par défaut (§ 4.6) : articles créés depuis un passage en caisse (0.6.16) et articles sans rayon (0.7.2, choix de Greg). */
  const AISLE_TO_COMPLETE = "À compléter";

  /** Rayon d'un article du catalogue ; « À compléter » s'il n'en a pas (ou si `product` est null). */
  const aisleOf = (product) => (product && typeof product.category === "string" && product.category.trim()) || AISLE_TO_COMPLETE;

  /**
   * Articles tapés à la main dans un passage en caisse (sans `productId`) : reliés à l'article du catalogue de même nom,
   * ou à un nouvel article rangé dans le rayon « À compléter » (§ 4.7, 0.6.16). Écrit les nouveaux articles et renvoie
   * les articles du passage.
   */
  async function linkFreeItems(folder, snapshot, items) {
    const known = active(snapshot.products);
    const out = [];
    for (const item of items) {
      const name = (item.name || "").trim();
      if (item.productId || !name) {
        out.push(item);
        continue;
      }
      const same = (p) => p.name.trim().toLocaleLowerCase("fr") === name.toLocaleLowerCase("fr");
      let product = known.find(same);
      if (!product) {
        product = await save(folder, "products", create({ name, category: AISLE_TO_COMPLETE }));
        known.push(product);
      }
      out.push({ ...item, productId: product.id, name: product.name });
    }
    return out;
  }

  /**
   * Coche ou décoche un article (§ 4.5). Depuis 0.6.15, cocher met seulement l'article « dans le panier » : l'achat
   * est noté au passage en caisse (§ 4.7). Décocher annule encore un achat écrit par une version précédente.
   */
  async function setChecked(folder, deviceId, snapshot, history, listId, item, checked) {
    if (!!item.checked === checked) return item;
    if (checked) return save(folder, `lists/${listId}`, { ...item, checked: true, checkedAt: now() });
    const written = await save(folder, `lists/${listId}`, { ...item, checked: false, checkedAt: null, checkoutId: null });
    const purchase = [...history.purchases].reverse().find((p) => p.itemId === item.id);
    if (purchase) await appendHistory(folder, deviceId, { type: "cancel", ref: purchase.id });
    return written;
  }

  /** Enregistre la fiche d'une liste (`lists/<id>/_list.json`). */
  async function saveList(folder, list) {
    const written = clean({ ...list, updatedAt: now() });
    await folder.writeText(`lists/${written.id}/_list.json`, encode(written));
    return written;
  }

  /** Nouvelle liste reprenant les articles non supprimés d'une autre, décochés (« refaire la liste »). */
  async function copyList(folder, snapshot, listId, name) {
    const source = snapshot.lists.get(listId).list;
    const list = await saveList(folder, create({ name, color: source.color, textColor: source.textColor, bgColor: source.bgColor, iconText: source.iconText }));
    for (const item of listItems(snapshot, listId)) {
      const { id, createdAt, updatedAt, checked, checkedAt, checkoutId, demo, addedBy, checkedBy, boughtBy, boughtAt, updatedBy, publishedAt, ...fields } = item;
      await save(folder, `lists/${list.id}`, create(fields));
    }
    return list;
  }

  // --- Partages (§ 13, 0.8.0) ---

  /** Droit de modifier : pas une fiche reçue en lecture seule, ni un ticket soldé (§ 13.8). */
  const canEdit = (obj) => !obj.settledAt && (!obj.from || obj.from.right === "edit");

  /** Marque un ticket soldé, ou le rouvre (§ 13.8) ; réservé à la personne qui a payé. */
  const settle = (folder, checkout, on) => save(folder, "checkouts", { ...checkout, settledAt: on ? now() : null });

  /** Personne { id, name, color }, d'après les membres des partages ; « ? » si elle est inconnue. */
  function person(snapshot, id) {
    const p = snapshot.sharing && snapshot.sharing.people[id];
    return { id, name: (p && p.name) || "?", color: (p && p.color) || null };
  }

  /** Personnes avec qui je partage `obj` : les autres membres de ses partages, sans doublon, par nom. */
  function sharedWith(snapshot, obj) {
    if (!snapshot.sharing || !Array.isArray(obj.shares)) return [];
    const { me, shares } = snapshot.sharing;
    const ids = new Set();
    for (const s of shares) if (obj.shares.some((x) => x.id === s.id)) s.members.forEach((id) => !(me && me.id === id) && ids.add(id));
    return [...ids].map((id) => person(snapshot, id)).sort((a, b) => a.name.localeCompare(b.name, "fr"));
  }

  /**
   * « Garder une copie chez moi » (§ 13.7) : carte, enseigne ou liste reçue recopiée dans mon dossier sous un nouvel id, avec ses
   * photos, son enseigne et ses articles. Renvoie la copie.
   */
  async function keepCopy(folder, snapshot, dir, id) {
    const adopt = async (kind, ref) => {
      const obj = ref && snapshot[kind].get(ref);
      if (!obj || !obj.foreign) return;
      const { foreign, ...own } = obj;
      await folder.writeText(`${kind}/${ref}.json`, encode(own));
      obj.foreign = false;
    };
    if (dir === "lists") {
      for (const item of listItems(snapshot, id)) await adopt("products", item.productId);
      return copyList(folder, snapshot, id, snapshot.lists.get(id).list.name);
    }
    const { from, favorite, sharedBy, right, publishedAt, updatedBy, ...fields } = snapshot[dir].get(id);
    await adopt("stores", fields.storeId);
    const copy = await save(folder, dir, { ...fields, ...create({}) });
    for (const slot of ["front", "back", "icon"]) {
      const bytes = photo(snapshot, dir, id, slot) && (await folder.readBytes(photoPath(dir, id, slot)));
      if (bytes) await savePhoto(folder, photoPath(dir, copy.id, slot), bytes);
    }
    return copy;
  }

  // --- Écriture (DATA_FORMAT.md § 3, § 5, § 7) ---
  // Un objet lu est gardé tel quel (JSON d'origine) : modifier une copie avec {...obj, champ: valeur}
  // conserve automatiquement les champs inconnus. Mettre un champ à null pour l'effacer.

  /** Champs booléens dont la valeur par défaut est false : omis quand ils sont faux. */
  const FALSE_DEFAULTS = new Set(["favorite", "demo", "archived", "checked"]);

  /** Retire les champs vides (null, undefined, chaîne vide, objet vide, booléen faux par défaut), récursivement. */
  function clean(obj) {
    const out = {};
    for (const [k, v] of Object.entries(obj)) {
      if (v == null || v === "" || (v === false && FALSE_DEFAULTS.has(k))) continue;
      if (typeof v === "object" && !Array.isArray(v)) {
        const inner = clean(v);
        if (Object.keys(inner).length) out[k] = inner;
        continue;
      }
      out[k] = v;
    }
    return out;
  }

  function now() {
    return new Date().toISOString(); // 2026-12-03T14:02:01.123Z
  }

  function newId() {
    return crypto.randomUUID();
  }

  /** Nouvel objet avec id et horodatages (§ 3.1). */
  function create(fields) {
    const t = now();
    return { id: newId(), ...fields, createdAt: t, updatedAt: t };
  }

  function encode(obj) {
    return JSON.stringify(clean(obj), null, 2) + "\n";
  }

  /** Enregistre un objet dans `dir/<id>.json` en mettant à jour updatedAt. Renvoie l'objet écrit. */
  async function save(folder, dir, obj) {
    const written = clean({ ...obj, updatedAt: now() });
    await folder.writeText(`${dir}/${written.id}.json`, encode(written));
    return written;
  }

  /** Suppression logique (§ 5). */
  async function remove(folder, dir, obj) {
    const t = now();
    return save(folder, dir, { ...obj, deletedAt: t });
  }

  async function sha256(bytes) {
    const digest = await crypto.subtle.digest("SHA-256", bytes);
    return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
  }

  /** Chemin de la photo d'un objet (§ 7) : <dir>/<id>.<slot>.jpg, slot = front, back, icon ou photo. */
  function photoPath(dir, id, slot) {
    return `${dir}/${id}.${slot}.jpg`;
  }

  /** Chemin de la photo si elle existe, sinon null. */
  function photo(snapshot, dir, id, slot) {
    const p = photoPath(dir, id, slot);
    return snapshot.photos.has(p) ? p : null;
  }

  function checkPhotoPath(p) {
    if (!PHOTO_RE.test(p.split("/").pop())) throw new Error(`nom de photo invalide : ${p}`);
  }

  /** Enregistre (ou remplace) une photo déjà préparée (§ 7). */
  async function savePhoto(folder, p, bytes) {
    checkPhotoPath(p);
    await folder.writeBytes(p, bytes);
  }

  /** Retire une photo (efface son fichier). */
  async function deletePhoto(folder, p) {
    checkPhotoPath(p);
    await folder.delete(p);
  }

  /** Restaure un objet de la corbeille (§ 5.1). */
  async function restore(folder, dir, obj) {
    return save(folder, dir, { ...obj, deletedAt: null });
  }

  /**
   * Vide la corbeille (§ 5.1) : efface cartes, magasins, articles et listes supprimés, avec leurs photos,
   * ainsi que les articles retirés des listes. Renvoie le nombre d'objets effacés (hors articles de liste).
   */
  async function emptyTrash(folder, snapshot) {
    const gone = [];
    for (const dir of ["cards", "stores", "products", "categories", "checkouts"]) {
      for (const o of (snapshot[dir] || new Map()).values()) if (isDeleted(o)) gone.push([dir, o.id]);
    }
    for (const [dir, id] of gone) {
      await folder.delete(`${dir}/${id}.json`);
      for (const p of snapshot.photos) if (p.startsWith(`${dir}/${id}.`)) await folder.delete(p);
      for (const c of snapshot.conflicts) if (c.original === `${dir}/${id}.json`) await folder.delete(c.copy);
    }
    // Les catégories supprimées sont effacées aussi, sans compter : elles n'apparaissent pas dans la corbeille.
    let count = gone.filter(([dir]) => dir !== "categories" && dir !== "checkouts").length;
    for (const [listId, { list, items }] of snapshot.lists) {
      const dir = `lists/${listId}`;
      if (isDeleted(list)) {
        for (const entry of await folder.list(dir)) if (!entry.isDirectory) await folder.delete(`${dir}/${entry.name}`);
        await folder.delete(dir);
        count++;
      } else {
        for (const item of items.values()) {
          if (!isDeleted(item)) continue;
          await folder.delete(`${dir}/${item.id}.json`);
          for (const c of snapshot.conflicts) if (c.original === `${dir}/${item.id}.json`) await folder.delete(c.copy);
        }
      }
    }
    return count;
  }

  /** Champs photo du schéma 1, par dossier, et nom de la photo correspondante (§ 11.1). */
  const V1_PHOTO_FIELDS = {
    cards: { photoFront: "front", photoBack: "back", iconPhoto: "icon" },
    stores: { iconPhoto: "icon" },
    products: { photo: "photo" },
  };

  /** Migre un dossier vers SCHEMA_VERSION (§ 11). Renvoie le nombre de photos déplacées. */
  async function migrate(folder) {
    const status = await folderStatus(folder);
    if (status.kind !== "ready" || !status.needsMigration) return 0;
    let moved = 0;
    if (status.schemaVersion < 2) {
      const snapshot = await load(folder);
      const copied = new Set();
      for (const [dir, fields] of Object.entries(V1_PHOTO_FIELDS)) {
        for (const id of snapshot[dir].keys()) {
          // Relit le fichier d'origine (et non une copie de conflit plus récente affichée à sa place).
          const p = `${dir}/${id}.json`;
          let obj;
          try {
            obj = JSON.parse(await folder.readText(p));
          } catch (e) {
            continue;
          }
          if (!obj || !Object.keys(fields).some((f) => f in obj)) continue;
          const stripped = { ...obj };
          for (const [field, slot] of Object.entries(fields)) {
            const hash = obj[field];
            delete stripped[field];
            if (typeof hash !== "string" || !HASH_RE.test(hash)) continue;
            const bytes = await folder.readBytes(`photos/${hash}.jpg`);
            if (!bytes) continue;
            await folder.writeBytes(photoPath(dir, id, slot), bytes);
            copied.add(hash);
          }
          // Réécrit le JSON sans toucher à updatedAt : la migration ne change pas l'objet.
          await folder.writeText(p, encode(stripped));
        }
      }
      for (const hash of copied) await folder.delete(`photos/${hash}.jpg`);
      moved = copied.size;
    }
    await folder.writeText("markgo.json", JSON.stringify({ schemaVersion: SCHEMA_VERSION }, null, 2) + "\n");
    return moved;
  }

  const ICON_TEXT_MAX = 6;

  function graphemes(text) {
    if (typeof Intl !== "undefined" && Intl.Segmenter) {
      return [...new Intl.Segmenter("fr", { granularity: "grapheme" }).segment(text)].map((s) => s.segment);
    }
    return Array.from(text);
  }

  /** Texte de l'icône (même règle qu'Android, IconLabel.kt) : iconText coupé à 6 caractères, sinon l'initiale du nom. */
  function iconLabel(name, iconText) {
    const custom = (iconText || "").trim();
    if (custom) return graphemes(custom).slice(0, ICON_TEXT_MAX).join("");
    const first = graphemes((name || "").trim())[0];
    return first ? first.toLocaleUpperCase("fr") : "?";
  }

  // --- Conflits et fichiers abîmés (§ 6.3, § 6.4) ---

  /** Appareil et date (heure locale de cet appareil) d'une copie de conflit, d'après son nom. */
  function conflictOrigin(conflict) {
    const m = CONFLICT_NAME_RE.exec(conflict.copy);
    if (!m) return { device: null, date: null };
    const [, d, t, device] = m;
    return { device, date: `${d.slice(0, 4)}-${d.slice(4, 6)}-${d.slice(6, 8)} ${t.slice(0, 2)}:${t.slice(2, 4)}` };
  }

  async function readRaw(folder, path) {
    try {
      const text = await folder.readText(path);
      if (!text || !text.trim()) return null;
      const obj = JSON.parse(text);
      return obj && typeof obj === "object" && !Array.isArray(obj) ? obj : null;
    } catch (e) {
      return null;
    }
  }

  const display = (v) => (v !== null && typeof v === "object" ? JSON.stringify(v) : String(v));

  /** Les deux versions d'un conflit (null si illisible) et leurs différences hors horodatages. */
  async function conflictDetail(folder, conflict) {
    const original = await readRaw(folder, conflict.original);
    const copy = await readRaw(folder, conflict.copy);
    const keys = [...new Set([...Object.keys(original || {}), ...Object.keys(copy || {})])].filter(
      (k) => k !== "createdAt" && k !== "updatedAt",
    );
    const differences = [];
    for (const k of keys) {
      const a = original && k in original ? display(original[k]) : null;
      const b = copy && k in copy ? display(copy[k]) : null;
      if (a !== b) differences.push({ field: k, original: a, copy: b });
    }
    return { conflict, original, copy, differences };
  }

  /**
   * Résout un conflit (§ 6.3) : la version choisie est réécrite sous le nom d'origine avec un nouveau updatedAt,
   * puis la copie de conflit est effacée. Action de l'utilisateur uniquement.
   */
  async function resolveConflict(folder, conflict, keepCopy) {
    if (!CONFLICT_RE.test(conflict.copy) || !JSON_PATH_RE.test(conflict.original)) throw new Error("conflit invalide");
    const chosen = await readRaw(folder, keepCopy ? conflict.copy : conflict.original);
    if (!chosen) throw new Error("La version choisie est illisible : gardez l'autre.");
    await folder.writeText(conflict.original, JSON.stringify({ ...chosen, updatedAt: now() }, null, 2) + "\n");
    await folder.delete(conflict.copy);
  }

  /** Efface une copie de conflit sans toucher à l'original (données de démo). */
  async function deleteConflictCopy(folder, conflict) {
    if (!CONFLICT_RE.test(conflict.copy)) throw new Error("pas une copie de conflit");
    await folder.delete(conflict.copy);
  }

  /** Efface un fichier illisible signalé dans snapshot.problems, sur demande de l'utilisateur. */
  async function deleteProblemFile(folder, problem) {
    if (!JSON_PATH_RE.test(problem.path)) throw new Error(`fichier inattendu : ${problem.path}`);
    await folder.delete(problem.path);
  }

  // --- Export zip (§ 12) ---

  const CRC_TABLE = (() => {
    const t = new Uint32Array(256);
    for (let n = 0; n < 256; n++) {
      let c = n;
      for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
      t[n] = c >>> 0;
    }
    return t;
  })();

  function crc32(bytes) {
    let c = 0xffffffff;
    for (let i = 0; i < bytes.length; i++) c = CRC_TABLE[(c ^ bytes[i]) & 0xff] ^ (c >>> 8);
    return (c ^ 0xffffffff) >>> 0;
  }

  /**
   * Zip sans compression (les photos JPEG ne se compressent presque pas) : [{ name, bytes }] -> Uint8Array.
   * Noms en UTF-8 (bit 11). Limité à 4 Go et 65 535 fichiers, largement suffisant ici.
   */
  function zip(files, date = new Date()) {
    const enc = new TextEncoder();
    const dosTime = (date.getHours() << 11) | (date.getMinutes() << 5) | (date.getSeconds() >> 1);
    const dosDate = ((date.getFullYear() - 1980) << 9) | ((date.getMonth() + 1) << 5) | date.getDate();
    const chunks = [];
    const central = [];
    let offset = 0;
    for (const f of files) {
      const name = enc.encode(f.name);
      const crc = crc32(f.bytes);
      const header = (sig, extra) => {
        const b = new DataView(new ArrayBuffer(extra ? 46 : 30));
        let i = 0;
        const u32 = (v) => (b.setUint32(i, v, true), (i += 4));
        const u16 = (v) => (b.setUint16(i, v, true), (i += 2));
        u32(sig);
        if (extra) u16(20); // version créée par
        u16(20); u16(0x0800); u16(0); u16(dosTime); u16(dosDate);
        u32(crc); u32(f.bytes.length); u32(f.bytes.length); u16(name.length); u16(0);
        if (extra) { u16(0); u16(0); u16(0); u32(0); u32(offset); }
        return new Uint8Array(b.buffer);
      };
      const local = header(0x04034b50, false);
      chunks.push(local, name, f.bytes);
      central.push(header(0x02014b50, true), name);
      offset += local.length + name.length + f.bytes.length;
    }
    const centralSize = central.reduce((n, c) => n + c.length, 0);
    const end = new DataView(new ArrayBuffer(22));
    end.setUint32(0, 0x06054b50, true);
    end.setUint16(8, files.length, true);
    end.setUint16(10, files.length, true);
    end.setUint32(12, centralSize, true);
    end.setUint32(16, offset, true);
    const parts = [...chunks, ...central, new Uint8Array(end.buffer)];
    const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
    let pos = 0;
    for (const p of parts) (out.set(p, pos), (pos += p.length));
    return out;
  }

  const EXPORT_ROOT = "MarkGo/";

  /** Tout le dossier en zip (§ 12), sans les fichiers *.tmp : { bytes, count }. */
  async function exportZip(folder) {
    const files = [];
    async function walk(dir) {
      const entries = (await folder.list(dir)).sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0));
      for (const e of entries) {
        const p = dir ? `${dir}/${e.name}` : e.name;
        if (e.isDirectory) await walk(p);
        else if (!e.name.endsWith(".tmp")) {
          const bytes = await folder.readBytes(p);
          if (bytes) files.push({ name: EXPORT_ROOT + p, bytes: new Uint8Array(bytes) });
        }
      }
    }
    await walk("");
    return { bytes: zip(files), count: files.length };
  }

  function exportFileName(date = new Date()) {
    const pad = (n) => String(n).padStart(2, "0");
    return `MarkGo-${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}.zip`;
  }

  // --- Import d'un zip MarkGo (§ 12.1, depuis 0.6.12) ---

  /** Lit un zip (stocké ou compressé « deflate ») : Map chemin → octets. */
  async function unzip(bytes) {
    const data = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
    const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
    let end = -1;
    for (let i = data.length - 22; i >= Math.max(0, data.length - 65557); i--) {
      if (view.getUint32(i, true) === 0x06054b50) {
        end = i;
        break;
      }
    }
    if (end < 0) throw new Error("Ce fichier n'est pas un zip lisible.");
    const count = view.getUint16(end + 10, true);
    let pos = view.getUint32(end + 16, true);
    const files = new Map();
    for (let n = 0; n < count; n++) {
      if (view.getUint32(pos, true) !== 0x02014b50) throw new Error("Zip abîmé (répertoire central).");
      const method = view.getUint16(pos + 10, true);
      const size = view.getUint32(pos + 20, true);
      const nameLen = view.getUint16(pos + 28, true);
      const extraLen = view.getUint16(pos + 30, true);
      const commentLen = view.getUint16(pos + 32, true);
      const offset = view.getUint32(pos + 42, true);
      const name = new TextDecoder().decode(data.subarray(pos + 46, pos + 46 + nameLen));
      pos += 46 + nameLen + extraLen + commentLen;
      if (name.endsWith("/")) continue;
      const start = offset + 30 + view.getUint16(offset + 26, true) + view.getUint16(offset + 28, true);
      const raw = data.subarray(start, start + size);
      if (method === 0) files.set(name, raw.slice());
      else if (method === 8) {
        const stream = new Blob([raw]).stream().pipeThrough(new DecompressionStream("deflate-raw"));
        files.set(name, new Uint8Array(await new Response(stream).arrayBuffer()));
      } else throw new Error(`Zip non pris en charge (compression ${method}).`);
    }
    return files;
  }

  /**
   * Importe un zip MarkGo dans le dossier (inverse de l'export). `mode` :
   * - "merge" (fusionner) : ajoute ce qui manque ; une fiche présente des deux côtés garde la version au `updatedAt` le
   *   plus récent ; une photo suit sa fiche ;
   * - "replace" (remplacer) : chaque fiche du zip remplace celle du dossier (avec un `updatedAt` neuf, pour l'emporter
   *   sur les autres appareils) ; les fiches du dossier absentes du zip passent à la corbeille (`deletedAt`).
   * Dans les deux cas, les journaux d'historique sont réunis (événements par `id`), `markgo.json` du dossier est gardé,
   * les fichiers temporaires et les copies de conflit sont ignorés. Renvoie { written, deleted }.
   */
  async function importZip(folder, zipBytes, mode) {
    const files = await unzip(zipBytes);
    const markers = [...files.keys()].filter((n) => n === "markgo.json" || n.endsWith("/markgo.json")).sort((a, b) => a.length - b.length);
    if (!markers.length) throw new Error("Ce zip n'est pas un export MarkGo (markgo.json absent).");
    const prefix = markers[0].slice(0, -"markgo.json".length);
    let meta;
    try {
      meta = JSON.parse(new TextDecoder().decode(files.get(markers[0])));
    } catch (e) {
      throw new Error("markgo.json du zip illisible.");
    }
    if (!Number.isInteger(meta.schemaVersion) || meta.schemaVersion > SCHEMA_VERSION) {
      throw new Error("Ce zip vient d'une version plus récente de MarkGo : mettez l'application à jour avant de l'importer.");
    }
    const decode = (b) => new TextDecoder().decode(b);
    const stamp = now();
    const inZip = new Set();
    const taken = new Set(); // fiches écrites depuis le zip (« cards/<id> »), dont les photos suivent
    const photos = [];
    let written = 0;
    for (const [name, bytes] of files) {
      if (!name.startsWith(prefix)) continue;
      const rel = name.slice(prefix.length);
      if (!rel || rel === "markgo.json" || rel.endsWith(".tmp") || CONFLICT_RE.test(rel) || rel.split("/").some((s) => s === ".." || s === "")) continue;
      if (JSON_PATH_RE.test(rel)) {
        let obj;
        try {
          obj = JSON.parse(decode(bytes));
        } catch (e) {
          continue;
        }
        inZip.add(rel);
        const localText = await folder.readText(rel);
        let local = null;
        try {
          local = localText ? JSON.parse(localText) : null;
        } catch (e) {
          local = null;
        }
        if (mode === "replace") {
          await folder.writeText(rel, encode({ ...obj, updatedAt: stamp }));
        } else if (!local || time(obj.updatedAt) > time(local.updatedAt)) {
          await folder.writeText(rel, encode(obj));
        } else continue;
        taken.add(rel.slice(0, -".json".length));
        written++;
      } else if (/^history\/[^/]+\.jsonl$/.test(rel)) {
        const local = (await folder.readText(rel)) || "";
        const ids = new Set();
        for (const line of local.split("\n")) {
          try {
            if (line.trim()) ids.add(JSON.parse(line).id);
          } catch (e) {
            // ligne abîmée : gardée telle quelle
          }
        }
        const added = decode(bytes).split("\n").filter((line) => {
          try {
            const ev = line.trim() && JSON.parse(line);
            return ev && ev.id && !ids.has(ev.id);
          } catch (e) {
            return false;
          }
        });
        if (added.length) {
          await folder.writeText(rel, (local && !local.endsWith("\n") ? local + "\n" : local) + added.join("\n") + "\n");
          written++;
        }
      } else if (rel.endsWith(".jpg")) photos.push([rel, bytes]);
      else if (!(await folder.readBytes(rel))) {
        await folder.writeBytes(rel, bytes);
        written++;
      }
    }
    // Photos : <dossier>/<id>.<emplacement>.jpg suit la fiche <dossier>/<id>.json.
    for (const [rel, bytes] of photos) {
      const slash = rel.lastIndexOf("/");
      const owner = rel.slice(0, slash + 1) + rel.slice(slash + 1).split(".")[0];
      if (taken.has(owner) || !(await folder.readBytes(rel))) {
        await folder.writeBytes(rel, bytes);
        written++;
      }
    }
    let deleted = 0;
    if (mode === "replace") {
      const snapshot = await load(folder);
      const drop = async (dir, obj) => {
        if (isDeleted(obj) || inZip.has(`${dir}/${obj.id}.json`)) return;
        await remove(folder, dir, obj);
        deleted++;
      };
      for (const [dir, map] of [["cards", snapshot.cards], ["stores", snapshot.stores], ["products", snapshot.products], ["categories", snapshot.categories || new Map()], ["checkouts", snapshot.checkouts || new Map()]]) {
        for (const obj of map.values()) await drop(dir, obj);
      }
      for (const [listId, entry] of snapshot.lists) {
        const dir = `lists/${listId}`;
        if (!isDeleted(entry.list) && !inZip.has(`${dir}/_list.json`)) {
          await saveList(folder, { ...entry.list, deletedAt: now() });
          deleted++;
        }
        for (const item of entry.items.values()) await drop(dir, item);
      }
    }
    return { written, deleted };
  }

  // --- Types de magasin et rayons (§ 4.6, depuis 0.6.11) ---

  const STORE_TYPE = "storeType";
  const AISLE = "aisle";
  const byName = (a, b) => a.localeCompare(b, "fr", { sensitivity: "base" });

  /** Type de magasin d'une carte : celui de son magasin, sinon le sien. */
  function cardType(snapshot, card) {
    const store = ref(snapshot.stores, card.storeId);
    return (store && store.type) || card.type || null;
  }

  /** Noms utilisés par les objets actifs : Map nom → nombre d'objets. */
  function categoriesUsed(snapshot, kind) {
    const names = kind === STORE_TYPE
      ? [
        ...active(snapshot.stores).map((s) => s.type),
        ...active(snapshot.cards).filter((c) => !ref(snapshot.stores, c.storeId)).map((c) => c.type),
      ]
      : active(snapshot.products).map(aisleOf);
    const out = new Map();
    for (const n of names) {
      const t = typeof n === "string" ? n.trim() : "";
      if (t) out.set(t, (out.get(t) || 0) + 1);
    }
    return out;
  }

  /** Fiche active d'une catégorie par nom (la plus récente si deux appareils ont créé le même nom). */
  function categoryFile(snapshot, kind, name) {
    let best = null;
    for (const c of (snapshot.categories || new Map()).values()) {
      if (isDeleted(c) || c.kind !== kind || c.name !== name) continue;
      if (!best || time(c.updatedAt) > time(best.updatedAt)) best = c;
    }
    return best;
  }

  /**
   * Achats par catégorie (§ 4.6), Map nom → nombre : pour un rayon, les articles achetés ; pour un type de magasin, les
   * passages en caisse (dans les anciens journaux, un magasin compte une fois par jour).
   */
  function categoriesPurchased(snapshot, history, kind) {
    const out = new Map();
    const add = (name) => {
      const t = typeof name === "string" ? name.trim() : "";
      if (t) out.set(t, (out.get(t) || 0) + 1);
    };
    if (kind === AISLE) {
      for (const p of purchases(snapshot, history)) {
        const product = ref(snapshot.products, p.productId);
        if (product) add(aisleOf(product));
      }
      return out;
    }
    const addStore = (id) => add((ref(snapshot.stores, id) || {}).type);
    const days = new Set();
    for (const p of history.purchases) {
      const key = `${p.storeId} ${Math.floor(time(p.at) / 86400000)}`;
      if (!p.storeId || days.has(key)) continue;
      days.add(key);
      addStore(p.storeId);
    }
    for (const c of activeCheckouts(snapshot)) if (!c.from) addStore(c.storeId);
    return out;
  }

  /**
   * Pose l'ordre d'affichage des catégories (0.7.3, demande de Greg), choisi sur l'appareil pour chaque famille :
   * `sorts` { storeType, aisle } vaut "manual" (positions des fiches), "name", "modified" ou "used" (d'après les achats).
   */
  function orderCategories(snapshot, history, sorts) {
    const bought = {};
    for (const kind of [STORE_TYPE, AISLE]) if (sorts[kind] === "used") bought[kind] = categoriesPurchased(snapshot, history, kind);
    snapshot.categoryOrder = { sorts, bought };
    return snapshot;
  }

  /**
   * Catégories d'une famille [{ kind, name, file, storeTypes }], dans l'ordre `sort` (par défaut celui choisi pour
   * l'affichage). Manuel : par position, puis par nom, sans position à la fin. Alphabétique : sans tenir compte des accents,
   * « À compléter » avec les A (0.7.4, demande de Greg). Autres tris : « À compléter » à la fin.
   */
  function categoryList(snapshot, kind, sort = (snapshot.categoryOrder && snapshot.categoryOrder.sorts[kind]) || "manual") {
    const names = new Set(categoriesUsed(snapshot, kind).keys());
    for (const c of (snapshot.categories || new Map()).values()) {
      if (!isDeleted(c) && c.kind === kind && typeof c.name === "string" && c.name.trim()) names.add(c.name);
    }
    const entries = [...names].map((name) => {
      const file = categoryFile(snapshot, kind, name);
      return { kind, name, file, storeTypes: (file && Array.isArray(file.storeTypes) && file.storeTypes) || [] };
    });
    if (sort !== "manual") {
      const bought = (snapshot.categoryOrder && snapshot.categoryOrder.bought[kind]) || new Map();
      // Sans fiche : pas de date de modification, donc après les autres.
      const weight = (e) => (sort === "modified" ? (e.file ? time(e.file.updatedAt) : 0) : sort === "used" ? bought.get(e.name) || 0 : 0);
      const last = (e) => sort !== "name" && kind === AISLE && e.name === AISLE_TO_COMPLETE;
      return entries.sort((a, b) => last(a) - last(b) || weight(b) - weight(a) || byName(a.name, b.name));
    }
    const order = (e) => (e.file && typeof e.file.order === "number" ? e.file.order : null);
    return entries.sort((a, b) => {
      const oa = order(a);
      const ob = order(b);
      if (oa !== null && ob !== null && oa !== ob) return oa - ob;
      if (oa !== null && ob === null) return -1;
      if (oa === null && ob !== null) return 1;
      // « À compléter » non rangé : après les autres rayons, comme les articles sans rayon avant 0.7.2.
      return (kind === AISLE && (a.name === AISLE_TO_COMPLETE) - (b.name === AISLE_TO_COMPLETE)) || byName(a.name, b.name);
    });
  }

  function categoryNames(snapshot, kind) {
    return categoryList(snapshot, kind).map((e) => e.name);
  }

  /** Rayons dans l'ordre : { linked, others }, ceux liés au type de magasin d'abord. */
  function aisles(snapshot, storeType) {
    const all = categoryList(snapshot, AISLE);
    if (!storeType) return { linked: [], others: all.map((e) => e.name) };
    return {
      linked: all.filter((e) => e.storeTypes.includes(storeType)).map((e) => e.name),
      others: all.filter((e) => !e.storeTypes.includes(storeType)).map((e) => e.name),
    };
  }

  /** Fonction de rang d'un rayon (liés d'abord), nom inconnu à la fin. */
  function aisleRank(snapshot, storeType) {
    const { linked, others } = aisles(snapshot, storeType);
    const rank = new Map([...linked, ...others].map((n, i) => [n, i]));
    return (name) => (name && rank.has(name) ? rank.get(name) : Number.MAX_SAFE_INTEGER);
  }

  async function saveCategory(folder, category) {
    return save(folder, "categories", category);
  }

  /** Remplace le nom `oldName` par `newName` (null : retire) dans tous les objets qui le citent. */
  async function replaceCategory(folder, snapshot, kind, oldName, newName) {
    if (kind === STORE_TYPE) {
      for (const s of active(snapshot.stores)) if (s.type === oldName && !s.from) await save(folder, "stores", { ...s, type: newName });
      for (const c of active(snapshot.cards)) if (c.type === oldName) await save(folder, "cards", { ...c, type: newName });
      for (const c of active(snapshot.categories || new Map())) {
        if (c.kind !== AISLE || !Array.isArray(c.storeTypes) || !c.storeTypes.includes(oldName)) continue;
        const links = [...new Set(c.storeTypes.map((t) => (t === oldName ? newName : t)).filter(Boolean))];
        await saveCategory(folder, { ...c, storeTypes: links.length ? links : null });
      }
    } else {
      for (const p of active(snapshot.products)) if (aisleOf(p) === oldName) await save(folder, "products", { ...p, category: newName });
    }
  }

  /** Fusionne `from` dans `into`. */
  async function mergeCategory(folder, snapshot, kind, from, into) {
    if (from === into) return;
    await replaceCategory(folder, snapshot, kind, from, into);
    const source = categoryFile(snapshot, kind, from);
    if (kind === AISLE && source && Array.isArray(source.storeTypes) && source.storeTypes.length) {
      const dest = categoryFile(snapshot, kind, into);
      const links = [...new Set([...((dest && dest.storeTypes) || []), ...source.storeTypes])];
      await saveCategory(folder, dest ? { ...dest, storeTypes: links } : create({ kind, name: into, storeTypes: links }));
    }
    if (source) await remove(folder, "categories", source);
  }

  /** Renomme ; un nom déjà pris revient à fusionner. */
  async function renameCategory(folder, snapshot, kind, oldName, newName) {
    const target = (newName || "").trim();
    if (!target || target === oldName) return;
    if (categoryNames(snapshot, kind).includes(target)) return mergeCategory(folder, snapshot, kind, oldName, target);
    await replaceCategory(folder, snapshot, kind, oldName, target);
    const file = categoryFile(snapshot, kind, oldName);
    if (file) await saveCategory(folder, { ...file, name: target });
  }

  /** Supprime une catégorie : les objets qui la portaient n'en ont plus (un article passe donc dans « À compléter »). */
  async function deleteCategory(folder, snapshot, kind, name) {
    await replaceCategory(folder, snapshot, kind, name, null);
    for (const c of active(snapshot.categories || new Map())) {
      if (c.kind === kind && c.name === name) await remove(folder, "categories", c);
    }
  }

  /** Écrit la position de chaque catégorie de `entries` (créant les fiches manquantes) quand elle change. */
  async function writeCategoryOrder(folder, entries) {
    for (let i = 0; i < entries.length; i++) {
      const e = entries[i];
      if (!e.file) await saveCategory(folder, create({ kind: e.kind, name: e.name, order: i }));
      else if (e.file.order !== i) await saveCategory(folder, { ...e.file, order: i });
    }
  }

  /** Déplace une catégorie de `delta` places dans l'ordre manuel. */
  async function moveCategory(folder, snapshot, kind, name, delta) {
    const entries = categoryList(snapshot, kind, "manual");
    const i = entries.findIndex((e) => e.name === name);
    const j = i + delta;
    if (i < 0 || j < 0 || j >= entries.length) return;
    entries.splice(j, 0, entries.splice(i, 1)[0]);
    await writeCategoryOrder(folder, entries);
  }

  /** Crée une catégorie à la fin si elle n'existe pas. */
  async function createCategory(folder, snapshot, kind, name, storeTypes) {
    const n = (name || "").trim();
    if (!n || categoryFile(snapshot, kind, n)) return;
    const orders = categoryList(snapshot, kind).map((e) => e.file && e.file.order).filter((o) => typeof o === "number");
    await saveCategory(folder, create({ kind, name: n, order: orders.length ? Math.max(...orders) + 1 : 0, storeTypes: storeTypes && storeTypes.length ? storeTypes : null }));
  }

  /** Types de magasin où l'on trouve un rayon. */
  async function setAisleStoreTypes(folder, snapshot, aisle, types) {
    const file = categoryFile(snapshot, AISLE, aisle);
    const links = [...new Set(types)];
    if (file) return saveCategory(folder, { ...file, storeTypes: links.length ? links : null });
    const orders = categoryList(snapshot, AISLE).map((e) => e.file && e.file.order).filter((o) => typeof o === "number");
    return saveCategory(folder, create({ kind: AISLE, name: aisle, order: orders.length ? Math.max(...orders) + 1 : null, storeTypes: links.length ? links : null }));
  }

  // --- Petits calculs d'affichage (mêmes règles que Display.kt et PhotoColors, 0.6.11) ---

  /** « à l'instant », « il y a 5 min », « il y a 3 h », « hier », « il y a 4 jours »… ; `at` et `nowMs` en millisecondes. */
  function ago(at, nowMs = Date.now()) {
    const minutes = Math.max(0, Math.floor((nowMs - at) / 60000));
    const days = Math.floor(minutes / 1440);
    if (minutes < 1) return "à l'instant";
    if (minutes < 60) return `il y a ${minutes} min`;
    if (minutes < 1440) return `il y a ${Math.floor(minutes / 60)} h`;
    if (days < 2) return "hier";
    if (days < 14) return `il y a ${days} jours`;
    if (days < 60) return `il y a ${Math.floor(days / 7)} semaines`;
    if (days < 730) return `il y a ${Math.floor(days / 30)} mois`;
    return `il y a ${Math.floor(days / 365)} ans`;
  }

  /** Numéro raccourci d'une carte : les 6 derniers caractères, précédés de « … » s'il est plus long. */
  function shortNumber(value) {
    const v = typeof value === "string" ? value.trim() : "";
    if (!v) return null;
    return v.length <= 8 ? v : "…" + v.slice(-6);
  }

  const hexRgb = (hex) => parseInt(hex.slice(1), 16);
  /** Distance « redmean ». */
  function colorDistance(a, b) {
    const r1 = (a >> 16) & 255, g1 = (a >> 8) & 255, b1 = a & 255;
    const r2 = (b >> 16) & 255, g2 = (b >> 8) & 255, b2 = b & 255;
    const rm = (r1 + r2) >> 1;
    const dr = r1 - r2, dg = g1 - g2, db = b1 - b2;
    return (((512 + rm) * dr * dr) >> 8) + 4 * dg * dg + (((767 - rm) * db * db) >> 8);
  }

  /** Blanc ou noir, selon ce qui se lit le mieux sur `hex`. */
  function contrastColor(hex) {
    const c = hexRgb(hex);
    const lum = 0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255);
    return lum > 150 ? "#212121" : "#FFFFFF";
  }

  /** Contraste entre deux couleurs (WCAG), de 1 à 21. */
  function contrastRatio(a, b) {
    const lum = (hex) => {
      const c = hexRgb(hex);
      const [r, g, bl] = [16, 8, 0].map((s) => {
        const v = ((c >> s) & 255) / 255;
        return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
      });
      return 0.2126 * r + 0.7152 * g + 0.0722 * bl;
    };
    const [hi, lo] = [lum(a), lum(b)].sort((x, y) => y - x);
    return (hi + 0.05) / (lo + 0.05);
  }

  /**
   * Couleurs pleines d'une carte ou d'une icône (style Portefeuille, 0.7.0) : le fond choisi, sinon le contour ; la lettre
   * choisie (sinon le contour sur un fond choisi) si elle se lit, sinon blanc ou noir. `fill` null : aucune couleur choisie.
   */
  function filledColors(obj) {
    const valid = (c) => (typeof c === "string" && /^#[0-9a-f]{6}$/i.test(c) ? c : null);
    const bg = valid(obj.bgColor);
    const fill = bg || valid(obj.color);
    if (!fill) return { fill: null, ink: null };
    const wanted = valid(obj.textColor) || (bg && valid(obj.color));
    if (wanted && contrastRatio(wanted, fill) >= 3) return { fill, ink: wanted };
    return { fill, ink: contrastRatio("#FFFFFF", fill) >= 3 ? "#FFFFFF" : "#212121" };
  }

  /**
   * Couleurs d'une photo : chaque pixel (RGBA, comme ImageData.data) est rapproché de la couleur la plus proche de
   * `palette`, puis classé par fréquence. Fond = la plus fréquente, contour = la suivante, lettre = la troisième
   * (assez différente du fond) ou une couleur lisible. Renvoie null sans pixel opaque.
   */
  function photoColors(rgba, palette) {
    const colors = palette.map(hexRgb);
    const counts = new Array(colors.length).fill(0);
    for (let i = 0; i + 3 < rgba.length; i += 4) {
      if (rgba[i + 3] < 128) continue;
      const c = (rgba[i] << 16) | (rgba[i + 1] << 8) | rgba[i + 2];
      let best = 0;
      let bestD = Infinity;
      colors.forEach((p, j) => {
        const d = colorDistance(c, p);
        if (d < bestD) ((bestD = d), (best = j));
      });
      counts[best]++;
    }
    const ranked = counts.map((n, i) => [n, i]).filter(([n]) => n > 0).sort((a, b) => b[0] - a[0] || a[1] - b[1]).map(([, i]) => palette[i]);
    if (!ranked.length) return null;
    const background = ranked[0];
    const outline = ranked[1] || contrastColor(background);
    const letter = ranked.slice(2).find((c) => colorDistance(hexRgb(c), hexRgb(background)) > 20000) || contrastColor(background);
    return { outline, letter, background, dominant: ranked.slice(0, 4) };
  }

  /** Crée markgo.json dans un dossier vide. */
  async function initialize(folder) {
    await folder.writeText("markgo.json", JSON.stringify({ schemaVersion: SCHEMA_VERSION }, null, 2) + "\n");
  }

  const api = {
    SCHEMA_VERSION,
    BARCODE_FORMATS,
    folderStatus,
    load,
    isDeleted,
    active,
    activeLists,
    archivedLists,
    ref,
    sortedCards,
    itemName,
    clean,
    encode,
    create,
    save,
    remove,
    sha256,
    savePhoto,
    initialize,
    now,
    restore,
    emptyTrash,
    migrate,
    photoPath,
    photo,
    deletePhoto,
    iconLabel,
    graphemes,
    ICON_TEXT_MAX,
    sortedProducts,
    listItems,
    productByBarcode,
    loadHistory,
    suggestions,
    appendHistory,
    setChecked,
    checkout,
    activeCheckouts,
    purchases,
    quantityInList,
    isPaid,
    linkFreeItems,
    AISLE_TO_COMPLETE,
    aisleOf,
    saveList,
    copyList,
    READ_ONLY,
    conflictOrigin,
    conflictDetail,
    resolveConflict,
    deleteConflictCopy,
    deleteProblemFile,
    zip,
    crc32,
    exportZip,
    exportFileName,
    unzip,
    importZip,
    addOpen,
    STORE_TYPE,
    AISLE,
    cardType,
    categoriesUsed,
    categoriesPurchased,
    orderCategories,
    categoryFile,
    categoryList,
    categoryNames,
    aisles,
    aisleRank,
    saveCategory,
    renameCategory,
    mergeCategory,
    deleteCategory,
    moveCategory,
    writeCategoryOrder,
    createCategory,
    setAisleStoreTypes,
    ago,
    shortNumber,
    contrastColor,
    filledColors,
    contrastRatio,
    photoColors,
    canEdit,
    settle,
    person,
    sharedWith,
    keepCopy,
  };

  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.MarkGoCore = api;
})(typeof globalThis !== "undefined" ? globalThis : this);
