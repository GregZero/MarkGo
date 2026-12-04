/*
 * MarkGo — page web.
 * Construit le DOM avec textContent uniquement : aucune donnée du dossier n'est interprétée comme du HTML.
 */
(function () {
  "use strict";

  // Doit rester égal au fichier VERSION à la racine du dépôt (vérifié par la CI).
  const VERSION = "0.4.5";

  const core = window.MarkGoCore;
  const tools = window.MarkGoTools;
  const fsa = window.MarkGoFolder;
  const $ = (id) => document.getElementById(id);

  let folder = null; // adaptateur du dossier courant
  let snapshot = null;
  let readOnly = false;
  const photoUrls = new Map(); // chemin de photo (ou clé « pending: ») -> URL d'objet
  const pendingPhotos = new Map(); // clé « pending: » -> octets JPEG pas encore enregistrés

  const CARD_COLORS = [
    "#D32F2F", "#C2185B", "#7B1FA2", "#303F9F", "#1976D2", "#0097A7",
    "#388E3C", "#AFB42B", "#F57C00", "#5D4037", "#455A64", "#212121",
  ];

  // Noms bwip-js des formats MarkGo (ZXing).
  const BWIP = {
    QR_CODE: "qrcode", EAN_13: "ean13", EAN_8: "ean8", UPC_A: "upca", UPC_E: "upce",
    CODE_128: "code128", CODE_39: "code39", CODE_93: "code93", CODABAR: "rationalizedCodabar",
    ITF: "interleaved2of5", DATA_MATRIX: "datamatrix", PDF_417: "pdf417", AZTEC: "azteccode",
  };

  // --- Petits utilitaires DOM ---

  function el(tag, attrs, ...children) {
    const node = document.createElement(tag);
    for (const [k, v] of Object.entries(attrs || {})) {
      if (v == null || v === false) continue;
      if (k === "class") node.className = v;
      else if (k.startsWith("on")) node.addEventListener(k.slice(2), v);
      else if (k === "value") node.value = v;
      else node.setAttribute(k, v === true ? "" : v);
    }
    for (const child of children.flat(Infinity)) {
      if (child == null || child === false) continue;
      node.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
    return node;
  }

  /** Remplace le contenu d'un nœud en ignorant les enfants vides (null, false, ""). */
  function fill(node, ...children) {
    node.replaceChildren(...children.filter((c) => c != null && c !== false && c !== ""));
  }

  function show(id) {
    for (const s of ["start", "unsupported", "content"]) $(s).hidden = s !== id;
    $("top-actions").hidden = id !== "content";
  }

  function plural(n, one, many) {
    return `${n} ${n > 1 ? many : one}`;
  }

  function color(hex) {
    return typeof hex === "string" && /^#[0-9a-f]{6}$/i.test(hex) ? hex : null;
  }

  // Icônes en contour (0.4.2), même dessin qu'Android (Icons.kt) : repère de 80 de haut, trait de 4.
  const SVG = "http://www.w3.org/2000/svg";
  const ICON_SHAPES = {
    card: { width: 100, letterY: 49, fills: ["M12 0 H88 A12 12 0 0 1 100 12 V68 A12 12 0 0 1 88 80 H12 A12 12 0 0 1 0 68 V12 A12 12 0 0 1 12 0 Z"], paths: ["M12 0 H88 A12 12 0 0 1 100 12 V68 A12 12 0 0 1 88 80 H12 A12 12 0 0 1 0 68 V12 A12 12 0 0 1 12 0 Z", "M0 18 H100"] },
    store: { width: 100, letterY: 51, fills: ["M0 22 L15 0 H85 L100 22 Z", "M7 22 V80 H93 V22 Z"], paths: ["M0 22 L15 0 H85 L100 22 Z", "M7 22 V80 H93 V22"] },
    list: { width: 82, letterY: 54, fills: ["M0 0 H62 L82 20 V80 H0 Z"], paths: ["M0 0 H62 L82 20 V80 H0 Z", "M62 0 V20 H82", "M10 16 l5 5 l10 -10", "M32 16 H50"] },
  };

  // Zone de la photo d'icône et largeur utile du texte, par forme (mêmes valeurs qu'Android, Icons.kt).
  const ICON_INNER = {
    card: { x: 8, y: 25, w: 84, h: 48 },
    store: { x: 14, y: 28, w: 72, h: 46 },
    list: { x: 8, y: 27, w: 66, h: 46 },
  };
  let clipId = 0;
  const ICON_DIRS = { card: "cards", store: "stores", list: "lists" };

  /** Taille de police selon la longueur du texte, pour qu'il tienne dans la largeur utile. */
  function iconFontSize(label, width) {
    const count = typeof Intl !== "undefined" && Intl.Segmenter
      ? [...new Intl.Segmenter("fr", { granularity: "grapheme" }).segment(label)].length
      : Array.from(label).length;
    return Math.min(34, Math.floor((0.9 * width) / (count * 0.62)));
  }

  /**
   * Icône en contour d'un objet ({ id, name, color, textColor, bgColor, iconText }) : trait de sa couleur,
   * puis sa petite photo, sinon son texte (initiale par défaut) dans la couleur de la lettre.
   */
  function icon(kind, obj, height) {
    const shape = ICON_SHAPES[kind];
    const inner = ICON_INNER[kind];
    const h = height || 40;
    const svg = document.createElementNS(SVG, "svg");
    svg.setAttribute("viewBox", `-2 -2 ${shape.width + 4} 84`);
    svg.setAttribute("width", String(Math.round((h * (shape.width + 4)) / 84)));
    svg.setAttribute("height", String(h));
    svg.setAttribute("class", "icon");
    svg.setAttribute("aria-hidden", "true");
    const stroke = color(obj.color) || "currentColor";
    const fill = color(obj.bgColor);
    if (fill) {
      for (const d of shape.fills) {
        const path = document.createElementNS(SVG, "path");
        path.setAttribute("d", d);
        path.setAttribute("fill", fill);
        svg.append(path);
      }
    }
    for (const d of shape.paths) {
      const path = document.createElementNS(SVG, "path");
      path.setAttribute("d", d);
      path.setAttribute("fill", "none");
      path.setAttribute("stroke", stroke);
      path.setAttribute("stroke-width", "4");
      path.setAttribute("stroke-linecap", "round");
      path.setAttribute("stroke-linejoin", "round");
      svg.append(path);
    }
    const label = core.iconLabel(obj.name, obj.iconText);
    const text = document.createElementNS(SVG, "text");
    text.setAttribute("x", String(shape.width / 2));
    text.setAttribute("y", String(shape.letterY));
    text.setAttribute("text-anchor", "middle");
    text.setAttribute("dominant-baseline", "central");
    text.setAttribute("font-size", String(iconFontSize(label, inner.w)));
    text.setAttribute("font-weight", "700");
    text.setAttribute("fill", color(obj.textColor) || stroke);
    text.textContent = label;
    svg.append(text);
    // Photo d'icône : celle du dossier (§ 7), ou obj.iconSrc pendant la modification (null : retirée).
    const src = obj.iconSrc !== undefined ? obj.iconSrc : snapshot && obj.id ? core.photo(snapshot, ICON_DIRS[kind], obj.id, "icon") : null;
    if (src) {
      // La photo remplace le texte une fois chargée.
      photoUrl(src).then((url) => {
        if (!url) return;
        const id = `icon-clip-${++clipId}`;
        const clip = document.createElementNS(SVG, "clipPath");
        clip.setAttribute("id", id);
        const rect = document.createElementNS(SVG, "rect");
        for (const [k, v] of Object.entries({ x: inner.x, y: inner.y, width: inner.w, height: inner.h, rx: 6 })) rect.setAttribute(k, String(v));
        clip.append(rect);
        const image = document.createElementNS(SVG, "image");
        for (const [k, v] of Object.entries({ x: inner.x, y: inner.y, width: inner.w, height: inner.h })) image.setAttribute(k, String(v));
        image.setAttribute("href", url);
        image.setAttribute("preserveAspectRatio", "xMidYMid slice");
        image.setAttribute("clip-path", `url(#${id})`);
        text.remove();
        svg.append(clip, image);
      });
    }
    return svg;
  }

  /** Message bref en bas de l'écran (résultat d'import, erreur…). */
  function toast(message, isError) {
    const t = $("toast");
    t.textContent = message;
    t.className = isError ? "toast error" : "toast";
    t.hidden = false;
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => (t.hidden = true), isError ? 8000 : 5000);
  }

  /** Exécute une écriture, signale l'erreur éventuelle, puis relit le dossier. */
  async function write(action) {
    try {
      await action();
    } catch (e) {
      toast(`Impossible d'enregistrer : ${e.message}`, true);
    }
    await refresh();
  }

  // --- Codes-barres et photos ---

  /** Code dessiné par bwip-js sur fond blanc, ou null si impossible (format inconnu, valeur invalide). */
  function barcodeCanvas(barcode) {
    const bcid = BWIP[barcode.format];
    if (!bcid || !window.bwipjs) return null;
    const canvas = document.createElement("canvas");
    const twoD = ["qrcode", "datamatrix", "azteccode"].includes(bcid);
    try {
      window.bwipjs.toCanvas(canvas, {
        bcid,
        text: barcode.value,
        scale: 3,
        height: twoD ? undefined : 18,
        paddingwidth: 8,
        paddingheight: 8,
        backgroundcolor: "FFFFFF",
      });
      return canvas;
    } catch (e) {
      return null;
    }
  }

  function barcodeBox(barcode) {
    const canvas = barcodeCanvas(barcode);
    return el(
      "div",
      { class: "barcode-box" },
      canvas || el("div", { class: "sub" }, `Code ${barcode.format} impossible à dessiner : valeur affichée en texte.`),
      el("div", { class: canvas ? "value small" : "value" }, barcode.value),
      canvas && el("div", { class: "sub" }, barcode.format),
    );
  }

  /** URL d'affichage d'une photo du dossier (chemin) ou d'une photo choisie mais pas encore enregistrée. */
  async function photoUrl(key) {
    if (!key) return null;
    if (photoUrls.has(key)) return photoUrls.get(key);
    if (!snapshot.photos.has(key)) return null;
    const blob = await folder.readBlob(key);
    if (!blob) return null;
    const url = URL.createObjectURL(blob);
    photoUrls.set(key, url);
    return url;
  }

  /** Garde une photo préparée en mémoire jusqu'à l'enregistrement de la fiche ; renvoie sa clé. */
  function stagePhoto(bytes) {
    const key = `pending:${crypto.randomUUID()}`;
    pendingPhotos.set(key, bytes);
    photoUrls.set(key, URL.createObjectURL(new Blob([bytes], { type: "image/jpeg" })));
    return key;
  }

  /** Applique les photos modifiées d'une fiche ({ slot: chemin, clé « pending: » ou null }) après son enregistrement. */
  async function applyPhotos(dir, id, photos) {
    for (const [slot, value] of Object.entries(photos)) {
      const target = core.photoPath(dir, id, slot);
      if (value === target) continue;
      if (value && pendingPhotos.has(value)) {
        await core.savePhoto(folder, target, pendingPhotos.get(value));
        pendingPhotos.delete(value);
      } else if (!value && snapshot.photos.has(target)) {
        await core.deletePhoto(folder, target);
      }
    }
  }


  /** Prépare une photo (DATA_FORMAT.md § 7) : orientation appliquée, 1280 px max, JPEG 80, sans EXIF. */
  async function preparePhoto(file, maxSide) {
    const bitmap = await createImageBitmap(file, { imageOrientation: "from-image" });
    const scale = Math.min(1, (maxSide || 1280) / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement("canvas");
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    canvas.getContext("2d").drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    const blob = await new Promise((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.8));
    return new Uint8Array(await blob.arrayBuffer());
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
    let status = await core.folderStatus(adapter);
    if (status.kind === "empty") {
      await core.initialize(adapter);
      status = await core.folderStatus(adapter);
    }
    if (status.kind === "notMarkGo") {
      show("start");
      return startError(
        `« ${adapter.name} » n'est pas un dossier MarkGo (markgo.json absent). Choisissez le dossier synchronisé avec votre téléphone, ou un dossier vide pour commencer.`,
      );
    }
    if (status.kind === "invalid") {
      show("start");
      return startError(status.message);
    }
    if (status.needsMigration && !status.readOnly) {
      const moved = await core.migrate(adapter);
      if (moved) toast(`${plural(moved, "photo rangée à côté de sa fiche", "photos rangées à côté de leur fiche")} (nouveau format du dossier).`);
    }
    folder = adapter;
    readOnly = status.readOnly;
    document.body.classList.toggle("readonly", readOnly);
    $("folder-name").textContent = adapter.name;
    await refresh();
  }

  async function refresh() {
    snapshot = await core.load(folder);
    photoUrls.forEach((u) => URL.revokeObjectURL(u));
    photoUrls.clear();
    render();
    show("content");
  }

  // --- Rendu ---

  function render() {
    renderBanners();
    renderCards();
    renderStores();
    renderLists();
    $("menu-demo-remove").hidden = !tools.hasDemoData(snapshot);
    const trash = [...snapshot.cards.values(), ...snapshot.stores.values()].filter(core.isDeleted).length;
    $("menu-trash").textContent = trash ? `Corbeille (${trash})` : "Corbeille";
  }

  function renderBanners() {
    const box = $("banners");
    box.replaceChildren();
    if (readOnly) {
      box.append(el("div", { class: "banner" }, "Ce dossier a été créé par une version plus récente de MarkGo. Lecture seule : mettez la page à jour pour modifier."));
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
    return [card.demo && "Démo", store && store.name, card.cardNumber || (card.barcode && card.barcode.value)].filter(Boolean).join(" · ");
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
          { type: "button", class: "tile", onclick: () => openCard(card.id) },
          icon("card", card),
          el(
            "div",
            { class: "info" },
            el("div", { class: "name" }, card.name, card.favorite && el("span", { class: "star", title: "Favori" }, "★")),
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

  // --- Fiche d'une carte ---

  async function openCard(id) {
    const card = snapshot.cards.get(id);
    if (!card || core.isDeleted(card)) return;
    const store = core.ref(snapshot.stores, card.storeId);
    const account = card.account || {};
    const detail = $("card-detail");
    let confirmDelete = false;
    const deleteBtn = el("button", { type: "button", class: "danger edit-only" }, "Supprimer");
    deleteBtn.addEventListener("click", async () => {
      if (!confirmDelete) {
        confirmDelete = true;
        deleteBtn.textContent = "Confirmer la suppression";
        return;
      }
      $("card-dialog").close();
      await write(() => core.remove(folder, "cards", card));
    });
    fill(
      detail,
      el(
        "div",
        { class: "detail-head" },
        icon("card", card, 56),
        el("div", {}, el("h2", {}, card.name), store && el("div", { class: "sub" }, store.name)),
      ),
      card.barcode && barcodeBox(card.barcode),
      card.barcode && el("button", { type: "button", class: "wide", onclick: () => fullscreenBarcode(card) }, "Afficher en grand pour la caisse"),
      field("Numéro de carte", card.cardNumber),
      field("Identifiant du compte", account.login),
      field("Adresse du site", account.url),
      field("Notes sur le compte", account.notes),
      field("Notes", card.notes),
      el("div", { class: "photos", id: "detail-photos" }),
      el(
        "div",
        { class: "dialog-actions edit-only" },
        el(
          "button",
          {
            type: "button",
            onclick: async () => {
              $("card-dialog").close();
              await write(() => core.save(folder, "cards", { ...card, favorite: !card.favorite }));
            },
          },
          card.favorite ? "★ Retirer des favoris" : "☆ Ajouter aux favoris",
        ),
        el("button", { type: "button", class: "primary", onclick: () => ($("card-dialog").close(), editCard(card)) }, "Modifier"),
        deleteBtn,
      ),
    );
    $("card-dialog").showModal();
    for (const [slot, alt] of [["front", "Recto"], ["back", "Verso"]]) {
      const url = await photoUrl(core.photo(snapshot, "cards", card.id, slot));
      if (url) $("detail-photos").append(el("img", { src: url, alt }));
    }
  }

  function fullscreenBarcode(card) {
    // Le dialogue modal passe au-dessus de tout : on le ferme pendant l'affichage plein écran.
    $("card-dialog").close();
    const box = $("fullscreen");
    fill(
      box,
      el("div", { class: "fs-name" }, card.name),
      barcodeBox(card.barcode),
      card.cardNumber && el("div", { class: "fs-number" }, card.cardNumber),
      el("div", { class: "sub" }, "Cliquez ou appuyez sur Échap pour fermer"),
    );
    box.hidden = false;
    const close = () => {
      box.hidden = true;
      document.removeEventListener("keydown", onKey);
      openCard(card.id);
    };
    const onKey = (e) => e.key === "Escape" && close();
    box.onclick = close;
    document.addEventListener("keydown", onKey);
  }

  // --- Édition d'une carte ---

  function input(label, name, value, attrs) {
    return el("label", { class: "input" }, el("span", {}, label), el("input", { name, value: value || "", ...attrs }));
  }

  function textarea(label, name, value) {
    return el("label", { class: "input" }, el("span", {}, label), el("textarea", { name, rows: 3 }, value || ""));
  }

  function storeOptions(selectedId) {
    const stores = core.active(snapshot.stores).sort((a, b) => a.name.localeCompare(b.name, "fr"));
    return [
      el("option", { value: "" }, "Aucun magasin"),
      ...stores.map((s) => el("option", { value: s.id, selected: s.id === selectedId }, s.name)),
      el("option", { value: "__new__" }, "Nouveau magasin…"),
    ];
  }

  function colorPicker(current, onChange, noneTitle) {
    let selected = color(current);
    const row = el("div", { class: "swatches" });
    const paint = () => {
      for (const b of row.children) b.classList.toggle("selected", (b.dataset.color || null) === selected);
    };
    row.append(el("button", { type: "button", class: "swatch none", "data-color": "", title: noneTitle || "Aucune couleur", onclick: () => ((selected = null), paint(), onChange(null)) }, "∅"));
    for (const c of CARD_COLORS) {
      const b = el("button", { type: "button", class: "swatch", "data-color": c, title: c, onclick: () => ((selected = c), paint(), onChange(c)) });
      b.style.background = c;
      row.append(b);
    }
    paint();
    return row;
  }

  /** Aperçu de l'icône et choix des couleurs du contour et de la lettre ; met à jour draft.color et draft.textColor. */
  function iconColors(kind, draft, form) {
    const preview = el("div", { class: "icon-preview" });
    const paint = () => {
      const val = (n) => {
        const input = form.elements.namedItem(n);
        return input ? input.value : null;
      };
      preview.replaceChildren(icon(kind, { ...draft, name: val("name") || draft.name || "?", iconText: val("iconText"), iconSrc: draft.photos.icon }, 48));
    };
    form.addEventListener("input", paint);
    setTimeout(paint);
    return [
      el("h3", {}, "Icône"),
      el(
        "div",
        { class: "icon-row" },
        preview,
        el(
          "label",
          { class: "input grow" },
          el("span", {}, "Texte de l'icône (vide : initiale)"),
          el("input", { name: "iconText", value: draft.iconText || "", maxlength: 12, placeholder: core.iconLabel(draft.name || "", null) }),
        ),
        photoSlot("Photo", draft.photos.icon, (h) => ((draft.photos.icon = h), paint()), 256, true),
      ),
      el("div", { class: "label" }, "Couleur du contour"),
      colorPicker(draft.color, (c) => ((draft.color = c), paint())),
      el("div", { class: "label" }, "Couleur du texte (∅ : comme le contour)"),
      colorPicker(draft.textColor, (c) => ((draft.textColor = c), paint()), "Comme le contour"),
      el("div", { class: "label" }, "Couleur de fond (∅ : transparent)"),
      colorPicker(draft.bgColor, (c) => ((draft.bgColor = c), paint()), "Transparent"),
    ];
  }

  function photoSlot(label, hash, onChange, maxSide, small) {
    const preview = el("div", { class: small ? "photo-slot small" : "photo-slot" }, "+");
    const fileInput = el("input", { type: "file", accept: "image/*", hidden: true });
    const removeBtn = el("button", { type: "button", class: "link", hidden: !hash }, "Retirer");
    const paint = async (h) => {
      preview.replaceChildren();
      const url = h && (await photoUrl(h));
      if (url) preview.append(el("img", { src: url, alt: label }));
      else preview.append("+");
      removeBtn.hidden = !h;
    };
    preview.addEventListener("click", () => fileInput.click());
    fileInput.addEventListener("change", async () => {
      const file = fileInput.files[0];
      if (!file) return;
      try {
        const key = stagePhoto(await preparePhoto(file, maxSide));
        onChange(key);
        await paint(key);
      } catch (e) {
        toast(`Photo illisible : ${e.message}`, true);
      }
    });
    removeBtn.addEventListener("click", () => (onChange(null), paint(null)));
    paint(hash);
    return el("div", { class: "photo-field" }, el("div", { class: "label" }, label), preview, fileInput, removeBtn);
  }

  function editCard(card) {
    const isNew = !card;
    const draft = card ? { ...card } : { favorite: false };
    // Photos de la fiche : chemin dans le dossier, clé d'une photo choisie mais pas encore enregistrée, ou null.
    draft.photos = Object.fromEntries(["front", "back", "icon"].map((slot) => [slot, card ? core.photo(snapshot, "cards", card.id, slot) : null]));
    const form = el("form", { method: "dialog", class: "editor" });
    const formats = [...new Set([...core.BARCODE_FORMATS, ...(draft.barcode ? [draft.barcode.format] : [])])];
    const storeSelect = el("select", { name: "storeId" }, storeOptions(draft.storeId));
    const newStore = el("input", { name: "newStore", placeholder: "Nom du nouveau magasin", hidden: true });
    storeSelect.addEventListener("change", () => {
      newStore.hidden = storeSelect.value !== "__new__";
      if (!newStore.hidden) newStore.focus();
    });
    const error = el("p", { class: "error", hidden: true }, "Le nom est obligatoire.");
    form.append(
      el("h2", {}, isNew ? "Nouvelle carte" : "Modifier la carte"),
      input("Nom de la carte", "name", draft.name, { required: true, autofocus: true }),
      el("label", { class: "input" }, el("span", {}, "Magasin"), storeSelect),
      newStore,
      el(
        "div",
        { class: "two" },
        input("Valeur du code-barres", "barcodeValue", draft.barcode && draft.barcode.value),
        el(
          "label",
          { class: "input" },
          el("span", {}, "Format"),
          el("select", { name: "barcodeFormat" }, formats.map((f) => el("option", { value: f, selected: (draft.barcode ? draft.barcode.format : "EAN_13") === f }, f))),
        ),
      ),
      el("p", { class: "hint" }, "Recopiez le numéro sous le code-barres. Le scan se fait depuis l'application Android."),
      input("Numéro de carte", "cardNumber", draft.cardNumber),
      ...iconColors("card", draft, form),
      el(
        "label",
        { class: "check" },
        el("input", { type: "checkbox", name: "favorite", checked: draft.favorite === true }),
        " Favori (affiché en tête de liste)",
      ),
      el(
        "div",
        { class: "two" },
        photoSlot("Recto", draft.photos.front, (h) => (draft.photos.front = h)),
        photoSlot("Verso", draft.photos.back, (h) => (draft.photos.back = h)),
      ),
      el("h3", {}, "Compte en ligne"),
      input("Identifiant", "login", draft.account && draft.account.login, { type: "email" }),
      input("Adresse du site", "url", draft.account && draft.account.url, { type: "url" }),
      textarea("Notes sur le compte", "accountNotes", draft.account && draft.account.notes),
      textarea("Notes", "notes", draft.notes),
      error,
      el(
        "div",
        { class: "dialog-actions" },
        el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Annuler"),
        el("button", { type: "submit", class: "primary" }, "Enregistrer"),
      ),
    );
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const f = new FormData(form);
      const value = (k) => (f.get(k) || "").toString().trim() || null;
      if (!value("name")) {
        error.hidden = false;
        return;
      }
      $("edit-dialog").close();
      await write(async () => {
        let storeId = value("storeId");
        if (storeId === "__new__") {
          storeId = value("newStore") ? (await core.save(folder, "stores", core.create({ name: value("newStore") }))).id : null;
        }
        const barcodeValue = value("barcodeValue");
        const fields = {
          name: value("name"),
          storeId,
          barcode: barcodeValue ? { ...(draft.barcode || {}), value: barcodeValue, format: value("barcodeFormat") } : null,
          cardNumber: value("cardNumber"),
          color: draft.color || null,
          textColor: draft.textColor || null,
          bgColor: draft.bgColor || null,
          iconText: value("iconText"),
          favorite: f.get("favorite") === "on",
          account: { ...(draft.account || {}), login: value("login"), url: value("url"), notes: value("accountNotes") },
          notes: value("notes"),
        };
        const saved = await core.save(folder, "cards", isNew ? core.create(fields) : { ...card, ...fields });
        await applyPhotos("cards", saved.id, draft.photos);
        toast(isNew ? `Carte « ${saved.name} » créée.` : `Carte « ${saved.name} » enregistrée.`);
      });
    });
    $("edit-dialog").replaceChildren(form);
    $("edit-dialog").showModal();
  }

  // --- Magasins ---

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
          "button",
          { type: "button", class: "row tile", onclick: () => !readOnly && editStore(s) },
          icon("store", s),
          el(
            "div",
            { class: "info" },
            el("div", { class: "name" }, s.name),
            el("div", { class: "sub" }, [s.demo && "Démo", s.address, n ? plural(n, "carte", "cartes") : null].filter(Boolean).join(" · ")),
            s.notes && el("div", { class: "sub" }, s.notes),
          ),
        ),
      );
    }
  }

  function editStore(store) {
    const isNew = !store;
    const draft = store ? { ...store } : {};
    draft.photos = { icon: store ? core.photo(snapshot, "stores", store.id, "icon") : null };
    const form = el("form", { method: "dialog", class: "editor" });
    let confirmDelete = false;
    const deleteBtn =
      !isNew &&
      el("button", { type: "button", class: "danger" }, "Supprimer");
    if (deleteBtn) {
      deleteBtn.addEventListener("click", async () => {
        if (!confirmDelete) {
          confirmDelete = true;
          deleteBtn.textContent = "Confirmer la suppression";
          return;
        }
        $("edit-dialog").close();
        await write(() => core.remove(folder, "stores", store));
      });
    }
    form.append(
      el("h2", {}, isNew ? "Nouveau magasin" : "Modifier le magasin"),
      input("Nom du magasin", "name", draft.name, { required: true, autofocus: true }),
      input("Adresse", "address", draft.address),
      ...iconColors("store", draft, form),
      textarea("Notes (horaires, rayons…)", "notes", draft.notes),
      el(
        "div",
        { class: "dialog-actions" },
        deleteBtn,
        el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Annuler"),
        el("button", { type: "submit", class: "primary" }, "Enregistrer"),
      ),
    );
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const f = new FormData(form);
      const value = (k) => (f.get(k) || "").toString().trim() || null;
      if (!value("name")) return;
      $("edit-dialog").close();
      await write(async () => {
        const fields = { name: value("name"), address: value("address"), color: draft.color || null, textColor: draft.textColor || null, bgColor: draft.bgColor || null, iconText: value("iconText"), notes: value("notes") };
        const saved = await core.save(folder, "stores", isNew ? core.create(fields) : { ...store, ...fields });
        await applyPhotos("stores", saved.id, draft.photos);
      });
    });
    $("edit-dialog").replaceChildren(form);
    $("edit-dialog").showModal();
  }

  // --- Listes (lecture seule jusqu'à la 0.5.0) ---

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
      el("div", { class: "list-head" }, icon("list", meta, 32), el("h3", {}, meta.name)),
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
    box.replaceChildren(el("p", { class: "hint" }, "La modification des listes arrive avec la version 0.5.0."));
    if (!lists.length) box.append(el("p", { class: "empty" }, "Aucune liste de courses en cours."));
    lists.forEach((l) => box.append(listBlock(l)));
    if (archived.length) {
      box.append(el("details", { class: "archived" }, el("summary", {}, `Listes archivées (${archived.length})`), archived.map(listBlock)));
    }
  }

  // --- Menu ---

  async function importLoyalty(file) {
    const text = await file.text();
    if (!tools.acceptsLoyaltyCard(text)) return toast("Ce fichier n'est pas un export CSV de Loyalty Card.", true);
    let result;
    await write(async () => {
      result = await tools.importLoyaltyCard(folder, snapshot, text);
    });
    if (result) {
      const parts = [plural(result.imported, "carte importée", "cartes importées")];
      if (result.duplicates) parts.push(`${plural(result.duplicates, "déjà présente", "déjà présentes")}, ignorée${result.duplicates > 1 ? "s" : ""}`);
      if (result.invalid) parts.push(`${plural(result.invalid, "ligne incomplète ignorée", "lignes incomplètes ignorées")}`);
      toast(parts.join(" · "));
    }
  }

  // --- Corbeille (DATA_FORMAT.md § 5.1) ---

  function openTrash() {
    const byDate = (a, b) => Date.parse(b.deletedAt) - Date.parse(a.deletedAt);
    const cards = [...snapshot.cards.values()].filter(core.isDeleted).sort(byDate);
    const stores = [...snapshot.stores.values()].filter(core.isDeleted).sort(byDate);
    const day = (iso) => new Date(iso).toLocaleDateString("fr-FR", { day: "numeric", month: "long", year: "numeric" });
    const row = (kind, dir, obj) =>
      el(
        "div",
        { class: "trash-row" },
        icon(kind, obj, 32),
        el("div", { class: "info" }, el("div", { class: "name" }, obj.name), el("div", { class: "sub" }, `Supprimé le ${day(obj.deletedAt)}`)),
        el(
          "button",
          {
            type: "button",
            onclick: async () => {
              $("edit-dialog").close();
              await write(() => core.restore(folder, dir, obj));
              toast(`« ${obj.name} » restauré.`);
              openTrash();
            },
          },
          "Restaurer",
        ),
      );
    let confirmEmpty = false;
    const emptyBtn = el("button", { type: "button", class: "danger", hidden: !cards.length && !stores.length }, "Vider la corbeille");
    emptyBtn.addEventListener("click", async () => {
      if (!confirmEmpty) {
        confirmEmpty = true;
        emptyBtn.textContent = "Confirmer : effacer définitivement";
        return;
      }
      $("edit-dialog").close();
      let n = 0;
      await write(async () => {
        n = await core.emptyTrash(folder, snapshot);
      });
      toast(`${plural(n, "élément effacé", "éléments effacés")} définitivement.`);
    });
    const box = el(
      "div",
      { class: "editor" },
      el("h2", {}, "Corbeille"),
      el("p", { class: "hint" }, "Les éléments supprimés restent ici, sur tous vos appareils, jusqu'à ce que vous vidiez la corbeille."),
      cards.length ? [el("h3", {}, `Cartes (${cards.length})`), cards.map((c) => row("card", "cards", c))] : null,
      stores.length ? [el("h3", {}, `Magasins (${stores.length})`), stores.map((st) => row("store", "stores", st))] : null,
      !cards.length && !stores.length ? el("p", { class: "empty" }, "La corbeille est vide.") : null,
      el(
        "div",
        { class: "dialog-actions" },
        emptyBtn,
        el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Fermer"),
      ),
    );
    $("edit-dialog").replaceChildren(box);
    $("edit-dialog").showModal();
  }

  // --- Événements ---

  $("btn-pick").addEventListener("click", pick);
  $("btn-change").addEventListener("click", pick);
  $("btn-refresh").addEventListener("click", () => refresh());
  $("btn-new-card").addEventListener("click", () => editCard(null));
  $("btn-new-store").addEventListener("click", () => editStore(null));
  $("card-search").addEventListener("input", renderCards);
  $("menu-import").addEventListener("click", () => $("import-file").click());
  $("import-file").addEventListener("change", async (e) => {
    const file = e.target.files[0];
    e.target.value = "";
    if (file) await importLoyalty(file);
  });
  $("menu-trash").addEventListener("click", openTrash);
  $("menu-demo-add").addEventListener("click", () => write(() => tools.addDemoData(folder)));
  $("menu-demo-remove").addEventListener("click", () => write(() => tools.removeDemoData(folder, snapshot)));
  for (const item of document.querySelectorAll("#menu button")) {
    item.addEventListener("click", () => $("menu").removeAttribute("open"));
  }
  document.addEventListener("visibilitychange", () => {
    // Syncthing a pu modifier le dossier pendant que l'onglet était caché.
    if (document.visibilityState === "visible" && folder && !document.querySelector("dialog[open]")) refresh();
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
