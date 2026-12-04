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

  /** Données de démonstration, identiques à celles de l'application Android (DemoData.kt). */
  async function addDemoData(folder) {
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
    await card({
      name: "Médiathèque",
      barcode: { value: "https://example.org/carte/88213", format: "QR_CODE" },
      color: "#7B1FA2",
      notes: "Prêt de 10 documents",
    });
    await card({ name: "Pharmacie des Halles", barcode: { value: ean("9638507"), format: "EAN_8" }, color: "#388E3C" });
    await card({ name: "Boulangerie Martin", storeId: bakery.id, cardNumber: "0815", color: "#F57C00", notes: "10 tampons = 1 baguette" });

    // Articles et liste de courses (0.5.0).
    const product = (name, fields) => core.save(folder, "products", core.create({ name, ...fields, demo: true }));
    const ean13 = (digits) => ({ value: ean(digits), format: "EAN_13" });
    const milk = await product("Lait demi-écrémé", { category: "Crèmerie", barcode: ean13("200000000101"), storeId: supermarket.id });
    const pasta = await product("Pâtes", { category: "Épicerie", barcode: ean13("200000000102"), storeId: supermarket.id });
    const coffee = await product("Café moulu", { category: "Épicerie", barcode: ean13("200000000103") });
    const apples = await product("Pommes", { category: "Fruits et légumes", defaultUnit: "kg", storeId: supermarket.id });
    await product("Pain de mie", { category: "Boulangerie", storeId: bakery.id });
    await product("Ampoules LED", { category: "Bricolage", barcode: ean13("200000000104"), storeId: diy.id });
    const list = await core.saveList(folder, core.create({ name: "Courses de la semaine", storeId: supermarket.id, demo: true }));
    const items = [
      { productId: milk.id, quantity: 2 },
      { productId: apples.id, quantity: 1.5, unit: "kg" },
      { productId: pasta.id },
      { productId: coffee.id, notes: "Arabica" },
      { name: "Piles AA", quantity: 4 },
    ];
    for (const item of items) await core.save(folder, `lists/${list.id}`, core.create({ ...item, demo: true }));
  }

  function hasDemoData(snapshot) {
    return (
      ["cards", "stores", "products"].some((dir) => core.active(snapshot[dir]).some((o) => o.demo)) ||
      core.activeLists(snapshot).concat(core.archivedLists(snapshot)).some((l) => l.demo)
    );
  }

  async function removeDemoData(folder, snapshot) {
    for (const dir of ["cards", "stores", "products"]) {
      for (const o of core.active(snapshot[dir]).filter((o) => o.demo)) await core.remove(folder, dir, o);
    }
    for (const l of core.activeLists(snapshot).concat(core.archivedLists(snapshot)).filter((l) => l.demo)) {
      await core.saveList(folder, { ...l, deletedAt: core.now() });
    }
  }

  const api = { parseCsv, acceptsLoyaltyCard, parseLoyaltyCard, importLoyaltyCard, argbToHex, ean, addDemoData, hasDemoData, removeDemoData };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.MarkGoTools = api;
})(typeof globalThis !== "undefined" ? globalThis : this);
