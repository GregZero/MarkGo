/*
 * MarkGo — import Loyalty Card Keychain (docs/IMPORT.md) et données de démonstration.
 * Mêmes règles que le module Android core (LoyaltyCardImport.kt, DemoData.kt).
 */
(function (root) {
  "use strict";

  const core = typeof module !== "undefined" && module.exports ? require("./core.js") : root.MarkGoCore;

  /** Lecteur CSV minimal (RFC 4180) : virgules, guillemets doublés, retours à la ligne dans les champs, BOM. */
  function parseCsv(text) {
    const rows = [];
    let row = [];
    let field = "";
    let quoted = false;
    let i = text.charCodeAt(0) === 0xfeff ? 1 : 0;
    for (; i < text.length; i++) {
      const c = text[i];
      if (quoted && c === '"' && text[i + 1] === '"') {
        field += '"';
        i++;
      } else if (c === '"') quoted = !quoted;
      else if (quoted) field += c;
      else if (c === ",") {
        row.push(field);
        field = "";
      } else if (c === "\n" || c === "\r") {
        if (c === "\r" && text[i + 1] === "\n") i++;
        row.push(field);
        field = "";
        rows.push(row);
        row = [];
      } else field += c;
    }
    if (field || row.length) {
      row.push(field);
      rows.push(row);
    }
    return rows;
  }

  const REQUIRED = ["store", "cardid"];

  function acceptsLoyaltyCard(text) {
    const header = (parseCsv(text)[0] || []).map((h) => h.trim());
    return REQUIRED.every((c) => header.includes(c));
  }

  /** Entier ARGB signé d'Android (-769226) vers #RRGGBB. */
  function argbToHex(value) {
    return "#" + (Number(value) & 0xffffff).toString(16).toUpperCase().padStart(6, "0");
  }

  /** Convertit l'export en cartes (non enregistrées) : { cards, invalid }. */
  function parseLoyaltyCard(text) {
    const rows = parseCsv(text);
    const header = (rows[0] || []).map((h) => h.trim());
    if (!REQUIRED.every((c) => header.includes(c))) throw new Error("Ce fichier n'est pas un export Loyalty Card.");
    const col = Object.fromEntries(header.map((h, i) => [h, i]));
    const get = (row, name) => {
      const v = col[name] == null ? undefined : row[col[name]];
      return v != null && v.trim() !== "" ? v : null;
    };
    let invalid = 0;
    const cards = [];
    for (const row of rows.slice(1)) {
      if (!row.some((v) => v.trim() !== "")) continue;
      const name = get(row, "store") && get(row, "store").trim();
      const number = get(row, "cardid") && get(row, "cardid").trim();
      if (!name || !number) {
        invalid++;
        continue;
      }
      const format = get(row, "barcodetype") && get(row, "barcodetype").trim();
      const color = get(row, "headercolor");
      cards.push(
        core.create({
          name,
          barcode: format ? { value: number, format } : null,
          cardNumber: format ? null : number,
          color: color != null && /^-?\d+$/.test(color.trim()) ? argbToHex(color.trim()) : null,
          notes: get(row, "note") && get(row, "note").trim(),
        }),
      );
    }
    return { cards, invalid };
  }

  const cardKey = (c) => `${c.name.trim().toLowerCase()}\u0000${(c.barcode && c.barcode.value) || c.cardNumber || ""}`;

  /** Importe sans recréer une carte déjà présente (même nom, même numéro). */
  async function importLoyaltyCard(folder, snapshot, text) {
    const { cards, invalid } = parseLoyaltyCard(text);
    const existing = new Set(core.active(snapshot.cards).map(cardKey));
    let imported = 0;
    let duplicates = 0;
    for (const card of cards) {
      const key = cardKey(card);
      if (existing.has(key)) {
        duplicates++;
        continue;
      }
      existing.add(key);
      await core.save(folder, "cards", card);
      imported++;
    }
    return { imported, duplicates, invalid };
  }

  /** Ajoute le chiffre de contrôle EAN-8 ou EAN-13 à 7 ou 12 chiffres. */
  function ean(digits) {
    const sum = [...digits].reverse().reduce((acc, d, i) => acc + Number(d) * (i % 2 === 0 ? 3 : 1), 0);
    return digits + ((10 - (sum % 10)) % 10);
  }

  /** Appareil Syncthing fictif des copies de conflit de démonstration (DemoData.DEMO_DEVICE). */
  const DEMO_DEVICE = "DEMO000";
  /** Petite photo JPEG de démonstration (pommes, 400 × 300). */
  const DEMO_APPLES_JPEG =
    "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";

  /** Données de démonstration, identiques à celles de l'application Android (DemoData.kt). */
  /** `deviceId` : journal où écrire les achats de démonstration (aucun s'il est absent). */
  async function addDemoData(folder, deviceId) {
    // Types de magasin et rayons (0.6.11) : ordre du parcours en magasin, rayons liés aux types où on les trouve.
    const category = (kind, name, order, ...storeTypes) =>
      core.saveCategory(folder, core.create({ kind, name, order, storeTypes: storeTypes.length ? storeTypes : null, demo: true }));
    for (const [i, n] of ["Alimentation", "Bricolage", "Boulangerie", "Santé", "Culture"].entries()) await category(core.STORE_TYPE, n, i);
    await category(core.AISLE, "Fruits et légumes", 0, "Alimentation");
    await category(core.AISLE, "Boulangerie", 1, "Alimentation", "Boulangerie");
    await category(core.AISLE, "Crèmerie", 2, "Alimentation");
    await category(core.AISLE, "Épicerie", 3, "Alimentation");
    await category(core.AISLE, "Bricolage", 4, "Bricolage");

    const store = (name, color, address, type) => core.save(folder, "stores", core.create({ name, address, color, type, demo: true }));
    const supermarket = await store("Supermarché du Centre", "#D32F2F", "12 rue de la Gare", "Alimentation");
    const diy = await store("Brico Plus", "#9E9E9E", null, "Bricolage"); // gris (0.6.10)
    const bakery = await store("Boulangerie Martin", "#F57C00", null, "Boulangerie");
    const card = (fields) => core.save(folder, "cards", core.create({ ...fields, demo: true }));
    const superCard = await card({
      name: "Carte Supermarché du Centre",
      storeId: supermarket.id,
      barcode: { value: ean("200123456789"), format: "EAN_13" },
      cardNumber: "2001 2345 6789",
      account: { url: "https://example.org/compte" },
      color: "#D32F2F",
      favorite: true,
      notes: "Bon de réduction tous les 500 points",
    });
    await card({ name: "Brico Plus", storeId: diy.id, barcode: { value: "BP-0042-7781", format: "CODE_128" }, color: "#1976D2" });
    const library = await card({
      name: "Médiathèque",
      barcode: { value: "https://example.org/carte/88213", format: "QR_CODE" },
      color: "#7B1FA2",
      notes: "Prêt de 10 documents",
      type: "Culture", // carte sans magasin : son propre type (0.6.11)
    });
    // Conflit Syncthing simulé (0.6.0) : la même carte modifiée sur un « autre appareil », pour essayer l'écran
    // « Problèmes du dossier ». Copie plus ancienne d'une heure : la version d'origine reste affichée.
    const earlier = new Date(Date.parse(library.updatedAt) - 3600000);
    const stamp = earlier.toISOString().replace(/[-:]/g, "").replace("T", "-").slice(0, 15);
    await folder.writeText(
      `cards/${library.id}.sync-conflict-${stamp}-${DEMO_DEVICE}.json`,
      core.encode({ ...library, notes: "Prêt de 15 documents", color: "#00838F", updatedAt: earlier.toISOString() }),
    );
    // Contour blanc sur fond vert (0.6.10).
    const pharmacy = await card({ name: "Pharmacie des Halles", barcode: { value: ean("9638507"), format: "EAN_8" }, color: "#FFFFFF", bgColor: "#388E3C", type: "Santé" });
    const bakeryCard = await card({ name: "Boulangerie Martin", storeId: bakery.id, cardNumber: "0815", color: "#F57C00", notes: "10 tampons = 1 baguette" });

    // Articles, listes et historique (0.5.0, complétés en 0.5.1) : tous les modules ont des exemples.
    const product = (name, fields) => core.save(folder, "products", core.create({ name, ...fields, demo: true }));
    const ean13 = (digits) => ({ value: ean(digits), format: "EAN_13" });
    const milk = await product("Lait demi-écrémé", { brand: "Ferme du Val", category: "Crèmerie", barcode: ean13("200000000101"), storeId: supermarket.id });
    const pasta = await product("Pâtes", { brand: "Grano", category: "Épicerie", barcode: ean13("200000000102"), storeId: supermarket.id });
    const coffee = await product("Café moulu", { brand: "Arabica d'or", category: "Épicerie", barcode: ean13("200000000103") });
    const apples = await product("Pommes", { category: "Fruits et légumes", defaultUnit: "kg", storeId: supermarket.id });
    // Photo d'article (0.6.4), pour essayer l'affichage en grand.
    await core.savePhoto(folder, core.photoPath("products", apples.id, "photo"), Uint8Array.from(atob(DEMO_APPLES_JPEG), (c) => c.charCodeAt(0)));
    // Icône en couleurs (0.6.13) : contour orange, fond blanc.
    const bread = await product("Pain de mie", { category: "Boulangerie", storeId: bakery.id, color: "#F57C00", bgColor: "#FFFFFF" });
    await product("Ampoules LED", { brand: "Lumi", category: "Bricolage", barcode: ean13("200000000104"), storeId: diy.id });

    const DAY = 86400000;
    const nowMs = Date.now();
    const iso = (ms) => new Date(ms).toISOString();
    async function list(fields, at, items) {
      const l = await core.saveList(folder, { id: core.create({}).id, ...fields, demo: true, createdAt: iso(at), updatedAt: iso(at) });
      for (const [i, item] of items.entries()) {
        const t = iso(at + i);
        await core.save(folder, `lists/${l.id}`, { id: core.create({}).id, ...item, demo: true, createdAt: t, updatedAt: t });
      }
      return l;
    }
    await list({ name: "Courses de la semaine", storeId: supermarket.id }, nowMs, [
      { productId: milk.id, quantity: 2 },
      { productId: apples.id, quantity: 1.5, unit: "kg" },
      { productId: pasta.id },
      { productId: coffee.id, notes: "Arabica", checked: true, checkedAt: iso(nowMs) },
      { name: "Piles AA", quantity: 4 },
    ]);
    const lastWeek = nowMs - 7 * DAY;
    await list({ name: "Marché du samedi", archived: true }, lastWeek, [
      { productId: apples.id, quantity: 2, unit: "kg", checked: true, checkedAt: iso(lastWeek) },
      { productId: bread.id, checked: true, checkedAt: iso(lastWeek) },
    ]);

    // Historique : achats réguliers, pour l'écran Historique et les suggestions « À racheter ».
    if (deviceId) {
      const bought = async (p, store, ...daysAgo) => {
        for (const d of daysAgo) {
          await core.appendHistory(folder, deviceId, { type: "purchase", productId: p.id, name: p.name, storeId: store && store.id, demo: true, at: iso(nowMs - d * DAY) });
        }
      };
      await bought(milk, supermarket, 28, 21, 14, 7);
      await bought(bread, bakery, 9, 6, 3);
      await bought(coffee, supermarket, 60, 30);
      await bought(apples, null, 7);
      // Ouvertures des cartes (0.6.11), pour les tris « Plus utilisées » et « Récentes ».
      const opened = async (c, ...hoursAgo) => {
        for (const h of hoursAgo) await core.appendHistory(folder, deviceId, { type: "open", cardId: c.id, demo: true, at: iso(nowMs - h * 3600000) });
      };
      await opened(superCard, 340, 270, 200, 170, 120, 100, 50);
      await opened(bakeryCard, 150, 125, 30);
      await opened(pharmacy, 2);
      await opened(library, 480);
    }
  }

  function hasDemoData(snapshot) {
    return (
      ["cards", "stores", "products", "categories"].some((dir) => core.active(snapshot[dir] || new Map()).some((o) => o.demo)) ||
      core.activeLists(snapshot).concat(core.archivedLists(snapshot)).some((l) => l.demo) ||
      snapshot.conflicts.some((c) => core.conflictOrigin(c).device === DEMO_DEVICE)
    );
  }

  async function removeDemoData(folder, snapshot, deviceId) {
    for (const dir of ["cards", "stores", "products", "categories"]) {
      for (const o of core.active(snapshot[dir] || new Map()).filter((o) => o.demo)) await core.remove(folder, dir, o);
    }
    for (const l of core.activeLists(snapshot).concat(core.archivedLists(snapshot)).filter((l) => l.demo)) {
      await core.saveList(folder, { ...l, deletedAt: core.now() });
    }
    for (const c of snapshot.conflicts) {
      if (core.conflictOrigin(c).device === DEMO_DEVICE) await core.deleteConflictCopy(folder, c);
    }
    if (deviceId) {
      const history = await core.loadHistory(folder);
      for (const p of history.purchases.filter((e) => e.demo)) await core.appendHistory(folder, deviceId, { type: "cancel", ref: p.id });
    }
  }

  /**
   * Bases libres de la famille Open Food Facts, sans compte et avec la même API, interrogées dans cet ordre (0.5.3).
   */
  const OPEN_FACTS = [
    { name: "Open Food Facts", host: "world.openfoodfacts.org" },
    { name: "Open Beauty Facts", host: "world.openbeautyfacts.org" },
    { name: "Open Pet Food Facts", host: "world.openpetfoodfacts.org" },
    { name: "Open Products Facts", host: "world.openproductsfacts.org" },
  ];

  /**
   * Cherche un code-barres dans les bases Open Facts, l'une après l'autre, pour pré-remplir un article.
   * Renvoie { name, brand, imageUrl, source } (champs absents possibles), ou null si aucune ne le connaît.
   * Une base en panne n'empêche pas d'essayer les suivantes ; l'erreur n'est levée que si aucune n'a répondu.
   * `fetchFn` : fetch du navigateur, ou une fonction de test.
   */
  async function lookupOpenFacts(code, fetchFn) {
    const value = String(code || "").trim();
    if (!/^\d{8,14}$/.test(value)) return null;
    let error = null;
    let answered = false;
    for (const base of OPEN_FACTS) {
      try {
        const found = await lookupOpenFactsBase(base.host, value, fetchFn);
        answered = true;
        if (found) return { ...found, source: base.name };
      } catch (e) {
        error = error || e;
      }
    }
    if (!answered && error) throw error;
    return null;
  }

  async function lookupOpenFactsBase(host, value, fetchFn) {
    const url = `https://${host}/api/v2/product/${value}.json?fields=product_name,product_name_fr,brands,image_front_url,image_url`;
    const res = await fetchFn(url);
    // L'API répond 404 quand le code est inconnu : ce n'est pas une panne.
    if (res.status === 404) return null;
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const data = await res.json();
    const p = data && data.status === 1 && data.product;
    if (!p) return null;
    const name = (p.product_name_fr || p.product_name || "").trim();
    const brand = (p.brands || "").split(",")[0].trim();
    const imageUrl = p.image_front_url || p.image_url || null;
    if (!name && !brand && !imageUrl) return null;
    return { name: name || null, brand: brand || null, imageUrl };
  }

  const api = { lookupOpenFacts, OPEN_FACTS, parseCsv, acceptsLoyaltyCard, parseLoyaltyCard, importLoyaltyCard, argbToHex, ean, addDemoData, hasDemoData, removeDemoData };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.MarkGoTools = api;
})(typeof globalThis !== "undefined" ? globalThis : this);
