/*
 * MarkGo — page web (lecture seule en 0.3).
 * Construit le DOM avec textContent uniquement : aucune donnée du dossier n'est interprétée comme du HTML.
 */
(function () {
  "use strict";

  // Doit rester égal au fichier VERSION à la racine du dépôt (vérifié par la CI).
  const VERSION = "0.3.0";

  const core = window.MarkGoCore;
  const fsa = window.MarkGoFolder;
  const $ = (id) => document.getElementById(id);

  let folder = null; // adaptateur du dossier courant
  let snapshot = null;
  let readOnlySchema = false;
  const photoUrls = [];

  // --- Petits utilitaires DOM ---

  function el(tag, attrs, ...children) {
    const node = document.createElement(tag);
    for (const [k, v] of Object.entries(attrs || {})) {
      if (v == null || v === false) continue;
      if (k === "class") node.className = v;
      else if (k.startsWith("on")) node.addEventListener(k.slice(2), v);
      else node.setAttribute(k, v === true ? "" : v);
    }
    for (const child of children.flat()) {
      if (child == null || child === false) continue;
      node.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
    return node;
  }

  function show(id) {
    for (const s of ["start", "unsupported", "content"]) $(s).hidden = s !== id;
    $("top-actions").hidden = id !== "content";
  }

  function plural(n, one, many) {
    return `${n} ${n > 1 ? many : one}`;
  }

  /** Couleur `#RRGGBB` valide, ou null. */
  function color(hex) {
    return typeof hex === "string" && /^#[0-9a-f]{6}$/i.test(hex) ? hex : null;
  }

  function textOn(hex) {
    const n = parseInt(hex.slice(1), 16);
    const lum = (0.2126 * ((n >> 16) & 255) + 0.7152 * ((n >> 8) & 255) + 0.0722 * (n & 255)) / 255;
    return lum > 0.6 ? "#000" : "#fff";
  }

  function badge(name, hex, big) {
    const b = el("div", { class: big ? "badge big" : "badge", "aria-hidden": "true" }, (name.trim()[0] || "?").toUpperCase());
    const c = color(hex);
    if (c) {
      b.style.background = c;
      b.style.color = textOn(c);
    }
    return b;
  }

  // --- Ouverture du dossier ---

  async function start() {
    $("version").textContent = VERSION;
    if (!fsa.supported) return show("unsupported");
    show("start");
    const saved = await fsa.savedHandle();
    if (saved) {
      const btn = $("btn-reopen");
      btn.textContent = `Rouvrir « ${saved.name} »`;
      btn.hidden = false;
      btn.onclick = async () => {
        try {
          if (await fsa.reopen(saved)) await useFolder(fsa.adapter(saved));
          else startError("Accès au dossier refusé.");
        } catch (e) {
          startError(e.message);
        }
      };
      $("btn-pick").classList.remove("primary");
    }
  }

  async function pick() {
    try {
      await useFolder(fsa.adapter(await fsa.pick()));
    } catch (e) {
      if (e.name !== "AbortError") startError(e.message);
    }
  }

  function startError(message) {
    const p = $("start-error");
    p.textContent = message;
    p.hidden = false;
  }

  /** Point d'entrée commun, aussi utilisé par les tests de la page avec un dossier simulé. */
  async function useFolder(adapter) {
    const status = await core.folderStatus(adapter);
    if (status.kind === "empty" || status.kind === "notMarkGo") {
      show("start");
      return startError(`« ${adapter.name} » n'est pas un dossier MarkGo (markgo.json absent). Choisissez le dossier synchronisé avec votre téléphone.`);
    }
    if (status.kind === "invalid") {
      show("start");
      return startError(status.message);
    }
    folder = adapter;
    readOnlySchema = status.readOnly;
    $("folder-name").textContent = adapter.name;
    await refresh();
  }

  async function refresh() {
    snapshot = await core.load(folder);
    photoUrls.splice(0).forEach((u) => URL.revokeObjectURL(u));
    render();
    show("content");
  }

  // --- Rendu ---

  function render() {
    renderBanners();
    renderCards();
    renderStores();
    renderLists();
  }

  function renderBanners() {
    const box = $("banners");
    box.replaceChildren();
    if (readOnlySchema) {
      box.append(el("div", { class: "banner" }, "Ce dossier a été créé par une version plus récente de MarkGo. Certaines informations peuvent manquer : mettez la page à jour."));
    }
    if (snapshot.conflicts.length) {
      box.append(
        el(
          "div",
          { class: "banner" },
          `${plural(snapshot.conflicts.length, "conflit", "conflits")} de synchronisation Syncthing. La version la plus récente est affichée ; les fichiers de conflit sont conservés.`,
          el("ul", {}, snapshot.conflicts.map((c) => el("li", {}, c.copy))),
        ),
      );
    }
    if (snapshot.problems.length) {
      box.append(
        el(
          "div",
          { class: "banner" },
          `${plural(snapshot.problems.length, "fichier illisible ignoré", "fichiers illisibles ignorés")} :`,
          el("ul", {}, snapshot.problems.map((p) => el("li", {}, `${p.path} : ${p.message}`))),
        ),
      );
    }
  }

  function cardSubtitle(card) {
    const store = core.ref(snapshot.stores, card.storeId);
    return [store && store.name, card.cardNumber || (card.barcode && card.barcode.value)].filter(Boolean).join(" · ");
  }

  function renderCards() {
    const all = core.sortedCards(snapshot);
    $("count-cards").textContent = `(${all.length})`;
    const query = $("card-search").value.trim().toLocaleLowerCase("fr");
    const cards = query
      ? all.filter((c) => [c.name, cardSubtitle(c), c.notes].join(" ").toLocaleLowerCase("fr").includes(query))
      : all;
    const box = $("cards");
    box.replaceChildren();
    if (!cards.length) {
      box.append(el("p", { class: "empty" }, query ? "Aucune carte ne correspond." : "Aucune carte dans ce dossier."));
      return;
    }
    for (const card of cards) {
      box.append(
        el(
          "button",
          { type: "button", class: "tile", onclick: () => openCard(card) },
          badge(card.name, card.color),
          el(
            "div",
            { class: "info" },
            el(
              "div",
              { class: "name" },
              card.name,
              card.favorite && el("span", { class: "star", title: "Favori" }, "★"),
              card.demo && el("span", { class: "tag" }, "Démo"),
            ),
            el("div", { class: "sub" }, cardSubtitle(card)),
          ),
        ),
      );
    }
  }

  function field(label, value) {
    if (value == null || String(value).trim() === "") return null;
    return el("div", { class: "field" }, el("div", { class: "label" }, label), el("div", { class: "value" }, value));
  }

  async function photo(hash, alt) {
    if (!hash || !snapshot.photos.has(hash) || !folder.readBlob) return null;
    const blob = await folder.readBlob(`photos/${hash}.jpg`);
    if (!blob) return null;
    const url = URL.createObjectURL(blob);
    photoUrls.push(url);
    return el("img", { src: url, alt });
  }

  async function openCard(card) {
    const store = core.ref(snapshot.stores, card.storeId);
    const account = card.account || {};
    const known = card.barcode && core.BARCODE_FORMATS.includes(card.barcode.format);
    const detail = $("card-detail");
    detail.replaceChildren(
      el(
        "div",
        { class: "detail-head" },
        badge(card.name, card.color, true),
        el("div", {}, el("h2", {}, card.name), store && el("div", { class: "sub" }, store.name)),
      ),
      card.barcode &&
        el(
          "div",
          { class: "barcode-box" },
          el("div", { class: "label" }, "Code-barres"),
          el("div", { class: "value" }, card.barcode.value),
          el("div", { class: "sub" }, known ? card.barcode.format : `Format inconnu (${card.barcode.format})`),
        ),
      field("Numéro de carte", card.cardNumber),
      field("Identifiant du compte", account.login),
      field("Adresse du site", account.url),
      field("Notes sur le compte", account.notes),
      field("Notes", card.notes),
      field("Favori", card.favorite ? "Oui" : null),
    );
    $("card-dialog").showModal();
    const imgs = (await Promise.all([photo(card.photoFront, "Recto"), photo(card.photoBack, "Verso")])).filter(Boolean);
    if (imgs.length) detail.append(el("div", { class: "photos" }, imgs));
  }

  function renderStores() {
    const stores = core.active(snapshot.stores).sort((a, b) => a.name.localeCompare(b.name, "fr"));
    $("count-stores").textContent = `(${stores.length})`;
    const cardsByStore = new Map();
    for (const c of core.active(snapshot.cards)) {
      if (c.storeId) cardsByStore.set(c.storeId, (cardsByStore.get(c.storeId) || 0) + 1);
    }
    const box = $("stores");
    box.replaceChildren();
    if (!stores.length) return box.append(el("p", { class: "empty" }, "Aucun magasin dans ce dossier."));
    for (const s of stores) {
      const n = cardsByStore.get(s.id) || 0;
      box.append(
        el(
          "div",
          { class: "row" },
          el("div", { class: "name" }, s.name, s.demo && " ", s.demo && el("span", { class: "tag" }, "Démo")),
          el("div", { class: "sub" }, [s.address, n ? plural(n, "carte", "cartes") : null].filter(Boolean).join(" · ")),
          s.notes && el("div", { class: "sub" }, s.notes),
        ),
      );
    }
  }

  function quantity(item) {
    if (item.quantity == null && !item.unit) return null;
    const q = item.quantity == null ? 1 : item.quantity;
    return [String(q).replace(".", ","), item.unit].filter(Boolean).join(" ");
  }

  function listBlock(meta) {
    const entry = snapshot.lists.get(meta.id);
    const items = [...entry.items.values()]
      .filter((i) => !core.isDeleted(i))
      .sort((a, b) => Date.parse(a.createdAt) - Date.parse(b.createdAt));
    const store = core.ref(snapshot.stores, meta.storeId);
    const done = items.filter((i) => i.checked).length;
    return el(
      "div",
      { class: "list" },
      el("h3", {}, meta.name),
      el("div", { class: "sub" }, [store && store.name, `${done} / ${items.length} pris`].filter(Boolean).join(" · ")),
      items.length
        ? el(
            "ul",
            {},
            items.map((item) =>
              el(
                "li",
                { class: item.checked ? "checked" : null },
                el("input", { type: "checkbox", checked: item.checked === true, disabled: true, "aria-label": "Pris" }),
                el("span", { class: "label" }, core.itemName(snapshot, item)),
                quantity(item) && el("span", { class: "qty" }, quantity(item)),
                item.notes && el("span", { class: "qty" }, `(${item.notes})`),
              ),
            ),
          )
        : el("p", { class: "empty" }, "Liste vide."),
    );
  }

  function renderLists() {
    const lists = core.activeLists(snapshot).sort((a, b) => a.name.localeCompare(b.name, "fr"));
    const archived = core.archivedLists(snapshot);
    $("count-lists").textContent = `(${lists.length})`;
    const box = $("lists");
    box.replaceChildren();
    if (!lists.length) box.append(el("p", { class: "empty" }, "Aucune liste de courses en cours."));
    lists.forEach((l) => box.append(listBlock(l)));
    if (archived.length) {
      box.append(el("details", { class: "archived" }, el("summary", {}, `Listes archivées (${archived.length})`), archived.map(listBlock)));
    }
  }

  // --- Événements ---

  $("btn-pick").addEventListener("click", pick);
  $("btn-change").addEventListener("click", pick);
  $("btn-refresh").addEventListener("click", () => refresh());
  $("card-search").addEventListener("input", renderCards);
  document.addEventListener("visibilitychange", () => {
    // Syncthing a pu modifier le dossier pendant que l'onglet était caché.
    if (document.visibilityState === "visible" && folder) refresh();
  });
  for (const tab of document.querySelectorAll(".tabs button")) {
    tab.addEventListener("click", () => {
      for (const t of document.querySelectorAll(".tabs button")) t.setAttribute("aria-selected", String(t === tab));
      for (const name of ["cards", "stores", "lists"]) $(`tab-${name}`).hidden = name !== tab.dataset.tab;
    });
  }

  window.MarkGoApp = { useFolder, VERSION };
  start();
})();
