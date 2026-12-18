/*
 * MarkGo — page web.
 * Construit le DOM avec textContent uniquement : aucune donnée du dossier n'est interprétée comme du HTML.
 */
(function () {
  "use strict";

  // Doit rester égal au fichier VERSION à la racine du dépôt (vérifié par la CI).
  const VERSION = "0.6.10";

  const core = window.MarkGoCore;
  const tools = window.MarkGoTools;
  const fsa = window.MarkGoFolder;
  const $ = (id) => document.getElementById(id);

  let folder = null; // adaptateur du dossier courant
  let snapshot = null;
  let history = { purchases: [], cancelled: new Set() };
  let openListId = null; // liste affichée dans l'onglet Listes, sinon la vue d'ensemble
  let readOnly = false;
  const photoUrls = new Map(); // chemin de photo (ou clé « pending: ») -> URL d'objet
  const photoStamps = new Map(); // chemin de photo -> « date:taille » du fichier lu, pour ne recharger que les photos modifiées
  const pendingPhotos = new Map(); // clé « pending: » -> octets JPEG pas encore enregistrés
  /** Côté long d'une photo d'article (DATA_FORMAT.md § 7) : petite vignette, inutile de garder 1280 px. */
  /** Taille des photos enregistrées, choisie sur chaque appareil (0.6.5), comme sur Android. Icônes : 256 px. */
  const PHOTO_SIZES = {
    NORMAL: { label: "Normale", card: 1280, product: 800, quality: 0.8 },
    REDUCED: { label: "Réduite", card: 1024, product: 600, quality: 0.75 },
    SMALL: { label: "Petite", card: 800, product: 400, quality: 0.7 },
  };
  /** Taille de l'interface, choisie sur chaque navigateur (0.7.0), mêmes niveaux que sur Android. */
  const UI_SCALES = {
    SMALL: { label: "Petite", factor: 0.85 },
    NORMAL: { label: "Normale", factor: 1 },
    LARGE: { label: "Grande", factor: 1.15 },
    XLARGE: { label: "Très grande", factor: 1.3 },
  };
  const uiScaleName = () => (UI_SCALES[localStorage.getItem("markgo.uiScale")] ? localStorage.getItem("markgo.uiScale") : "NORMAL");
  /** Agrandit ou réduit toute la page (texte, boutons, marges) : `zoom` est géré par Chromium, seul navigateur pris en charge. */
  const applyUiScale = () => {
    const factor = UI_SCALES[uiScaleName()].factor;
    document.documentElement.style.zoom = factor === 1 ? "" : String(factor);
    document.documentElement.style.setProperty("--zoom", String(factor));
  };
  applyUiScale();
  /** Thème de ce navigateur (0.6.10), comme Réglages › Thème sur Android (sans les couleurs du fond d'écran). */
  const THEME_MODES = { auto: "Automatique (comme le système)", light: "Clair", dark: "Sombre" };
  const ACCENTS = { green: ["Vert", "#2e7d32"], blue: ["Bleu", "#1565c0"], orange: ["Orange", "#9a4a00"], violet: ["Violet", "#6750a4"] };
  const themeMode = () => (THEME_MODES[localStorage.getItem("markgo.theme")] ? localStorage.getItem("markgo.theme") : "auto");
  const accentName = () => (ACCENTS[localStorage.getItem("markgo.accent")] ? localStorage.getItem("markgo.accent") : "green");
  const themeBlack = () => localStorage.getItem("markgo.themeBlack") === "1";
  const applyTheme = () => {
    const root = document.documentElement;
    if (themeMode() === "auto") root.removeAttribute("data-theme");
    else root.setAttribute("data-theme", themeMode());
    root.toggleAttribute("data-black", themeBlack());
    if (accentName() === "green") root.removeAttribute("data-accent");
    else root.setAttribute("data-accent", accentName());
  };
  applyTheme();
  const photoSizeName = () => (PHOTO_SIZES[localStorage.getItem("markgo.photoSize")] ? localStorage.getItem("markgo.photoSize") : "NORMAL");
  const photoSize = () => PHOTO_SIZES[photoSizeName()];
  /** Côté long visé pour une photo du dossier (`<dir>/<id>.<slot>.jpg`). */
  const sideFor = (path) => {
    const slot = path.replace(/\.jpg$/, "").split(".").pop();
    return slot === "icon" ? 256 : slot === "photo" ? photoSize().product : photoSize().card;
  };

  const CARD_COLORS = [
    "#D32F2F", "#C2185B", "#7B1FA2", "#303F9F", "#1976D2", "#0097A7",
    "#388E3C", "#AFB42B", "#F57C00", "#5D4037", "#455A64", "#212121",
    // Blanc et gris (0.6.10, demande de Greg).
    "#FFFFFF", "#9E9E9E",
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
    product: { width: 72, letterY: 40, fills: ["M8 0 H64 A8 8 0 0 1 72 8 V72 A8 8 0 0 1 64 80 H8 A8 8 0 0 1 0 72 V8 A8 8 0 0 1 8 0 Z"], paths: ["M8 0 H64 A8 8 0 0 1 72 8 V72 A8 8 0 0 1 64 80 H8 A8 8 0 0 1 0 72 V8 A8 8 0 0 1 8 0 Z"] },
  };

  // Zone de la photo d'icône et largeur utile du texte, par forme (mêmes valeurs qu'Android, Icons.kt).
  const ICON_INNER = {
    card: { x: 8, y: 25, w: 84, h: 48 },
    store: { x: 14, y: 28, w: 72, h: 46 },
    list: { x: 8, y: 27, w: 66, h: 46 },
    product: { x: 8, y: 8, w: 56, h: 64 },
  };
  let clipId = 0;
  const ICON_DIRS = { card: "cards", store: "stores", list: "lists", product: "products" };
  const ICON_SLOTS = { product: "photo" }; // nom de la photo affichée dans l'icône, « icon » par défaut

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
    const src = obj.iconSrc !== undefined ? obj.iconSrc : snapshot && obj.id ? core.photo(snapshot, ICON_DIRS[kind], obj.id, ICON_SLOTS[kind] || "icon") : null;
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
    let ok = true;
    try {
      await action();
    } catch (e) {
      ok = false;
      toast(friendlyError(e), true);
    }
    await refresh();
    return ok;
  }

  /** Message clair en français pour une erreur d'écriture (File System Access API). */
  function friendlyError(e) {
    switch (e && e.name) {
      case "NotAllowedError":
      case "SecurityError":
        return "Accès au dossier refusé : le navigateur a retiré l'autorisation. Rouvrez le dossier (menu ⋮, Changer de dossier).";
      case "NotFoundError":
        return "Fichier ou dossier introuvable : le dossier MarkGo a peut-être été déplacé ou renommé. Rouvrez-le.";
      case "QuotaExceededError":
        return "Plus de place sur le disque : libérez de l'espace puis réessayez.";
      case "NoModificationAllowedError":
      case "InvalidStateError":
        return "Le fichier est verrouillé ou a changé pendant l'écriture (synchronisation en cours ?). Réessayez.";
      default:
        return `Impossible d'enregistrer : ${(e && e.message) || e}`;
    }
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
    photoStamps.set(key, `${blob.lastModified}:${blob.size}`);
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


  /**
   * Prépare une photo (DATA_FORMAT.md § 7) : orientation appliquée, recadrage éventuel ({ x, y, w, h } en pixels
   * de l'image), côté long réduit à `maxSide` (1280 px par défaut), JPEG à la qualité de la taille choisie, sans EXIF.
   */
  async function preparePhoto(source, maxSide, crop) {
    const bitmap = source instanceof ImageBitmap ? source : await createImageBitmap(source, { imageOrientation: "from-image" });
    const r = crop || { x: 0, y: 0, w: bitmap.width, h: bitmap.height };
    const scale = Math.min(1, (maxSide || 1280) / Math.max(r.w, r.h));
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.round(r.w * scale));
    canvas.height = Math.max(1, Math.round(r.h * scale));
    canvas.getContext("2d").drawImage(bitmap, r.x, r.y, r.w, r.h, 0, 0, canvas.width, canvas.height);
    const blob = await new Promise((resolve) => canvas.toBlob(resolve, "image/jpeg", photoSize().quality));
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
    history = await core.loadHistory(folder);
    await prunePhotoUrls();
    render();
    show("content");
  }

  /**
   * Après une relecture, garde les photos déjà chargées dont le fichier n'a pas changé (0.6.2) ; les autres
   * (effacées, modifiées par un autre appareil, retouchées) seront relues.
   */
  async function prunePhotoUrls() {
    for (const [key, url] of [...photoUrls]) {
      let keep;
      if (key.startsWith("pending:")) keep = pendingPhotos.has(key);
      else if (!snapshot.photos.has(key)) keep = false;
      else {
        const blob = await folder.readBlob(key).catch(() => null);
        keep = !!blob && `${blob.lastModified}:${blob.size}` === photoStamps.get(key);
      }
      if (!keep) {
        URL.revokeObjectURL(url);
        photoUrls.delete(key);
        photoStamps.delete(key);
      }
    }
  }

  // --- Rendu ---

  function render() {
    renderBanners();
    renderCards();
    renderStores();
    renderProducts();
    renderLists();
    $("menu-demo-remove").hidden = !tools.hasDemoData(snapshot);
    const trash = trashObjects().length;
    $("menu-trash").textContent = trash ? `Corbeille (${trash})` : "Corbeille";
    const issues = snapshot.conflicts.length + snapshot.problems.length + snapshot.ignoredListFolders.length;
    $("menu-problems").textContent = issues ? `Problèmes du dossier (${issues})` : "Problèmes du dossier";
  }

  function renderBanners() {
    const box = $("banners");
    box.replaceChildren();
    if (readOnly) {
      box.append(el("div", { class: "banner" }, "Ce dossier a été créé par une version plus récente de MarkGo. Lecture seule : mettez la page à jour pour modifier."));
    }
    const open = () => el("button", { type: "button", onclick: openProblems }, "Voir et choisir");
    if (snapshot.conflicts.length) {
      box.append(
        el(
          "div",
          { class: "banner" },
          `${plural(snapshot.conflicts.length, "conflit", "conflits")} de synchronisation Syncthing. La version la plus récente est affichée ; les fichiers de conflit sont conservés.`,
          open(),
        ),
      );
    }
    if (snapshot.problems.length) {
      box.append(
        el("div", { class: "banner" }, `${plural(snapshot.problems.length, "fichier illisible ignoré", "fichiers illisibles ignorés")}.`, open()),
      );
    }
  }

  // --- Affichage des listes : Lignes, Grille ou Groupes repliables, pour tous les onglets (0.6.7) ---

  const LAYOUTS = [["rows", "Lignes"], ["grid", "Grille"], ["sections", "Groupes"]];
  /**
   * Un affichage par écran (0.6.8, demande de Greg), mémorisé dans ce navigateur. « Parcourir » garde sa clé de 0.6.6 ;
   * les autres écrans partent de sa valeur tant qu'ils n'ont pas été réglés. Mêmes écrans que sur Android.
   */
  /** Icônes des affichages (mêmes dessins que sur Android). */
  const LAYOUT_ICONS = {
    rows: "M3,5h4v4H3zM9,6h12v2H9zM3,10h4v4H3zM9,11h12v2H9zM3,15h4v4H3zM9,16h12v2H9z",
    grid: "M3,3h8v8H3zM13,3h8v8h-8zM3,13h8v8H3zM13,13h8v8h-8z",
    sections: "M3,4h18v4H3zM6,10h15v2H6zM6,14h15v2H6zM3,18h18v3H3z",
  };
  /**
   * Bouton qui montre l'affichage de [screen] ; chaque clic passe au suivant, Lignes → Grille → Groupes (0.6.9,
   * demande de Greg). [onChange] redessine l'écran.
   */
  function layoutToggle(screen, onChange) {
    const button = el("button", { type: "button", class: "layout-toggle" });
    const draw = () => {
      const current = layoutName(screen);
      const i = LAYOUTS.findIndex(([k]) => k === current);
      const [, label] = LAYOUTS[i];
      const [nextKey, nextLabel] = LAYOUTS[(i + 1) % LAYOUTS.length];
      button.title = `Affichage : ${label}. Cliquer pour passer en ${nextLabel}`;
      button.setAttribute("aria-label", button.title);
      const svg = document.createElementNS(SVG, "svg");
      svg.setAttribute("viewBox", "0 0 24 24");
      svg.setAttribute("width", "20");
      svg.setAttribute("height", "20");
      svg.setAttribute("aria-hidden", "true");
      const path = document.createElementNS(SVG, "path");
      path.setAttribute("d", LAYOUT_ICONS[current]);
      path.setAttribute("fill", "currentColor");
      svg.append(path);
      button.replaceChildren(svg);
      button.onclick = () => {
        localStorage.setItem(layoutKey(screen), nextKey);
        draw();
        onChange();
      };
    };
    draw();
    return button;
  }
  const layoutKey = (screen) => (screen === "browse" ? "markgo.browseLayout" : `markgo.layout.${screen}`);
  const layoutName = (screen) => {
    const valid = (v) => LAYOUTS.some(([k]) => k === v);
    const v = localStorage.getItem(layoutKey(screen));
    if (valid(v)) return v;
    const fallback = localStorage.getItem(layoutKey("browse"));
    return valid(fallback) ? fallback : "rows";
  };
  /** Groupes ouverts par onglet, en affichage Groupes. */
  const openGroups = new Map();

  /**
   * Affiche des entrées groupées dans [box] selon la mise en page choisie. [groups] : [[titre, entrées]] ; une entrée a
   * kind, obj, title, sub, star?, photo? (chemin de la vignette en grille), wide? (vignette au format carte), onclick,
   * oncontextmenu?, after? (bouton à côté de la ligne). [headers] : titres de groupe en Lignes et Grille.
   * [expandAll] : en Groupes, tout ouvrir (recherche en cours).
   */
  /** Titre de groupe spécial : une légère séparation sans titre (favorites / autres cartes, 0.6.10). */
  const SEPARATOR = "\u0000separator";

  function renderEntries(box, scope, groups, { headers = false, expandAll = false, unit = ["élément", "éléments"] } = {}) {
    const layout = layoutName(scope.split("-")[0]);
    box.className = `entries layout-${layout}`;
    box.replaceChildren();
    if (!openGroups.has(scope)) openGroups.set(scope, new Set());
    const open = openGroups.get(scope);
    const row = (e, h) => {
      const tile = el(
        "button",
        { type: "button", class: "row tile", onclick: e.onclick, oncontextmenu: e.oncontextmenu },
        icon(e.kind, e.obj, h),
        el(
          "div",
          { class: "info" },
          el("div", { class: "name" }, e.title, e.star && el("span", { class: "star", title: "Favori" }, "★")),
          e.sub && el("div", { class: "sub" }, e.sub),
        ),
      );
      return e.after ? el("div", { class: "product-row" }, tile, e.after) : tile;
    };
    const tile = (e) => {
      const im = el("div", { class: "im" + (e.wide ? " wide" : "") }, icon(e.kind, e.obj, 56));
      if (e.photo) photoUrl(e.photo).then((url) => url && im.replaceChildren(el("img", { src: url, alt: "" })));
      return el(
        "button",
        { type: "button", class: "browse-tile", onclick: e.onclick, oncontextmenu: e.oncontextmenu },
        im,
        e.star && el("span", { class: "ok" }, "★"),
        el("span", { class: "n" }, e.title),
        el("span", { class: "sub" }, e.sub || " "),
      );
    };
    for (const [rawTitle, entries] of groups) {
      if (rawTitle === SEPARATOR) box.append(el("div", { class: "separator", role: "separator" }));
      const title = rawTitle === SEPARATOR ? "" : rawTitle;
      if (layout === "sections" && !title) {
        box.append(el("div", { class: "rows" }, entries.map((e) => row(e, 32))));
        continue;
      }
      if (layout === "sections") {
        const expanded = expandAll || open.has(title);
        box.append(
          el(
            "button",
            {
              type: "button",
              class: "section-head",
              "aria-expanded": String(expanded),
              onclick: () => {
                open.has(title) ? open.delete(title) : open.add(title);
                renderEntries(box, scope, groups, { headers, expandAll, unit });
              },
            },
            el("span", {}, `${expanded ? "▾" : "▸"} ${title}`),
            el("span", { class: "sub" }, plural(entries.length, ...unit)),
          ),
        );
        if (expanded) box.append(el("div", { class: "rows" }, entries.map((e) => row(e, 32))));
        continue;
      }
      if (headers && title) box.append(el("h3", { class: "group" }, title));
      box.append(layout === "grid" ? el("div", { class: "browse-grid" }, entries.map(tile)) : el("div", { class: "grid" }, entries.map((e) => row(e))));
    }
  }

  /** Initiale de regroupement (magasins), sans accent. */
  const initial = (name) => (name.trim().charAt(0).normalize("NFD").replace(/[\u0300-\u036f]/g, "").toUpperCase() || "#").replace(/[^A-Z]/, "#");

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
    if (!cards.length) {
      box.className = "entries";
      box.replaceChildren(el("p", { class: "empty" }, query ? "Aucune carte ne correspond." : "Aucune carte dans ce dossier."));
      return;
    }
    const entry = (card) => ({
      kind: "card",
      obj: card,
      title: card.name,
      sub: cardSubtitle(card),
      star: card.favorite,
      photo: core.photo(snapshot, "cards", card.id, "front") || core.photo(snapshot, "cards", card.id, "icon"),
      wide: true,
      onclick: () => openCard(card.id),
    });
    // Groupes : favorites, puis par magasin, « Sans magasin » à la fin.
    const groups = new Map();
    if (layoutName("cards") === "sections") {
      const key = (c) => (c.favorite ? "\u0000" : (core.ref(snapshot.stores, c.storeId) || {}).name || "\uffff");
      for (const c of [...cards].sort((a, b) => key(a).localeCompare(key(b), "fr"))) {
        const k = key(c);
        const title = k === "\u0000" ? "★ Favorites" : k === "\uffff" ? "Sans magasin" : k;
        if (!groups.has(title)) groups.set(title, []);
        groups.get(title).push(entry(c));
      }
    } else {
      // Favorites puis les autres, avec une légère séparation entre les deux (0.6.10, demande de Greg).
      const favorites = cards.filter((c) => c.favorite);
      const others = cards.filter((c) => !c.favorite);
      if (favorites.length) groups.set("", favorites.map(entry));
      if (others.length) groups.set(favorites.length ? SEPARATOR : "", others.map(entry));
    }
    renderEntries(box, "cards", [...groups], { expandAll: !!query, unit: ["carte", "cartes"] });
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
      account.url && field("Site web", el("a", { href: account.url, target: "_blank", rel: "noopener" }, account.url)),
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
      const hash = core.photo(snapshot, "cards", card.id, slot);
      if (url) $("detail-photos").append(el("img", { src: url, alt, class: "zoomable", onclick: () => viewPhoto(hash, `${card.name} · ${alt}`) }));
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
        photoSlot("Photo", draft.photos.icon, (h) => ((draft.photos.icon = h), paint()), 256, true, 1),
      ),
      el("div", { class: "label" }, "Couleur du contour"),
      colorPicker(draft.color, (c) => ((draft.color = c), paint())),
      el("div", { class: "label" }, "Couleur du texte (∅ : comme le contour)"),
      colorPicker(draft.textColor, (c) => ((draft.textColor = c), paint()), "Comme le contour"),
      el("div", { class: "label" }, "Couleur de fond (∅ : transparent)"),
      colorPicker(draft.bgColor, (c) => ((draft.bgColor = c), paint()), "Transparent"),
    ];
  }

  /** Image tournée d'un quart de tour dans le sens des aiguilles d'une montre. */
  async function rotateBitmap(bitmap) {
    const canvas = document.createElement("canvas");
    canvas.width = bitmap.height;
    canvas.height = bitmap.width;
    const ctx = canvas.getContext("2d");
    ctx.translate(canvas.width, 0);
    ctx.rotate(Math.PI / 2);
    ctx.drawImage(bitmap, 0, 0);
    return createImageBitmap(canvas);
  }

  /**
   * Recadrage d'une image (0.5.1) : cadre déplaçable et redimensionnable par ses coins, au rapport `aspect`
   * (largeur / hauteur) ou libre si `aspect` est nul ; bouton de rotation d'un quart de tour (0.5.4). Avec `whole`,
   * le cadre part de toute l'image (retouche d'une photo déjà recadrée). Renvoie { bitmap, crop } (image
   * éventuellement tournée, cadre { x, y, w, h } en pixels de cette image), ou null (annulé).
   */
  function cropImage(source, aspect, whole) {
    return new Promise((resolve) => {
      const dialog = $("crop-dialog");
      const stage = el("div", { class: "crop-stage" });
      let bitmap = source;
      let k, W, H, r;
      const box = el("div", { class: "crop-box" }, ["nw", "ne", "sw", "se"].map((c) => el("span", { class: `crop-handle ${c}`, "data-corner": c })));
      const paint = () => Object.assign(box.style, { left: `${r.x}px`, top: `${r.y}px`, width: `${r.w}px`, height: `${r.h}px` });
      const setup = () => {
        // La fenêtre et la souris sont en pixels réels, le cadre en pixels de la page, multipliés par la taille de l'interface.
        const zoom = UI_SCALES[uiScaleName()].factor;
        const maxW = Math.min((window.innerWidth * 0.8) / zoom, 640);
        const maxH = (window.innerHeight * 0.6) / zoom;
        k = Math.min(maxW / bitmap.width, maxH / bitmap.height, 1);
        W = Math.round(bitmap.width * k);
        H = Math.round(bitmap.height * k);
        const canvas = el("canvas", { width: W, height: H });
        canvas.getContext("2d").drawImage(bitmap, 0, 0, W, H);
        stage.replaceChildren(canvas, box);
        stage.style.width = `${W}px`;
        stage.style.height = `${H}px`;
        // Cadre initial : le plus grand possible au rapport voulu, centré (90 % de l'image si libre).
        if (aspect) {
          const w = Math.min(W, H * aspect);
          r = { x: (W - w) / 2, y: (H - w / aspect) / 2, w, h: w / aspect };
        } else if (whole) {
          r = { x: 0, y: 0, w: W, h: H };
        } else {
          r = { x: W * 0.05, y: H * 0.05, w: W * 0.9, h: H * 0.9 };
        }
        paint();
      };
      setup();
      let drag = null;
      box.addEventListener("pointerdown", (e) => {
        e.preventDefault();
        box.setPointerCapture(e.pointerId);
        drag = { corner: e.target.dataset.corner || null, x: e.clientX, y: e.clientY, r: { ...r } };
      });
      box.addEventListener("pointermove", (e) => {
        if (!drag) return;
        const zoom = UI_SCALES[uiScaleName()].factor;
        const dx = (e.clientX - drag.x) / zoom;
        const dy = (e.clientY - drag.y) / zoom;
        const o = drag.r;
        if (!drag.corner) {
          r = { ...o, x: Math.min(Math.max(0, o.x + dx), W - o.w), y: Math.min(Math.max(0, o.y + dy), H - o.h) };
        } else {
          // Le coin opposé reste fixe.
          const left = drag.corner.includes("w");
          const top = drag.corner.includes("n");
          const fx = left ? o.x + o.w : o.x;
          const fy = top ? o.y + o.h : o.y;
          let w = Math.max(24, left ? o.w - dx : o.w + dx);
          let h = Math.max(24, top ? o.h - dy : o.h + dy);
          w = Math.min(w, left ? fx : W - fx);
          h = Math.min(h, top ? fy : H - fy);
          if (aspect) {
            if (w / h > aspect) w = h * aspect;
            else h = w / aspect;
          }
          r = { x: left ? fx - w : fx, y: top ? fy - h : fy, w, h };
        }
        paint();
      });
      box.addEventListener("pointerup", () => (drag = null));
      let done = false;
      const finish = (crop) => {
        if (done) return;
        done = true;
        dialog.close();
        resolve(crop && { bitmap, crop });
      };
      const rotate = async () => {
        bitmap = await rotateBitmap(bitmap);
        setup();
      };
      fill(
        dialog,
        el(
          "div",
          { class: "editor" },
          el("h2", {}, "Recadrer la photo"),
          el("p", { class: "hint" }, "Déplacez le cadre ou tirez sur un coin."),
          stage,
          el(
            "div",
            { class: "dialog-actions" },
            el("button", { type: "button", onclick: rotate, title: "Pivoter d'un quart de tour" }, "↻ Pivoter"),
            el("button", { type: "button", onclick: () => finish(null) }, "Annuler"),
            el("button", { type: "button", onclick: () => finish({ x: 0, y: 0, w: bitmap.width, h: bitmap.height }) }, "Toute l'image"),
            el("button", { type: "button", class: "primary", onclick: () => finish({ x: r.x / k, y: r.y / k, w: r.w / k, h: r.h / k }) }, "Valider"),
          ),
        ),
      );
      dialog.onclose = () => finish(null);
      dialog.showModal();
    });
  }

  /**
   * Emplacement de photo d'une fiche. `aspect` : rapport du recadrage (1 pour une icône, 1,586 pour une carte),
   * nul pour un recadrage libre. L'élément renvoyé a une méthode `set(clé)` pour poser une photo de l'extérieur.
   */
  /**
   * Photo affichée en grand (0.6.4) ; `actions` : boutons [libellé, fonction] en bas, la vue se ferme avant l'action.
   * Toucher l'image ou le fond ferme la vue.
   */
  async function viewPhoto(hash, title, actions) {
    const url = hash && (await photoUrl(hash));
    if (!url) return;
    const dialog = $("photo-dialog");
    const close = () => dialog.close();
    fill(
      dialog,
      el("div", { class: "photo-view-head" }, el("strong", {}, title || ""), el("button", { type: "button", class: "close", "aria-label": "Fermer", onclick: close }, "×")),
      el("img", { src: url, alt: title || "", onclick: close }),
      actions && actions.length
        ? el("div", { class: "dialog-actions" }, actions.map(([label, run]) => el("button", { type: "button", onclick: () => (close(), run()) }, label)))
        : null,
    );
    dialog.onclick = (e) => e.target === dialog && close();
    dialog.showModal();
  }

  function photoSlot(label, hash, onChange, maxSide, small, aspect) {
    const preview = el("div", { class: small ? "photo-slot small" : "photo-slot" }, "+");
    const fileInput = el("input", { type: "file", accept: "image/*", hidden: true });
    const editBtn = el("button", { type: "button", class: "link", hidden: !hash, title: "Recadrer, pivoter, réduire" }, "Retoucher");
    const removeBtn = el("button", { type: "button", class: "link", hidden: !hash }, "Retirer");
    let current = hash;
    const paint = async (h) => {
      current = h;
      preview.replaceChildren();
      const url = h && (await photoUrl(h));
      if (url) preview.append(el("img", { src: url, alt: label }));
      else preview.append("+");
      removeBtn.hidden = !h;
      editBtn.hidden = !h;
    };
    /** Recadrage puis enregistrement provisoire (réduit à `maxSide`). */
    const crop = async (bitmap, whole) => {
      const result = await cropImage(bitmap, aspect, whole);
      if (!result) return;
      const key = stagePhoto(await preparePhoto(result.bitmap, maxSide, result.crop));
      onChange(key);
      await paint(key);
    };
    // Sans photo : choisir un fichier ; avec une photo : l'afficher en grand avec ses options.
    const retouch = async () => {
      try {
        const url = await photoUrl(current);
        if (!url) return;
        await crop(await createImageBitmap(await (await fetch(url)).blob()), true);
      } catch (e) {
        toast(`Photo illisible : ${e.message}`, true);
      }
    };
    preview.addEventListener("click", () =>
      current
        ? viewPhoto(current, label, [["Retoucher", retouch], ["Remplacer", () => fileInput.click()], ["Retirer", () => (onChange(null), paint(null))]])
        : fileInput.click(),
    );
    fileInput.addEventListener("change", async () => {
      const file = fileInput.files[0];
      fileInput.value = "";
      if (!file) return;
      try {
        await crop(await createImageBitmap(file, { imageOrientation: "from-image" }), false);
      } catch (e) {
        toast(`Photo illisible : ${e.message}`, true);
      }
    });
    // Retouche de la photo actuelle (0.5.4) : recadrer, pivoter ; le réenregistrement la réduit aussi.
    editBtn.addEventListener("click", retouch);
    removeBtn.addEventListener("click", () => (onChange(null), paint(null)));
    paint(hash);
    const field = el("div", { class: "photo-field" }, el("div", { class: "label" }, label), preview, fileInput, el("div", { class: "photo-actions" }, editBtn, removeBtn));
    field.set = (key) => (onChange(key), paint(key));
    return field;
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
        photoSlot("Recto", draft.photos.front, (h) => (draft.photos.front = h), photoSize().card, false, 1.586),
        photoSlot("Verso", draft.photos.back, (h) => (draft.photos.back = h), photoSize().card, false, 1.586),
      ),
      input("Site web", "url", draft.account && draft.account.url, { type: "url" }),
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
          // Seule l'adresse du site est gérée ; un ancien identifiant ou des notes de compte restent dans le fichier.
          account: { ...(draft.account || {}), url: value("url") },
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
    if (!stores.length) {
      box.className = "entries";
      return box.replaceChildren(el("p", { class: "empty" }, "Aucun magasin dans ce dossier."));
    }
    const groups = new Map();
    for (const s of stores) {
      const n = cardsByStore.get(s.id) || 0;
      const k = layoutName("stores") === "sections" ? initial(s.name) : "";
      if (!groups.has(k)) groups.set(k, []);
      groups.get(k).push({
        kind: "store",
        obj: s,
        title: s.name,
        sub: [s.demo && "Démo", s.address, n ? plural(n, "carte", "cartes") : null, s.notes].filter(Boolean).join(" · "),
        photo: core.photo(snapshot, "stores", s.id, "icon"),
        onclick: () => !readOnly && editStore(s),
      });
    }
    renderEntries(box, "stores", [...groups], { unit: ["magasin", "magasins"] });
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

  // --- Articles (catalogue des produits, 0.5.0) ---

  function productSubtitle(p) {
    const store = core.ref(snapshot.stores, p.storeId);
    return [p.demo && "Démo", p.brand, p.category, store && store.name, p.barcode && p.barcode.value].filter(Boolean).join(" · ");
  }

  /** Rayon choisi dans l'onglet Articles : null = tous, "" = sans rayon (0.5.3). */
  let productCategory = null;

  /** Articles filtrés par texte et par rayon (null = tous, "" = sans rayon). */
  function filterProducts(all, query, category) {
    const q = query.trim().toLocaleLowerCase("fr");
    return all.filter(
      (p) =>
        (category === null || (p.category || "") === category) &&
        (!q || [p.name, productSubtitle(p), p.notes, p.barcode && p.barcode.value].join(" ").toLocaleLowerCase("fr").includes(q)),
    );
  }

  /** Articles groupés par rayon, rayons dans l'ordre alphabétique, « Sans rayon » à la fin. */
  function groupByCategory(products) {
    const groups = new Map();
    for (const p of [...products].sort((a, b) => !a.category - !b.category || (a.category || "").localeCompare(b.category || "", "fr"))) {
      const c = p.category || "";
      if (!groups.has(c)) groups.set(c, []);
      groups.get(c).push(p);
    }
    return [...groups];
  }

  /**
   * Filtre par rayon en liste déroulante (0.6.10, demande de Greg, au lieu des puces) : « Tous », chaque rayon avec son
   * nombre d'articles, « Sans rayon ». Valeurs : null = tous, "" = sans rayon.
   */
  function categoryFilter(all, selected, onSelect) {
    const counts = new Map();
    for (const p of all) counts.set(p.category || "", (counts.get(p.category || "") || 0) + 1);
    const options = [["*", `Tous (${all.length})`], ...categories().map((c) => [c, `${c} (${counts.get(c) || 0})`])];
    if (counts.get("")) options.push(["", `Sans rayon (${counts.get("")})`]);
    const select = el(
      "select",
      { class: "filter", "aria-label": "Rayon" },
      options.map(([value, label]) => el("option", { value, selected: value === (selected === null ? "*" : selected) }, label)),
    );
    select.addEventListener("change", () => onSelect(select.value === "*" ? null : select.value));
    return select;
  }

  /**
   * Choix du rayon d'un article en liste déroulante (0.6.10), avec « + Nouveau rayon… » qui fait apparaître un champ.
   * `read(FormData)` rend le rayon choisi (null : aucun).
   */
  function categoryPicker(current) {
    const cats = [...new Set([...categories(), ...(current ? [current] : [])])].sort((a, b) => a.localeCompare(b, "fr"));
    const select = el(
      "select",
      { name: "category" },
      el("option", { value: "" }, "Aucun rayon"),
      cats.map((c) => el("option", { value: c, selected: c === current }, c)),
      el("option", { value: "__new__" }, "+ Nouveau rayon…"),
    );
    const fresh = el("input", { name: "categoryNew", placeholder: "Nom du nouveau rayon", "aria-label": "Nouveau rayon", hidden: true });
    select.addEventListener("change", () => {
      fresh.hidden = select.value !== "__new__";
      if (!fresh.hidden) fresh.focus();
    });
    const node = el("label", { class: "input" }, el("span", {}, "Rayon ou catégorie"), select, fresh);
    node.read = (f) => {
      const v = (f.get("category") || "").toString();
      return (v === "__new__" ? (f.get("categoryNew") || "").toString() : v).trim() || null;
    };
    return node;
  }

  function renderProducts() {
    const all = core.sortedProducts(snapshot);
    $("count-products").textContent = `(${all.length})`;
    if (productCategory !== null && !all.some((p) => (p.category || "") === productCategory)) productCategory = null;
    $("product-cats").replaceChildren(
      ...(all.length ? [categoryFilter(all, productCategory, (c) => ((productCategory = c), renderProducts()))] : []),
    );
    const query = $("product-search").value;
    const products = filterProducts(all, query, productCategory);
    const box = $("products");
    if (!products.length) {
      box.className = "entries";
      box.replaceChildren(el("p", { class: "empty" }, all.length ? "Aucun article ne correspond." : "Aucun article. Ajoutez ceux que vous achetez souvent."));
      return;
    }
    const grouped = productCategory === null ? groupByCategory(products) : [[productCategory, products]];
    const entry = (p) => ({
      kind: "product",
      obj: p,
      title: p.name,
      sub: productSubtitle(p),
      photo: core.photo(snapshot, "products", p.id, "photo"),
      onclick: () => !readOnly && editProduct(p),
      // Clic droit (ou appui long) : ajouter à une liste.
      oncontextmenu: (e) => !readOnly && (e.preventDefault(), addToListDialog(p)),
      after: layoutName("products") === "rows" && el("button", { type: "button", class: "add-to-list edit-only", title: "Ajouter à une liste", onclick: () => addToListDialog(p) }, "+ Liste"),
    });
    renderEntries(
      box,
      "products",
      grouped.map(([c, group]) => [c || "Sans rayon", group.map(entry)]),
      { headers: productCategory === null, expandAll: query.trim() !== "", unit: ["article", "articles"] },
    );
  }

  /**
   * Parcourir le catalogue et ajouter à la liste ; le dialogue reste ouvert (0.5.3). Trois mises en page au choix,
   * mémorisées dans ce navigateur (0.6.6) : grandes lignes avec la quantité, grille de photos, rayons repliables.
   */
  function browseCatalog(listId, { create = false } = {}) {
    let layout = layoutName("browse");
    let category = null;
    let added = 0;
    const open = new Set();
    const listName = ((snapshot.lists.get(listId) || {}).list || {}).name;
    const search = el("input", {
      type: "search",
      class: "search",
      placeholder: create ? "Chercher un article ou un code-barres…" : "Filtrer…",
      "aria-label": "Filtrer les articles",
    });
    // Texte cherché sans article du même nom : le créer (0.6.10).
    const createBtn = el("button", { type: "button", class: "link create-product", hidden: true });
    createBtn.addEventListener("click", () => {
      const v = search.value.trim();
      if (/^\d{8,14}$/.test(v)) {
        editProduct(null, { barcode: { value: v, format: v.length === 8 ? "EAN_8" : "EAN_13" } }, (p) => addItem(listId, p, null, null));
      } else quickProduct(listId, v, null);
    });
    const switcher = layoutToggle("browse", () => ((layout = layoutName("browse")), draw()));
    const chips = el("div", { class: "chips" });
    const rows = el("div", { class: "browse-body" });
    const counter = el("span", { class: "sub" });
    const path = `lists/${listId}`;
    const act = async (fn) => {
      await write(fn);
      draw();
    };
    const add = (p) => ((added += 1), act(() => addItem(listId, p, null, null)));
    const remove = (item) => ((added = Math.max(0, added - 1)), act(() => core.remove(folder, path, item)));
    const step = (item, delta) => {
      const q = (item.quantity || 1) + delta;
      return q <= 0 ? remove(item) : act(() => core.save(folder, path, { ...item, quantity: q }));
    };
    const photoOf = (p) => core.photo(snapshot, "products", p.id, "photo");
    const draw = () => {
      const all = core.sortedProducts(snapshot);
      const inList = new Map(core.listItems(snapshot, listId).filter((i) => !i.checked && i.productId).map((i) => [i.productId, i]));
      if (category !== null && !all.some((p) => (p.category || "") === category)) category = null;
      // Les rayons repliables montrent tous les rayons : pas de filtre par puce.
      const chosen = layout === "sections" ? null : category;
      chips.hidden = layout === "sections";
      chips.replaceChildren(categoryFilter(all, category, (c) => ((category = c), draw())));
      const products = filterProducts(all, search.value, chosen);
      const typed = search.value.trim();
      const lower = typed.toLocaleLowerCase("fr");
      createBtn.hidden = !create || !typed || all.some((p) => p.name.toLocaleLowerCase("fr") === lower || (p.barcode && p.barcode.value === typed));
      createBtn.textContent = /^\d{8,14}$/.test(typed) ? `+ Créer l'article avec le code ${typed}` : `+ Créer l'article « ${typed} »`;
      const groups = chosen === null ? groupByCategory(products) : [[chosen, products]];
      rows.className = `browse-body layout-${layout}`;
      rows.replaceChildren();
      counter.textContent = added === 1 ? "1 article ajouté" : `${added} articles ajoutés`;
      if (!products.length) rows.append(el("p", { class: "empty" }, all.length ? "Aucun article ne correspond." : "Le catalogue est vide."));
      for (const [c, group] of groups) {
        const title = c || "Sans rayon";
        if (layout === "sections") {
          const expanded = search.value.trim() !== "" || open.has(c);
          rows.append(
            el(
              "button",
              { type: "button", class: "section-head", "aria-expanded": String(expanded), onclick: () => (open.has(c) ? open.delete(c) : open.add(c), draw()) },
              el("span", {}, `${expanded ? "▾" : "▸"} ${title}`),
              el("span", { class: "sub" }, group.length === 1 ? "1 article" : `${group.length} articles`),
            ),
          );
          if (!expanded) continue;
          for (const p of group) {
            const isIn = inList.has(p.id);
            rows.append(
              el(
                "button",
                { type: "button", class: "row tile" + (isIn ? " added" : ""), disabled: isIn, onclick: () => add(p) },
                icon("product", p, 32),
                el("div", { class: "info" }, el("div", { class: "name" }, p.name)),
                el("span", { class: "tag" }, isIn ? "✓ dans la liste" : "+ Ajouter"),
              ),
            );
          }
          continue;
        }
        if (chosen === null) rows.append(el("h3", { class: "group" }, title));
        if (layout === "grid") {
          rows.append(
            el(
              "div",
              { class: "browse-grid" },
              group.map((p) => {
                const item = inList.get(p.id);
                const ph = photoOf(p);
                const img = el("div", { class: "im" }, p.name.slice(0, 1).toUpperCase());
                if (ph) photoUrl(ph).then((url) => url && img.replaceChildren(el("img", { src: url, alt: "" })));
                return el(
                  "button",
                  {
                    type: "button",
                    class: "browse-tile" + (item ? " selected" : ""),
                    title: item ? "Retirer de la liste" : "Ajouter à la liste",
                    onclick: () => (item ? remove(item) : add(p)),
                    // Clic droit : la photo en grand.
                    oncontextmenu: (e) => ph && (e.preventDefault(), viewPhoto(ph, p.name)),
                  },
                  img,
                  item && el("span", { class: "ok" }, "✓"),
                  el("span", { class: "n" }, p.name),
                  el("span", { class: "sub" }, (item ? quantity(item) : p.brand) || " "),
                );
              }),
            ),
          );
          continue;
        }
        for (const p of group) {
          const item = inList.get(p.id);
          const ph = photoOf(p);
          rows.append(
            el(
              "div",
              { class: "browse-row" },
              ph
                ? el("button", { type: "button", class: "thumb", title: "Afficher la photo", onclick: () => viewPhoto(ph, p.name) }, icon("product", p, 48))
                : icon("product", p, 48),
              el("div", { class: "info" }, el("div", { class: "name" }, p.name), el("div", { class: "sub" }, [p.brand, p.defaultUnit].filter(Boolean).join(" · "))),
              item
                ? el(
                    "div",
                    { class: "stepper" },
                    el("button", { type: "button", "aria-label": "Moins", onclick: () => step(item, -1) }, "−"),
                    el("span", {}, String(item.quantity || 1).replace(".", ",")),
                    el("button", { type: "button", "aria-label": "Plus", onclick: () => step(item, 1) }, "+"),
                  )
                : el("button", { type: "button", class: "primary round", "aria-label": "Ajouter", onclick: () => add(p) }, "+"),
            ),
          );
        }
      }
    };
    search.addEventListener("input", draw);
    const box = el(
      "div",
      { class: "editor browse" },
      el("div", { class: "browse-head" }, el("h2", {}, listName ? `Ajouter à « ${listName} »` : "Parcourir les articles"), switcher),
      search,
      createBtn,
      chips,
      rows,
      el("div", { class: "browse-foot" }, counter, el("button", { type: "button", class: "primary", onclick: () => $("edit-dialog").close() }, "Terminé")),
    );
    draw();
    $("edit-dialog").replaceChildren(box);
    $("edit-dialog").showModal();
  }

  function categories() {
    return [...new Set(core.active(snapshot.products).map((p) => p.category).filter(Boolean))].sort((a, b) => a.localeCompare(b, "fr"));
  }

  /** Bouton Supprimer qui demande une confirmation au premier clic. */
  function deleteButton(onConfirm) {
    let armed = false;
    const btn = el("button", { type: "button", class: "danger" }, "Supprimer");
    btn.addEventListener("click", async () => {
      if (!armed) {
        armed = true;
        btn.textContent = "Confirmer la suppression";
        return;
      }
      $("edit-dialog").close();
      await onConfirm();
    });
    return btn;
  }

  /** Édition d'un article du catalogue. `preset` préremplit un nouvel article (nom, code-barres). `onSaved` reçoit l'article écrit. */
  function editProduct(product, preset, onSaved) {
    const isNew = !product;
    const draft = product ? { ...product } : { ...(preset || {}) };
    draft.photos = { photo: product ? core.photo(snapshot, "products", product.id, "photo") : null };
    const form = el("form", { method: "dialog", class: "editor" });
    const formats = [...new Set([...core.BARCODE_FORMATS, ...(draft.barcode ? [draft.barcode.format] : [])])];
    const storeSelect = el("select", { name: "storeId" }, storeOptions(draft.storeId).filter((o) => o.value !== "__new__"));
    storeSelect.options[0].textContent = "Aucun magasin habituel";
    const photoField = photoSlot("Photo", draft.photos.photo, (h) => (draft.photos.photo = h), photoSize().product, false, null);
    // Photo entière, sans rognage (0.6.10).
    photoField.classList.add("whole");
    const categoryField = categoryPicker(draft.category);
    const offStatus = el("p", { class: "hint", hidden: true });
    /** Pré-remplit les champs vides depuis les bases Open Facts (nom, marque, photo). */
    const fromOff = async () => {
      const code = form.elements.namedItem("barcodeValue").value.trim();
      offStatus.hidden = false;
      offStatus.textContent = "Recherche dans Open Food Facts et ses bases sœurs…";
      try {
        const found = await tools.lookupOpenFacts(code, fetch);
        if (!found) {
          offStatus.textContent = "Produit inconnu d'Open Food, Beauty, Pet Food et Products Facts : complétez la fiche à la main.";
          return;
        }
        const setIfEmpty = (n, v) => {
          const f = form.elements.namedItem(n);
          if (v && f && !f.value.trim()) f.value = v;
        };
        setIfEmpty("name", found.name);
        setIfEmpty("brand", found.brand);
        let photo = "";
        if (found.imageUrl && !draft.photos.photo) {
          try {
            const res = await fetch(found.imageUrl);
            if (res.ok) {
              photoField.set(stagePhoto(await preparePhoto(await res.blob(), photoSize().product)));
              photo = ", photo";
            }
          } catch (e) {
            // Photo inaccessible : on garde le reste.
          }
        }
        offStatus.textContent = `Trouvé sur ${found.source} : ${[found.name, found.brand].filter(Boolean).join(" · ")}${photo}. Vérifiez avant d'enregistrer.`;
      } catch (e) {
        offStatus.textContent = `Open Food Facts injoignable (${e.message}).`;
      }
    };
    form.append(
      el("h2", {}, isNew ? "Nouvel article" : "Modifier l'article"),
      // Photo à gauche, nom et marque à droite, alignés en haut (0.6.10, demande de Greg).
      el(
        "div",
        { class: "product-head" },
        photoField,
        el("div", {}, input("Nom de l'article", "name", draft.name, { required: true, autofocus: true }), input("Marque", "brand", draft.brand)),
      ),
      el(
        "div",
        { class: "two" },
        input("Code-barres", "barcodeValue", draft.barcode && draft.barcode.value, { inputmode: "numeric" }),
        el(
          "label",
          { class: "input" },
          el("span", {}, "Format"),
          el("select", { name: "barcodeFormat" }, formats.map((f) => el("option", { value: f, selected: (draft.barcode ? draft.barcode.format : "EAN_13") === f }, f))),
        ),
      ),
      el("button", { type: "button", class: "link", onclick: fromOff }, "Chercher ce code sur Open Food Facts"),
      offStatus,
      el("div", { class: "two" }, categoryField, input("Unité par défaut", "defaultUnit", draft.defaultUnit, { placeholder: "kg, paquet…" })),
      el("label", { class: "input" }, el("span", {}, "Magasin habituel"), storeSelect),
      textarea("Notes (taille, goût…)", "notes", draft.notes),
      el(
        "div",
        { class: "dialog-actions" },
        !isNew && deleteButton(() => write(() => core.remove(folder, "products", product))),
        !isNew && el("button", { type: "button", onclick: () => addToListDialog(product) }, "Ajouter à une liste"),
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
        const barcodeValue = value("barcodeValue");
        const fields = {
          name: value("name"),
          brand: value("brand"),
          barcode: barcodeValue ? { ...(draft.barcode || {}), value: barcodeValue, format: value("barcodeFormat") } : null,
          category: categoryField.read(f),
          defaultUnit: value("defaultUnit"),
          storeId: value("storeId"),
          notes: value("notes"),
        };
        const saved = await core.save(folder, "products", isNew ? core.create(fields) : { ...product, ...fields });
        await applyPhotos("products", saved.id, draft.photos);
        if (onSaved) await onSaved(saved);
      });
    });
    $("edit-dialog").replaceChildren(form);
    $("edit-dialog").showModal();
    // Code inconnu tout juste saisi : on interroge les bases Open Facts tout de suite.
    if (isNew && draft.barcode && draft.barcode.value) fromOff();
  }

  // --- Dernière liste utilisée, proposée en premier (0.5.1) ---

  function lastListId() {
    try {
      return localStorage.getItem("markgo.lastList");
    } catch (e) {
      return null;
    }
  }

  function rememberList(id) {
    try {
      localStorage.setItem("markgo.lastList", id);
    } catch (e) {
      // Stockage indisponible : sans conséquence.
    }
  }

  /** « Ajouter à une liste » : listes en cours, la dernière utilisée en premier. */
  function addToListDialog(product) {
    const last = lastListId();
    const lists = core.activeLists(snapshot).sort((a, b) => (b.id === last) - (a.id === last) || a.name.localeCompare(b.name, "fr"));
    const box = el(
      "div",
      { class: "editor" },
      el("h2", {}, `Ajouter « ${product.name} »`),
      !lists.length && el("p", { class: "empty" }, "Aucune liste en cours. Créez-en une dans l'onglet Listes."),
      el(
        "div",
        { class: "rows" },
        lists.map((l) =>
          el(
            "button",
            {
              type: "button",
              class: "row tile",
              onclick: async () => {
                $("edit-dialog").close();
                rememberList(l.id);
                await write(() => addItem(l.id, product, null, null));
                toast(`« ${product.name} » ajouté à « ${l.name} ».`);
              },
            },
            icon("list", l, 32),
            el("div", { class: "info" }, el("div", { class: "name" }, l.name, l.id === last && el("span", { class: "tag" }, "dernière")), el("div", { class: "sub" }, listSubtitle(l))),
          ),
        ),
      ),
      el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Annuler")),
    );
    $("edit-dialog").replaceChildren(box);
    $("edit-dialog").showModal();
  }

  /** Fiche courte d'un nouvel article créé depuis une liste, puis ajouté à cette liste. */
  function quickProduct(listId, name, qty) {
    const form = el("form", { method: "dialog", class: "editor" });
    const categoryField = categoryPicker(null);
    form.append(
      el("h2", {}, "Nouvel article"),
      input("Nom de l'article", "name", name, { required: true, autofocus: true }),
      el("div", { class: "two" }, input("Marque", "brand", ""), categoryField),
      el(
        "div",
        { class: "dialog-actions" },
        el(
          "button",
          { type: "button", class: "link", onclick: () => editProduct(null, { name: form.elements.namedItem("name").value.trim() }, (p) => addItem(listId, p, null, qty)) },
          "Fiche complète…",
        ),
        el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Annuler"),
        el("button", { type: "submit", class: "primary" }, "Créer et ajouter"),
      ),
    );
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const f = new FormData(form);
      const value = (k) => (f.get(k) || "").toString().trim() || null;
      if (!value("name")) return;
      $("edit-dialog").close();
      await write(async () => {
        const p = await core.save(folder, "products", core.create({ name: value("name"), brand: value("brand"), category: categoryField.read(f) }));
        await addItem(listId, p, null, qty);
      });
    });
    $("edit-dialog").replaceChildren(form);
    $("edit-dialog").showModal();
  }

  // --- Listes de courses (0.5.0) ---

  /** Identifiant de cet appareil (DATA_FORMAT.md § 2.3), gardé dans le navigateur, hors du dossier. */
  const deviceId = (() => {
    let id = null;
    try {
      id = localStorage.getItem("markgo.deviceId");
      if (!/^[0-9a-f-]{36}$/.test(id || "")) {
        id = crypto.randomUUID();
        localStorage.setItem("markgo.deviceId", id);
      }
    } catch (e) {
      id = id || crypto.randomUUID();
    }
    return id;
  })();

  function quantity(item) {
    if (item.quantity == null && !item.unit) return null;
    const q = item.quantity == null ? 1 : item.quantity;
    return [String(q).replace(".", ","), item.unit].filter(Boolean).join(" ");
  }

  function parseQuantity(text) {
    const n = Number(String(text || "").trim().replace(",", "."));
    return Number.isFinite(n) && n > 0 ? n : null;
  }

  function listSubtitle(meta) {
    const items = core.listItems(snapshot, meta.id);
    const store = core.ref(snapshot.stores, meta.storeId);
    const done = items.filter((i) => i.checked).length;
    return [meta.demo && "Démo", store && store.name, `${done} / ${items.length} pris`].filter(Boolean).join(" · ");
  }

  function renderLists() {
    const lists = core.activeLists(snapshot).sort((a, b) => a.name.localeCompare(b.name, "fr"));
    $("count-lists").textContent = `(${lists.length})`;
    const opened = openListId && snapshot.lists.get(openListId);
    if (!opened || core.isDeleted(opened.list)) openListId = null;
    $("lists-toolbar").hidden = !!openListId;
    if (openListId) return renderList(openListId);
    const archived = core.archivedLists(snapshot).sort((a, b) => Date.parse(b.updatedAt) - Date.parse(a.updatedAt));
    const box = $("lists");
    box.replaceChildren();
    const entry = (meta) => ({
      kind: "list",
      obj: meta,
      title: meta.name,
      sub: listSubtitle(meta),
      onclick: () => ((openListId = meta.id), rememberList(meta.id), renderLists()),
    });
    // Groupes : par magasin, « Sans magasin » à la fin.
    const groups = new Map();
    const storeOf = (l) => (core.ref(snapshot.stores, l.storeId) || {}).name || "";
    const sorted = layoutName("lists") === "sections" ? [...lists].sort((a, b) => !storeOf(a) - !storeOf(b) || storeOf(a).localeCompare(storeOf(b), "fr")) : lists;
    for (const l of sorted) {
      const k = layoutName("lists") === "sections" ? storeOf(l) || "Sans magasin" : "";
      if (!groups.has(k)) groups.set(k, []);
      groups.get(k).push(entry(l));
    }
    const current = el("div");
    if (lists.length) renderEntries(current, "lists", [...groups], { unit: ["liste", "listes"] });
    else current.append(el("p", { class: "empty" }, "Aucune liste de courses en cours."));
    box.replaceChildren(current);
    if (archived.length) {
      const old = el("div");
      renderEntries(old, "lists-archived", [["", archived.map(entry)]], { unit: ["liste", "listes"] });
      box.append(el("details", { class: "archived" }, el("summary", {}, `Listes archivées (${archived.length})`), old));
    }
  }

  /** Vue d'une liste : articles à prendre groupés par rayon, puis le panier ; ajout, suggestions, actions. */
  function renderList(listId) {
    const meta = snapshot.lists.get(listId).list;
    const items = core.listItems(snapshot, listId);
    const todo = items.filter((i) => !i.checked);
    const done = items.filter((i) => i.checked);
    const box = $("lists");
    const category = (item) => {
      const p = core.ref(snapshot.products, item.productId);
      return (p && p.category) || "";
    };
    const groups = new Map();
    for (const item of [...todo].sort((a, b) => (category(a) === "") - (category(b) === "") || category(a).localeCompare(category(b), "fr"))) {
      const c = category(item);
      if (!groups.has(c)) groups.set(c, []);
      groups.get(c).push(item);
    }
    const row = (item) => {
      const product = core.ref(snapshot.products, item.productId);
      return el(
        "li",
        { class: item.checked ? "checked" : null },
        el("input", {
          type: "checkbox",
          checked: item.checked === true,
          disabled: readOnly,
          "aria-label": "Pris",
          onchange: (e) => write(() => core.setChecked(folder, deviceId, snapshot, history, listId, item, e.target.checked)),
        }),
        product && core.photo(snapshot, "products", product.id, "photo")
          ? el(
              "button",
              { type: "button", class: "thumb", title: "Afficher la photo", onclick: () => viewPhoto(core.photo(snapshot, "products", product.id, "photo"), product.name) },
              icon("product", product, 36),
            )
          : null,
        el(
          "button",
          { type: "button", class: "item-label", onclick: () => !readOnly && editItem(listId, item) },
          el("span", { class: "label" }, core.itemName(snapshot, item)),
          product && product.brand && el("span", { class: "qty" }, product.brand),
          quantity(item) && el("span", { class: "qty" }, quantity(item)),
          item.notes && el("span", { class: "qty" }, `(${item.notes})`),
        ),
      );
    };
    const suggestions = readOnly || meta.archived ? [] : core.suggestions(snapshot, history, Date.now(), listId).slice(0, 8);
    const store = core.ref(snapshot.stores, meta.storeId);
    fill(
      box,
      el(
        "div",
        { class: "list-view" },
        el(
          "div",
          { class: "list-head" },
          el("button", { type: "button", class: "link", onclick: () => ((openListId = null), renderLists()) }, "← Listes"),
        ),
        el(
          "div",
          { class: "detail-head" },
          icon("list", meta, 48),
          el("div", { class: "grow" }, el("h2", {}, meta.name), el("div", { class: "sub" }, [store && store.name, meta.archived && "Archivée", `${done.length} / ${items.length} pris`].filter(Boolean).join(" · "))),
          // Ajouter un article : choisir (recherche, rayon) ou créer (0.6.10, demande de Greg).
          !readOnly && !meta.archived && el("button", { type: "button", class: "primary", onclick: () => browseCatalog(listId, { create: true }) }, "+ Ajouter un article"),
        ),
        suggestions.length > 0 &&
          el(
            "div",
            { class: "suggestions" },
            el("span", { class: "label" }, "À racheter :"),
            suggestions.map((sug) =>
              el("button", { type: "button", class: "chip", title: `Acheté tous les ${Math.round(sug.interval)} jours environ`, onclick: () => write(() => addItem(listId, sug.product, null)) }, `+ ${sug.product.name}`),
            ),
          ),
        !items.length && el("p", { class: "empty" }, "Liste vide. Ajoutez des articles avec « + Ajouter un article »."),
        [...groups].map(([c, group]) => [el("h3", { class: "group" }, c || "Autres"), el("ul", { class: "items" }, group.map(row))]),
        done.length > 0 && [el("h3", { class: "group" }, `Dans le panier (${done.length})`), el("ul", { class: "items" }, done.map(row))],
        el(
          "div",
          { class: "dialog-actions edit-only" },
          el("button", { type: "button", onclick: () => editList(meta) }, "Modifier la liste"),
          el("button", { type: "button", onclick: () => copyList(meta) }, "Refaire cette liste"),
          el(
            "button",
            { type: "button", onclick: () => write(() => core.saveList(folder, { ...meta, archived: !meta.archived })) },
            meta.archived ? "Désarchiver" : "Archiver",
          ),
        ),
      ),
    );
  }

  /** Ajoute un article : produit du catalogue (quantité, unité par défaut) ou texte libre. */
  async function addItem(listId, product, name, qty) {
    const fields = product
      ? { productId: product.id, quantity: qty, unit: product.defaultUnit }
      : { name, quantity: qty };
    // Un produit déjà présent et non coché : on ne le duplique pas.
    if (product && core.listItems(snapshot, listId).some((i) => !i.checked && i.productId === product.id)) {
      toast(`« ${product.name} » est déjà dans la liste.`);
      return;
    }
    await core.save(folder, `lists/${listId}`, core.create(fields));
  }

  function editItem(listId, item) {
    const product = core.ref(snapshot.products, item.productId);
    const form = el("form", { method: "dialog", class: "editor" });
    form.append(
      el("h2", {}, core.itemName(snapshot, item)),
      product && el("p", { class: "hint" }, `Article du catalogue${product.category ? ` · ${product.category}` : ""}`),
      !product && input("Nom", "name", item.name, { required: true }),
      el("div", { class: "two" }, input("Quantité", "quantity", item.quantity == null ? "" : String(item.quantity).replace(".", ","), { inputmode: "decimal" }), input("Unité", "unit", item.unit)),
      input("Précision (marque, taille…)", "notes", item.notes),
      el(
        "div",
        { class: "dialog-actions" },
        deleteButton(() => write(() => core.remove(folder, `lists/${listId}`, item))),
        product && el("button", { type: "button", onclick: () => ($("edit-dialog").close(), editProduct(product)) }, "Fiche de l'article"),
        !product && el("button", { type: "button", onclick: () => ($("edit-dialog").close(), editProduct(null, { name: item.name }, (p) => core.save(folder, `lists/${listId}`, { ...item, productId: p.id, name: null }))) }, "Ajouter au catalogue"),
        el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Annuler"),
        el("button", { type: "submit", class: "primary" }, "Enregistrer"),
      ),
    );
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const f = new FormData(form);
      const value = (k) => (f.get(k) || "").toString().trim() || null;
      $("edit-dialog").close();
      await write(() =>
        core.save(folder, `lists/${listId}`, {
          ...item,
          name: product ? item.name : value("name") || item.name,
          quantity: parseQuantity(value("quantity")),
          unit: value("unit"),
          notes: value("notes"),
        }),
      );
    });
    $("edit-dialog").replaceChildren(form);
    $("edit-dialog").showModal();
  }

  function editList(list) {
    const isNew = !list;
    const form = el("form", { method: "dialog", class: "editor" });
    const storeSelect = el("select", { name: "storeId" }, storeOptions(list && list.storeId).filter((o) => o.value !== "__new__"));
    form.append(
      el("h2", {}, isNew ? "Nouvelle liste" : "Modifier la liste"),
      input("Nom de la liste", "name", list ? list.name : "", { required: true, autofocus: true }),
      el("label", { class: "input" }, el("span", {}, "Magasin"), storeSelect),
      el(
        "div",
        { class: "dialog-actions" },
        !isNew &&
          deleteButton(async () => {
            openListId = null;
            await write(() => core.saveList(folder, { ...list, deletedAt: core.now() }));
          }),
        el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Annuler"),
        el("button", { type: "submit", class: "primary" }, isNew ? "Créer" : "Enregistrer"),
      ),
    );
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const f = new FormData(form);
      const value = (k) => (f.get(k) || "").toString().trim() || null;
      if (!value("name")) return;
      $("edit-dialog").close();
      await write(async () => {
        const fields = { name: value("name"), storeId: value("storeId") };
        const saved = await core.saveList(folder, isNew ? core.create(fields) : { ...list, ...fields });
        openListId = saved.id;
      });
    });
    $("edit-dialog").replaceChildren(form);
    $("edit-dialog").showModal();
  }

  function copyList(meta) {
    const day = new Date().toLocaleDateString("fr-FR", { day: "numeric", month: "long" });
    const base = meta.name.replace(/ \(\d+ \S+\)$/, "");
    write(async () => {
      const list = await core.copyList(folder, snapshot, meta.id, `${base} (${day})`);
      openListId = list.id;
      toast(`Nouvelle liste « ${list.name} » créée, tous les articles décochés.`);
    });
  }

  // --- Historique des achats (§ 8) ---

  function openHistory() {
    const purchases = [...history.purchases].reverse().slice(0, 200);
    const byDay = new Map();
    for (const p of purchases) {
      const day = new Date(p.at).toLocaleDateString("fr-FR", { weekday: "long", day: "numeric", month: "long", year: "numeric" });
      if (!byDay.has(day)) byDay.set(day, []);
      byDay.get(day).push(p);
    }
    const name = (p) => {
      const product = core.ref(snapshot.products, p.productId);
      return (product && product.name) || p.name || "?";
    };
    const box = el(
      "div",
      { class: "editor" },
      el("h2", {}, "Historique des achats"),
      el("p", { class: "hint" }, "Chaque article coché est noté ici, sur tous vos appareils. Les suggestions « À racheter » en sont tirées."),
      !purchases.length && el("p", { class: "empty" }, "Aucun achat pour l'instant."),
      [...byDay].map(([day, list]) => [
        el("h3", { class: "group" }, day),
        el(
          "ul",
          { class: "items" },
          list.map((p) => {
            const store = core.ref(snapshot.stores, p.storeId);
            return el("li", {}, el("span", { class: "label" }, name(p)), quantity(p) && el("span", { class: "qty" }, quantity(p)), store && el("span", { class: "qty" }, store.name));
          }),
        ),
      ]),
      el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Fermer")),
    );
    $("edit-dialog").replaceChildren(box);
    $("edit-dialog").showModal();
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

  /** Objets de la corbeille : [genre d'icône, dossier, objet]. */
  function trashObjects() {
    const deleted = (map) => [...map.values()].filter(core.isDeleted);
    return [
      ...deleted(snapshot.cards).map((o) => ["card", "cards", o]),
      ...deleted(snapshot.stores).map((o) => ["store", "stores", o]),
      ...deleted(snapshot.products).map((o) => ["product", "products", o]),
      ...[...snapshot.lists.values()].map((l) => l.list).filter(core.isDeleted).map((o) => ["list", "lists", o]),
    ];
  }

  function openTrash() {
    const byDate = (a, b) => Date.parse(b[2].deletedAt) - Date.parse(a[2].deletedAt);
    const all = trashObjects().sort(byDate);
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
              await write(() => (dir === "lists" ? core.saveList(folder, { ...obj, deletedAt: null }) : core.restore(folder, dir, obj)));
              toast(`« ${obj.name} » restauré.`);
              openTrash();
            },
          },
          "Restaurer",
        ),
      );
    let confirmEmpty = false;
    const emptyBtn = el("button", { type: "button", class: "danger", hidden: !all.length }, "Vider la corbeille");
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
      [["card", "Cartes"], ["store", "Magasins"], ["product", "Articles"], ["list", "Listes"]].map(([kind, title]) => {
        const group = all.filter((t) => t[0] === kind);
        return group.length ? [el("h3", { class: "group" }, `${title} (${group.length})`), group.map((t) => row(...t))] : null;
      }),
      !all.length ? el("p", { class: "empty" }, "La corbeille est vide.") : null,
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

  // --- Problèmes du dossier (DATA_FORMAT.md § 6.3, § 6.4) ---

  const FIELD_LABELS = {
    name: "Nom", notes: "Notes", storeId: "Magasin", productId: "Article", barcode: "Code-barres", cardNumber: "Numéro",
    account: "Compte", color: "Couleur", textColor: "Couleur du texte", bgColor: "Fond de l'icône", iconText: "Texte de l'icône",
    favorite: "Favorite", deletedAt: "Supprimé le", address: "Adresse", brand: "Marque", category: "Rayon",
    defaultUnit: "Unité", unit: "Unité", quantity: "Quantité", checked: "Coché", checkedAt: "Coché le", archived: "Archivée", demo: "Démo",
  };

  const dateTime = (iso) => {
    const t = Date.parse(iso);
    return Number.isNaN(t) ? iso : new Date(t).toLocaleString("fr-FR", { dateStyle: "medium", timeStyle: "short" });
  };

  /** Valeur lisible : nom du magasin ou de l'article, oui/non, date, objet JSON sans accolades. */
  function readable(field, value) {
    if (field === "storeId") return (snapshot.stores.get(value) || {}).name || value;
    if (field === "productId") return (snapshot.products.get(value) || {}).name || value;
    if (value === "true") return "oui";
    if (value === "false") return "non";
    if (field.endsWith("At")) return dateTime(value);
    if (value.startsWith("{")) return value.slice(1, -1).replace(/"/g, "").replace(/,/g, ", ").replace(/:/g, " : ");
    return value;
  }

  function conflictCard(conflict) {
    const box = el("div", { class: "problem" }, el("strong", {}, "…"), el("div", { class: "path" }, conflict.original));
    core.conflictDetail(folder, conflict).then((d) => {
      const raw = d.original || d.copy;
      const product = raw && core.ref(snapshot.products, raw.productId);
      box.firstChild.textContent = (raw && raw.name) || (d.copy && d.copy.name) || (product && product.name) || conflict.original.split("/").pop();
      const origin = core.conflictOrigin(conflict);
      const version = (label, newest, obj, side, keepCopy) =>
        el(
          "div",
          { class: "version" },
          el("h4", {}, label, newest ? el("span", { class: "newest" }, " · plus récente, affichée") : null),
          obj
            ? [
                obj.updatedAt ? el("div", { class: "sub" }, `Modifiée le ${dateTime(obj.updatedAt)}`) : null,
                el(
                  "dl",
                  {},
                  d.differences.map((x) => [el("dt", {}, FIELD_LABELS[x.field] || x.field), el("dd", {}, x[side] === null ? "(vide)" : readable(x.field, x[side]))]),
                ),
                readOnly
                  ? null
                  : el(
                      "button",
                      {
                        type: "button",
                        class: "primary",
                        onclick: async () => {
                          if (await write(() => core.resolveConflict(folder, conflict, keepCopy))) {
                            toast("Version gardée ; la copie de conflit est effacée.");
                          }
                          openProblems();
                        },
                      },
                      "Garder celle-ci",
                    ),
              ]
            : el("p", { class: "error" }, "Illisible : impossible de la garder."),
        );
      box.append(
        el("div", {}, !d.differences.length && d.original && d.copy ? "Les deux versions ont le même contenu." : null),
        el(
          "div",
          { class: "versions" },
          version("Version de ce fichier", conflict.newest === "original", d.original, "original", false),
          version(
            origin.device ? `Copie de conflit, appareil ${origin.device}, ${origin.date}` : "Copie de conflit",
            conflict.newest === "copy",
            d.copy,
            "copy",
            true,
          ),
        ),
      );
    });
    return box;
  }

  function problemCard(problem) {
    let confirm = false;
    const del = el("button", { type: "button", class: "danger" }, "Effacer");
    del.addEventListener("click", async () => {
      if (!confirm) {
        confirm = true;
        del.textContent = "Confirmer : effacer sur tous les appareils";
        return;
      }
      if (await write(() => core.deleteProblemFile(folder, problem))) toast(`${problem.path} effacé.`);
      openProblems();
    });
    return el(
      "div",
      { class: "problem" },
      el("div", { class: "path" }, problem.path),
      el("div", {}, problem.message),
      problem.detail ? el("div", { class: "detail" }, problem.detail) : null,
      readOnly ? null : el("div", { class: "dialog-actions" }, del),
    );
  }

  function openProblems() {
    const { conflicts, problems, ignoredListFolders } = snapshot;
    const box = el(
      "div",
      { class: "editor" },
      el("h2", {}, "Problèmes du dossier"),
      !conflicts.length && !problems.length && !ignoredListFolders.length
        ? el("p", { class: "empty" }, "Aucun problème : tous les fichiers sont lisibles et sans conflit.")
        : null,
      conflicts.length
        ? [
            el("h3", { class: "group" }, `Conflits de synchronisation (${conflicts.length})`),
            el(
              "p",
              { class: "hint" },
              "Syncthing crée une copie de conflit quand deux appareils modifient la même fiche avant de se synchroniser. MarkGo affiche la version la plus récente, mais ne supprime jamais rien sans vous : choisissez la version à garder. Elle est réenregistrée comme la plus récente, sur tous vos appareils, et la copie de conflit est effacée.",
            ),
            conflicts.map(conflictCard),
          ]
        : null,
      problems.length
        ? [
            el("h3", { class: "group" }, `Fichiers illisibles (${problems.length})`),
            el(
              "p",
              { class: "hint" },
              "Ces fichiers sont ignorés. Souvent, la synchronisation n'est pas terminée : attendez, puis actualisez. Si le problème reste, vous pouvez effacer le fichier.",
            ),
            problems.map(problemCard),
          ]
        : null,
      ignoredListFolders.length
        ? [
            el("h3", { class: "group" }, `Listes incomplètes (${ignoredListFolders.length})`),
            el("p", { class: "hint" }, "Le fichier _list.json de ces listes manque, sans doute en cours de synchronisation : elles sont masquées en attendant."),
            el("ul", {}, ignoredListFolders.map((id) => el("li", { class: "path" }, `lists/${id}`))),
          ]
        : null,
      el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Fermer")),
    );
    $("edit-dialog").replaceChildren(box);
    if (!$("edit-dialog").open) $("edit-dialog").showModal();
  }

  // --- Réglages de ce navigateur : taille de l'interface (0.7.0), taille des photos (0.6.5) ---

  function openSettings() {
    const scales = Object.entries(UI_SCALES).map(([name, s]) =>
      el(
        "label",
        { class: "choice" },
        el("input", {
          type: "radio",
          name: "ui-scale",
          checked: name === uiScaleName(),
          onchange: () => (localStorage.setItem("markgo.uiScale", name), applyUiScale()),
        }),
        ` ${s.label}`,
      ),
    );
    const choices = Object.entries(PHOTO_SIZES).map(([name, s]) =>
      el(
        "label",
        { class: "choice" },
        el("input", {
          type: "radio",
          name: "photo-size",
          checked: name === photoSizeName(),
          onchange: () => localStorage.setItem("markgo.photoSize", name),
        }),
        ` ${s.label} : cartes ${s.card} px, articles ${s.product} px`,
      ),
    );
    const modes = Object.entries(THEME_MODES).map(([name, label]) =>
      el(
        "label",
        { class: "choice" },
        el("input", { type: "radio", name: "theme-mode", checked: name === themeMode(), onchange: () => (localStorage.setItem("markgo.theme", name), applyTheme()) }),
        ` ${label}`,
      ),
    );
    const accents = Object.entries(ACCENTS).map(([name, [label, color]]) =>
      el(
        "label",
        {},
        el("input", { type: "radio", name: "accent", checked: name === accentName(), onchange: () => (localStorage.setItem("markgo.accent", name), applyTheme()) }),
        el("span", { class: "dot", style: `background:${color}` }),
        label,
      ),
    );
    const box = el(
      "div",
      { class: "editor" },
      el("h2", {}, "Réglages"),
      el("h3", {}, "Thème"),
      el("div", { class: "choices" }, modes),
      el(
        "label",
        { class: "check" },
        el("input", { type: "checkbox", checked: themeBlack(), onchange: (e) => (localStorage.setItem("markgo.themeBlack", e.target.checked ? "1" : "0"), applyTheme()) }),
        " Noir pur en sombre (écrans OLED)",
      ),
      el("h3", {}, "Couleur d'accent"),
      el("div", { class: "accents" }, accents),
      el("h3", {}, "Taille de l'interface"),
      el("p", { class: "hint" }, "Texte, boutons et icônes de ce navigateur. Le zoom du navigateur (Ctrl +, Ctrl −) reste possible en plus."),
      el("div", { class: "choices" }, scales),
      el("h3", {}, "Taille des photos"),
      el("p", { class: "hint" }, "Pour les nouvelles photos de ce navigateur (côté le plus long). Les icônes restent à 256 px."),
      el("div", { class: "choices" }, choices),
      readOnly
        ? null
        : el("p", {}, el("button", { type: "button", onclick: shrinkPhotos }, "Réduire les photos existantes")),
      el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Terminé")),
    );
    $("edit-dialog").replaceChildren(box);
    if (!$("edit-dialog").open) $("edit-dialog").showModal();
  }

  /** Réduit les photos déjà enregistrées à la taille choisie ; seules celles qui gagnent au moins 10 % sont réécrites. */
  async function shrinkPhotos() {
    const ok = window.confirm(
      "Toutes les photos du dossier plus grandes que la taille choisie seront réduites et réenregistrées, sur tous les appareils synchronisés. Une photo réduite ne peut pas retrouver sa taille d'origine.",
    );
    if (!ok) return;
    $("edit-dialog").close();
    toast("Réduction des photos en cours…");
    let count = 0;
    let gained = 0;
    try {
      for (const path of [...snapshot.photos].sort()) {
        const blob = await folder.readBlob(path);
        if (!blob) continue;
        const bytes = await preparePhoto(blob, sideFor(path));
        if (bytes.length >= blob.size * 0.9) continue;
        await core.savePhoto(folder, path, bytes);
        count++;
        gained += blob.size - bytes.length;
      }
    } catch (e) {
      toast(friendlyError(e), true);
    }
    await refresh();
    const size = gained >= 1048576
      ? `${(gained / 1048576).toLocaleString("fr-FR", { maximumFractionDigits: 1 })} Mo`
      : `${Math.round(gained / 1024)} Ko`;
    toast(`${plural(count, "photo réduite", "photos réduites")}, ${size} gagnés.`);
  }

  // --- Export zip (§ 12) ---

  async function exportZip() {
    try {
      const { bytes, count } = await core.exportZip(folder);
      const url = URL.createObjectURL(new Blob([bytes], { type: "application/zip" }));
      const a = el("a", { href: url, download: core.exportFileName() });
      document.body.append(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 60000);
      toast(`${plural(count, "fichier exporté", "fichiers exportés")} (fiches, photos et historique).`);
    } catch (e) {
      toast(`Export impossible : ${friendlyError(e).replace(/^Impossible d'enregistrer : /, "")}`, true);
    }
  }

  // --- Événements ---

  $("btn-pick").addEventListener("click", pick);
  $("btn-change").addEventListener("click", pick);
  $("btn-refresh").addEventListener("click", () => refresh());
  $("btn-new-card").addEventListener("click", () => editCard(null));
  $("btn-new-store").addEventListener("click", () => editStore(null));
  $("card-search").addEventListener("input", renderCards);
  $("btn-new-product").addEventListener("click", () => editProduct(null));
  $("product-search").addEventListener("input", renderProducts);
  $("btn-new-list").addEventListener("click", () => editList(null));
  $("menu-history").addEventListener("click", openHistory);
  $("menu-import").addEventListener("click", () => $("import-file").click());
  $("import-file").addEventListener("change", async (e) => {
    const file = e.target.files[0];
    e.target.value = "";
    if (file) await importLoyalty(file);
  });
  $("menu-trash").addEventListener("click", openTrash);
  $("menu-problems").addEventListener("click", openProblems);
  $("menu-export").addEventListener("click", exportZip);
  $("menu-settings").addEventListener("click", openSettings);
  $("menu-demo-add").addEventListener("click", () => write(() => tools.addDemoData(folder, deviceId)));
  $("menu-demo-remove").addEventListener("click", () => write(() => tools.removeDemoData(folder, snapshot, deviceId)));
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
      for (const name of ["cards", "stores", "products", "lists"]) $(`tab-${name}`).hidden = name !== tab.dataset.tab;
      if (tab.dataset.tab === "lists" && openListId) ((openListId = null), renderLists());
    });
  }

  // Un bouton d'affichage dans la barre de chaque onglet (0.6.9).
  $("tab-cards").querySelector(".toolbar").append(layoutToggle("cards", () => renderCards()));
  $("tab-stores").querySelector(".toolbar").append(layoutToggle("stores", () => renderStores()));
  $("tab-products").querySelector(".toolbar").append(layoutToggle("products", () => renderProducts()));
  $("lists-toolbar").append(layoutToggle("lists", () => renderLists()));

  window.MarkGoApp = { useFolder, VERSION };
  start();
})();
