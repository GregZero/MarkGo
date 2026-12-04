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

  const SCHEMA_VERSION = 1;
  const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
  const CONFLICT_RE = /\.sync-conflict-\d{8}-\d{6}-[A-Za-z0-9]+/;
  const PHOTO_RE = /^([0-9a-f]{64})\.jpg$/;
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
    return { kind: "ready", schemaVersion: version, readOnly: version > SCHEMA_VERSION };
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
  async function loadDir(folder, dir, requireName, conflicts, problems, skip) {
    const result = new Map();
    const copies = [];
    for (const entry of await folder.list(dir)) {
      const name = entry.name;
      if (entry.isDirectory || name.startsWith(".") || name.endsWith(".tmp") || (skip && skip.has(name))) continue;
      if (CONFLICT_RE.test(name)) {
        copies.push([name.replace(CONFLICT_RE, ""), name]);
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
    const cards = await loadDir(folder, "cards", true, conflicts, problems);
    const stores = await loadDir(folder, "stores", true, conflicts, problems);
    const products = await loadDir(folder, "products", true, conflicts, problems);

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

    const photos = new Set();
    for (const entry of await folder.list("photos")) {
      const m = PHOTO_RE.exec(entry.name);
      if (m) photos.add(m[1]);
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

  /** Enregistre un JPEG déjà préparé (§ 7) sous photos/<sha256>.jpg ; renvoie l'empreinte. */
  async function savePhoto(folder, bytes) {
    const hash = await sha256(bytes);
    const path = `photos/${hash}.jpg`;
    if ((await folder.list("photos")).every((e) => e.name !== `${hash}.jpg`)) await folder.writeBytes(path, bytes);
    return hash;
  }

  /** Restaure un objet de la corbeille (§ 5.1). */
  async function restore(folder, dir, obj) {
    return save(folder, dir, { ...obj, deletedAt: null });
  }

  /** Vide la corbeille (§ 5.1) : efface cartes et magasins supprimés, puis les photos qu'eux seuls utilisaient. */
  async function emptyTrash(folder, snapshot) {
    const all = (map) => [...map.values()];
    const cards = all(snapshot.cards).filter(isDeleted);
    const stores = all(snapshot.stores).filter(isDeleted);
    const kept = new Set();
    for (const c of all(snapshot.cards).filter((o) => !isDeleted(o))) [c.photoFront, c.photoBack, c.iconPhoto].forEach((h) => h && kept.add(h));
    for (const s of all(snapshot.stores).filter((o) => !isDeleted(o))) if (s.iconPhoto) kept.add(s.iconPhoto);
    for (const p of all(snapshot.products)) if (p.photo) kept.add(p.photo);
    const orphans = new Set();
    for (const c of cards) [c.photoFront, c.photoBack, c.iconPhoto].forEach((h) => h && !kept.has(h) && orphans.add(h));
    for (const s of stores) if (s.iconPhoto && !kept.has(s.iconPhoto)) orphans.add(s.iconPhoto);
    for (const c of cards) await folder.delete(`cards/${c.id}.json`);
    for (const s of stores) await folder.delete(`stores/${s.id}.json`);
    for (const h of orphans) if (PHOTO_RE.test(`${h}.jpg`)) await folder.delete(`photos/${h}.jpg`);
    return cards.length + stores.length;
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
    iconLabel,
    ICON_TEXT_MAX,
  };

  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.MarkGoCore = api;
})(typeof globalThis !== "undefined" ? globalThis : this);
