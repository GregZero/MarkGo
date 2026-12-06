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

  /** Données de démonstration, identiques à celles de l'application Android (DemoData.kt). */
  /** `deviceId` : journal où écrire les achats de démonstration (aucun s'il est absent). */
  async function addDemoData(folder, deviceId) {
    const store = (name, color, address) => core.save(folder, "stores", core.create({ name, address, color, demo: true }));
    const supermarket = await store("Supermarché du Centre", "#D32F2F", "12 rue de la Gare");
    const diy = await store("Brico Plus", "#1976D2");
    const bakery = await store("Boulangerie Martin", "#F57C00");
    const card = (fields) => core.save(folder, "cards", core.create({ ...fields, demo: true }));
    await card({
      name: "Carte Supermarché du Centre",
      storeId: supermarket.id,
      barcode: { value: ean("200123456789"), format: "EAN_13" },
      cardNumber: "2001 2345 6789",
      account: { login: "demo@example.org", url: "https://example.org/compte" },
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
    });
    // Conflit Syncthing simulé (0.6.0) : la même carte modifiée sur un « autre appareil », pour essayer l'écran
    // « Problèmes du dossier ». Copie plus ancienne d'une heure : la version d'origine reste affichée.
    const earlier = new Date(Date.parse(library.updatedAt) - 3600000);
    const stamp = earlier.toISOString().replace(/[-:]/g, "").replace("T", "-").slice(0, 15);
    await folder.writeText(
      `cards/${library.id}.sync-conflict-${stamp}-${DEMO_DEVICE}.json`,
      core.encode({ ...library, notes: "Prêt de 15 documents", color: "#00838F", updatedAt: earlier.toISOString() }),
    );
    await card({ name: "Pharmacie des Halles", barcode: { value: ean("9638507"), format: "EAN_8" }, color: "#388E3C" });
    await card({ name: "Boulangerie Martin", storeId: bakery.id, cardNumber: "0815", color: "#F57C00", notes: "10 tampons = 1 baguette" });

    // Articles, listes et historique (0.5.0, complétés en 0.5.1) : tous les modules ont des exemples.
    const product = (name, fields) => core.save(folder, "products", core.create({ name, ...fields, demo: true }));
    const ean13 = (digits) => ({ value: ean(digits), format: "EAN_13" });
    const milk = await product("Lait demi-écrémé", { brand: "Ferme du Val", category: "Crèmerie", barcode: ean13("200000000101"), storeId: supermarket.id });
    const pasta = await product("Pâtes", { brand: "Grano", category: "Épicerie", barcode: ean13("200000000102"), storeId: supermarket.id });
    const coffee = await product("Café moulu", { brand: "Arabica d'or", category: "Épicerie", barcode: ean13("200000000103") });
    const apples = await product("Pommes", { category: "Fruits et légumes", defaultUnit: "kg", storeId: supermarket.id });
    const bread = await product("Pain de mie", { category: "Boulangerie", storeId: bakery.id });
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
    }
  }

  function hasDemoData(snapshot) {
    return (
      ["cards", "stores", "products"].some((dir) => core.active(snapshot[dir]).some((o) => o.demo)) ||
      core.activeLists(snapshot).concat(core.archivedLists(snapshot)).some((l) => l.demo) ||
      snapshot.conflicts.some((c) => core.conflictOrigin(c).device === DEMO_DEVICE)
    );
  }

  async function removeDemoData(folder, snapshot, deviceId) {
    for (const dir of ["cards", "stores", "products"]) {
      for (const o of core.active(snapshot[dir]).filter((o) => o.demo)) await core.remove(folder, dir, o);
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
