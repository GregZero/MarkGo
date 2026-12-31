/*
 * MarkGo — partages (docs/DATA_FORMAT.md § 13, depuis 0.8.0). Même logique que SharedFolder.kt côté Android.
 *
 * mount(personal, shares) présente le dossier personnel et les partages ouverts sur cet appareil comme un seul dossier :
 * ce que les autres partagent apparaît dans cards/, lists/, stores/ et checkouts/ avec un champ `from`, jamais écrit sur le disque. sync() recopie
 * mes fiches partagées vers les partages et rapporte dans mon dossier les changements des autres.
 */
(function (root) {
  "use strict";

  const UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
  const JSON_NAME_RE = new RegExp(`^(${UUID})\\.json$`);
  const PHOTO_NAME_RE = new RegExp(`^(${UUID})\\.([a-z]+)\\.jpg$`);
  const PATH_RE = new RegExp(`^(cards|stores|products|lists|checkouts)/(${UUID})(?:\\.|/|$)`);
  const RECORD_RE = new RegExp(`^(?:(?:cards|stores|checkouts)/(${UUID})|lists/(${UUID})/(_list|${UUID}))\\.json$`);
  const CONFLICT_RE = /\.sync-conflict-\d{8}-\d{6}-[A-Za-z0-9]+/;
  /** Dossiers dont chaque fiche se partage : un fichier par fiche, ou un dossier par liste. */
  const SHARED_DIRS = ["cards", "stores", "checkouts", "lists"];
  const SCHEMA_VERSION = 2;
  const READ_ONLY = "Partagé en lecture seule : seule la personne qui partage peut le modifier.";

  const SETTLED = "Ce ticket est soldé : seule la personne qui a payé peut le rouvrir.";

  /** Champs propres à la copie déposée dans un partage, et champs qui restent dans le dossier personnel (§ 13.3). */
  const COPY_FIELDS = ["sharedBy", "right", "publishedAt", "from", "foreign"];
  const OWN_FIELDS = ["shares", "favorite"];
  /** Seuls champs recopiés d'un article ou d'une enseigne cités par une liste ou une carte partagée (§ 13.4). */
  const LINKED_FIELDS = {
    products: ["id", "name", "brand", "barcode", "category", "defaultUnit", "color", "textColor", "bgColor", "createdAt", "updatedAt", "demo"],
    stores: ["id", "name", "color", "textColor", "bgColor", "iconText", "type", "createdAt", "updatedAt", "demo"],
  };
  /** Après une modification, les photos sont comparées pendant ce délai : elles peuvent arriver après la fiche (§ 13.3). */
  const PHOTO_DELAY = 3600000;

  const time = (v) => {
    const t = Date.parse(v);
    return Number.isNaN(t) ? 0 : t;
  };
  const now = () => new Date().toISOString();
  const encode = (obj) => JSON.stringify(obj, null, 2) + "\n";
  const without = (obj, keys) => Object.fromEntries(Object.entries(obj).filter(([k]) => !keys.includes(k)));
  const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
  /** Copie modifiée par quelqu'un d'autre depuis le dernier dépôt de son propriétaire. */
  const isForeign = (copy) => copy.updatedAt !== copy.publishedAt;

  function parse(text) {
    try {
      const obj = text ? JSON.parse(text) : null;
      return obj && typeof obj === "object" && !Array.isArray(obj) ? obj : null;
    } catch (e) {
      return null;
    }
  }

  /** Garde les lectures de `folder` jusqu'à forget() : sync() puis le chargement lisent les mêmes fichiers. */
  function memo(folder) {
    let texts = new Map();
    let dirs = new Map();
    let on = false;
    const get = (map, key, read) => {
      if (!on) return read();
      if (!map.has(key)) map.set(key, read());
      return map.get(key);
    };
    const touch = (path) => (texts.delete(path), dirs.clear());
    return {
      raw: folder,
      start: () => ((on = true), (texts = new Map()), (dirs = new Map())),
      forget: () => ((on = false), texts.clear(), dirs.clear()),
      list: (dir) => get(dirs, dir, () => folder.list(dir)),
      readText: (path) => get(texts, path, () => folder.readText(path)),
      json: async function (path) {
        return parse(await this.readText(path));
      },
      readBytes: (path) => folder.readBytes(path),
      readBlob: (path) => folder.readBlob(path),
      writeText: async (path, text) => (await folder.writeText(path, text), touch(path)),
      writeBytes: async (path, bytes) => (await folder.writeBytes(path, bytes), touch(path)),
      delete: async (path) => (await folder.delete(path), touch(path)),
    };
  }

  /** État d'un dossier choisi comme partage (§ 13.2) : { kind: "share" | "empty" | "personal" | "other", … }. */
  async function shareStatus(folder) {
    const text = await folder.readText("markgo.json");
    if (text === null) return { kind: (await folder.list("")).some((e) => !e.name.startsWith(".")) ? "other" : "empty" };
    const meta = parse(text);
    if (!meta || !Number.isInteger(meta.schemaVersion)) return { kind: "other" };
    if (meta.kind !== "share" || typeof meta.id !== "string") return { kind: "personal" };
    return { kind: "share", id: meta.id, name: meta.name || "Partage", color: meta.color || null, readOnly: meta.schemaVersion > SCHEMA_VERSION };
  }

  /** Écrit le markgo.json d'un nouveau partage dans un dossier vide. */
  async function createShare(folder, name, color, id = crypto.randomUUID()) {
    const share = { schemaVersion: SCHEMA_VERSION, kind: "share", id, name, color: color || undefined, createdAt: now() };
    await folder.writeText("markgo.json", encode(share));
    return share;
  }

  async function renameShare(folder, name) {
    const meta = parse(await folder.readText("markgo.json"));
    if (!meta || meta.kind !== "share") throw new Error("Ce dossier n'est pas un partage.");
    await folder.writeText("markgo.json", encode({ ...meta, name }));
  }

  /** Enregistre le pseudo et la couleur (§ 13.1), dans le dossier personnel. */
  async function saveProfile(folder, fields) {
    const personal = folder.personal || folder;
    const old = parse(await personal.readText("me.json"));
    const t = now();
    const { demo, ...kept } = old || { id: crypto.randomUUID(), createdAt: t };
    const me = { ...kept, ...fields, updatedAt: t };
    await personal.writeText("me.json", encode(me));
    return me;
  }

  function mount(personalFolder, mounted) {
    const own = memo(personalFolder);
    let shares = mounted.map(({ key, folder, id, name }) => ({ key, id, name: name || folder.name, folder: memo(folder), members: new Map(), sent: 0, received: 0, error: null }));
    /** id d'une fiche reçue → { dir, share, right, by, state }. */
    let received = new Map();
    /** « products/<id> » d'un article ou d'une enseigne qui n'existe que dans un partage → partage. */
    let foreign = new Map();
    let me = null;
    let syncing = null;

    const ids = async (folder, dir) => (await folder.list(dir)).map((e) => !e.isDirectory && JSON_NAME_RE.exec(e.name)).filter(Boolean).map((m) => m[1]);
    const listIds = async (folder) => (await folder.list("lists")).filter((e) => e.isDirectory && JSON_NAME_RE.test(`${e.name}.json`)).map((e) => e.name);
    const readAll = async (folder, dir) => {
      const out = new Map();
      await Promise.all((await ids(folder, dir)).map(async (id) => {
        const obj = await folder.json(`${dir}/${id}.json`);
        if (obj && obj.id === id) out.set(id, obj);
      }));
      return out;
    };
    const readLists = async (folder) => {
      const out = new Map();
      await Promise.all((await listIds(folder)).map(async (id) => {
        const obj = await folder.json(`lists/${id}/_list.json`);
        if (obj && obj.id === id) out.set(id, obj);
      }));
      return out;
    };
    const photosOf = async (folder, dir, id) => (await folder.list(dir)).map((e) => PHOTO_NAME_RE.exec(e.name)).filter((m) => m && m[1] === id).map((m) => m[0]);

    /** Rend les photos d'une fiche identiques dans `to`. */
    async function copyPhotos(from, to, dir, id) {
      const source = await photosOf(from, dir, id);
      const dest = await photosOf(to, dir, id);
      for (const name of source) {
        const bytes = await from.readBytes(`${dir}/${name}`);
        if (!bytes) continue;
        const old = dest.includes(name) ? await to.readBytes(`${dir}/${name}`) : null;
        if (!old || old.length !== bytes.length || old.some((b, i) => b !== bytes[i])) await to.writeBytes(`${dir}/${name}`, bytes);
      }
      for (const name of dest) if (!source.includes(name)) await to.delete(`${dir}/${name}`);
    }

    /** Écrit dans mon dossier, sauf si le fichier a changé depuis sa lecture (enregistrement en cours). */
    async function writeOwn(path, obj) {
      if ((await own.raw.readText(path)) !== (await own.readText(path))) return false;
      await own.writeText(path, encode(obj));
      return true;
    }

    const toCopy = (obj, extra) => ({ ...without(obj, [...COPY_FIELDS, ...OWN_FIELDS]), ...extra, publishedAt: obj.updatedAt });
    const toOwn = (copy, old) => {
      const out = without(copy, [...COPY_FIELDS, ...OWN_FIELDS]);
      for (const k of OWN_FIELDS) if (old && old[k]) out[k] = old[k];
      return out;
    };

    /**
     * Rapproche une fiche personnelle (`mine`, null si absente) de ses copies `targets` [{ share, right }] (§ 13.3).
     * `extra(target)` : champs ajoutés à la copie. Renvoie la fiche personnelle à jour.
     */
    async function syncRecord(path, mine, targets, extra, { dir = null, id = null, name = null } = {}) {
      // Un ticket soldé n'est plus modifiable par les autres, quel que soit leur droit (§ 13.8).
      const canEdit = (t) => t.right === "edit" && !(mine && mine.settledAt);
      const copies = await Promise.all(targets.map((t) => t.share.folder.json(path)));
      let best = null;
      targets.forEach((t, i) => {
        const c = copies[i];
        if (!c || !canEdit(t) || !isForeign(c) || (mine ? time(c.updatedAt) <= time(mine.updatedAt) : c.deletedAt)) return;
        if (!best || time(c.updatedAt) > time(best.copy.updatedAt)) best = { copy: c, share: t.share };
      });
      if (best) {
        const pulled = toOwn(best.copy, mine);
        if (name && !pulled.name) {
          const n = await name(pulled, best.share);
          if (n) pulled.name = n;
        }
        if (!(await writeOwn(path, pulled))) return mine;
        mine = pulled;
        if (dir) await copyPhotos(best.share.folder, own, dir, id);
      }
      for (let i = 0; i < targets.length; i++) {
        const { share } = targets[i];
        const right = canEdit(targets[i]) ? "edit" : "read";
        const c = copies[i];
        if (share.readOnly) continue;
        if (!mine) {
          // Fiche ajoutée par quelqu'un dans une liste en lecture seule : retirée.
          if (c && right !== "edit" && !c.publishedAt) await share.folder.delete(path);
          continue;
        }
        const altered = c && isForeign(c);
        if (!c || time(mine.updatedAt) > time(c.updatedAt) || (altered && right !== "edit")) {
          await share.folder.writeText(path, encode(toCopy(mine, extra(targets[i]))));
          if (dir) await copyPhotos(own, share.folder, dir, id);
        } else if (dir && c.updatedAt === mine.updatedAt && Date.now() - time(mine.updatedAt) < PHOTO_DELAY) {
          if (altered) await copyPhotos(share.folder, own, dir, id);
          else await copyPhotos(own, share.folder, dir, id);
        }
      }
      return mine;
    }

    /** Fin de partage (§ 13.5) : la copie devient une marque de suppression sans contenu. */
    async function withdraw(share, path, copy, mine, dir, id) {
      const t = mine.updatedAt;
      await share.folder.writeText(path, encode({ id: copy.id, name: copy.name, createdAt: copy.createdAt, updatedAt: t, deletedAt: t, sharedBy: me.id, publishedAt: t }));
      if (dir) for (const name of await photosOf(share.folder, dir, id)) await share.folder.delete(`${dir}/${name}`);
    }

    const targetsOf = (obj) => (obj.deletedAt || !Array.isArray(obj.shares) ? [] : obj.shares.map((s) => ({ share: shares.find((x) => !x.error && x.id === s.id), right: s.right })).filter((t) => t.share));

    /** Cartes, enseignes ou tickets d'achat : une fiche par fichier, avec ses photos. */
    async function syncDir(dir, byShare, linked) {
      const mine = await readAll(own, dir);
      for (const [id, card] of mine) {
        const path = `${dir}/${id}.json`;
        const targets = targetsOf(card);
        for (const share of byShare.keys()) {
          const copy = byShare.get(share)[dir].get(id);
          // Enseigne seulement citée par une carte ou un ticket (§ 13.4) : pas un partage arrêté.
          if (dir === "stores" && copy && !copy.right) continue;
          if (copy && !copy.deletedAt && copy.sharedBy === me.id && !share.readOnly && !targets.some((t) => t.share === share) && time(card.updatedAt) > time(copy.publishedAt)) await withdraw(share, path, copy, card, dir, id);
        }
        if (!targets.length) continue;
        const current = await syncRecord(path, card, targets, (t) => ({ sharedBy: me.id, right: t.right }), { dir, id });
        for (const t of targets) {
          t.share.sent++;
          if (current.storeId) linked(t.share, "stores", current.storeId);
        }
      }
      return mine;
    }

    /** Un achat mis à la corbeille ne compte plus : l'article redevient « à payer » pour tous (§ 13.6). */
    async function releaseUnpaid(folder, path, item, voided) {
      if (!item || !item.checkoutId || item.boughtBy !== me.id) return item;
      const at = voided.get(item.checkoutId);
      if (!at || time(at) <= time(item.updatedAt)) return item;
      const freed = { ...without(item, ["checkoutId", "boughtBy", "boughtAt"]), updatedAt: at };
      if (folder === own) await writeOwn(path, freed);
      else await folder.writeText(path, encode(freed));
      return freed;
    }

    async function syncLists(byShare, linked, voided) {
      const mine = await readLists(own);
      const productName = async (item, share) => {
        if (!item.productId || (await own.json(`products/${item.productId}.json`))) return null;
        const p = await share.folder.json(`products/${item.productId}.json`);
        return p && p.name;
      };
      const syncItems = async (id, targets) => {
        const dir = `lists/${id}`;
        const all = new Set(await ids(own, dir));
        for (const t of targets) for (const item of await ids(t.share.folder, dir)) all.add(item);
        for (const item of all) {
          const path = `${dir}/${item}.json`;
          const before = await releaseUnpaid(own, path, await own.json(path), voided);
          const current = await syncRecord(path, before, targets, () => ({}), { name: productName });
          if (current && !current.deletedAt && current.productId) for (const t of targets) linked(t.share, "products", current.productId);
        }
      };
      for (const [id, list] of mine) {
        const path = `lists/${id}/_list.json`;
        const targets = targetsOf(list);
        for (const share of byShare.keys()) {
          const copy = byShare.get(share).lists.get(id);
          if (!copy || copy.deletedAt || copy.sharedBy !== me.id || share.readOnly || targets.some((t) => t.share === share) || time(list.updatedAt) <= time(copy.publishedAt)) continue;
          if (copy.right === "edit") await syncItems(id, [{ share, right: "edit" }]);
          await withdraw(share, path, copy, list);
          for (const item of await ids(share.folder, `lists/${id}`)) await share.folder.delete(`lists/${id}/${item}.json`);
        }
        if (!targets.length) continue;
        // Articles d'abord : une liste n'apparaît chez les autres qu'une fois remplie.
        await syncItems(id, targets);
        await syncRecord(path, list, targets, (t) => ({ sharedBy: me.id, right: t.right }));
        for (const t of targets) t.share.sent++;
      }
      return mine;
    }

    /** Dépose dans `share` un article ou une enseigne de mon dossier, s'il n'y est pas ou s'il vient de moi (§ 13.4). */
    async function publishLinked(share, dir, id) {
      if (share.readOnly) return;
      const path = `${dir}/${id}.json`;
      const obj = await own.json(path);
      if (!obj || obj.deletedAt || targetsOf(obj).some((t) => t.share === share)) return; // déjà partagée en entier
      const copy = await share.folder.json(path);
      if (copy && !copy.deletedAt && (copy.sharedBy !== me.id || time(obj.updatedAt) <= time(copy.publishedAt))) {
        if (copy.sharedBy === me.id && Date.now() - time(obj.updatedAt) < PHOTO_DELAY) await copyPhotos(own, share.folder, dir, id);
        return;
      }
      const fields = Object.fromEntries(Object.entries(obj).filter(([k]) => LINKED_FIELDS[dir].includes(k)));
      await share.folder.writeText(path, encode({ ...fields, sharedBy: me.id, publishedAt: obj.updatedAt }));
      await copyPhotos(own, share.folder, dir, id);
    }

    async function openShare(share) {
      Object.assign(share, { error: null, sent: 0, received: 0, members: new Map() });
      share.folder.start();
      const status = await shareStatus(share.folder);
      if (status.kind !== "share") throw new Error("Ce dossier n'est plus un dossier partagé MarkGo.");
      Object.assign(share, { id: status.id, name: status.name, color: status.color, readOnly: status.readOnly });
      share.members = await readAll(share.folder, "members");
      const member = share.members.get(me.id);
      share.left = !(me.shares || []).some((s) => s.id === share.id);
      if (share.left) throw new Error("Vous avez quitté ce partage, ou changé son dossier, sur un autre appareil.");
      if (!share.readOnly && (!member || member.leftAt || member.name !== me.name || member.color !== me.color)) {
        const t = now();
        const written = { id: me.id, name: me.name, ...(me.color ? { color: me.color } : {}), ...(me.demo ? { demo: true } : {}), createdAt: (member && member.createdAt) || t, updatedAt: t };
        await share.folder.writeText(`members/${me.id}.json`, encode(written));
        share.members.set(me.id, written);
      }
      const all = await Promise.all(SHARED_DIRS.map((dir) => (dir === "lists" ? readLists(share.folder) : readAll(share.folder, dir))));
      return Object.fromEntries(SHARED_DIRS.map((dir, i) => [dir, all[i]]));
    }

    async function doSync() {
      own.start();
      me = await own.json("me.json");
      const nextReceived = new Map();
      const nextForeign = new Map();
      if (me && shares.length) {
        const byShare = new Map();
        for (const share of shares) {
          try {
            byShare.set(share, await openShare(share));
          } catch (e) {
            share.error = e.message || String(e);
          }
        }
        const wanted = new Map();
        const linked = (share, dir, id) => wanted.set(`${share.key} ${dir}/${id}`, [share, dir, id]);
        const voided = new Map([...(await readAll(own, "checkouts"))].filter(([, c]) => c.deletedAt).map(([id, c]) => [id, c.deletedAt]));
        const mine = {};
        for (const dir of SHARED_DIRS) mine[dir] = dir === "lists" ? await syncLists(byShare, linked, voided) : await syncDir(dir, byShare, linked);
        // Ce que les autres partagent : une fiche partagée deux fois est prise là où j'ai le plus de droits.
        for (const [share, content] of byShare) {
          for (const dir of SHARED_DIRS) {
            for (const [id, copy] of content[dir]) {
              if (copy.deletedAt || !copy.sharedBy || copy.sharedBy === me.id || mine[dir].has(id)) continue;
              if (dir === "stores" && !copy.right) continue; // seulement citée (§ 13.4)
              const right = copy.right === "edit" && !share.readOnly && !copy.settledAt ? "edit" : "read";
              const old = nextReceived.get(id);
              if (old && (old.right === "edit" || right === "read")) continue;
              nextReceived.set(id, { dir, share, right, by: copy.sharedBy, name: copy.name, at: copy.at, state: (await own.json(`received/${id}.json`)) || {} });
            }
          }
        }
        for (const [id, r] of nextReceived) {
          r.share.received++;
          if (r.right !== "edit") continue;
          if (r.dir !== "lists") {
            const card = await r.share.folder.json(`${r.dir}/${id}.json`);
            if (card.storeId) linked(r.share, "stores", card.storeId);
            continue;
          }
          for (const item of await ids(r.share.folder, `lists/${id}`)) {
            const path = `lists/${id}/${item}.json`;
            const obj = await releaseUnpaid(r.share.folder, path, await r.share.folder.json(path), voided);
            if (obj && !obj.deletedAt && obj.productId) linked(r.share, "products", obj.productId);
          }
        }
        for (const [share, dir, id] of wanted.values()) await publishLinked(share, dir, id);
        for (const dir of ["products", "stores"]) {
          const mine = new Set(await ids(own, dir));
          for (const share of byShare.keys()) {
            for (const [id, obj] of await readAll(share.folder, dir)) if (!mine.has(id) && !obj.deletedAt && !(dir === "stores" && visible(nextReceived.get(id))) && !nextForeign.has(`${dir}/${id}`)) nextForeign.set(`${dir}/${id}`, share);
          }
        }
      }
      received = nextReceived;
      foreign = nextForeign;
    }

    const visible = (r) => r && !r.state.hidden;
    /** Partage où se trouve `path`, ou null : mon dossier. */
    function shareOf(path) {
      const m = PATH_RE.exec(path);
      if (!m) return null;
      // Une enseigne masquée reste citée par ses cartes et ses tickets.
      if (SHARED_DIRS.includes(m[1]) && received.has(m[2]) && !(m[1] === "stores" && !visible(received.get(m[2])))) return received.get(m[2]);
      return foreign.has(`${m[1]}/${m[2]}`) ? { share: foreign.get(`${m[1]}/${m[2]}`), right: "read", linked: true } : null;
    }
    const source = (path) => {
      const r = shareOf(path);
      return r ? r.share.folder : own;
    };

    async function list(dir) {
      const m = PATH_RE.exec(dir);
      if (m && m[1] === "lists" && received.has(m[2])) {
        // Articles supprimés d'une liste reçue et copies de conflit : pas dans ma corbeille ni parmi mes fiches.
        const { share } = received.get(m[2]);
        const entries = (await share.folder.list(dir)).filter((e) => !CONFLICT_RE.test(e.name));
        const keep = await Promise.all(entries.map(async (e) => !JSON_NAME_RE.test(e.name) || !((await share.folder.json(`${dir}/${e.name}`)) || {}).deletedAt));
        return entries.filter((e, i) => keep[i]);
      }
      const entries = await own.list(dir);
      if (!shares.length || ![...SHARED_DIRS, "products"].includes(dir)) return entries;
      const added = [];
      for (const share of shares) {
        if (share.error) continue;
        for (const e of await share.folder.list(dir)) {
          const id = e.name.slice(0, 36);
          const from = SHARED_DIRS.includes(dir) && visible(received.get(id)) ? received.get(id).share : foreign.get(`${dir}/${id}`);
          if (from === share && !CONFLICT_RE.test(e.name)) added.push(e);
        }
      }
      return [...entries, ...added];
    }

    async function readText(path) {
      const r = shareOf(path);
      if (!r) return own.readText(path);
      const text = await r.share.folder.readText(path);
      const obj = parse(text);
      if (!obj) return text;
      if (r.linked) return encode({ ...obj, foreign: true });
      if (r.dir === "cards") return encode({ ...without(obj, ["favorite"]), ...(r.state.favorite ? { favorite: true } : {}), from: { share: r.share.id, by: r.by, right: r.right } });
      return r.dir !== "lists" || path.endsWith("/_list.json") ? encode({ ...obj, from: { share: r.share.id, by: r.by, right: r.right } }) : text;
    }

    /** Note ce que je préfère pour une fiche reçue (favori, masquée), dans mon dossier (§ 13.7). */
    async function saveReceived(id, fields) {
      const path = `received/${id}.json`;
      const t = now();
      const old = parse(await own.raw.readText(path)) || { id, createdAt: t };
      const state = Object.fromEntries(Object.entries({ ...old, ...fields, updatedAt: t }).filter(([, v]) => v !== false && v != null));
      await own.writeText(path, encode(state));
      if (received.has(id)) received.get(id).state = state;
    }

    /** Qui a ajouté, coché, acheté ou modifié (§ 13.6), pour une fiche partagée. */
    function stamp(obj, prev, isItem) {
      const out = { ...obj, updatedBy: me.id };
      if (!isItem) return out;
      if (!prev && !out.addedBy) out.addedBy = me.id;
      if (!!obj.checked !== !!(prev && prev.checked)) {
        if (obj.checked) out.checkedBy = me.id;
        else delete out.checkedBy;
      }
      if (!obj.checkoutId) {
        delete out.boughtBy;
        delete out.boughtAt;
      } else if (!prev || prev.checkoutId !== obj.checkoutId) {
        out.boughtBy = me.id;
        out.boughtAt = obj.updatedAt;
      }
      return out;
    }

    async function writeText(path, text) {
      const m = RECORD_RE.exec(path);
      const r = shareOf(path);
      if (r && r.linked) {
        // Enregistrer un article ou une enseigne venu d'un partage l'ajoute à mon dossier, avec ses photos.
        const [, dir, id] = PATH_RE.exec(path);
        await own.writeText(path, encode(without(parse(text), COPY_FIELDS)));
        await copyPhotos(r.share.folder, own, dir, id);
        foreign.delete(`${dir}/${id}`);
        return;
      }
      if (!m) return own.writeText(path, text);
      const isItem = !!m[2] && m[3] !== "_list";
      const obj = without(parse(text), ["from", "foreign"]);
      if (!r) {
        const mine = without(obj, COPY_FIELDS);
        if (me) {
          const holder = isItem ? parse(await own.readText(`lists/${m[2]}/_list.json`)) : mine;
          if (holder && Array.isArray(holder.shares) && holder.shares.length) return own.writeText(path, encode(stamp(mine, isItem ? parse(await own.readText(path)) : null, isItem)));
        }
        return own.writeText(path, encode(mine));
      }
      const prev = parse(await r.share.folder.readText(path));
      if (r.dir === "cards") {
        if (!!obj.favorite !== !!r.state.favorite) await saveReceived(m[1], { favorite: !!obj.favorite });
        delete obj.favorite;
        const content = (o) => {
          const { updatedAt, favorite, ...rest } = o || {};
          return Object.fromEntries(Object.entries(rest).sort());
        };
        if (same(content(obj), content(prev))) return;
      }
      if (prev && prev.settledAt) throw new Error(SETTLED);
      if (r.right !== "edit" || obj.settledAt) throw new Error(READ_ONLY);
      await r.share.folder.writeText(path, encode(stamp(obj, prev, isItem)));
    }

    const guard = (path) => {
      const r = shareOf(path);
      if (r && !r.linked && r.right !== "edit") throw new Error(READ_ONLY);
      return r && r.linked ? own : source(path);
    };

    const api = {
      get name() {
        return personalFolder.name;
      },
      /** Dossier personnel seul : export, import, migration. */
      personal: personalFolder,
      list,
      readText,
      readBytes: (path) => source(path).readBytes(path),
      readBlob: (path) => source(path).readBlob(path),
      writeText,
      writeBytes: async (path, bytes) => guard(path).writeBytes(path, bytes),
      delete: async (path) => guard(path).delete(path),
      /** Rapproche mon dossier et les partages. À appeler avant core.load(), puis forget() après. */
      sync() {
        if (!syncing) syncing = doSync().finally(() => (syncing = null));
        return syncing;
      },
      forget() {
        own.forget();
        for (const s of shares) s.folder.forget();
      },
      saveReceived,
      /** Partages ouverts et personnes, pour l'affichage ; copié dans snapshot.sharing. */
      get sharing() {
        const people = {};
        for (const s of shares) for (const [id, m] of s.members) people[id] = { name: m.name, color: m.color || null };
        if (me) people[me.id] = { name: me.name, color: me.color || null };
        return {
          me,
          people,
          shares: shares.map((s) => ({
            key: s.key, id: s.id || null, name: s.name, color: s.color || null, readOnly: !!s.readOnly, error: s.error, left: !!s.left, sent: s.sent, received: s.received,
            members: [...s.members.values()].filter((m) => !m.leftAt).map((m) => m.id),
          })),
          hidden: [...received].filter(([, r]) => r.state.hidden).map(([id, r]) => ({ id, dir: r.dir, name: r.name, at: r.at, by: r.by })),
        };
      },
      /** Dossier d'un partage ouvert, par clé d'appareil ou par id. */
      shareFolder: (key) => (shares.find((s) => s.key === key || s.id === key) || { folder: null }).folder,
      /** Copies de conflit Syncthing dans les partages : [{ original, copy, newest, share }]. */
      async conflicts() {
        const out = [];
        for (const s of shares) {
          if (s.error) continue;
          const dirs = [...SHARED_DIRS.filter((d) => d !== "lists"), ...(await listIds(s.folder)).map((id) => `lists/${id}`)];
          for (const dir of dirs) {
            for (const e of await s.folder.list(dir)) {
              if (!CONFLICT_RE.test(e.name) || !e.name.endsWith(".json")) continue;
              const original = `${dir}/${e.name.replace(CONFLICT_RE, "")}`;
              const copy = `${dir}/${e.name}`;
              const [a, b] = [await s.folder.json(original), await s.folder.json(copy)];
              out.push({ original, copy, share: s.key, newest: b && (!a || time(b.updatedAt) > time(a.updatedAt)) ? "copy" : a && b ? "original" : "unknown" });
            }
          }
        }
        return out;
      },
    };
    return api;
  }

  /**
   * Quitte un partage (§ 13.5) : mes copies y disparaissent et je n'en suis plus membre. Avec `to` ({ id, name }), change ce
   * partage de dossier : mes fiches gardent leur droit, dans le nouveau. Marche aussi si l'ancien est inaccessible.
   */
  async function leaveShare(folder, shareId, to = null) {
    const personal = folder.personal;
    const { me } = folder.sharing;
    const info = folder.sharing.shares.find((s) => s.id === shareId);
    const drop = async (path) => {
      const obj = parse(await personal.readText(path));
      const old = obj && Array.isArray(obj.shares) && obj.shares.find((s) => s.id === shareId);
      if (!old) return;
      const left = obj.shares.filter((s) => s.id !== shareId);
      if (to && !left.some((s) => s.id === to.id)) left.push({ ...old, id: to.id });
      await personal.writeText(path, encode({ ...without(obj, ["shares"]), ...(left.length ? { shares: left } : {}), updatedAt: now() }));
    };
    for (const dir of ["cards", "stores", "checkouts"]) for (const e of await personal.list(dir)) if (JSON_NAME_RE.test(e.name)) await drop(`${dir}/${e.name}`);
    for (const e of await personal.list("lists")) if (e.isDirectory) await drop(`lists/${e.name}/_list.json`);
    await folder.sync();
    if (info && !info.error && !info.readOnly) {
      const target = folder.shareFolder(info.key);
      const path = `members/${me.id}.json`;
      const member = parse(await target.raw.readText(path));
      if (member) await target.writeText(path, encode({ ...member, leftAt: now(), updatedAt: now() }));
    }
    const kept = ((folder.sharing.me || me).shares || []).filter((s) => s.id !== shareId && !(to && s.id === to.id));
    await saveProfile(folder, { shares: to ? [...kept, to] : kept, ...(me.demo ? { demo: true } : {}) });
  }

  const api = { mount, shareStatus, createShare, renameShare, saveProfile, leaveShare, READ_ONLY };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.MarkGoShare = api;
})(typeof globalThis !== "undefined" ? globalThis : this);
