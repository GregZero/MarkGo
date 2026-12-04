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
  const PHOTO_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.[a-z]+\.(jpg|png)$/;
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
      version = JSON.parse(text).schemaVersion;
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

  async function readObject(folder, path, requireName, problems) {
    const text = await folder.readText(path);
    if (text === null) return null;
    try {
      const obj = JSON.parse(text);
      const error = checkEntity(obj, requireName);
      if (error) {
        problems.push({ path, message: error });
        return null;
      }
      return obj;
    } catch (e) {
      problems.push({ path, message: e.message });
      return null;
    }
  }

  /** Lit un dossier d'objets (`cards/`, `stores/`…) : un fichier `<uuid>.json` par objet. */
  async function loadDir(folder, dir, requireName, conflicts, problems, skip, photos) {
    const result = new Map();
    const copies = [];
    for (const entry of await folder.list(dir)) {
      const name = entry.name;
      if (entry.isDirectory || name.startsWith(".") || name.endsWith(".tmp") || (skip && skip.has(name))) continue;
      if (CONFLICT_RE.test(name)) {
        // Les conflits sur une photo sont ignorés (§ 7).
        if (name.endsWith(".json")) copies.push([name.replace(CONFLICT_RE, ""), name]);
        continue;
      }
      if (photos && PHOTO_RE.test(name)) {
        photos.add(`${dir}/${name}`);
        continue;
      }
      if (!name.endsWith(".json")) continue;
      const id = name.slice(0, -5);
      if (!UUID_RE.test(id)) continue;
      const obj = await readObject(folder, `${dir}/${name}`, requireName, problems);
      if (!obj) continue;
      if (obj.id !== id) {
        problems.push({ path: `${dir}/${name}`, message: "l'id ne correspond pas au nom du fichier" });
        continue;
      }
      result.set(id, obj);
    }
    for (const [originalName, copyName] of copies) {
      const id = originalName.replace(/\.json$/, "");
      const original = result.get(id) || null;
      const copy = await readObject(folder, `${dir}/${copyName}`, requireName, problems);
      let newest = "unknown";
      if (!original && copy) newest = "copy";
      else if (original && copy) newest = time(copy.updatedAt) > time(original.updatedAt) ? "copy" : "original";
      // Affichage : la version la plus récente, copie de conflit comprise (§ 6.3).
      if (newest === "copy" && copy.id === id) result.set(id, copy);
      conflicts.push({ original: `${dir}/${originalName}`, copy: `${dir}/${copyName}`, newest });
    }
    return result;
  }

  /** Lit tout le dossier en mémoire. Les objets supprimés sont inclus ; voir les fonctions active*. */
  async function load(folder) {
    const conflicts = [];
    const problems = [];
    const photos = new Set(); // chemins, par exemple cards/<id>.front.jpg (§ 7)
    const cards = await loadDir(folder, "cards", true, conflicts, problems, null, photos);
    const stores = await loadDir(folder, "stores", true, conflicts, problems, null, photos);
    const products = await loadDir(folder, "products", true, conflicts, problems, null, photos);

    const lists = new Map();
    const ignoredListFolders = [];
    for (const entry of await folder.list("lists")) {
      if (!entry.isDirectory || !UUID_RE.test(entry.name)) continue;
      const dir = `lists/${entry.name}`;
      const meta = await readObject(folder, `${dir}/_list.json`, true, problems);
      if (!meta) {
        ignoredListFolders.push(entry.name);
        continue;
      }
      if (meta.id !== entry.name) {
        problems.push({ path: `${dir}/_list.json`, message: "l'id ne correspond pas au nom du dossier" });
        continue;
      }
      const items = await loadDir(folder, dir, false, conflicts, problems, new Set(["_list.json"]));
      lists.set(entry.name, { list: meta, items });
    }

    return { cards, stores, products, lists, ignoredListFolders, photos, conflicts, problems };
  }

  const active = (map) => [...map.values()].filter((o) => !isDeleted(o));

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

  /** Articles actifs d'une liste (§ 4.5), non cochés d'abord, puis par ordre de création. */
  function listItems(snapshot, listId) {
    const folder = snapshot.lists.get(listId);
    if (!folder) return [];
    return active(folder.items).sort(
      (a, b) => (a.checked === true) - (b.checked === true) || time(a.createdAt) - time(b.createdAt),
    );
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
    for (const entry of await folder.list("history")) {
      const name = entry.name;
      if (entry.isDirectory || !name.endsWith(".jsonl") || name.startsWith(".") || CONFLICT_RE.test(name)) continue;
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
        events.push(ev);
      }
    }
    const cancelled = new Set(events.filter((e) => e.type === "cancel" && e.ref).map((e) => e.ref));
    const purchases = events
      .filter((e) => e.type === "purchase" && !cancelled.has(e.id))
      .sort((a, b) => time(a.at) - time(b.at));
    return { purchases, cancelled, parsedLines, ignoredLines };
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
    for (const p of history.purchases) {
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

  /**
   * Coche ou décoche un article (§ 4.5, § 8). Cocher écrit un achat ; décocher annule le dernier achat
   * non annulé de cet article, quel que soit l'appareil qui l'a écrit.
   */
  async function setChecked(folder, deviceId, snapshot, history, listId, item, checked) {
    if (!!item.checked === checked) return item;
    const list = snapshot.lists.get(listId).list;
    if (checked) {
      const written = await save(folder, `lists/${listId}`, { ...item, checked: true, checkedAt: now() });
      const product = ref(snapshot.products, item.productId);
      await appendHistory(folder, deviceId, {
        type: "purchase",
        productId: item.productId,
        name: itemName(snapshot, item),
        quantity: item.quantity,
        storeId: list.storeId || (product && product.storeId),
        listId,
        itemId: item.id,
      });
      return written;
    }
    const written = await save(folder, `lists/${listId}`, { ...item, checked: false, checkedAt: null });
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
    const list = await saveList(folder, create({ name, storeId: source.storeId }));
    for (const item of listItems(snapshot, listId)) {
      const { id, createdAt, updatedAt, checked, checkedAt, demo, ...fields } = item;
      await save(folder, `lists/${list.id}`, create(fields));
    }
    return list;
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

  /** Chemin de la photo d'un objet (§ 7) : <dir>/<id>.<slot>.jpg (PNG pour l'icône), slot = front, back, icon ou photo. */
  function photoPath(dir, id, slot) {
    return `${dir}/${id}.${slot}.${slot === "icon" ? "png" : "jpg"}`;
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
    for (const dir of ["cards", "stores", "products"]) {
      for (const o of snapshot[dir].values()) if (isDeleted(o)) gone.push([dir, o.id]);
    }
    for (const [dir, id] of gone) {
      await folder.delete(`${dir}/${id}.json`);
      for (const p of snapshot.photos) if (p.startsWith(`${dir}/${id}.`)) await folder.delete(p);
    }
    let count = gone.length;
    for (const [listId, { list, items }] of snapshot.lists) {
      const dir = `lists/${listId}`;
      if (isDeleted(list)) {
        for (const entry of await folder.list(dir)) if (!entry.isDirectory) await folder.delete(`${dir}/${entry.name}`);
        await folder.delete(dir);
        count++;
      } else {
        for (const item of items.values()) if (isDeleted(item)) await folder.delete(`${dir}/${item.id}.json`);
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
    ICON_TEXT_MAX,
    sortedProducts,
    listItems,
    productByBarcode,
    loadHistory,
    suggestions,
    appendHistory,
    setChecked,
    saveList,
    copyList,
  };

  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.MarkGoCore = api;
})(typeof globalThis !== "undefined" ? globalThis : this);
