/*
 * MarkGo — page web.
 * Construit le DOM avec textContent uniquement : aucune donnée du dossier n'est interprétée comme du HTML.
 */
(function () {
  "use strict";

  // Doit rester égal au fichier VERSION à la racine du dépôt (vérifié par la CI).
  const VERSION = "0.8.1";

  const core = window.MarkGoCore;
  const share = window.MarkGoShare;
  const tools = window.MarkGoTools;
  const fsa = window.MarkGoFolder;
  const $ = (id) => document.getElementById(id);

  let folder = null; // dossier personnel et partages ouverts, réunis (share.js)
  let personal = null; // adaptateur du dossier personnel
  let closedShares = []; // partages mémorisés dont le navigateur redemande l'accès : [{ key, handle }]
  let snapshot = null;
  let history = { purchases: [], cancelled: new Set(), opens: new Map() };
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
  /** Réglage d'affichage : celui de l'aperçu en cours (0.7.2, Réglages, appui long), sinon celui de ce navigateur. */
  const previewed = new Map();
  const pref = (key) => (previewed.has(key) ? previewed.get(key) : localStorage.getItem(key));
  const uiScaleName = () => (UI_SCALES[pref("markgo.uiScale")] ? pref("markgo.uiScale") : "NORMAL");
  /** Agrandit ou réduit toute la page (texte, boutons, marges) : `zoom` est géré par Chromium, seul navigateur pris en charge. */
  const applyUiScale = () => {
    const factor = UI_SCALES[uiScaleName()].factor;
    document.documentElement.style.zoom = factor === 1 ? "" : String(factor);
    document.documentElement.style.setProperty("--zoom", String(factor));
  };
  applyUiScale();
  /** Disposition (0.6.18, idée de Greg) : version ordinateur ou smartphone ; en automatique, d'après la largeur de la fenêtre. */
  const LAYOUT_MODES = { auto: "Automatique (selon la largeur de l'écran)", desktop: "Version ordinateur", mobile: "Version smartphone" };
  const layoutMode = () => (LAYOUT_MODES[pref("markgo.layoutMode")] ? pref("markgo.layoutMode") : "auto");
  const narrowScreen = window.matchMedia("(max-width: 700px)");
  const applyLayoutMode = () => {
    const mode = layoutMode();
    document.body.classList.toggle("mobile", mode === "mobile" || (mode === "auto" && narrowScreen.matches));
  };
  applyLayoutMode();
  narrowScreen.addEventListener("change", applyLayoutMode);
  // Hauteur de l'en-tête fixe, pour caler les onglets juste dessous en version ordinateur.
  new ResizeObserver(() => document.documentElement.style.setProperty("--topbar-h", `${document.querySelector(".topbar").offsetHeight}px`)).observe(document.querySelector(".topbar"));
  /** Thème de ce navigateur (0.6.10), comme Réglages › Thème sur Android (sans les couleurs du fond d'écran). */
  const THEME_MODES = { auto: "Automatique (comme le système)", light: "Clair", dark: "Sombre" };
  const ACCENTS = { green: ["Vert", "#2e7d32"], blue: ["Bleu", "#1565c0"], orange: ["Orange", "#9a4a00"], violet: ["Violet", "#6750a4"] };
  const themeMode = () => (THEME_MODES[pref("markgo.theme")] ? pref("markgo.theme") : "auto");
  /**
   * Style de l'interface (0.7.0, choix de Greg) : Portefeuille (cartes pleines, le reste neutre, css/wallet.css),
   * Précision (0.7.1 : bandeau bleu, angles nets, lignes serrées ; reprend Portefeuille, puis css/precision.css) ou
   * Classique (l'affichage d'avant). Chaque style garde sa propre couleur de boutons.
   */
  const STYLES = { wallet: "Portefeuille", precision: "Précision", classic: "Classique" };
  const styleName = () => (STYLES[pref("markgo.style")] ? pref("markgo.style") : "wallet");
  /** Construction commune à Portefeuille et Précision (icônes pleines, pavés, montants à droite), par opposition à Classique. */
  const isWallet = () => styleName() !== "classic";
  const isPrecision = () => styleName() === "precision";
  const STYLE_ACCENTS = {
    wallet: { ink: ["Noir", "#17181b"], ...ACCENTS },
    precision: { blue: ["Bleu", "#1440b8"], green: ACCENTS.green, ink: ["Noir", "#0f1726"], orange: ACCENTS.orange, violet: ACCENTS.violet },
    classic: ACCENTS,
  };
  const accents = () => STYLE_ACCENTS[styleName()];
  const accentKey = () => (isWallet() ? `markgo.accent.${styleName()}` : "markgo.accent");
  const accentName = () => (accents()[pref(accentKey())] ? pref(accentKey()) : { wallet: "ink", precision: "blue", classic: "green" }[styleName()]);
  const themeBlack = () => pref("markgo.themeBlack") === "1";
  const applyTheme = () => {
    const root = document.documentElement;
    if (themeMode() === "auto") root.removeAttribute("data-theme");
    else root.setAttribute("data-theme", themeMode());
    root.toggleAttribute("data-black", themeBlack());
    root.setAttribute("data-style", styleName());
    root.toggleAttribute("data-wallet", isWallet()); // base commune de css/wallet.css
    root.setAttribute("data-accent", accentName());
  };
  applyTheme();
  // Noms sous les icônes de la barre d'onglets : masqués par défaut (0.6.24, demande de Greg).
  const tabNames = () => pref("markgo.tabNames") === "1";
  // Sans les noms, icônes agrandies sur la hauteur de la barre avec noms (0.6.24, demande de Greg).
  const bigTabIcons = () => pref("markgo.bigTabIcons") === "1";
  const applyTabNames = () => {
    document.body.classList.toggle("no-tab-names", !tabNames());
    document.body.classList.toggle("big-tab-icons", !tabNames() && bigTabIcons());
  };
  applyTabNames();
  const photoSizeName = () => (PHOTO_SIZES[localStorage.getItem("markgo.photoSize")] ? localStorage.getItem("markgo.photoSize") : "NORMAL");
  const photoSize = () => PHOTO_SIZES[photoSizeName()];
  /** Résolutions proposées au recadrage (0.6.16, demande de Greg) : celles des trois tailles, ou du ticket. */
  const photoSides = (kind) => Object.values(PHOTO_SIZES).map((s) => s[kind]);
  const TICKET_SIDES = [1200, 800, 600];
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
    node.replaceChildren(...children.flat(Infinity).filter((c) => c != null && c !== false && c !== ""));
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

  /** Petites icônes Material (24 × 24) en couleur du texte. */
  const ICONS = {
    // Mode de la liste (0.6.22, demande de Greg) : caddie vide = Préparation, caddie coché = En course.
    cartOff: "M7,18c-1.1,0 -1.99,0.9 -1.99,2S5.9,22 7,22s2,-0.9 2,-2 -0.9,-2 -2,-2zM17,18c-1.1,0 -1.99,0.9 -1.99,2s0.89,2 1.99,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM7.17,14.75l0.03,-0.12 0.9,-1.63h7.45c0.75,0 1.41,-0.41 1.75,-1.03l3.86,-7.01L19.42,4h-0.01l-1.1,2 -2.76,5L8.53,11l-0.13,-0.27L6.16,6l-0.95,-2 -0.94,-2L1,2v2h2l3.6,7.59 -1.35,2.45c-0.16,0.28 -0.25,0.61 -0.25,0.96 0,1.1 0.9,2 2,2h12v-2L7.42,17c-0.13,0 -0.25,-0.11 -0.25,-0.25z",
    cartOn: "M10.6,9.6L7.4,6.4l1.4,-1.4 1.8,1.8 4.6,-4.6 1.4,1.4zM7,18c-1.1,0 -1.99,0.9 -1.99,2S5.9,22 7,22s2,-0.9 2,-2 -0.9,-2 -2,-2zM17,18c-1.1,0 -1.99,0.9 -1.99,2s0.89,2 1.99,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM7.17,14.75l0.03,-0.12 0.9,-1.63h7.45c0.75,0 1.41,-0.41 1.75,-1.03l3.86,-7.01L19.42,4h-0.01l-1.1,2 -2.76,5L8.53,11l-0.13,-0.27L6.16,6l-0.95,-2 -0.94,-2L1,2v2h2l3.6,7.59 -1.35,2.45c-0.16,0.28 -0.25,0.61 -0.25,0.96 0,1.1 0.9,2 2,2h12v-2L7.42,17c-0.13,0 -0.25,-0.11 -0.25,-0.25z",
    close: "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z",
    check: "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z",
    // Ajout rapide (0.6.20) : un plus et un bonhomme qui court, comme ic_quick_add sur Android.
    quickAdd: "M3,1h2v3h3v2h-3v3h-2v-3h-3v-2h3zM16.49,5.48c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12.89,19.38l1,-4.4 2.1,2v6h2v-7.5l-2.1,-2 0.6,-3c1.3,1.5 3.3,2.5 5.5,2.5v-2c-1.9,0 -3.5,-1 -4.3,-2.4l-1,-1.6c-0.4,-0.6 -1,-1 -1.7,-1 -0.3,0 -0.5,0.1 -0.8,0.1l-5.2,2.2v4.7h2v-3.4l1.8,-0.7 -1.6,8.1 -4.9,-1 -0.4,2 7,1.4z",
    // Icônes des onglets, les mêmes que la barre du bas de l'APK (0.6.18, demande de Greg).
    card: "M20,4H4c-1.11,0 -1.99,0.89 -1.99,2L2,18c0,1.11 0.89,2 2,2h16c1.11,0 2,-0.89 2,-2V6c0,-1.11 -0.89,-2 -2,-2zM20,18H4v-6h16v6zM20,8H4V6h16v2z",
    store: "M5,4h14a1,1 0 0,1 0,2H5a1,1 0 0,1 0,-2zM20.16,7.8C20.07,7.34 19.66,7 19.18,7H4.82C4.34,7 3.93,7.34 3.84,7.8L3,12v1c0,0.55 0.45,1 1,1v5c0,0.55 0.45,1 1,1h8c0.55,0 1,-0.45 1,-1v-5h4v5c0,0.55 0.45,1 1,1s1,-0.45 1,-1v-5c0.55,0 1,-0.45 1,-1v-1zM12,18H6v-4h6z",
// Articles (0.6.25, choix de Greg) : un sac élargi avec son anse, en traits.
    product: [
      ["M4,7.4H20A1.2,1.2 0 0,1 21.2,8.6V19.9A1.2,1.2 0 0,1 20,21.1H4A1.2,1.2 0 0,1 2.8,19.9V8.6A1.2,1.2 0 0,1 4,7.4z", 1.9],
      ["M8.2,10.8V6.6A3.8,3.8 0 0,1 15.8,6.6V10.8", 1.9],
    ],
    // Lien d'une carte ou d'une enseigne, adresse sur la carte (0.6.25), comme ic_link et ic_place sur Android.
    // Liste (0.6.24, demande de Greg) : la feuille au coin plié de l'icône des listes, avec des coches et des lignes, en traits [tracé, épaisseur].
    list: [
      ["M1.5,3.6H18.3L22.5,7.8V20.4H1.5zM18.3,3.6V7.8H22.5", 1.7],
      ["M3.6,8.7l1.1,1.1l1.9,-2.1M3.6,12.5l1.1,1.1l1.9,-2.1M3.6,16.3l1.1,1.1l1.9,-2.1M9.2,8.7H15M9.2,12.5H19.4M9.2,16.3H19.4", 1.2],
    ],
    // Achats (0.6.24, choix de Greg) : un portefeuille avec un e stylisé en €, comme ic_purchases sur Android.
    purchases: [
      ["M19,7.5V3.5H4.2a2,2 0 0,0 0,4H21.5V21H4.2a2,2 0 0,1 -2,-2V5.5", 1.8],
      ["M15.5,11.3a4.2,4.2 0 1,0 0,6M6.6,13.2H13.4M6.6,15.4H13.4", 1.4],
    ],
    search: "M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
    back: "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z",
    // Photo de l'ajout rapide (0.6.24), comme ic_camera sur Android.
    camera: "M12,8.8a4.2,4.2 0 1,0 0,8.4a4.2,4.2 0 1,0 0,-8.4zM12,15.2a2.2,2.2 0 1,1 0,-4.4a2.2,2.2 0 1,1 0,4.4zM9,2L7.17,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2h-3.17L15,2H9zM20,18H4V6h4.05l1.83,-2h4.24l1.83,2H20v12z",
    edit: "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a1 1 0 0 0 0-1.41l-2.34-2.34a1 1 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z",
    tag: "M21.41 11.58l-9-9C12.05 2.22 11.55 2 11 2H4c-1.1 0-2 .9-2 2v7c0 .55.22 1.05.59 1.42l9 9c.36.36.86.58 1.41.58s1.05-.22 1.41-.59l7-7c.37-.36.59-.86.59-1.41s-.23-1.06-.59-1.42zM13 20.01 4 11V4h7v-.01l9 9-7 7.02zM6.5 5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z",
    // Partages (0.8.0), en traits comme sur la maquette.
    lock: [["M6,11h12v9H6zM8.5,11V7.5a3.5,3.5 0 0 1 7,0V11", 1.9]],
    people: [["M9,4.5a3.4,3.4 0 1 0 0,6.8a3.4,3.4 0 1 0 0,-6.8zM2.5,19.5c0,-3.6 2.8,-5.8 6.5,-5.8s6.5,2.2 6.5,5.8M15.5,5a3.2,3.2 0 0 1 0,6M17.5,14.2c2.5,0.6 4,2.5 4,5.3", 1.9]],
    folder: [["M3,5.5h6l2,2.5h10v11H3z", 1.9]],
    more: "M12 8a2 2 0 1 0 0-4 2 2 0 0 0 0 4zm0 2a2 2 0 1 0 0 4 2 2 0 0 0 0-4zm0 6a2 2 0 1 0 0 4 2 2 0 0 0 0-4z",
    plus: "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z",
    save: "M17 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V7l-4-4zm-5 16a3 3 0 1 1 0-6 3 3 0 0 1 0 6zm3-10H5V5h10v4z",
  };
  /** Petit + en bas à droite des icônes « nouveau… » (0.6.22). */
  const ADD_BADGE = "M19.5,16h2v3h2.5v2h-2.5v3h-2v-3h-2.5v-2h2.5z";
  /**
   * Icône de ICONS ; « cardAdd », « storeAdd », « productAdd », « listAdd » : le picto de ce qu'on ajoute, réduit, avec
   * un petit + (0.6.22, demande de Greg), comme ic_*_add sur Android.
   */
  function svgIcon(name, size = 20) {
    const svg = document.createElementNS(SVG, "svg");
    svg.setAttribute("viewBox", "0 0 24 24");
    svg.setAttribute("width", String(size));
    svg.setAttribute("height", String(size));
    svg.setAttribute("aria-hidden", "true");
    const add = name.endsWith("Add") && name !== "quickAdd";
    const picto = document.createElementNS(SVG, "g");
    const shape = ICONS[add ? name.slice(0, -3) : name];
    for (const [d, stroke] of Array.isArray(shape) ? shape : [[shape, 0]]) {
      const path = document.createElementNS(SVG, "path");
      path.setAttribute("d", d);
      path.setAttribute("fill", stroke ? "none" : "currentColor");
      if (stroke) for (const [k, v] of [["stroke", "currentColor"], ["stroke-width", stroke], ["stroke-linecap", "round"], ["stroke-linejoin", "round"]]) path.setAttribute(k, String(v));
      picto.append(path);
    }
    if (add) {
      picto.setAttribute("transform", "scale(0.75)");
      const plus = document.createElementNS(SVG, "path");
      plus.setAttribute("d", ADD_BADGE);
      plus.setAttribute("fill", "currentColor");
      svg.append(picto, plus);
    } else svg.append(picto);
    return svg;
  }
  /** Bouton retour rond, couleur d'accent, flèche couleur du fond (0.6.11, demande de Greg). Sans `onBack` : ferme le dialogue. */
  function backButton(onBack) {
    return el(
      "button",
      {
        type: "button",
        class: "back",
        title: "Retour",
        "aria-label": "Retour",
        onclick: (e) => {
          const dialog = e.currentTarget.closest("dialog");
          leaveEditor(e.currentTarget.closest("form"), () => (onBack ? onBack() : dialog.close()));
        },
      },
      svgIcon("back", 22),
    );
  }
  /**
   * Avertissement en quittant une fiche modifiée sans l'enregistrer (0.6.16, demande de Greg). `guardEditor` note les
   * valeurs du formulaire à l'ouverture (et `extra()` : photos, couleurs, articles…) ; `leaveEditor` demande alors
   * « Enregistrer / Quitter sans enregistrer / Annuler » avant `leave` si quelque chose a changé.
   */
  function guardEditor(form, extra = () => "", initial = null) {
    const sign = () => JSON.stringify([...new FormData(form)].map(([k, v]) => [k, typeof v === "string" ? v : v.name])) + extra();
    const start = initial == null ? sign() : initial;
    form.dirty = () => sign() !== start;
    // Flèche retour rouge tant que la fiche a des modifications non enregistrées (0.6.17, demande de Greg).
    const refresh = () => {
      const dirty = !readOnly && form.dirty();
      const back = form.querySelector(".back");
      if (back) back.classList.toggle("alert", dirty);
      // Disquette flottante grise tant qu'il n'y a rien à enregistrer, verte ensuite (retour de Greg sur la 0.6.24).
      const save = form.querySelector(".save.float");
      if (save) save.classList.toggle("ready", dirty);
    };
    for (const type of ["input", "change", "focusin"]) form.addEventListener(type, refresh);
    form.addEventListener("click", () => setTimeout(refresh, 0));
    refresh();
    return start;
  }
  /** Petite confirmation dans la page (pas la fenêtre du navigateur) ; renvoie true si l'on confirme. */
  function askConfirm(title, text, okLabel) {
    return new Promise((resolve) => {
      let dialog = $("leave-dialog");
      if (!dialog) {
        dialog = el("dialog", { id: "leave-dialog" });
        document.body.append(dialog);
      }
      let answer = false;
      const done = (ok) => () => ((answer = ok), dialog.close());
      dialog.onclose = () => resolve(answer);
      fill(
        dialog,
        el(
          "div",
          { class: "editor" },
          el("h2", {}, title),
          el("p", {}, text),
          el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: done(false) }, "Annuler"), el("button", { type: "button", class: "primary", onclick: done(true) }, okLabel)),
        ),
      );
      dialog.showModal();
    });
  }
  function leaveEditor(form, leave) {
    if (!form || readOnly || !form.dirty || !form.dirty()) return leave();
    let dialog = $("leave-dialog");
    if (!dialog) {
      dialog = el("dialog", { id: "leave-dialog" });
      document.body.append(dialog);
    }
    dialog.onclose = null;
    const close = (then) => () => (dialog.close(), then && then());
    fill(
      dialog,
      el(
        "div",
        { class: "editor" },
        el("h2", {}, "Modifications non enregistrées"),
        el("p", {}, "Enregistrer les modifications avant de quitter ?"),
        el(
          "div",
          { class: "dialog-actions" },
          el("button", { type: "button", onclick: close() }, "Annuler"),
          el("button", { type: "button", onclick: close(leave) }, "Quitter sans enregistrer"),
          el("button", { type: "button", class: "primary", onclick: close(() => form.requestSubmit()) }, "Enregistrer"),
        ),
      ),
    );
    dialog.showModal();
  }

  /** Titre d'un écran avec le bouton retour à gauche ; `extra` : boutons à droite (crayon…). */
  function dialogTitle(text, onBack, ...extra) {
    return el("div", { class: "dialog-title" }, backButton(onBack), el("h2", {}, text), extra.length ? el("div", { class: "title-actions" }, extra) : null);
  }
  /**
   * Bande grisée en haut d'une fiche, affichée ou en modification (0.6.24, demande de Greg) : icône et nom de l'élément,
   * boutons à droite, comme DetailTopBar sur Android. Le retour flotte en bas à gauche : `floatingBack`, dernier élément de la fiche.
   */
  function detailBand(logo, name, ...actions) {
    return el("div", { class: "detail-band" }, logo, el("h2", {}, name), actions);
  }
  /** Icône de la bande d'un formulaire, qui suit en direct le nom, la photo et les couleurs : `paintBandIcon` la redessine. */
  const bandIcon = () => el("span", { class: "band-icon" });
  function paintBandIcon(form, kind, obj) {
    const holder = form.querySelector(".band-icon");
    if (holder) holder.replaceChildren(icon(kind, obj, 40));
  }
  function floatingBack(onBack) {
    const button = backButton(onBack);
    button.classList.add("float");
    return button;
  }
  /** Bouton « Enregistrer » : une disquette (0.6.12, demande de Greg). */
  function saveButton(attrs) {
    return el("button", { type: "submit", class: "primary save", title: "Enregistrer", "aria-label": "Enregistrer", ...attrs }, svgIcon("save", 22));
  }
  /** Bas d'un formulaire (0.6.24, demande de Greg) : retour flottant à gauche, disquette flottante à droite. */
  function floatingBar(onBack) {
    return el("div", { class: "float-bar" }, floatingBack(onBack), saveButton({ class: "primary save float" }));
  }
  /** Bouton crayon « Modifier ». */
  function editButton(onclick) {
    return el("button", { type: "button", class: "icon-button edit-only", title: "Modifier", "aria-label": "Modifier", onclick }, svgIcon("edit"));
  }

  /** Bouton rempli à l'accent des écrans de modification (0.6.25), avec une petite icône facultative. */
  function tonalButton(text, onclick, iconName) {
    return el("button", { type: "button", class: "tonal", onclick }, iconName && svgIcon(iconName, 18), text);
  }
  /** Adresse web d'un texte (« https://… », « www.… » ou « site.fr »), ou null si c'est autre chose (adresse postale…). */
  function webLink(text) {
    const t = (text || "").trim();
    if (/^https?:\/\/\S+$/i.test(t)) return t;
    return /^[\p{L}\d_-]+(\.[\p{L}\d_-]+)*\.[a-z]{2,}(\/\S*)?$/iu.test(t) ? `https://${t}` : null;
  }

  // --- Affichage des cartes (Réglages, 0.6.11) ---
  const CARD_INFOS = { none: "Rien", store: "Enseigne", number: "Numéro raccourci", both: "Enseigne et numéro" };
  const CARD_SORTS = { used: "Plus utilisées", recent: "Récentes", type: "Par type d'enseigne" };
  const cardInfo = () => (CARD_INFOS[localStorage.getItem("markgo.cardInfo")] ? localStorage.getItem("markgo.cardInfo") : "none");
  const cardCompact = () => localStorage.getItem("markgo.cardCompact") === "1";
  /** Onglet d'une zone d'affichage (« lists-archived » → « lists ») ; null pour Parcourir et les autres. */
  const TABS = ["cards", "stores", "products", "lists", "purchases"];
  const tabOf = (scope) => TABS.find((t) => scope === t || scope.startsWith(`${t}-`)) || null;
  /**
   * Réglages de l'onglet (0.6.19, demande de Greg) : compact et infos sous le nom, pour chaque onglet. Avant, « compact »
   * était commun à tous les onglets : il sert de valeur par défaut.
   */
  const tabCompact = (scope) => {
    const tab = tabOf(scope);
    if (!tab || tab === "cards") return cardCompact();
    const v = localStorage.getItem(`markgo.compact.${tab}`);
    return v === null ? cardCompact() : v === "1";
  };
  const tabInfo = (tab) => localStorage.getItem(`markgo.info.${tab}`) !== "0";
  /** Sous-titre d'une entrée : infos, ou seulement la mention Démo en « nom seul ». */
  const entrySub = (tab, obj, full) => (tabInfo(tab) ? full : obj.demo ? "Démo" : "");
  const cardSort = () => (CARD_SORTS[localStorage.getItem("markgo.cardSort")] ? localStorage.getItem("markgo.cardSort") : "used");

  /** Ordre des catégories (0.7.3, demande de Greg), un choix pour chaque famille dans ce navigateur ; il vaut partout où elles s'affichent. */
  const CATEGORY_SORTS = { manual: "Manuel", name: "Alphabétique", modified: "Date de modification", used: "Plus utilisées" };
  const categorySort = (kind) => (CATEGORY_SORTS[localStorage.getItem(`markgo.categorySort.${kind}`)] ? localStorage.getItem(`markgo.categorySort.${kind}`) : "manual");
  const orderCategories = () => core.orderCategories(snapshot, history, Object.fromEntries([core.STORE_TYPE, core.AISLE].map((k) => [k, categorySort(k)])));

  // Icônes en contour (0.4.2), même dessin qu'Android (Icons.kt) : repère de 80 de haut, trait de 4.
  const SVG = "http://www.w3.org/2000/svg";
  const ICON_SHAPES = {
    card: { width: 100, letterY: 49, fills: ["M12 0 H88 A12 12 0 0 1 100 12 V68 A12 12 0 0 1 88 80 H12 A12 12 0 0 1 0 68 V12 A12 12 0 0 1 12 0 Z"], paths: ["M12 0 H88 A12 12 0 0 1 100 12 V68 A12 12 0 0 1 88 80 H12 A12 12 0 0 1 0 68 V12 A12 12 0 0 1 12 0 Z", "M0 18 H100"], lines: ["M2 18 H98"] },
    // Coins arrondis (0.6.24, demande de Greg).
    store: { width: 100, letterY: 51, fills: ["M6 22 Q0 22 3.4 17 L11.1 5.8 Q15 0 22 0 H78 Q85 0 88.9 5.8 L96.6 17 Q100 22 94 22 Z", "M7 22 V70 Q7 80 17 80 H83 Q93 80 93 70 V22 Z"], paths: ["M6 22 Q0 22 3.4 17 L11.1 5.8 Q15 0 22 0 H78 Q85 0 88.9 5.8 L96.6 17 Q100 22 94 22 Z", "M7 22 V70 Q7 80 17 80 H83 Q93 80 93 70 V22"], lines: ["M8 22 H92"] },
    // Lettre à gauche, coches et lignes à droite (0.6.24, demande de Greg).
    list: { width: 100, letterX: 27, letterY: 42, letterSize: 38, letterWidth: 42, fills: ["M0 0 H80 L100 20 V80 H0 Z"], paths: ["M0 0 H80 L100 20 V80 H0 Z", "M80 0 V20 H100", "M52 30 l4 4 l7 -8", "M72 31 H88", "M52 52 l4 4 l7 -8", "M72 53 H88"], lines: ["M80 0 V20 H100", "M52 30 l4 4 l7 -8", "M72 31 H88", "M52 52 l4 4 l7 -8", "M72 53 H88"] },
    product: { width: 100, letterY: 40, fills: ["M8 0 H92 A8 8 0 0 1 100 8 V72 A8 8 0 0 1 92 80 H8 A8 8 0 0 1 0 72 V8 A8 8 0 0 1 8 0 Z"], paths: ["M8 0 H92 A8 8 0 0 1 100 8 V72 A8 8 0 0 1 92 80 H8 A8 8 0 0 1 0 72 V8 A8 8 0 0 1 8 0 Z"], lines: [] },
  };

  // Zone de la photo d'icône et largeur utile du texte, par forme (mêmes valeurs qu'Android, Icons.kt).
  const ICON_INNER = {
    card: { x: 8, y: 25, w: 84, h: 48 },
    store: { x: 14, y: 28, w: 72, h: 46 },
    list: { x: 8, y: 27, w: 84, h: 46 },
    product: { x: 8, y: 8, w: 84, h: 64 },
  };
  let clipId = 0;
  const ICON_DIRS = { card: "cards", store: "stores", list: "lists", product: "products" };
  const ICON_SLOTS = { product: "photo" }; // nom de la photo affichée dans l'icône, « icon » par défaut

  /** Taille de police selon la longueur du texte, pour qu'il tienne dans la largeur utile. */
  function iconFontSize(label, width, max = 34) {
    const count = typeof Intl !== "undefined" && Intl.Segmenter
      ? [...new Intl.Segmenter("fr", { granularity: "grapheme" }).segment(label)].length
      : Array.from(label).length;
    return Math.min(max, Math.floor((0.9 * width) / (count * 0.62)));
  }

  /**
   * Icône en contour d'un objet ({ id, name, color, textColor, bgColor, iconText }) : trait de sa couleur,
   * puis sa petite photo, sinon son texte (initiale par défaut) dans la couleur de la lettre.
   */
  function icon(kind, obj, height) {
    const filled = isWallet();
    const shape = ICON_SHAPES[kind];
    const inner = ICON_INNER[kind];
    const h = height || 40;
    const svg = document.createElementNS(SVG, "svg");
    svg.setAttribute("viewBox", `-2 -2 ${shape.width + 4} 84`);
    svg.setAttribute("width", String(Math.round((h * (shape.width + 4)) / 84)));
    svg.setAttribute("height", String(h));
    svg.setAttribute("class", "icon");
    svg.setAttribute("aria-hidden", "true");
    // Portefeuille (0.7.0) : icône pleine, lettre et traits par-dessus ; gris neutre sans couleur choisie.
    const solid = filled ? core.filledColors(obj) : null;
    const stroke = solid ? solid.ink || "var(--sig-ink)" : color(obj.color) || "currentColor";
    const fill = solid ? solid.fill || "var(--sig)" : color(obj.bgColor);
    if (fill) {
      for (const d of shape.fills) {
        const path = document.createElementNS(SVG, "path");
        path.setAttribute("d", d);
        path.setAttribute("fill", fill);
        // Portefeuille : un liseré pour une icône presque blanche ou presque noire, qui se perdrait sur le fond.
        if (solid && solid.fill && (core.contrastRatio(solid.fill, "#FFFFFF") < 1.3 || core.contrastRatio(solid.fill, "#000000") < 1.5)) for (const [k, v] of [["stroke", "var(--muted)"], ["stroke-width", "2"], ["stroke-opacity", ".6"]]) path.setAttribute(k, v);
        svg.append(path);
      }
    }
    for (const d of filled ? shape.lines : shape.paths) {
      const path = document.createElementNS(SVG, "path");
      path.setAttribute("d", d);
      path.setAttribute("fill", "none");
      path.setAttribute("stroke", stroke);
      path.setAttribute("stroke-width", "4");
      path.setAttribute("stroke-linecap", "round");
      path.setAttribute("stroke-linejoin", "round");
      if (filled) path.setAttribute("opacity", ".75");
      svg.append(path);
    }
    const label = core.iconLabel(obj.name, obj.iconText);
    const text = document.createElementNS(SVG, "text");
    text.setAttribute("x", String(shape.letterX || shape.width / 2));
    text.setAttribute("y", String(shape.letterY));
    text.setAttribute("text-anchor", "middle");
    text.setAttribute("dominant-baseline", "central");
    text.setAttribute("font-size", String(shape.letterWidth ? iconFontSize(label, shape.letterWidth, shape.letterSize) : iconFontSize(label, inner.w)));
    text.setAttribute("font-weight", "700");
    text.setAttribute("fill", (filled ? null : color(obj.textColor)) || stroke);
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
        // Portefeuille : la photo d'un article remplit toute l'icône.
        const full = filled && kind === "product";
        const area = full ? { x: 0, y: 0, w: 100, h: 80 } : inner;
        for (const [k, v] of Object.entries({ x: area.x, y: area.y, width: area.w, height: area.h, rx: full ? 14 : 6 })) rect.setAttribute(k, String(v));
        clip.append(rect);
        const image = document.createElementNS(SVG, "image");
        for (const [k, v] of Object.entries({ x: area.x, y: area.y, width: area.w, height: area.h })) image.setAttribute(k, String(v));
        image.setAttribute("href", url);
        image.setAttribute("preserveAspectRatio", "xMidYMid slice");
        image.setAttribute("clip-path", `url(#${id})`);
        text.remove();
        if (full) svg.replaceChildren();
        svg.append(clip, image);
      });
    }
    return svg;
  }

  // --- Gestes (0.6.23, demandes de Greg), mêmes durées que sur Android (Gestures.kt) ---

  /** En dessous, c'est un appui bref ; au-delà, la couleur commence à remplir la ligne, puis l'appui long agit. */
  const HOLD_DELAY = 250;
  const HOLD_FILL = 500;
  /** À la souris, un clic attend ce délai avant d'ouvrir la fiche, au cas où un second clic suivrait. */
  const DOUBLE_CLICK = 300;
  /**
   * Gestes au doigt ou à la souris sur [node] : `onhold`, appui long avec une couleur qui remplit [fillNode] (aussi le clic
   * droit, et le double clic à la souris, sauf si `double` est faux) ; `onswipe`, glissement vers la droite, [node] étant alors dans une boîte `.swipe`. Relâcher avant la fin du
   * remplissage vaut un appui bref (choix de Greg) ; défiler ou glisser n'ouvre rien.
   */
  function gestures(node, { onhold = null, onswipe = null, fillNode = node, double = true }) {
    if (!onhold && !onswipe) return node;
    let start = null; // appui en cours : { id, x, y, swiping, dx }
    let skipClick = false;
    let clickTimer = null;
    let timers = [];
    const box = () => node.closest(".swipe");
    const stopFill = () => {
      timers.forEach(clearTimeout);
      timers = [];
      fillNode.classList.remove("holding");
    };
    const threshold = () => Math.min(96, node.offsetWidth * 0.4);
    const slide = (dx) => {
      node.style.transform = dx ? `translateX(${dx}px)` : "";
      box().style.setProperty("--dx", `${dx}px`);
      box().classList.toggle("armed", dx >= threshold());
    };
    const end = () => {
      stopFill();
      if (start && start.swiping) {
        node.classList.remove("sliding");
        slide(0);
      }
      start = null;
    };
    if (onhold) fillNode.classList.add("holdable");
    if (onswipe) node.classList.add("swipeable");
    node.addEventListener("pointerdown", (e) => {
      skipClick = false;
      if (e.button !== 0 || !e.isPrimary) return;
      start = { id: e.pointerId, x: e.clientX, y: e.clientY, swiping: false, dx: 0 };
      if (!onhold) return;
      timers = [
        setTimeout(() => fillNode.classList.add("holding"), HOLD_DELAY),
        setTimeout(() => {
          end();
          skipClick = true;
          if (navigator.vibrate) navigator.vibrate(20);
          onhold();
        }, HOLD_DELAY + HOLD_FILL),
      ];
    });
    node.addEventListener("pointermove", (e) => {
      if (!start || e.pointerId !== start.id) return;
      const zoom = UI_SCALES[uiScaleName()].factor;
      const dx = (e.clientX - start.x) / zoom;
      const dy = (e.clientY - start.y) / zoom;
      if (!start.swiping) {
        if (Math.hypot(dx, dy) < 10) return;
        stopFill();
        skipClick = true;
        if (!onswipe || dx < Math.abs(dy)) return void (start = null);
        start.swiping = true;
        node.setPointerCapture(e.pointerId);
        node.classList.add("sliding");
      }
      start.dx = Math.max(0, Math.min(dx, threshold() * 1.4));
      slide(start.dx);
    });
    node.addEventListener("pointerup", () => {
      const add = start && start.swiping && start.dx >= threshold();
      end();
      if (add) onswipe();
    });
    node.addEventListener("pointercancel", end);
    node.addEventListener("pointerleave", () => start && !start.swiping && end());
    node.addEventListener("dragstart", (e) => e.preventDefault());
    node.addEventListener(
      "click",
      (e) => {
        const stop = () => (e.preventDefault(), e.stopImmediatePropagation());
        if (skipClick) return ((skipClick = false), stop());
        // Double clic à la souris (demande de Greg) ; au doigt et au clavier, le clic part tout de suite.
        if (!onhold || !double || e.pointerType !== "mouse") return;
        stop();
        if (clickTimer) {
          clearTimeout(clickTimer);
          clickTimer = null;
          return onhold();
        }
        clickTimer = setTimeout(() => ((clickTimer = null), node.click()), DOUBLE_CLICK);
      },
      true,
    );
    // Clic droit (ou touche Menu) : tout de suite. Au doigt, Chrome l'envoie pendant l'appui long, qui suit son cours.
    if (onhold)
      node.addEventListener("contextmenu", (e) => {
        e.preventDefault();
        if (!start && !skipClick) onhold();
      });
    return node;
  }

  /** Message bref en bas de l'écran (résultat d'import, erreur…) ; [action] : { label, run }, un bouton dans le message. */
  function toast(message, isError, action) {
    const t = $("toast");
    t.replaceChildren(message);
    if (action) t.append(el("button", { type: "button", onclick: () => ((t.hidden = true), action.run()) }, action.label));
    t.className = `toast${isError ? " error" : ""}${action ? " with-action" : ""}`;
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
        return "Accès au dossier refusé : le navigateur a retiré l'autorisation. Rouvrez le dossier (menu ⋮, Partage et dossiers).";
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
        ...(twoD ? {} : { height: 18 }), // bwip-js refuse une hauteur indéfinie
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

  /** Photo de ticket de caisse (0.6.15) : niveaux de gris, côté long 800 px (ou choisi), qualité baissée jusqu'à ~30 Ko. */
  async function prepareTicket(bitmap, crop, side = 800) {
    const r = crop || { x: 0, y: 0, w: bitmap.width, h: bitmap.height };
    const scale = Math.min(1, side / Math.max(r.w, r.h));
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.round(r.w * scale));
    canvas.height = Math.max(1, Math.round(r.h * scale));
    const ctx = canvas.getContext("2d");
    ctx.drawImage(bitmap, r.x, r.y, r.w, r.h, 0, 0, canvas.width, canvas.height);
    const img = ctx.getImageData(0, 0, canvas.width, canvas.height);
    const d = img.data;
    for (let i = 0; i < d.length; i += 4) d[i] = d[i + 1] = d[i + 2] = Math.round(0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2]);
    ctx.putImageData(img, 0, 0);
    for (let quality = 0.7; ; quality -= 0.1) {
      const blob = await new Promise((resolve) => canvas.toBlob(resolve, "image/jpeg", quality));
      if (blob.size <= 30000 || quality <= 0.35) return new Uint8Array(await blob.arrayBuffer());
    }
  }

  // --- Ouverture du dossier ---

  // Échap sur une fiche modifiée : même avertissement que la flèche retour (0.6.16).
  document.addEventListener(
    "cancel",
    (e) => {
      const dialog = e.target;
      if (!(dialog instanceof HTMLDialogElement) || dialog.id === "leave-dialog") return;
      const form = dialog.querySelector("form");
      if (form && form.dirty && form.dirty() && !readOnly) {
        e.preventDefault();
        leaveEditor(form, () => dialog.close());
      }
    },
    true,
  );

  async function start() {
    $("version").textContent = VERSION;
    $("brand-version").textContent = VERSION;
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
    if ($("content").hidden) show("start");
    const p = $("start-error");
    p.textContent = message;
    p.hidden = false;
  }

  /** Point d'entrée commun, aussi utilisé par les tests de la page avec un dossier simulé. */
  async function useFolder(adapter) {
    $("start").hidden = true;
    setLoading(true);
    try {
      await openFolder(adapter);
    } finally {
      if (!refreshing) setLoading(false);
    }
  }

  async function openFolder(adapter) {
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
    if (status.kind === "share") {
      show("start");
      return startError("Ce dossier est un dossier partagé. Ouvrez d'abord votre dossier personnel, puis ajoutez celui-ci dans ⋮ → Partage et dossiers.");
    }
    if (status.kind === "invalid") {
      show("start");
      return startError(status.message);
    }
    if (status.needsMigration && !status.readOnly) {
      const moved = await core.migrate(adapter);
      if (moved) toast(`${plural(moved, "photo rangée à côté de sa fiche", "photos rangées à côté de leur fiche")} (nouveau format du dossier).`);
    }
    personal = adapter;
    readOnly = status.readOnly;
    await mountShares();
    document.body.classList.toggle("readonly", readOnly);
    $("folder-name").textContent = folderLabel();
    // Lancement rapide (0.6.19) : sur Chrome Android, lire tout le dossier prend une vingtaine de secondes. La copie
    // locale du dernier chargement s'affiche tout de suite, puis le dossier est relu en arrière-plan et la remplace.
    const cached = await fsa.savedCache();
    if (cached && cached.name === adapter.name) {
      try {
        const memory = cachedFolder(cached);
        [snapshot, history] = await Promise.all([core.load(memory), core.loadHistory(memory)]);
        orderCategories();
        render();
        show("content");
      } catch (e) {
        console.warn("Copie locale illisible", e);
      }
    }
    await refresh();
  }

  /**
   * Enregistre les listes de dossiers et les fichiers texte lus par [adapter] pendant un chargement, pour la copie
   * locale (0.6.19). Écritures, photos : celles du vrai dossier.
   */
  function recordingFolder(adapter) {
    const lists = new Map();
    const texts = new Map();
    const rec = Object.create(adapter);
    rec.list = async (dir) => {
      const entries = await adapter.list(dir);
      lists.set(dir, entries);
      return entries;
    };
    rec.readText = async (path) => {
      const text = await adapter.readText(path);
      if (text !== null) texts.set(path, text);
      loadingProgress(texts.size);
      return text;
    };
    rec.cache = () => ({ name: adapter.name, lists, texts, sharing: adapter.sharing });
    return rec;
  }

  /**
   * Indicateur de lecture du dossier (0.6.20, demande de Greg) : tant que rien n'est affiché (premier chargement, sans
   * copie locale), barre animée sous l'en-tête et nombre de fichiers lus au milieu de l'écran. Une fois la page
   * affichée, la relecture en arrière-plan n'est signalée que par « mise à jour… » à côté du nom du dossier.
   */
  function setLoading(on) {
    const empty = $("content").hidden;
    $("loading").hidden = !on || !empty;
    $("loading").classList.toggle("full", on && empty);
    if (folder) $("folder-name").textContent = on && !empty ? `${folderLabel()} · mise à jour…` : folderLabel();
    if (on) loadingProgress(0);
  }
  function loadingProgress(n) {
    if ($("loading").hidden) return;
    $("loading-text").textContent = n ? `Lecture du dossier… ${plural(n, "fichier lu", "fichiers lus")}` : "Lecture du dossier…";
  }

  /** Dossier en lecture seule tiré de la copie locale ; les photos viennent du vrai dossier. */
  function cachedFolder(cache) {
    const real = folder;
    return {
      name: cache.name,
      sharing: cache.sharing,
      list: async (dir) => cache.lists.get(dir) || [],
      readText: async (path) => (cache.texts.has(path) ? cache.texts.get(path) : null),
      readBytes: (path) => real.readBytes(path),
      readBlob: (path) => real.readBlob(path),
    };
  }

  let refreshing = null;
  let refreshAgain = false;
  /** Relit le dossier. Un appel pendant une lecture en cours en relance une seule à la fin, au lieu de lire deux fois en parallèle (0.6.18). */
  function refresh() {
    if (refreshing) return ((refreshAgain = true), refreshing);
    refreshing = (async () => {
      setLoading(true);
      try {
        do {
          refreshAgain = false;
          // Partages (0.8.0) : copies et changements des autres, avant la lecture.
          await folder.sync().catch((e) => toast(`Partages : ${friendlyError(e)}`, true));
          // Fiches et journaux lus en même temps (0.6.18).
          const rec = recordingFolder(folder);
          [snapshot, history] = await Promise.all([core.load(rec), core.loadHistory(rec)]);
          folder.forget();
          orderCategories();
          fsa.saveCache(rec.cache()).catch((e) => console.warn("Copie locale non enregistrée", e));
          await prunePhotoUrls();
        } while (refreshAgain);
        // Pas de nouvel affichage sous le doigt pendant un appui long ou un glissement (0.6.23).
        while (document.querySelector(".holding, .sliding")) await new Promise((r) => setTimeout(r, 50));
        render();
        show("content");
      } finally {
        refreshing = null;
        setLoading(false);
      }
    })();
    return refreshing;
  }

  /**
   * Après une relecture, garde les photos déjà chargées dont le fichier n'a pas changé (0.6.2) ; les autres
   * (effacées, modifiées par un autre appareil, retouchées) seront relues.
   */
  async function prunePhotoUrls() {
    await Promise.all([...photoUrls].map(async ([key, url]) => {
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
    }));
  }

  // --- Rendu ---

  function render() {
    renderBanners();
    if (folder) rememberShares();
    if (folder) $("folder-name").textContent = folderLabel();
    renderCards();
    renderStores();
    renderProducts();
    renderLists();
    renderPurchases();
    $("menu-demo-remove").hidden = !tools.hasDemoData(snapshot);
    const trash = trashObjects().length;
    $("menu-trash").textContent = trash ? `Corbeille (${trash})` : "Corbeille";
    const issues = snapshot.conflicts.length + snapshot.problems.length + snapshot.ignoredListFolders.length;
    $("menu-problems").textContent = issues ? `Problèmes du dossier (${issues})` : "Problèmes du dossier";
    $("menu-tools").textContent = issues ? `Outils (${issues} à voir)` : "Outils";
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
    if (closedShares.length) {
      box.append(el("div", { class: "banner" }, `${plural(closedShares.length, "dossier partagé fermé", "dossiers partagés fermés")} : le navigateur redemande l'accès à chaque visite.`, el("button", { type: "button", onclick: reopenShares }, "Rouvrir")));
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
    // Cartes : « Tris » à la place des groupes par magasin (0.6.11).
    // Listes : plus de groupes par enseigne (0.7.3), une liste n'en a plus.
    const layouts = screen === "cards" ? LAYOUTS.map(([k, l]) => [k, k === "sections" ? "Tris" : l]) : LAYOUTS.filter(([k]) => layoutAllowed(screen, k));
    const draw = () => {
      const current = layoutName(screen);
      const i = layouts.findIndex(([k]) => k === current);
      const [, label] = layouts[i];
      const [nextKey, nextLabel] = layouts[(i + 1) % layouts.length];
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
    button.refresh = draw;
    return button;
  }
  // L'onglet Cartes a son propre réglage en Portefeuille (grille de cartes pleines par défaut) et en Précision (lignes).
  const layoutKey = (screen) => (screen === "cards" && isWallet() ? `markgo.layout.${styleName()}.cards` : screen === "browse" ? "markgo.browseLayout" : `markgo.layout.${screen}`);
  const layoutAllowed = (screen, layout) => screen !== "lists" || layout !== "sections";
  const layoutName = (screen) => {
    const valid = (v) => LAYOUTS.some(([k]) => k === v && layoutAllowed(screen, k));
    const v = localStorage.getItem(layoutKey(screen));
    if (valid(v)) return v;
    if (screen === "cards" && isWallet()) return isPrecision() ? "rows" : "grid";
    const fallback = localStorage.getItem(layoutKey("browse"));
    return valid(fallback) ? fallback : "rows";
  };
  /** Groupes ouverts par onglet, en affichage Groupes. */
  const openGroups = new Map();

  /**
   * Affiche des entrées groupées dans [box] selon la mise en page choisie. [groups] : [[titre, entrées]] ; une entrée a
   * kind, obj, title, sub, star?, photo? (chemin de la vignette en grille), wide? (vignette au format carte), onclick,
   * onhold? (appui long ou clic droit), onswipe? (glissement vers la droite), after? (bouton à côté de la ligne). [headers] : titres de groupe en Lignes et Grille.
   * [expandAll] : en Groupes, tout ouvrir (recherche en cours). Un groupe peut porter un troisième élément, affiché à droite
   * du titre (total du mois) ; une entrée, `aside` (montant à droite) et `progress` (0 à 1, barre sous le nom).
   */
  /** Titre de groupe et son complément : à droite en Portefeuille, à la suite en Classique. */
  function groupTitle(title, aside, sep = " · ") {
    if (!aside) return el("h3", { class: "group" }, title);
    return isWallet() ? el("h3", { class: "group" }, el("span", {}, title), el("span", { class: "aside" }, aside)) : el("h3", { class: "group" }, `${title}${sep}${aside}`);
  }

  /** Barre d'avancement d'une liste, de 0 à 1 (Portefeuille). */
  function progressBar(value) {
    const fillBar = el("i");
    fillBar.style.width = `${Math.round(value * 100)}%`;
    return el("span", { class: "progress", "aria-hidden": "true" }, fillBar);
  }

  /** Carte pleine à la couleur de l'enseigne (Portefeuille, 0.7.0) : nom, étoile, initiale géante ou photo d'icône. */
  function plasticCard(e) {
    const { fill: background, ink } = core.filledColors(e.obj);
    const who = avatars(e.obj); // en haut à droite, avant l'étoile (0.8.1, demande de Greg)
    const mono = el("span", { class: "mono", "aria-hidden": "true" }, core.iconLabel(e.obj.name, e.obj.iconText));
    const node = el(
      "button",
      { type: "button", class: "plastic" + (e.star ? " favorite" : "") + (who ? ` shared-${Math.min(who.children.length, 2)}` : ""), onclick: e.onclick },
      mono,
      el("span", { class: "nm" }, e.title),
      e.sub && el("span", { class: "sub" }, e.sub),
      who,
      e.star && el("span", { class: "star", title: "Favori" }, "★"),
    );
    node.style.background = background || "var(--sig)";
    node.style.color = ink || "var(--sig-ink)";
    const logo = core.photo(snapshot, "cards", e.obj.id, "icon");
    if (logo) photoUrl(logo).then((url) => url && mono.replaceWith(el("img", { class: "logo-photo", src: url, alt: "" })));
    return node;
  }

  /** Titre de groupe spécial : une légère séparation sans titre (favorites / autres cartes, 0.6.10). */
  const SEPARATOR = "\u0000separator";

  function renderEntries(box, scope, groups, { headers = false, expandAll = false, unit = ["élément", "éléments"], layout: forced = null, compact = tabCompact(scope) } = {}) {
    const layout = forced || layoutName(scope.split("-")[0]);
    box.className = `entries layout-${layout}${compact ? " compact" : ""}`;
    box.replaceChildren();
    if (!openGroups.has(scope)) openGroups.set(scope, new Set());
    const open = openGroups.get(scope);
    // Fond coloré et picto liste sous un article qu'on glisse (0.6.23).
    const withGestures = (node, e) => {
      gestures(node, e);
      return e.onswipe ? el("div", { class: "swipe" }, el("div", { class: "swipe-back" }, svgIcon("listAdd", 24)), node) : node;
    };
    const row = (e, h) => {
      const tile = el(
        "button",
        { type: "button", class: "row tile", onclick: e.onclick },
        icon(e.kind, e.obj, h),
        el(
          "div",
          { class: "info" },
          el("div", { class: "name" }, e.title),
          e.sub && el("div", { class: "sub" }, e.sub),
          e.progress != null && progressBar(e.progress),
        ),
        avatars(e.who || e.obj),
        e.aside && el("span", { class: "aside" }, e.aside),
        // L'étoile tout à droite, après les pastilles des partages (0.8.1, demande de Greg).
        e.star && el("span", { class: "star", title: "Favori" }, "★"),
      );
      const node = withGestures(tile, e);
      return e.after ? el("div", { class: "product-row" }, node, e.after) : node;
    };
    const tile = (e) => {
      if (scope === "cards" && isWallet() && !isPrecision()) return withGestures(plasticCard(e), e);
      const im = el("div", { class: "im" + (e.wide ? " wide" : "") }, icon(e.kind, e.obj, 56));
      if (e.photo) photoUrl(e.photo).then((url) => url && im.replaceChildren(el("img", { src: url, alt: "" })));
      const who = avatars(e.who || e.obj);
      const node = el(
        "button",
        { type: "button", class: "browse-tile", onclick: e.onclick },
        im,
        e.star && el("span", { class: "ok" }, "★"),
        who ? el("span", { class: "with-avs" }, el("span", { class: "n" }, e.title), who) : el("span", { class: "n" }, e.title),
        el("span", { class: "sub" }, e.sub || " "),
        e.aside && el("span", { class: "aside" }, e.aside),
      );
      return withGestures(node, e);
    };
    for (const [rawTitle, entries, aside] of groups) {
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
                renderEntries(box, scope, groups, { headers, expandAll, unit, layout: forced, compact });
              },
            },
            el("span", {}, `${expanded ? "▾" : "▸"} ${title}`),
            el("span", { class: "sub" }, [aside, plural(entries.length, ...unit)].filter(Boolean).join(" · ")),
          ),
        );
        if (expanded) box.append(el("div", { class: "rows" }, entries.map((e) => row(e, 32))));
        continue;
      }
      if (headers && title) box.append(groupTitle(title, aside || (isPrecision() && String(entries.length))));
      const cardsClass = scope === "cards" && isWallet() && !isPrecision() ? "plastics" + (entries.every((e) => e.star) ? " stack" : "") : "browse-grid";
      box.append(layout === "grid" ? el("div", { class: cardsClass }, entries.map(tile)) : el("div", { class: "grid" }, entries.map((e) => row(e, compact ? 24 : undefined))));
    }
  }

  // --- Recherche derrière la loupe, dans chaque onglet (0.6.11, demande de Greg) ---

  /** État de la recherche par onglet : ouverte, texte, filtre (type ou rayon ; null = tous, "" = sans). */
  const searches = Object.fromEntries([...TABS, "items"].map((k) => [k, { open: false, q: "", filter: null }]));
  const PLACEHOLDERS = { cards: "Rechercher une carte…", stores: "Rechercher une enseigne…", products: "Rechercher un article…", lists: "Rechercher une liste…", purchases: "Rechercher un achat…", items: "Rechercher dans la liste…" };
  const searchPanels = {};
  const pageCounts = Object.fromEntries(TABS.map((t) => [t, el("span", { class: "page-count" })]));
  /** Panneau de recherche d'un onglet (champ + emplacement du filtre), créé une fois pour garder le focus. */
  function searchPanel(tab, onChange) {
    if (searchPanels[tab]) return searchPanels[tab];
    const field = el("input", { type: "search", class: "search", placeholder: PLACEHOLDERS[tab], "aria-label": PLACEHOLDERS[tab] });
    field.addEventListener("input", () => ((searches[tab].q = field.value), onChange()));
    const filter = el("div", { class: "search-filter" });
    const panel = el("div", { class: "search-panel", hidden: true }, field, filter);
    panel.field = field;
    panel.filter = filter;
    searchPanels[tab] = panel;
    return panel;
  }
  /** Loupe qui ouvre ou referme la recherche d'un onglet ; refermer efface la recherche. */
  function searchToggle(tab, onChange) {
    const panel = searchPanel(tab, onChange);
    const button = el("button", { type: "button", class: "icon-button search-toggle", title: "Rechercher", "aria-label": "Rechercher" }, svgIcon("search"));
    button.addEventListener("click", () => {
      const st = searches[tab];
      st.open = !st.open;
      if (!st.open) ((st.q = ""), (st.filter = null), (panel.field.value = ""));
      panel.hidden = !st.open;
      button.classList.toggle("on", st.open);
      onChange();
      if (st.open) panel.field.focus();
    });
    return button;
  }
  const matches = (q, ...texts) => !q || texts.filter(Boolean).join(" ").toLocaleLowerCase("fr").includes(q);

  /**
   * Filtre par type de magasin, en liste déroulante comme les rayons : « Tous les types (n) », chaque type utilisé
   * dans l'ordre des catégories, « Sans type (n) ».
   */
  function typeFilter(objects, typeOf, selected, onSelect) {
    const counts = new Map();
    for (const o of objects) counts.set(typeOf(o) || "", (counts.get(typeOf(o) || "") || 0) + 1);
    const options = [["*", `Tous les types (${objects.length})`], ...core.categoryNames(snapshot, core.STORE_TYPE).filter((t) => counts.get(t)).map((t) => [t, `${t} (${counts.get(t)})`])];
    if (counts.get("")) options.push(["", `Sans type (${counts.get("")})`]);
    const select = el(
      "select",
      { class: "filter", "aria-label": "Type d'enseigne" },
      options.map(([value, label]) => el("option", { value, selected: value === (selected === null ? "*" : selected) }, label)),
    );
    select.addEventListener("change", () => onSelect(select.value === "*" ? null : select.value));
    return select;
  }

  /** Infos sous le nom d'une carte, selon le réglage (0.6.11 : rien par défaut). */
  function cardSubtitle(card) {
    const info = cardInfo();
    const store = (info === "store" || info === "both") && core.ref(snapshot.stores, card.storeId);
    const number = (info === "number" || info === "both") && core.shortNumber(card.cardNumber || (card.barcode && card.barcode.value));
    return [card.demo && "Démo", store && store.name, number].filter(Boolean).join(" · ");
  }

  /** Nombre d'éléments d'un onglet : à côté de son nom, et en toutes lettres dans sa barre en Précision (« 8 cartes »). */
  function tabCount(tab, count, one, many) {
    const label = $(`count-${tab}`);
    if (label) label.textContent = `(${count})`;
    pageCounts[tab].textContent = plural(count, one, many);
  }

  function renderCards() {
    const all = core.sortedCards(snapshot);
    tabCount("cards", all.length, "carte", "cartes");
    const st = searches.cards;
    const typeOf = (c) => core.cardType(snapshot, c) || "";
    if (st.filter !== null && !all.some((c) => typeOf(c) === st.filter)) st.filter = null;
    const panel = searchPanels.cards;
    if (panel) panel.filter.replaceChildren(typeFilter(all, typeOf, st.filter, (t) => ((st.filter = t), renderCards())));
    const query = st.q.trim().toLocaleLowerCase("fr");
    const cards = all.filter((c) => {
      const store = core.ref(snapshot.stores, c.storeId);
      return (st.filter === null || typeOf(c) === st.filter) && matches(query, c.name, store && store.name, c.cardNumber, c.barcode && c.barcode.value, c.notes);
    });
    const box = $("cards");
    const sorting = layoutName("cards") === "sections";
    const sorts = $("card-sorts");
    sorts.hidden = !sorting;
    // Tris au choix (0.6.11, à la place des groupes par magasin) : plus utilisées, récentes, par type de magasin.
    sorts.replaceChildren(
      ...Object.entries(CARD_SORTS).map(([k, label]) =>
        el("button", { type: "button", class: "chip" + (k === cardSort() ? " selected" : ""), "aria-pressed": String(k === cardSort()), onclick: () => (localStorage.setItem("markgo.cardSort", k), renderCards()) }, label),
      ),
    );
    if (!cards.length) {
      box.className = "entries";
      box.replaceChildren(el("p", { class: "empty" }, query || st.filter !== null ? "Aucune carte ne correspond." : "Aucune carte dans ce dossier."));
      return;
    }
    const opens = history.opens || new Map();
    const sort = cardSort();
    const entry = (card) => {
      const use = opens.get(card.id);
      let sub = cardSubtitle(card);
      if (sorting && sort === "used") sub = [card.demo && "Démo", use ? plural(use.count, "ouverture", "ouvertures") : "Jamais ouverte"].filter(Boolean).join(" · ");
      if (sorting && sort === "recent") sub = [card.demo && "Démo", use ? core.ago(use.last) : "Jamais ouverte"].filter(Boolean).join(" · ");
      return {
        kind: "card",
        obj: card,
        title: card.name,
        sub,
        star: card.favorite,
        photo: core.photo(snapshot, "cards", card.id, "front") || core.photo(snapshot, "cards", card.id, "icon"),
        wide: true,
        onclick: () => openCard(card.id),
        onhold: readOnly || !core.canEdit(card) ? null : () => editCard(card),
      };
    };
    const byName = (a, b) => a.name.localeCompare(b.name, "fr");
    if (sorting) {
      let groups;
      if (sort === "used") groups = [["", [...cards].sort((a, b) => ((opens.get(b.id) || {}).count || 0) - ((opens.get(a.id) || {}).count || 0) || byName(a, b))]];
      else if (sort === "recent") groups = [["", [...cards].sort((a, b) => ((opens.get(b.id) || {}).last || 0) - ((opens.get(a.id) || {}).last || 0) || byName(a, b))]];
      else {
        // Seuls les types qui ont des cartes, dans l'ordre des catégories ; « Sans type » à la fin.
        const byType = new Map();
        for (const c of cards) {
          if (!byType.has(typeOf(c))) byType.set(typeOf(c), []);
          byType.get(typeOf(c)).push(c);
        }
        const order = core.categoryNames(snapshot, core.STORE_TYPE).filter((t) => byType.has(t));
        if (byType.has("")) order.push("");
        groups = order.map((t) => [t || "Sans type", byType.get(t)]);
      }
      renderEntries(box, "cards", groups.map(([t, g]) => [t, g.map(entry)]), { headers: true, layout: "rows", compact: cardCompact(), unit: ["carte", "cartes"] });
      return;
    }
    // Favorites puis les autres, avec une légère séparation entre les deux (0.6.10, demande de Greg).
    const groups = new Map();
    const favorites = cards.filter((c) => c.favorite);
    const others = cards.filter((c) => !c.favorite);
    const titled = isWallet() && favorites.length > 0; // Portefeuille : « Favoris » et « Autres » en titres
    if (favorites.length) groups.set(titled ? "Favoris" : "", favorites.map(entry));
    if (others.length) groups.set(titled ? "Autres" : favorites.length ? SEPARATOR : "", others.map(entry));
    renderEntries(box, "cards", [...groups], { headers: titled, expandAll: titled, compact: cardCompact(), unit: ["carte", "cartes"] });
  }

  /** Ouverture d'une carte, comptée pour les tris (§ 8.3, événement « open » dans l'historique de cet appareil). */
  function recordOpen(card) {
    if (readOnly || !folder) return;
    if (!history.opens) history.opens = new Map();
    core.addOpen(history.opens, card.id, Date.now());
    core.appendHistory(folder, deviceId, { type: "open", cardId: card.id }).catch(() => {});
  }

  function field(label, value) {
    if (value == null || String(value).trim() === "") return null;
    return el("div", { class: "field" }, el("div", { class: "label" }, label), el("div", { class: "value" }, value));
  }

  /** Champs d'une fiche, dans un même pavé en Portefeuille ; rien s'ils sont tous vides. */
  function fields(...children) {
    const shown = children.filter(Boolean);
    return shown.length ? el("div", { class: "fields" }, shown) : null;
  }

  // --- Fiche d'une carte ---

  /** Haut de la fiche en Portefeuille : la carte à sa couleur, code-barres sur blanc, un clic l'affiche en grand. */
  function cardTicket(card) {
    const { fill: background, ink } = core.filledColors(card);
    const code = card.barcode && barcodeBox(card.barcode);
    if (code) code.addEventListener("click", () => fullscreenBarcode(card));
    const node = el("section", { class: "ticket" }, el("div", { class: "ticket-name" }, el("span", {}, card.name), card.favorite && el("span", { class: "star", title: "Favori" }, "★")), code);
    node.style.setProperty("--card", background || "var(--sig)");
    node.style.setProperty("--card-ink", ink || "var(--sig-ink)");
    return node;
  }

  async function openCard(id) {
    const card = snapshot.cards.get(id);
    if (!card || core.isDeleted(card)) return;
    if (!$("card-dialog").open) recordOpen(card);
    const store = core.ref(snapshot.stores, card.storeId);
    const account = card.account || {};
    const url = (account.url || "").trim();
    const site = url && (url.includes("://") ? url : `https://${url}`);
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
      detailBand(icon("card", card, 40), card.name, core.canEdit(card) ? editButton(() => ($("card-dialog").close(), editCard(card, () => openCard(card.id)))) : lockMark()),
      sharedBy(card),
      isWallet()
        ? cardTicket(card)
        : [
            (store || core.cardType(snapshot, card)) && el("div", { class: "sub" }, [store && store.name, core.cardType(snapshot, card)].filter(Boolean).join(" · ")),
            card.barcode && barcodeBox(card.barcode),
          ],
      card.barcode && el("button", { type: "button", class: "wide", onclick: () => fullscreenBarcode(card) }, "Afficher en grand pour la caisse"),
      fields(
        isWallet() && field("Enseigne", store && store.name),
        isWallet() && field("Type", core.cardType(snapshot, card)),
        field("Partage", card.from ? shareNames(card) : null),
        field("Partagée avec", shareState(card)),
        field("Numéro de carte", card.cardNumber),
        site && field("Site web", el("a", { href: site, target: "_blank", rel: "noopener" }, url)),
        field("Notes", card.notes),
      ),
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
        !card.from && deleteBtn,
      ),
      receivedActions("cards", card, () => $("card-dialog").close()),
      floatingBack(() => $("card-dialog").close()),
    );
    $("card-dialog").showModal();
    for (const [slot, alt] of [["front", "Recto"], ["back", "Verso"]]) {
      const url = await photoUrl(core.photo(snapshot, "cards", card.id, slot));
      const hash = core.photo(snapshot, "cards", card.id, slot);
      if (url) $("detail-photos").append(el("img", { src: url, alt, class: "zoomable", onclick: () => viewPhoto(hash, `${card.name} · ${alt}`) }));
    }
  }

  function fullscreenBarcode(card, onClose) {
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
      if (onClose) onClose();
      else openCard(card.id);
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
    // Enseigne d'une carte reçue, absente de mon dossier (0.8.0) : proposée aussi, pour ne pas la perdre.
    const current = core.ref(snapshot.stores, selectedId);
    if (current && current.foreign) stores.push(current);
    return [
      el("option", { value: "" }, "Aucune enseigne"),
      ...stores.map((s) => el("option", { value: s.id, selected: s.id === selectedId }, s.name)),
      el("option", { value: "__new__", class: "new" }, "+ Nouvelle enseigne…"),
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

  /**
   * Palette d'une couleur (0.6.11) : la valeur « aucune » (Aucune, Comme le contour, Transparent) d'abord, puis les
   * couleurs. `onPick` reçoit la couleur choisie (null : aucune).
   */
  function openPalette(title, current, noneTitle, onPick) {
    const dialog = $("palette-dialog");
    const pick = (c) => (dialog.close(), onPick(c));
    fill(
      dialog,
      el(
        "div",
        { class: "editor palette" },
        dialogTitle(`Couleur : ${title}`),
        el("button", { type: "button", class: "chip" + (!color(current) ? " selected" : ""), onclick: () => pick(null) }, noneTitle),
        el(
          "div",
          { class: "swatches" },
          CARD_COLORS.map((c) => {
            const b = el("button", { type: "button", class: "swatch" + (c === color(current) ? " selected" : ""), title: c, "aria-label": c, onclick: () => pick(c) });
            b.style.background = c;
            return b;
          }),
        ),
      ),
    );
    dialog.onclick = (e) => e.target === dialog && dialog.close();
    dialog.showModal();
  }

  /** Couleurs reprises d'une photo (clé ou chemin, ou fichier) : rapprochées de la palette, comme sur Android. */
  async function colorsFromPhoto(source) {
    const blob = source instanceof Blob ? source : await (await fetch(await photoUrl(source))).blob();
    const bitmap = await createImageBitmap(blob, { imageOrientation: "from-image" });
    const k = Math.min(1, 48 / Math.max(bitmap.width, bitmap.height));
    const w = Math.max(1, Math.round(bitmap.width * k));
    const h = Math.max(1, Math.round(bitmap.height * k));
    const canvas = el("canvas", { width: w, height: h });
    const ctx = canvas.getContext("2d", { willReadFrequently: true });
    ctx.drawImage(bitmap, 0, 0, w, h);
    return core.photoColors(ctx.getImageData(0, 0, w, h).data, CARD_COLORS);
  }

  /**
   * Icône (0.6.11, plus clair et compact) : texte, photo (l'aperçu est dans la bande du haut, 0.6.25), puis trois lignes nommées Contour / Lettre / Fond
   * avec leur pastille ; un clic ouvre la palette. « Couleurs depuis une photo » part de `colorPhoto()` (recto d'une
   * carte, icône d'un magasin) ou d'un fichier choisi. Met à jour draft.color, draft.textColor et draft.bgColor.
   * `simple` : couleurs seulement (article) ; `photo` faux : texte court et couleurs, sans rien qui vienne d'une photo (liste, 0.7.3).
   */
  function iconColors(kind, draft, form, colorPhoto, { simple = false, photo = true } = {}) {
    const paint = () => {
      const val = (n) => {
        const input = form.elements.namedItem(n);
        return input ? input.value : null;
      };
      // Article (0.6.13) : couleurs seulement, l'icône montre la photo de l'article.
      const shown = { ...draft, name: val("name") || "?", iconText: simple ? null : val("iconText"), iconSrc: !photo ? null : simple ? draft.photos.photo : draft.photos.icon };
      paintBandIcon(form, kind, shown);
      for (const line of lines.children) line.paint && line.paint();
    };
    // Les couleurs se choisissent dans une autre fenêtre : la fiche doit être prévenue pour colorer la flèche et la disquette.
    const changed = () => form.dispatchEvent(new Event("change"));
    const line = (label, key, noneTitle) => {
      const dot = el("span", { class: "swatch small" });
      const name = el("span", { class: "sub" });
      const b = el("button", { type: "button", class: "color-line", onclick: () => openPalette(label, draft[key], noneTitle, (c) => ((draft[key] = c), paint(), changed())) }, el("span", { class: "label" }, label), dot, name, el("span", { class: "chevron", "aria-hidden": "true" }, "›"));
      b.paint = () => {
        const c = color(draft[key]);
        dot.hidden = !c;
        dot.style.background = c || "";
        name.textContent = c ? "" : noneTitle;
      };
      return b;
    };
    const lines = el("div", { class: "color-lines" }, line("Contour", "color", "Aucune"), line("Lettre", "textColor", "Comme le contour"), line("Fond", "bgColor", "Transparent"));
    const status = el("p", { class: "hint", hidden: true });
    const fileInput = el("input", { type: "file", accept: "image/*", hidden: true });
    const extract = async (source) => {
      try {
        const found = await colorsFromPhoto(source);
        if (!found) return;
        draft.color = found.outline;
        draft.textColor = found.letter;
        draft.bgColor = found.background;
        paint();
        changed();
        status.hidden = false;
        status.textContent = "Couleurs reprises de la photo : modifiables ci-dessus.";
      } catch (e) {
        toast(`Photo illisible : ${e.message}`, true);
      }
    };
    fileInput.addEventListener("change", () => {
      const file = fileInput.files[0];
      fileInput.value = "";
      if (file) extract(file);
    });
    const fromPhoto = tonalButton("Couleurs depuis une photo", () => (colorPhoto && colorPhoto() ? extract(colorPhoto()) : fileInput.click()));
    form.addEventListener("input", paint);
    setTimeout(paint);
    if (!photo) {
      const text = el("input", { name: "iconText", value: draft.iconText || "", placeholder: core.iconLabel(draft.name || "", null) });
      // Trois caractères au plus : la place à gauche des lignes de l'icône.
      text.addEventListener("input", () => {
        const short = core.graphemes(text.value).slice(0, 3).join("");
        if (short !== text.value) text.value = short;
      });
      return [
        el("label", { class: "input" }, el("span", {}, "Texte de l'icône (3 caractères, vide : initiale)"), text),
        el("h3", {}, "Couleurs de l'icône"),
        lines,
      ];
    }
    if (simple) return [el("h3", {}, "Couleurs de l'icône"), lines, el("div", {}, fromPhoto, fileInput), status];
    return [
      el("h3", {}, "Icône"),
      el(
        "div",
        { class: "icon-row" },
        el(
          "label",
          { class: "input grow" },
          el("span", {}, "Texte de l'icône (vide : initiale)"),
          el("input", { name: "iconText", value: draft.iconText || "", maxlength: 12, placeholder: core.iconLabel(draft.name || "", null) }),
        ),
        photoSlot("Photo", draft.photos.icon, (h) => ((draft.photos.icon = h), paint()), 256, true, 1),
      ),
      el("h3", {}, "Couleurs de l'icône"),
      lines,
      el("div", {}, fromPhoto, fileInput),
      status,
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
  /** `sides` : résolutions proposées (côté long en pixels), `side` celle choisie au départ ; renvoie aussi `side`. */
  function cropImage(source, aspect, whole, { sides = [], side = null } = {}) {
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
        resolve(crop && { bitmap, crop, side });
      };
      const rotate = async () => {
        bitmap = await rotateBitmap(bitmap);
        setup();
      };
      // Résolution de cette photo (0.6.16) : par défaut le réglage « Taille des photos ».
      const resolutionChips = () => {
        const row = el("div", { class: "chips resolution" }, el("span", { class: "label" }, "Résolution :"));
        const paintChips = () =>
          row.replaceChildren(
            row.firstChild,
            ...sides.map((v) => el("button", { type: "button", class: v === side ? "chip selected" : "chip", onclick: () => ((side = v), paintChips()) }, `${v} px`)),
          );
        paintChips();
        return row;
      };
      fill(
        dialog,
        el(
          "div",
          { class: "editor" },
          el("h2", {}, "Recadrer la photo"),
          el("p", { class: "hint" }, "Déplacez le cadre ou tirez sur un coin."),
          stage,
          sides.length > 1 && resolutionChips(),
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
      // Bouton retour rond à gauche, comme sur les autres écrans (0.6.16, demande de Greg) ; cliquer la photo la ferme.
      el("div", { class: "photo-view-head" }, backButton(close), el("strong", {}, title || "")),
      el("img", { src: url, alt: title || "", onclick: close }),
      actions && actions.length
        ? el("div", { class: "dialog-actions" }, actions.map(([label, run]) => el("button", { type: "button", onclick: () => (close(), run()) }, label)))
        : null,
    );
    dialog.onclick = (e) => e.target === dialog && close();
    dialog.showModal();
  }

  function photoSlot(label, hash, onChange, maxSide, small, aspect, { ticket = false, sides = ticket ? TICKET_SIDES : [], camera = false } = {}) {
    const preview = el("div", { class: small ? "photo-slot small" : "photo-slot" });
    const caption = el("div", { class: "label" }, label); // sous la photo ; sans photo, le libellé est dans le cadre (0.6.25)
    // `camera` : l'appareil photo directement sur téléphone (capture), sans le choix d'une image (ticket en caisse, 0.6.22).
    const fileInput = el("input", { type: "file", accept: "image/*", hidden: true, ...(camera ? { capture: "environment" } : {}) });
    const editBtn = el("button", { type: "button", class: "link", hidden: !hash, title: "Recadrer, pivoter, réduire" }, "Retoucher");
    const removeBtn = el("button", { type: "button", class: "link", hidden: !hash }, "Retirer");
    let current = hash;
    const paint = async (h) => {
      current = h;
      preview.replaceChildren();
      const url = h && (await photoUrl(h));
      if (url) preview.append(el("img", { src: url, alt: label }));
      else preview.append(label);
      preview.classList.toggle("no-photo", !url);
      caption.hidden = !url || label === "Photo";
      removeBtn.hidden = !h;
      editBtn.hidden = !h;
    };
    /** Recadrage puis enregistrement provisoire (réduit à `maxSide`). */
    const crop = async (bitmap, whole) => {
      const result = await cropImage(bitmap, aspect, whole, { sides, side: ticket ? 800 : maxSide });
      if (!result) return;
      const side = result.side || maxSide;
      const key = stagePhoto(ticket ? await prepareTicket(result.bitmap, result.crop, result.side || 800) : await preparePhoto(result.bitmap, side, result.crop));
      onChange(key);
      await paint(key);
      preview.dispatchEvent(new Event("change", { bubbles: true })); // flèche retour rouge (0.6.17)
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
        ? viewPhoto(current, label, [["Retoucher", retouch], ["Remplacer", () => fileInput.click()], ["Retirer", () => (onChange(null), paint(null), preview.dispatchEvent(new Event("change", { bubbles: true })))]])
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
    removeBtn.addEventListener("click", () => (onChange(null), paint(null), preview.dispatchEvent(new Event("change", { bubbles: true }))));
    paint(hash);
    const field = el("div", { class: "photo-field" }, preview, caption, fileInput, el("div", { class: "photo-actions" }, editBtn, removeBtn));
    field.set = (key) => (onChange(key), paint(key));
    return field;
  }

  function editCard(card, back) {
    const isNew = !card;
    const draft = card ? { ...card } : { favorite: false };
    // Photos de la fiche : chemin dans le dossier, clé d'une photo choisie mais pas encore enregistrée, ou null.
    draft.photos = Object.fromEntries(["front", "back", "icon"].map((slot) => [slot, card ? core.photo(snapshot, "cards", card.id, slot) : null]));
    const form = el("form", { method: "dialog", class: "editor" });
    const formats = [...new Set([...core.BARCODE_FORMATS, ...(draft.barcode ? [draft.barcode.format] : [])])];
    const storeSelect = el("select", { name: "storeId" }, storeOptions(draft.storeId));
    const newStore = el("input", { name: "newStore", placeholder: "Nom de la nouvelle enseigne", hidden: true });
    // Type de magasin : celui du magasin ; une carte sans magasin a le sien (0.6.11).
    const typeField = categoryPicker(draft.type, core.STORE_TYPE);
    const typeInfo = el("p", { class: "hint" });
    const paintType = () => {
      const store = core.ref(snapshot.stores, storeSelect.value);
      typeField.hidden = !!storeSelect.value;
      typeInfo.hidden = !storeSelect.value;
      typeInfo.textContent = store && store.type ? `Type : ${store.type} (celui de l'enseigne)` : "Type : celui de l'enseigne (aucun pour l'instant)";
    };
    paintType();
    storeSelect.addEventListener("change", () => {
      newStore.hidden = storeSelect.value !== "__new__";
      if (!newStore.hidden) newStore.focus();
      paintType();
    });
    const error = el("p", { class: "error", hidden: true }, "Le nom est obligatoire.");
    form.append(
      detailBand(bandIcon(), isNew ? "Nouvelle carte" : `Modifier ${card.name}`),
      input("Nom de la carte", "name", draft.name, { required: true, autofocus: true }),
      el("label", { class: "input" }, el("span", {}, "Enseigne"), storeSelect),
      newStore,
      typeField,
      typeInfo,
      shareField(draft, "card"),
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
      ...iconColors("card", draft, form, () => draft.photos.front),
      el(
        "label",
        { class: "check" },
        el("input", { type: "checkbox", name: "favorite", checked: draft.favorite === true }),
        " Favori (affiché en tête de liste)",
      ),
      el(
        "div",
        { class: "two" },
        photoSlot("Recto", draft.photos.front, (h) => (draft.photos.front = h), photoSize().card, false, 1.586, { sides: photoSides("card") }),
        photoSlot("Verso", draft.photos.back, (h) => (draft.photos.back = h), photoSize().card, false, 1.586, { sides: photoSides("card") }),
      ),
      input("Site web", "url", draft.account && draft.account.url, { type: "url" }),
      textarea("Notes", "notes", draft.notes),
      error,
      floatingBar(back),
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
          shares: draft.shares || null,
          type: storeId ? draft.type || null : typeField.read(f),
          // Seule l'adresse du site est gérée ; un ancien identifiant ou des notes de compte restent dans le fichier.
          account: { ...(draft.account || {}), url: value("url") },
          notes: value("notes"),
        };
        const saved = await core.save(folder, "cards", isNew ? core.create(fields) : { ...card, ...fields });
        await applyPhotos("cards", saved.id, draft.photos);
        toast(isNew ? `Carte « ${saved.name} » créée.` : `Carte « ${saved.name} » enregistrée.`);
      });
      if (back) back();
    });
    $("edit-dialog").replaceChildren(form);
    guardEditor(form, () => JSON.stringify(draft));
    $("edit-dialog").showModal();
  }

  // --- Magasins ---

  function renderStores() {
    const allStores = core.active(snapshot.stores).sort((a, b) => a.name.localeCompare(b.name, "fr"));
    tabCount("stores", allStores.length, "enseigne", "enseignes");
    const st = searches.stores;
    if (st.filter !== null && !allStores.some((x) => (x.type || "") === st.filter)) st.filter = null;
    if (searchPanels.stores) searchPanels.stores.filter.replaceChildren(typeFilter(allStores, (x) => x.type, st.filter, (t) => ((st.filter = t), renderStores())));
    const q = st.q.trim().toLocaleLowerCase("fr");
    const stores = allStores.filter((x) => (st.filter === null || (x.type || "") === st.filter) && matches(q, x.name, x.address, x.notes, x.type));
    const cardsByStore = new Map();
    for (const c of core.active(snapshot.cards)) {
      if (c.storeId) cardsByStore.set(c.storeId, (cardsByStore.get(c.storeId) || 0) + 1);
    }
    const box = $("stores");
    if (!stores.length) {
      box.className = "entries";
      return box.replaceChildren(el("p", { class: "empty" }, allStores.length ? "Aucune enseigne ne correspond." : "Aucune enseigne dans ce dossier."));
    }
    const groups = new Map();
    for (const s of stores) {
      const n = cardsByStore.get(s.id) || 0;
      // Groupes par type de magasin (0.6.16, demande de Greg), dans l'ordre des catégories, « Sans type » à la fin.
      const k = layoutName("stores") === "sections" ? s.type || "" : "";
      if (!groups.has(k)) groups.set(k, []);
      groups.get(k).push({
        kind: "store",
        obj: s,
        title: s.name,
        sub: entrySub("stores", s, [s.demo && "Démo", s.type, s.address, n ? plural(n, "carte", "cartes") : null].filter(Boolean).join(" · ")),
        photo: core.photo(snapshot, "stores", s.id, "icon"),
        // Un appui ouvre d'abord la fiche ; la modification passe par le crayon (0.6.11).
        onclick: () => openStore(s.id),
        onhold: readOnly ? null : () => (core.canEdit(s) ? editStore(s) : openStore(s.id)),
      });
    }
    const order = core.categoryNames(snapshot, core.STORE_TYPE);
    const rank = (t) => (t === "" ? Infinity : order.indexOf(t) < 0 ? order.length : order.indexOf(t));
    const sorted = [...groups].sort(([a], [b]) => rank(a) - rank(b) || a.localeCompare(b, "fr")).map(([t, g]) => [t || (layoutName("stores") === "sections" ? "Sans type" : ""), g]);
    renderEntries(box, "stores", sorted, { unit: ["enseigne", "enseignes"] });
  }

  function editStore(store, back) {
    const isNew = !store;
    const draft = store ? { ...store } : {};
    draft.photos = { icon: store ? core.photo(snapshot, "stores", store.id, "icon") : null };
    const form = el("form", { method: "dialog", class: "editor" });
    const typeField = categoryPicker(draft.type, core.STORE_TYPE);
    let confirmDelete = false;
    const deleteBtn =
      !isNew && !store.from &&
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
      detailBand(bandIcon(), isNew ? "Nouvelle enseigne" : `Modifier ${store.name}`),
      input("Nom de l'enseigne", "name", draft.name, { required: true, autofocus: true }),
      typeField,
      input("Adresse", "address", draft.address),
      ...iconColors("store", draft, form, () => draft.photos.icon),
      textarea("Notes (horaires, rayons…)", "notes", draft.notes),
      shareField(draft, "store"),
      el(
        "div",
        { class: "dialog-actions" },
        deleteBtn,
      ),
      floatingBar(back),
    );
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const f = new FormData(form);
      const value = (k) => (f.get(k) || "").toString().trim() || null;
      if (!value("name")) return;
      $("edit-dialog").close();
      let savedId = null;
      await write(async () => {
        const fields = { name: value("name"), type: typeField.read(f), address: value("address"), color: draft.color || null, textColor: draft.textColor || null, bgColor: draft.bgColor || null, iconText: value("iconText"), notes: value("notes"), shares: draft.shares || null };
        const saved = await core.save(folder, "stores", isNew ? core.create(fields) : { ...store, ...fields });
        await applyPhotos("stores", saved.id, draft.photos);
        savedId = saved.id;
      });
      // Ouvert par un appui long dans l'onglet (0.6.23) : on y reste, sans passer par la fiche.
      if (isNew || back) openStore(savedId);
    });
    $("edit-dialog").replaceChildren(form);
    guardEditor(form, () => JSON.stringify(draft));
    $("edit-dialog").showModal();
  }

  // --- Fiches d'affichage d'un magasin et d'un article (0.6.11) ---

  /** Ligne cliquable d'une fiche (carte, liste…). */
  function linkRow(kind, obj, title, sub, onclick, aside = null, who = null) {
    return el("button", { type: "button", class: "row tile", onclick }, icon(kind, obj, 32), el("div", { class: "info" }, el("div", { class: "name" }, title), sub && el("div", { class: "sub" }, sub)), who, aside && el("span", { class: "aside" }, aside));
  }

  function showTab(name) {
    for (const t of document.querySelectorAll(".tabs button")) t.setAttribute("aria-selected", String(t.dataset.tab === name));
    for (const n of TABS) $(`tab-${n}`).hidden = n !== name;
  }

  function openList(id) {
    openListId = id;
    rememberList(id);
    searches.items = { open: false, q: "", filter: null };
    showTab("lists");
    renderLists();
  }

  /** Fiche d'un magasin : type, adresse, notes, cartes et listes rattachées ; crayon pour modifier. */
  function openStore(id) {
    const store = snapshot.stores.get(id);
    if (!store || core.isDeleted(store)) return;
    const dialog = $("edit-dialog");
    const cards = core.sortedCards(snapshot).filter((c) => c.storeId === id);
    // Listes en cours qui ont des articles à acheter dont le magasin habituel est celui-ci (0.6.21, demande de Greg : une
    // liste n'est pas rattachée à un magasin).
    const forStore = new Map(
      core.activeLists(snapshot).map((l) => [l, core.listItems(snapshot, l.id).filter((i) => !i.checked && (core.ref(snapshot.products, i.productId) || {}).storeId === id).length]),
    );
    const lists = [...forStore].filter(([, n]) => n > 0).map(([l]) => l);
    const products = core.active(snapshot.products).filter((p) => p.storeId === id).length;
    const recent = core.activeCheckouts(snapshot).filter((c) => c.storeId === id).slice(0, 5);
    const close = () => dialog.close();
    const site = webLink(store.address);
    const address = store.address && (site || `https://www.openstreetmap.org/search?query=${encodeURIComponent(store.address)}`);
    fill(
      dialog,
      el(
        "div",
        { class: "editor" },
        detailBand(icon("store", store, 40), store.name, !core.canEdit(store) ? lockMark() : !readOnly && editButton(() => (close(), editStore(store, () => openStore(id))))),
        sharedBy(store),
        !isWallet() && store.type && el("div", { class: "sub" }, store.type),
        fields(
          isWallet() && field("Type", store.type),
          address && field("Adresse", el("a", { href: address, target: "_blank", rel: "noopener" }, store.address)),
          field("Notes", store.notes),
          field("Partage", store.from ? shareNames(store) : null),
          field("Partagée avec", shareState(store)),
        ),
        products > 0 && el("p", { class: "hint" }, plural(products, "article habituel", "articles habituels")),
        cards.length > 0 && [el("h3", {}, "Cartes"), isWallet() && !isPrecision()
          ? el("div", { class: "plastics small" }, cards.map((c) => plasticCard({ obj: c, title: c.name, star: c.favorite, onclick: () => (close(), openCard(c.id)) })))
          : el("div", { class: "rows" }, cards.map((c) => linkRow("card", c, c.name, null, () => (close(), openCard(c.id)))))],
        lists.length > 0 && [
          el("h3", {}, "Listes en cours"),
          el("div", { class: "rows" }, lists.map((l) => linkRow("list", l, l.name, forStore.get(l) ? plural(forStore.get(l), "article à acheter ici", "articles à acheter ici") : listSubtitle(l), () => (close(), openList(l.id))))),
        ],
        recent.length > 0 && [el("h3", {}, "Derniers achats"), el("div", { class: "rows" }, recent.map((c) => checkoutRow(c, () => openCheckout(c.id))))],
        receivedActions("stores", store, close),
        floatingBack(),
      ),
    );
    if (!dialog.open) dialog.showModal();
  }

  /** Photo d'une fiche article en Portefeuille ; un clic l'agrandit. */
  function bigPhoto(photo, name) {
    const node = el("button", { type: "button", class: "big-photo", title: "Afficher la photo", onclick: () => viewPhoto(photo, name) });
    photoUrl(photo).then((url) => url && node.append(el("img", { src: url, alt: name })));
    return node;
  }

  /** Fiche d'un article : photo (agrandie au clic), rayon, code-barres, achats, « Ajouter à une liste » ; crayon pour modifier. */
  /** Infos Open Food Facts déjà lues pendant cette session, par code-barres (0.6.21). */
  const factsCache = new Map();
  function openProduct(id) {
    const p = snapshot.products.get(id);
    if (!p || core.isDeleted(p)) return;
    const dialog = $("edit-dialog");
    const close = () => dialog.close();
    const store = core.ref(snapshot.stores, p.storeId);
    const photo = core.photo(snapshot, "products", p.id, "photo");
    const bought = core.purchases(snapshot, history).filter((e) => e.productId === id);
    const last = bought.reduce((m, e) => Math.max(m, Date.parse(e.at) || 0), 0);
    // Nutri-Score, NOVA et additifs d'Open Food Facts, lus en ligne à l'ouverture (0.6.21, demande de Greg).
    const factsBox = el("div", { class: "facts", hidden: true });
    if (p.barcode && p.barcode.value) {
      const code = p.barcode.value;
      const shown = (f) => {
        if (!f || (!f.nutriScore && !f.nova && !f.additives.length)) return;
        factsBox.hidden = false;
        factsBox.replaceChildren(
          el("div", { class: "label" }, "Open Food Facts"),
          el(
            "div",
            { class: "badges" },
            f.nutriScore && el("span", { class: `badge nutri-${f.nutriScore}` }, `Nutri-Score ${f.nutriScore.toUpperCase()}`),
            f.nova && el("span", { class: `badge nova-${f.nova}` }, `NOVA ${f.nova}`),
          ),
          f.additives.length > 0 && el("div", {}, `${plural(f.additives.length, "additif", "additifs")} : ${f.additives.join(", ")}`),
          el("div", { class: "hint" }, "Source : Open Food Facts (base libre), selon le code-barres."),
        );
      };
      if (factsCache.has(code)) shown(factsCache.get(code));
      else
        tools
          .lookupFacts(code, fetch)
          .then((f) => (f && factsCache.set(code, f), shown(f)))
          .catch(() => {});
    }
    fill(
      dialog,
      el(
        "div",
        { class: "editor" },
        detailBand(
          photo ? el("button", { type: "button", class: "thumb", title: "Afficher la photo", onclick: () => viewPhoto(photo, p.name) }, icon("product", p, 40)) : icon("product", p, 40),
          p.name,
          !readOnly && !p.foreign && editButton(() => (close(), editProduct(p, null, null, () => openProduct(id)))),
        ),
        !isWallet() && p.brand && el("div", { class: "sub" }, p.brand),
        // Portefeuille : la photo à gauche, marque et rayon à droite.
        isWallet() && (photo ? el("div", { class: "product-top" }, bigPhoto(photo, p.name), fields(field("Marque", p.brand), field("Rayon", core.aisleOf(p)))) : fields(field("Marque", p.brand), field("Rayon", core.aisleOf(p)))),
        fields(
          !isWallet() && field("Rayon", core.aisleOf(p)),
          field("Code-barres", p.barcode && `${p.barcode.value} (${p.barcode.format})`),
          field("Unité par défaut", p.defaultUnit),
          field("Enseigne habituelle", store && store.name),
          field("Notes", p.notes),
        ),
        factsBox,
        bought.length > 0 && el("p", { class: "hint" }, `Acheté ${plural(bought.length, "fois", "fois")}, dernier achat ${core.ago(last)}`),
        // Derniers achats (0.6.15) : date, magasin, quantité ; un clic ouvre le passage en caisse.
        bought.length > 0 && [
          el("h3", {}, "Derniers achats"),
          el(
            "div",
            { class: "rows" },
            bought.slice(-5).reverse().map((e) => {
              const st = core.ref(snapshot.stores, e.storeId);
              const day = new Date(e.at).toLocaleDateString("fr-FR", { weekday: "short", day: "numeric", month: "short", year: "numeric" });
              const sub = [st && st.name, e.quantity != null && String(e.quantity).replace(".", ",")].filter(Boolean).join(" · ");
              return e.checkoutId
                ? // Icône du magasin du passage (0.6.20, elle manquait).
                  linkRow("store", st || { name: "?" }, day.charAt(0).toUpperCase() + day.slice(1), sub, () => openCheckout(e.checkoutId))
                : el("div", { class: "row tile" }, el("div", { class: "info" }, el("div", { class: "name" }, day), sub && el("div", { class: "sub" }, sub)));
            }),
          ),
        ],
        !readOnly &&
          el(
            "div",
            { class: "dialog-actions" },
            // Article d'un partage (0.8.0) : absent de mon catalogue tant que je ne l'y ajoute pas.
            p.foreign && el("button", { type: "button", onclick: async () => (await write(() => core.save(folder, "products", p)), close(), toast(`« ${p.name} » ajouté à vos articles.`)) }, "Ajouter à mes articles"),
            el("button", { type: "button", class: "primary", onclick: () => addToListDialog(p) }, "Ajouter à une liste"),
          ),
        floatingBack(),
      ),
    );
    if (!dialog.open) dialog.showModal();
  }

  // --- Articles (catalogue des produits, 0.5.0) ---

  function productSubtitle(p) {
    const store = core.ref(snapshot.stores, p.storeId);
    return [p.demo && "Démo", p.brand, core.aisleOf(p), store && store.name, p.barcode && p.barcode.value].filter(Boolean).join(" · ");
  }


  /** Articles filtrés par texte et par rayon (null = tous). */
  function filterProducts(all, query, category) {
    const q = query.trim().toLocaleLowerCase("fr");
    return all.filter(
      (p) =>
        (category === null || core.aisleOf(p) === category) &&
        (!q || [p.name, productSubtitle(p), p.notes, p.barcode && p.barcode.value].join(" ").toLocaleLowerCase("fr").includes(q)),
    );
  }

  /** Articles groupés par rayon, dans l'ordre des catégories (`rank`, 0.6.11). */
  function groupByCategory(products, rank = core.aisleRank(snapshot, null)) {
    const groups = new Map();
    for (const p of [...products].sort((a, b) => rank(core.aisleOf(a)) - rank(core.aisleOf(b)) || core.aisleOf(a).localeCompare(core.aisleOf(b), "fr"))) {
      const c = core.aisleOf(p);
      if (!groups.has(c)) groups.set(c, []);
      groups.get(c).push(p);
    }
    return [...groups];
  }

  /**
   * Filtre par rayon en liste déroulante (0.6.10, demande de Greg, au lieu des puces) : « Tous », chaque rayon avec son
   * nombre d'articles. Valeur null : tous.
   */
  function categoryFilter(all, selected, onSelect, order = categories()) {
    const counts = new Map();
    for (const p of all) counts.set(core.aisleOf(p), (counts.get(core.aisleOf(p)) || 0) + 1);
    const options = [["*", `Tous (${all.length})`], ...order.filter((c) => counts.get(c)).map((c) => [c, `${c} (${counts.get(c)})`])];
    const select = el(
      "select",
      { class: "filter", "aria-label": "Rayon" },
      options.map(([value, label]) => el("option", { value, selected: value === (selected === null ? "*" : selected) }, label)),
    );
    select.addEventListener("change", () => onSelect(select.value === "*" ? null : select.value));
    return select;
  }

  const PICKER_TEXTS = {
    aisle: { name: "category", label: "Rayon ou catégorie", add: "+ Nouveau rayon…", placeholder: "Nom du nouveau rayon" },
    storeType: { name: "type", label: "Type d'enseigne", none: "Aucun type", add: "+ Nouveau type…", placeholder: "Nom du nouveau type" },
  };
  /**
   * Choix d'une catégorie en liste déroulante (0.6.10, généralisé en 0.6.11 : rayon d'un article ou type de magasin),
   * dans l'ordre des catégories, avec « + Nouveau… » qui fait apparaître un champ. `read(FormData)` rend le nom (null : aucun
   * type). Un article a toujours un rayon (0.7.2, demande de Greg) : « À compléter » tant qu'aucun n'est choisi.
   */
  function categoryPicker(current, kind = core.AISLE) {
    const t = PICKER_TEXTS[kind];
    const names = core.categoryNames(snapshot, kind);
    const fallback = kind === core.AISLE ? core.AISLE_TO_COMPLETE : null;
    current = current || fallback;
    const cats = [...new Set([...names, ...[fallback, current].filter(Boolean)])];
    const select = el(
      "select",
      { name: t.name },
      t.none && el("option", { value: "" }, t.none),
      cats.map((c) => el("option", { value: c, selected: c === current }, c)),
      el("option", { value: "__new__", class: "new" }, t.add),
    );
    const fresh = el("input", { name: `${t.name}New`, placeholder: t.placeholder, "aria-label": t.placeholder, hidden: true });
    select.addEventListener("change", () => {
      fresh.hidden = select.value !== "__new__";
      if (!fresh.hidden) fresh.focus();
    });
    const node = el("label", { class: "input" }, el("span", {}, t.label), select, fresh);
    node.read = (f) => {
      const v = (f.get(t.name) || "").toString();
      return (v === "__new__" ? (f.get(`${t.name}New`) || "").toString() : v).trim() || fallback;
    };
    return node;
  }

  function renderProducts() {
    const all = core.sortedProducts(snapshot);
    tabCount("products", all.length, "article", "articles");
    const st = searches.products;
    if (st.filter !== null && !all.some((p) => core.aisleOf(p) === st.filter)) st.filter = null;
    if (searchPanels.products) searchPanels.products.filter.replaceChildren(...(all.length ? [categoryFilter(all, st.filter, (c) => ((st.filter = c), renderProducts()))] : []));
    const productCategory = st.filter;
    const query = st.q;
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
      sub: entrySub("products", p, productSubtitle(p)),
      photo: core.photo(snapshot, "products", p.id, "photo"),
      // Un appui ouvre la fiche ; la modification passe par le crayon (0.6.11).
      onclick: () => openProduct(p.id),
      // Appui long : modifier ; glisser vers la droite : ajouter à une liste, demandée à chaque fois (0.6.24, demande de Greg).
      onhold: readOnly ? null : () => editProduct(p),
      onswipe: readOnly ? null : () => addToListDialog(p, swipeProduct),
      after: layoutName("products") === "rows" && el("button", { type: "button", class: "add-to-list edit-only", title: "Ajouter à une liste", onclick: () => addToListDialog(p) }, "+ Liste"),
    });
    renderEntries(
      box,
      "products",
      grouped.map(([c, group]) => [c, group.map(entry)]),
      { headers: productCategory === null, expandAll: query.trim() !== "", unit: ["article", "articles"] },
    );
  }

  /**
   * Parcourir le catalogue et ajouter à la liste ; le dialogue reste ouvert (0.5.3). Trois mises en page au choix,
   * mémorisées dans ce navigateur (0.6.6) : grandes lignes avec la quantité, grille de photos, rayons repliables.
   */
  function browseCatalog(listId, { create = false, target = null } = {}) {
    let layout = layoutName("browse");
    let category = null;
    let added = 0;
    const open = new Set();
    const listMeta = (listId && (snapshot.lists.get(listId) || {}).list) || {};
    const listName = target ? target.title : listMeta.name;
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
    // « − quantité + » (0.6.15, demande de Greg) : la quantité réellement présente, 0 si absent ; plus ajoute, moins
    // retire, à zéro l'article sort. `target` remplace la liste (articles d'un passage en caisse).
    const qty = (p) => (target ? target.quantity(p) : core.quantityInList(snapshot, listId, p.id));
    const step = async (p, delta) => {
      const before = qty(p);
      if (before <= 0 && delta < 0) return;
      if (before <= 0 && before + delta > 0) added += 1;
      if (before > 0 && before + delta <= 0) added = Math.max(0, added - 1);
      if (target) target.step(p, delta);
      else await write(() => stepInList(listId, p, delta));
      draw();
    };
    const add = (p) => step(p, 1);
    // Unité de l'article dans la liste : la ligne à prendre d'abord (0.6.22).
    const unitOf = (p) => {
      const lines = core.listItems(snapshot, listId).filter((i) => i.productId === p.id && !core.isPaid(snapshot, i));
      return ((lines.find((i) => !i.checked) || lines[0]) || {}).unit || null;
    };
    // Pastille « 2 kg ▾ » (0.6.22, demande de Greg) : régler la quantité et l'unité ; pas pour un passage en caisse.
    const stepper = (p) =>
      quantityStepper(qty(p), (delta) => step(p, delta), {
        unit: target ? null : unitOf(p),
        onQuantity: target
          ? null
          : async () => {
              const r = await unitDialog(p.name, qty(p), unitOf(p));
              if (!r) return;
              await write(() => setInList(listId, p, r.quantity, r.unit));
              draw();
            },
      });
    const photoOf = (p) => core.photo(snapshot, "products", p.id, "photo");
    const draw = () => {
      const all = core.sortedProducts(snapshot);
      if (category !== null && !all.some((p) => core.aisleOf(p) === category)) category = null;
      // Les rayons repliables montrent tous les rayons : pas de filtre par puce.
      const chosen = layout === "sections" ? null : category;
      chips.hidden = layout === "sections";
      // Rayons du type du magasin de la liste d'abord, puis « Autres rayons » (0.6.11).
      const storeType = listId && listStore(listMeta) && listStore(listMeta).type;
      const { linked, others } = core.aisles(snapshot, storeType);
      const rank = core.aisleRank(snapshot, storeType);
      chips.replaceChildren(categoryFilter(all, category, (c) => ((category = c), draw()), [...linked, ...others]));
      const products = filterProducts(all, search.value, chosen);
      const typed = search.value.trim();
      const lower = typed.toLocaleLowerCase("fr");
      createBtn.hidden = !create || !typed || all.some((p) => p.name.toLocaleLowerCase("fr") === lower || (p.barcode && p.barcode.value === typed));
      createBtn.textContent = /^\d{8,14}$/.test(typed) ? `+ Créer l'article avec le code ${typed}` : `+ Créer l'article « ${typed} »`;
      const groups = chosen === null ? groupByCategory(products, rank) : [[chosen, products]];
      const firstOther = !linked.length || chosen !== null ? undefined : (groups.find(([c]) => !linked.includes(c)) || [])[0];
      rows.className = `browse-body layout-${layout}`;
      rows.replaceChildren();
      counter.textContent = added === 1 ? "1 article ajouté" : `${added} articles ajoutés`;
      if (!products.length) rows.append(el("p", { class: "empty" }, all.length ? "Aucun article ne correspond." : "Le catalogue est vide."));
      for (const [c, group] of groups) {
        const title = c;
        if (c === firstOther) rows.append(el("h3", { class: "group other-aisles" }, "Autres rayons"));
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
          const box = rows.appendChild(el("div", { class: "browse-box" }));
          for (const p of group) {
            box.append(
              el("div", { class: "browse-row compact" + (qty(p) > 0 ? " added" : "") }, icon("product", p, 32), el("div", { class: "info" }, el("div", { class: "name" }, p.name)), stepper(p)),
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
                const q = qty(p);
                const ph = photoOf(p);
                const img = el("div", { class: "im" }, p.name.slice(0, 1).toUpperCase());
                if (ph) photoUrl(ph).then((url) => url && img.replaceChildren(el("img", { src: url, alt: "" })));
                return el(
                  "button",
                  {
                    type: "button",
                    class: "browse-tile" + (q > 0 ? " selected" : ""),
                    title: q > 0 ? "Retirer de la liste" : "Ajouter à la liste",
                    onclick: () => (q > 0 ? step(p, -q) : add(p)),
                    // Clic droit : la photo en grand.
                    oncontextmenu: (e) => ph && (e.preventDefault(), viewPhoto(ph, p.name)),
                  },
                  img,
                  q > 0 && el("span", { class: "ok" }, "✓"),
                  el("span", { class: "n" }, p.name),
                  el("span", { class: "sub" }, (q > 0 ? quantity({ quantity: q, unit: p.defaultUnit }) : p.brand) || " "),
                );
              }),
            ),
          );
          continue;
        }
        const box = rows.appendChild(el("div", { class: "browse-box" }));
        for (const p of group) {
          const ph = photoOf(p);
          box.append(
            el(
              "div",
              { class: "browse-row" },
              ph
                ? el("button", { type: "button", class: "thumb", title: "Afficher la photo", onclick: () => viewPhoto(ph, p.name) }, icon("product", p, 48))
                : icon("product", p, 48),
              el("div", { class: "info" }, el("div", { class: "name" }, p.name), el("div", { class: "sub" }, [p.brand, p.defaultUnit].filter(Boolean).join(" · "))),
              stepper(p),
            ),
          );
        }
      }
    };
    search.addEventListener("input", draw);
    const box = el(
      "div",
      { class: "editor browse" },
      dialogTitle(listName ? `Ajouter à « ${listName} »` : "Parcourir les articles", null, switcher),
      // Petite icône sur la ligne « Filtrer » : créer directement un article, fiche complète (0.6.21, demande de Greg).
      listId && !target
        ? el(
            "div",
            { class: "filter-line" },
            search,
            el("button", { type: "button", class: "icon-button", title: "Nouvel article", "aria-label": "Nouvel article", onclick: () => editProduct(null, {}, (p) => addItem(listId, p, null, null)) }, svgIcon("productAdd", 22)),
          )
        : search,
      createBtn,
      chips,
      rows,
      el("div", { class: "browse-foot" }, counter, el("button", { type: "button", class: "primary", onclick: () => (target && target.done ? target.done() : $("edit-dialog").close()) }, "Terminé")),
    );
    draw();
    $("edit-dialog").replaceChildren(box);
    $("edit-dialog").showModal();
  }

  /** Rayons dans l'ordre choisi dans Réglages › Catégories (0.6.11). */
  function categories() {
    return core.categoryNames(snapshot, core.AISLE);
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
  function editProduct(product, preset, onSaved, back) {
    const isNew = !product;
    const draft = product ? { ...product } : { ...(preset || {}) };
    draft.photos = { photo: product ? core.photo(snapshot, "products", product.id, "photo") : (preset && preset.photo) || null };
    delete draft.photo;
    const form = el("form", { method: "dialog", class: "editor" });
    const formats = [...new Set([...core.BARCODE_FORMATS, ...(draft.barcode ? [draft.barcode.format] : [])])];
    // « + Nouveau magasin… » comme dans la fiche carte (0.6.23, demande de Greg).
    const storeSelect = storeField(draft.storeId, "", "Enseigne habituelle", "Aucune enseigne habituelle");
    const photoField = photoSlot("Photo", draft.photos.photo, (h) => ((draft.photos.photo = h), form.dispatchEvent(new Event("input"))), photoSize().product, false, null, { sides: photoSides("product") });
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
          offStatus.replaceChildren(
            "Produit inconnu d'Open Food, Beauty, Pet Food et Products Facts : complétez la fiche à la main. ",
            // Lien discret vers Yuka (0.6.21, demande de Greg ; pas d'API publique, le code se scanne dans Yuka).
            el("a", { href: "https://yuka.io/", target: "_blank", rel: "noopener" }, "Chercher plutôt dans Yuka"),
          );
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
        form.dispatchEvent(new Event("input")); // icône de la bande
      } catch (e) {
        offStatus.textContent = `Open Food Facts injoignable (${e.message}).`;
      }
    };
    form.append(
      detailBand(bandIcon(), isNew ? "Nouvel article" : `Modifier ${product.name}`),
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
      el("h3", {}, "Rechercher avec"),
      tonalButton("Open Food Facts", fromOff, "search"),
      offStatus,
      el("div", { class: "two" }, categoryField, input("Unité par défaut", "defaultUnit", draft.defaultUnit, { placeholder: "kg, paquet…" })),
      storeSelect,
      ...iconColors("product", draft, form, () => draft.photos.photo, { simple: true }),
      textarea("Notes (taille, goût…)", "notes", draft.notes),
      el(
        "div",
        { class: "dialog-actions" },
        !isNew && deleteButton(() => write(() => core.remove(folder, "products", product))),
      ),
      floatingBar(back),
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
          storeId: await storeFromForm(value("storeId"), value("newStore")),
          notes: value("notes"),
          color: draft.color || null,
          textColor: draft.textColor || null,
          bgColor: draft.bgColor || null,
        };
        const saved = await core.save(folder, "products", isNew ? core.create(fields) : { ...product, ...fields });
        await applyPhotos("products", saved.id, draft.photos);
        if (onSaved) await onSaved(saved);
      });
      if (back) back();
    });
    $("edit-dialog").replaceChildren(form);
    guardEditor(form, () => JSON.stringify(draft));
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

  /**
   * « Ajouter à une liste » : listes en cours, la dernière utilisée en premier. [add](liste, article) fait l'ajout à la
   * place de l'ajout simple (article glissé).
   */
  function addToListDialog(product, add = null) {
    const last = lastListId();
    const lists = core.activeLists(snapshot).filter(core.canEdit).sort((a, b) => (b.id === last) - (a.id === last) || a.name.localeCompare(b.name, "fr"));
    const box = el(
      "div",
      { class: "editor" },
      dialogTitle(`Ajouter « ${product.name} »`),
      // « + Nouvelle liste » (0.6.13, demande de Greg) : le nom seulement, la liste est créée et l'article y est ajouté.
      (() => {
        const name = el("input", { placeholder: "Nom de la nouvelle liste", "aria-label": "Nom de la nouvelle liste" });
        const create = async () => {
          const v = name.value.trim();
          if (!v) return name.focus();
          $("edit-dialog").close();
          if (add) {
            let list = null;
            if (await write(async () => (list = await core.saveList(folder, core.create({ name: v }))))) {
              rememberList(list.id);
              add(list, product);
            }
            return;
          }
          await write(async () => {
            const list = await core.saveList(folder, core.create({ name: v }));
            rememberList(list.id);
            await core.save(folder, `lists/${list.id}`, core.create({ productId: product.id, unit: product.defaultUnit }));
          });
          toast(`« ${product.name} » ajouté à la nouvelle liste « ${v} ».`);
        };
        name.addEventListener("keydown", (e) => e.key === "Enter" && (e.preventDefault(), create()));
        const form = el("div", { class: "new-list", hidden: true }, name, el("button", { type: "button", class: "primary", onclick: create }, "Créer et ajouter"));
        const open = el("button", { type: "button", class: "link strong", onclick: () => ((open.hidden = true), (form.hidden = false), name.focus()) }, "+ Nouvelle liste…");
        return [open, form];
      })(),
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
                if (add) return add(l, product);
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

  // --- Glisser un article vers la droite pour l'ajouter à une liste (0.6.23, demande de Greg) ---

  /** Glissements à la suite : un à la fois, chacun partant des données relues après le précédent. */
  let swipeQueue = Promise.resolve();
  /** Ajoute l'article à [list], ou une unité de plus s'il y est déjà ; le message permet d'annuler. */
  function swipeProduct(list, product) {
    swipeQueue = swipeQueue.then(async () => {
      const before = lineToBuy(list.id, product);
      if (!(await write(() => stepInList(list.id, product, 1)))) return;
      const line = lineToBuy(list.id, product);
      const message = before && line ? `« ${product.name} » : ${quantity({ quantity: line.quantity == null ? 1 : line.quantity, unit: line.unit })} dans « ${list.name} »` : `« ${product.name} » ajouté à « ${list.name} »`;
      const undo = async () => {
        const now = line && core.listItems(snapshot, list.id).find((i) => i.id === line.id);
        if (!now) return;
        const path = `lists/${list.id}`;
        await write(() => (before ? core.save(folder, path, { ...now, quantity: before.quantity == null ? null : before.quantity }) : core.remove(folder, path, now)));
      };
      toast(message, false, { label: "Annuler", run: () => (swipeQueue = swipeQueue.then(undo)) });
    });
  }

  /**
   * Ajout rapide (0.6.20, demande de Greg) : le nom, le rayon prérempli « À compléter » et modifiable ; l'article est créé
   * dans le catalogue (ou repris s'il y est déjà sous ce nom) et ajouté à la liste. Deux icônes (0.6.24, demande de
   * Greg) : fiche complète (Nouvel article avec ce qui est déjà saisi), et photo prise d'un coup, sans recadrage, à refaire
   * plus tard dans la fiche si besoin.
   */
  function quickAdd(listId) {
    const form = el("form", { method: "dialog", class: "editor" });
    const categoryField = categoryPicker(core.AISLE_TO_COMPLETE);
    const read = () => {
      const f = new FormData(form);
      return { name: (f.get("name") || "").toString().trim(), category: categoryField.read(f) };
    };
    let photo = null;
    const fileInput = el("input", { type: "file", accept: "image/*", capture: "environment", hidden: true });
    const camera = el("button", { type: "button", class: "icon-button", title: "Prendre une photo", "aria-label": "Prendre une photo", onclick: () => fileInput.click() }, svgIcon("camera", 26));
    fileInput.addEventListener("change", async () => {
      const file = fileInput.files[0];
      fileInput.value = "";
      if (!file) return;
      try {
        photo = stagePhoto(await preparePhoto(file, photoSize().product));
        // La vignette remplace l'icône ; un appui refait la photo.
        camera.replaceChildren(el("img", { src: await photoUrl(photo), alt: "Photo prise" }));
      } catch (e) {
        toast(`Photo illisible : ${e.message}`, true);
      }
    });
    form.append(
      dialogTitle("Ajout rapide", null, svgIcon("quickAdd", 24)),
      input("Nom de l'article", "name", "", { required: true, autofocus: true }),
      categoryField,
      el(
        "div",
        { class: "quick-icons" },
        el(
          "button",
          { type: "button", class: "icon-button", title: "Fiche complète", "aria-label": "Fiche complète", onclick: () => editProduct(null, { ...read(), photo }, (p) => addItem(listId, p, null, null)) },
          svgIcon("productAdd", 26),
        ),
        camera,
        fileInput,
      ),
      el(
        "div",
        { class: "dialog-actions" },
        el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Annuler"),
        el("button", { type: "submit", class: "primary" }, "Créer et ajouter"),
      ),
    );
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const { name, category } = read();
      if (!name) return;
      $("edit-dialog").close();
      const known = core.sortedProducts(snapshot).find((p) => p.name.toLocaleLowerCase("fr") === name.toLocaleLowerCase("fr"));
      await write(async () => {
        const product = known || (await core.save(folder, "products", core.create({ name, category })));
        // La photo ne remplace pas celle d'un article déjà au catalogue.
        if (photo && !core.photo(snapshot, "products", product.id, "photo")) await applyPhotos("products", product.id, { photo });
        await addItem(listId, product, null, null);
      });
    });
    $("edit-dialog").replaceChildren(form);
    $("edit-dialog").showModal();
  }

  /** Fiche courte d'un nouvel article créé depuis une liste, puis ajouté à cette liste. */
  function quickProduct(listId, name, qty) {
    const form = el("form", { method: "dialog", class: "editor" });
    const categoryField = categoryPicker(null);
    form.append(
      dialogTitle("Nouvel article"),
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
    const done = items.filter((i) => i.checked).length;
    return [meta.demo && "Démo", `${done} / ${items.length} pris`, meta.from ? `de ${core.person(snapshot, meta.from.by).name}` : shareNames(meta)].filter(Boolean).join(" · ");
  }

  /** Part des articles cochés d'une liste, de 0 à 1. */
  function listProgress(listId) {
    const items = core.listItems(snapshot, listId);
    return items.length ? items.filter((i) => i.checked).length / items.length : 0;
  }

  /** Magasin dont le nom figure dans celui de la liste (0.6.11) ; une liste n'a plus d'enseigne à elle (0.7.3, demande de Greg). */
  function listStore(meta) {
    const name = (meta.name || "").toLocaleLowerCase("fr");
    return core.active(snapshot.stores).filter((st) => name.includes(st.name.toLocaleLowerCase("fr"))).sort((a, b) => b.name.length - a.name.length)[0] || null;
  }

  /** Carte du magasin d'une liste (favorite d'abord), sinon une carte dont le nom figure dans le nom de la liste. */
  function listCard(meta) {
    const store = listStore(meta);
    const cards = core.sortedCards(snapshot);
    if (store) {
      const c = cards.filter((x) => x.storeId === store.id).sort((a, b) => !!b.favorite - !!a.favorite)[0];
      if (c) return c;
    }
    const name = (meta.name || "").toLocaleLowerCase("fr");
    return cards.filter((x) => name.includes(x.name.toLocaleLowerCase("fr"))).sort((a, b) => b.name.length - a.name.length)[0] || null;
  }

  /** Barre du haut : celle de la liste ouverte quand elle est à l'écran, sinon le logo MarkGo et le menu (0.6.24). */
  function updateTopbar() {
    document.body.classList.toggle("in-list", !!openListId && !$("tab-lists").hidden);
  }

  function renderLists() {
    const allLists = core.activeLists(snapshot).sort((a, b) => a.name.localeCompare(b.name, "fr"));
    tabCount("lists", allLists.length, "liste", "listes");
    const q = searches.lists.q.trim().toLocaleLowerCase("fr");
    const lists = allLists.filter((l) => matches(q, l.name));
    const opened = openListId && snapshot.lists.get(openListId);
    if (!opened || core.isDeleted(opened.list)) openListId = null;
    $("lists-toolbar").hidden = !!openListId;
    updateTopbar();
    if (openListId) return renderList(openListId);
    const archived = core.archivedLists(snapshot).sort((a, b) => Date.parse(b.updatedAt) - Date.parse(a.updatedAt));
    const box = $("lists");
    box.replaceChildren();
    const entry = (meta) => ({
      kind: "list",
      obj: meta,
      title: meta.name,
      sub: entrySub("lists", meta, listSubtitle(meta)),
      progress: isWallet() && tabInfo("lists") ? listProgress(meta.id) : null,
      onclick: () => openList(meta.id),
      onhold: readOnly || !core.canEdit(meta) ? null : () => editList(meta),
    });
    const current = el("div");
    if (lists.length) renderEntries(current, "lists", [["", lists.map(entry)]], { unit: ["liste", "listes"] });
    else current.append(el("p", { class: "empty" }, allLists.length ? "Aucune liste ne correspond." : "Aucune liste de courses en cours."));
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
    const locked = readOnly || !core.canEdit(meta); // liste reçue en lecture seule (0.8.0)
    const allItems = core.listItems(snapshot, listId);
    const st = searches.items;
    const q = st.q.trim().toLocaleLowerCase("fr");
    const items = allItems.filter((i) => {
      const p = core.ref(snapshot.products, i.productId);
      return matches(q, core.itemName(snapshot, i), p && p.brand, i.notes);
    });
    const todo = items.filter((i) => !i.checked);
    // Mode En course (0.6.20, demande de Greg) : écran simplifié, grosses cases, seul l'ajout rapide.
    const shopping = !meta.archived && !locked && shoppingLists().includes(listId);
    // Panier : cochés pas encore payés ; déjà payés : passés en caisse, restés cochés dans la liste (0.6.16).
    const basket = items.filter((i) => i.checked && !core.isPaid(snapshot, i));
    const paid = items.filter((i) => core.isPaid(snapshot, i));
    const basketCount = allItems.filter((i) => i.checked && !core.isPaid(snapshot, i)).length;
    const box = $("lists");
    const category = (item) => {
      const p = core.ref(snapshot.products, item.productId);
      return core.aisleOf(p); // article tapé à la main compris : « À compléter » (0.7.2)
    };
    // Rayons dans l'ordre des catégories, ceux du type du magasin d'abord (0.6.11).
    const store = listStore(meta);
    const rank = core.aisleRank(snapshot, store && store.type);
    const groups = new Map();
    for (const item of [...todo].sort((a, b) => rank(category(a)) - rank(category(b)) || category(a).localeCompare(category(b), "fr"))) {
      const c = category(item);
      if (!groups.has(c)) groups.set(c, []);
      groups.get(c).push(item);
    }
    const row = (item) => {
      const product = core.ref(snapshot.products, item.productId);
      const li = el(
        "li",
        // Barré seulement une fois acheté ; dans le panier, l'article reste lisible (0.6.17, demande de Greg).
        { class: core.isPaid(snapshot, item) ? "checked" : null },
        // Cases à cocher seulement en course (0.6.21, demande de Greg).
        shopping && el("label", { class: "check-hit" }, el("input", {
          type: "checkbox",
          checked: item.checked === true,
          disabled: locked,
          "aria-label": "Pris",
          onchange: async (e) => {
            const checked = e.target.checked;
            // Décocher un article déjà acheté le remet à acheter : petite confirmation (0.6.17, demande de Greg).
            if (!checked && core.isPaid(snapshot, item) && !(await askConfirm("Remettre à acheter ?", `« ${core.itemName(snapshot, item)} » a déjà été acheté. Le décocher le remet dans les articles à acheter.`, "Remettre à acheter"))) {
              e.target.checked = true;
              return;
            }
            write(() => core.setChecked(folder, deviceId, snapshot, history, listId, item, checked));
          },
        })),
        // En préparation, un petit crayon gris à la place de la case (0.7.2, demande de Greg).
        !shopping && !meta.archived && !locked && el("span", { class: "prep-mark", "aria-hidden": "true" }, svgIcon("edit", 18)),
        product && core.photo(snapshot, "products", product.id, "photo")
          ? el(
              "button",
              { type: "button", class: "thumb", title: "Afficher la photo", onclick: () => viewPhoto(core.photo(snapshot, "products", product.id, "photo"), product.name) },
              icon("product", product, 36),
            )
          : null,
        el(
          "button",
          {
            type: "button",
            class: "item-label",
            // En course, seule la case coche (0.6.23, demande de Greg) : un clic sur le titre ne fait rien. En préparation, il
            // ouvre l'article.
            onclick: () => !locked && !shopping && editItem(listId, item),
          },
          el("span", { class: "label" }, core.itemName(snapshot, item)),
          // Portefeuille : détails sous le nom ; en course, la quantité à droite, bien visible.
          isWallet()
            ? el("span", { class: "qty" }, [product && product.brand, !shopping && quantity(item), item.notes].filter(Boolean).join(" · "))
            : [
                product && product.brand && el("span", { class: "qty" }, product.brand),
                quantity(item) && el("span", { class: "qty" }, quantity(item)),
                item.notes && el("span", { class: "qty" }, `(${item.notes})`),
              ],
          itemAuthor(meta, item) && el("span", { class: "qty who" }, itemAuthor(meta, item)),
        ),
        addedBy(meta, item) && el("span", { class: "added-by" }, avatars(null, addedBy(meta, item))),
        isWallet() && shopping && quantity(item) && el("span", { class: "amount" }, quantity(item)),
        paidLink(item),
      );
      // Appui long (ou clic droit) : la petite fenêtre de l'article, aussi en course (0.6.22, demande de Greg).
      if (!locked) gestures(li.querySelector(".item-label"), { onhold: () => editItem(listId, item), fillNode: li, double: shopping });
      return li;
    };
    // « Payé le 19 déc. · Magasin › » : ouvre le passage en caisse (0.6.16, demande de Greg).
    const paidLink = (item) => {
      if (!core.isPaid(snapshot, item)) return null;
      const c = snapshot.checkouts.get(item.checkoutId);
      // Acheté par quelqu'un d'autre (0.8.0) : son passage en caisse reste dans son dossier.
      if (!c || !isMe(item.boughtBy)) {
        const at = new Date(item.boughtAt).toLocaleDateString("fr-FR", { day: "numeric", month: "short" });
        const text = `Acheté le ${at} par ${core.person(snapshot, item.boughtBy).name}`;
        return c && !core.isDeleted(c) ? el("button", { type: "button", class: "paid-link who", onclick: () => openCheckout(c.id) }, `${text} ›`) : el("span", { class: "paid-link who" }, text);
      }
      const st = core.ref(snapshot.stores, c.storeId);
      const day = new Date(c.at).toLocaleDateString("fr-FR", { day: "numeric", month: "short" });
      return el("button", { type: "button", class: "paid-link", onclick: () => openCheckout(c.id) }, [`Acheté le ${day} à ${checkoutTime(c)}`, st && st.name].filter(Boolean).join(" · ") + " ›");
    };
    const suggestions = locked || meta.archived || shopping ? [] : core.suggestions(snapshot, history, Date.now(), listId).slice(0, 8);
    const card = listCard(meta);
    const panel = searchPanel("items", () => renderLists());
    panel.hidden = !st.open;
    const loupe = searchToggle("items", () => renderLists());
    loupe.classList.toggle("on", st.open);
    // Options de la liste dans la barre du haut, fixes et à droite (0.6.16, demande de Greg).
    const options = el(
      "details",
      { class: "menu edit-only" },
      el("summary", { "aria-label": "Options de la liste", title: "Options de la liste" }, svgIcon("more")),
      el(
        "div",
        { class: "menu-items" },
        core.canEdit(meta) && el("button", { type: "button", onclick: () => editList(meta) }, "Modifier la liste"),
        meta.from
          ? [
              el("button", { type: "button", onclick: () => keepReceived("lists", meta) }, "Garder une copie chez moi"),
              el("button", { type: "button", onclick: () => ((openListId = null), hideReceived("lists", meta)) }, "Masquer cette liste"),
            ]
          : [
              el("button", { type: "button", onclick: () => copyList(meta) }, "Refaire cette liste"),
              el("button", { type: "button", onclick: () => write(() => core.saveList(folder, { ...meta, archived: !meta.archived })) }, meta.archived ? "Désarchiver" : "Archiver"),
            ],
      ),
    );
    for (const b of options.querySelectorAll(".menu-items button")) b.addEventListener("click", () => options.removeAttribute("open"));
    // Dans la barre du haut, à la place du logo MarkGo (0.6.24, demande de Greg) : icône et nom de la liste, [carte du
    // magasin] [mode] [loupe] [⋮] ; le retour flotte en bas à gauche.
    fill(
      $("list-bar"),
      icon("list", meta, 40),
      el("h2", {}, meta.name),
      !core.canEdit(meta) && lockMark(),
      card &&
        el(
          "button",
          {
            type: "button",
            class: "list-card",
            title: `Afficher la carte ${card.name}`,
            "aria-label": `Afficher la carte ${card.name}`,
            onclick: () => {
              recordOpen(card);
              if (card.barcode) fullscreenBarcode(card, () => {});
              else openCard(card.id);
            },
          },
          icon("card", card, 30),
        ),
      // Préparation / En course : un caddie discret à côté de la loupe (0.6.22, demande de Greg) ; coché = En course.
      !meta.archived && !locked &&
        el(
          "button",
          {
            type: "button",
            class: "icon-button mode-toggle" + (shopping ? " on" : ""),
            title: shopping ? "Mode En course (cliquer pour revenir en Préparation)" : "Mode Préparation (cliquer pour passer En course)",
            "aria-pressed": String(shopping),
            onclick: () => (setShopping(listId, !shopping), renderLists()),
          },
          svgIcon(shopping ? "cartOn" : "cartOff"),
        ),
      loupe,
      options,
    );
    fill(
      box,
      el(
        "div",
        { class: "list-view" },
        panel,
        isWallet()
          ? [
              el("div", { class: "list-state" }, el("span", {}, [shareLine(meta), store && store.name, meta.archived && "Archivée"].filter(Boolean).join(" · ")), el("b", {}, `${allItems.filter((i) => i.checked).length} / ${allItems.length} pris`)),
              shopping && progressBar(listProgress(listId)),
            ]
          : el("div", { class: "sub" }, [shareLine(meta), store && store.name, meta.archived && "Archivée", `${allItems.filter((i) => i.checked).length} / ${allItems.length} pris`].filter(Boolean).join(" · ")),
        suggestions.length > 0 &&
          el(
            "div",
            { class: "suggestions" },
            el("span", { class: "label" }, "À racheter :"),
            suggestions.map((sug) =>
              el("button", { type: "button", class: "chip", title: `Acheté tous les ${Math.round(sug.interval)} jours environ`, onclick: () => write(() => addItem(listId, sug.product, null)) }, `+ ${sug.product.name}`),
            ),
          ),
        !allItems.length && el("p", { class: "empty" }, locked ? "Liste vide." : "Liste vide. Ajoutez des articles avec le bouton +."),
        allItems.length > 0 && !items.length && el("p", { class: "empty" }, "Aucun article ne correspond."),
        [...groups].map(([c, group]) => [el("h3", { class: "group" }, c), el("ul", { class: "items" }, group.map(row))]),
        basket.length > 0 && [isWallet() ? groupTitle("Dans le panier", String(basketCount)) : el("h3", { class: "group" }, `Dans le panier (${basketCount})`), el("ul", { class: "items basket" }, basket.map(row))],
        paid.length > 0 && [isWallet() ? groupTitle("Déjà acheté", String(paid.length)) : el("h3", { class: "group" }, `Déjà acheté (${paid.length})`), el("ul", { class: "items basket" }, paid.map(row))],
        floatingBack(() => ((openListId = null), renderLists())),
        // Boutons flottants en bas à droite (le scan reste sur Android) : + pour parcourir le catalogue en préparation,
        // et « Ajout rapide », bien visible, dans les deux modes (0.6.20, demande de Greg).
        !locked &&
          !meta.archived &&
          el(
            "div",
            { class: "fabs" },
            // En course (0.6.21, demande de Greg) : « Passer en caisse » toujours visible, grisé tant que rien n'est coché,
            // et l'ajout rapide en pictogramme seul ; en préparation, le + pour parcourir le catalogue.
            shopping && el("button", { type: "button", class: "fab extended checkout", disabled: basketCount === 0, onclick: () => checkoutDialog(listId) }, `Passer en caisse (${basketCount})`),
            shopping
              ? el("button", { type: "button", class: "fab", title: "Ajout rapide", "aria-label": "Ajout rapide", onclick: () => quickAdd(listId) }, svgIcon("quickAdd", 26))
              : el("button", { type: "button", class: "fab", title: "Ajouter un article", "aria-label": "Ajouter un article", onclick: () => browseCatalog(listId, { create: true }) }, svgIcon("productAdd", 28)),
          ),
      ),
    );
    box.querySelector(".list-view").classList.toggle("shopping", shopping);
    if (st.open && document.activeElement !== panel.field) panel.field.focus();
  }

  /** Listes en mode En course dans ce navigateur (0.6.20) ; les autres sont en Préparation. */
  const shoppingLists = () => {
    try {
      const v = JSON.parse(localStorage.getItem("markgo.shoppingLists") || "[]");
      return Array.isArray(v) ? v : [];
    } catch {
      return [];
    }
  };
  const setShopping = (listId, on) =>
    localStorage.setItem("markgo.shoppingLists", JSON.stringify([...shoppingLists().filter((id) => id !== listId), ...(on ? [listId] : [])]));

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

  /** « − quantité + » de Parcourir (0.6.15) : un article absent est ajouté ; à zéro, ses lignes sortent de la liste. */
  /** Pastille « 2 kg ▾ » de Parcourir (0.6.22) : quantité totale et unité ; les lignes en double sont fondues. */
  async function setInList(listId, product, qty, unit) {
    const path = `lists/${listId}`;
    const lines = core.listItems(snapshot, listId).filter((i) => i.productId === product.id && !core.isPaid(snapshot, i));
    if (!lines.length) return core.save(folder, path, core.create({ productId: product.id, quantity: qty === 1 ? null : qty, unit }));
    const t = lines.find((i) => !i.checked) || lines[0];
    for (const i of lines) if (i !== t) await core.remove(folder, path, i);
    await core.save(folder, path, { ...t, quantity: qty === 1 && !unit ? null : qty, unit });
  }

  /** Ligne de l'article pas encore payée dans la liste, celle à prendre d'abord : la même que change « − quantité + ». */
  function lineToBuy(listId, product) {
    const lines = core.listItems(snapshot, listId).filter((i) => i.productId === product.id && !core.isPaid(snapshot, i));
    return lines.find((i) => !i.checked) || lines[0] || null;
  }

  async function stepInList(listId, product, delta) {
    const path = `lists/${listId}`;
    // Les lignes déjà payées (0.6.16) ne comptent pas : « + » ajoute une nouvelle ligne à acheter.
    const lines = core.listItems(snapshot, listId).filter((i) => i.productId === product.id && !core.isPaid(snapshot, i));
    const total = lines.reduce((sum, i) => sum + (i.quantity == null ? 1 : i.quantity), 0) + delta;
    if (!lines.length) {
      if (total > 0) await core.save(folder, path, core.create({ productId: product.id, quantity: total === 1 ? null : total, unit: product.defaultUnit }));
      return;
    }
    if (total <= 0) {
      for (const i of lines) await core.remove(folder, path, i);
      return;
    }
    // La ligne à prendre d'abord, sinon la première ; si elle tombe à zéro, elle sort.
    const t = lines.find((i) => !i.checked) || lines[0];
    const q = (t.quantity == null ? 1 : t.quantity) + delta;
    await (q <= 0 ? core.remove(folder, path, t) : core.save(folder, path, { ...t, quantity: q === 1 && t.quantity == null ? null : q }));
  }

  // --- Passage en caisse et historique des courses (0.6.15, DATA_FORMAT.md § 4.7) ---


  const euros = (v) => `${v.toFixed(2).replace(".", ",")} €`;
  const parseEuros = (text) => {
    const n = Number(String(text || "").replace(/[€\s]/g, "").replace(",", "."));
    return String(text || "").trim() && Number.isFinite(n) && n >= 0 ? n : null;
  };
  /** Heure d'un passage, « 18h42 » (0.6.17, demande de Greg). */
  const checkoutTime = (c) => {
    const d = new Date(c.at);
    return `${String(d.getHours()).padStart(2, "0")}h${String(d.getMinutes()).padStart(2, "0")}`;
  };
  const checkoutDay = (c) => {
    const d = new Date(c.at).toLocaleDateString("fr-FR", { weekday: "short", day: "numeric", month: "short", year: "numeric" });
    return `${d.charAt(0).toUpperCase() + d.slice(1)}, ${checkoutTime(c)}`;
  };

  /**
   * Champ Magasin d'un passage en caisse, avec « + Nouveau magasin… » (0.6.16, demande de Greg) : choisir cette option
   * affiche un champ pour le nom ; `storeFromForm` crée alors le magasin à l'enregistrement.
   */
  function storeField(selectedId, newName = "", label = "Enseigne", none = "Aucune enseigne") {
    const select = el("select", { name: "storeId" }, storeOptions(selectedId));
    select.options[0].textContent = none;
    if (selectedId === "__new__") select.value = "__new__";
    const fresh = el("input", { name: "newStore", placeholder: "Nom de la nouvelle enseigne", "aria-label": "Nom de la nouvelle enseigne", value: newName, hidden: select.value !== "__new__" });
    select.addEventListener("change", () => {
      fresh.hidden = select.value !== "__new__";
      if (!fresh.hidden) fresh.focus();
    });
    return el("label", { class: "input" }, el("span", {}, label), select, fresh);
  }
  async function storeFromForm(storeId, newName) {
    if (storeId !== "__new__") return storeId || null;
    const name = (newName || "").trim();
    return name ? (await core.save(folder, "stores", core.create({ name }))).id : null;
  }

  /** Magasin proposé en caisse : celui du dernier passage pour cette liste. */
  function proposedStore(listId) {
    const last = core.activeCheckouts(snapshot).find((c) => c.listId === listId && core.ref(snapshot.stores, c.storeId));
    return last ? last.storeId : null;
  }

  /** « Passer en caisse » : magasin, total, articles hors liste, photo du ticket ; les articles cochés partent dans l'historique. */
  function checkoutDialog(listId) {
    const taken = core.listItems(snapshot, listId).filter((i) => i.checked && !core.isPaid(snapshot, i));
    const photos = { ticket: null };
    const form = el("form", { method: "dialog", class: "editor" });
    const store = storeField(proposedStore(listId));
    const cardBtn = el("button", { type: "button", class: "list-card", hidden: true });
    form.append(
      // Titre centré, puis seulement le nombre d'articles (0.6.22, demande de Greg).
      el("h2", { class: "center" }, "Passer en caisse"),
      el("p", { class: "hint center" }, taken.length ? plural(taken.length, "article", "articles") : "Aucun article coché : cochez ce qui est dans le panier. Vous pouvez quand même noter ce passage."),
      el("div", { class: "store-line" }, store, cardBtn),
      input("Total payé (€)", "total", "", { inputmode: "decimal", placeholder: "0,00" }),
      el("label", { class: "check" }, el("input", { type: "checkbox", name: "otherItems" }), " Le ticket contient aussi des articles hors liste"),
      // En caisse : directement l'appareil photo sur téléphone (0.6.22, demande de Greg).
      photoSlot("Photo du ticket", null, (k) => (photos.ticket = k), 0, true, null, { ticket: true, camera: true }),
      // Boutons ronds (0.6.21, demande de Greg) : croix rouge à gauche pour annuler, coche à droite pour valider (0.6.22).
      el(
        "div",
        { class: "dialog-actions round" },
        el("button", { type: "button", class: "round-btn cancel", title: "Annuler", "aria-label": "Annuler", onclick: () => $("edit-dialog").close() }, svgIcon("close", 24)),
        el("button", { type: "submit", class: "round-btn primary", title: "Valider", "aria-label": "Valider" }, svgIcon("check", 24)),
      ),
    );
    // Carte de fidélité du magasin choisi, pour la présenter en caisse ; on revient ensuite à cette fenêtre (0.6.21).
    const select = store.querySelector("select");
    const storeCard = () => core.sortedCards(snapshot).filter((c) => c.storeId && c.storeId === select.value).sort((a, b) => !!b.favorite - !!a.favorite)[0] || null;
    const drawCard = () => {
      const c = storeCard();
      // Pas encore d'enseigne : une carte grisée avec « ? » (0.7.3, demande de Greg) ; enseigne sans carte : rien.
      const unknown = !select.value;
      cardBtn.hidden = !c && !unknown;
      cardBtn.disabled = !c;
      cardBtn.classList.toggle("unknown", unknown);
      cardBtn.replaceChildren(...(c || unknown ? [icon("card", c || { name: "?" }, 30)] : []));
      cardBtn.title = c ? `Afficher la carte ${c.name}` : unknown ? "Choisissez l'enseigne pour afficher sa carte" : "";
      cardBtn.setAttribute("aria-label", cardBtn.title);
    };
    cardBtn.addEventListener("click", () => {
      const c = storeCard();
      if (!c) return;
      recordOpen(c);
      if (!c.barcode) return;
      $("edit-dialog").close();
      fullscreenBarcode(c, () => $("edit-dialog").showModal());
    });
    select.addEventListener("change", drawCard);
    drawCard();
    form.addEventListener("submit", (e) => {
      e.preventDefault();
      const data = new FormData(form);
      $("edit-dialog").close();
      write(async () => {
        const storeId = await storeFromForm(data.get("storeId"), data.get("newStore"));
        const c = await core.checkout(folder, snapshot, listId, { storeId, total: parseEuros(data.get("total")), otherItems: data.get("otherItems") === "on" });
        await applyPhotos("checkouts", c.id, photos);
        toast(`Passage en caisse noté : ${plural(c.items.length, "article", "articles")} dans l'onglet Achats.`);
      });
    });
    $("edit-dialog").replaceChildren(form);
    $("edit-dialog").showModal();
  }

  /** Liste d'un passage sans enseigne, pour son icône ; seulement son nom si elle n'est plus dans le dossier. */
  const checkoutList = (c) => (snapshot.lists.get(c.listId) || {}).list || { name: c.listName || "?" };

  /** « 12 articles + · ticket · Courses de la semaine » : le contenu d'un passage, sans le montant. */
  function checkoutDetails(c) {
    return [c.settledAt && "soldé", plural((c.items || []).length, "article", "articles") + (c.otherItems ? " +" : ""), core.photo(snapshot, "checkouts", c.id, "ticket") && "ticket", c.listName].filter(Boolean).join(" · ");
  }

  /** Une ligne d'historique : date, magasin ; articles, total, ticket. */
  function checkoutRow(c, onclick) {
    const store = core.ref(snapshot.stores, c.storeId);
    // Portefeuille : la date en titre (l'enseigne est celle de la fiche), le montant à droite.
    if (isWallet()) return linkRow(store ? "store" : "list", store || checkoutList(c), checkoutDay(c), checkoutDetails(c), onclick, c.total != null && euros(c.total), avatars(c));
    const sub = [
      c.settledAt && "soldé",
      plural((c.items || []).length, "article", "articles") + (c.otherItems ? " +" : ""),
      c.total != null && euros(c.total),
      core.photo(snapshot, "checkouts", c.id, "ticket") && "ticket",
      c.listName,
    ].filter(Boolean).join(" · ");
    return linkRow(store ? "store" : "list", store || checkoutList(c), [checkoutDay(c), store && store.name].filter(Boolean).join(" · "), sub, onclick, null, avatars(c));
  }

  /**
   * Onglet Achats (0.6.24, avant sous-onglet Historique de l'onglet Listes), selon l'affichage choisi (0.6.16, l'icône ne faisait rien) : Lignes et Grille par mois avec
   * le total du mois, Groupes par magasin (« Sans magasin » à la fin) avec le total de chacun.
   */
  function renderPurchases() {
    const box = $("purchases");
    box.replaceChildren();
    tabCount("purchases", core.activeCheckouts(snapshot).length, "achat", "achats");
    const q = searches.purchases.q.trim().toLocaleLowerCase("fr");
    const all = core.activeCheckouts(snapshot).filter((c) => {
      const store = core.ref(snapshot.stores, c.storeId);
      const names = (c.items || []).map((i) => ((core.ref(snapshot.products, i.productId) || {}).name || i.name || ""));
      return matches(q, store && store.name, c.listName, c.notes, ...names);
    });
    if (!all.length) {
      box.append(el("p", { class: "empty" }, q ? "Aucune course ne correspond." : "Aucune course enregistrée. Cochez les articles d'une liste, puis « Passer en caisse »."));
      return;
    }
    const byStore = layoutName("purchases") === "sections";
    const entry = (c) => {
      const store = core.ref(snapshot.stores, c.storeId);
      const ticket = core.photo(snapshot, "checkouts", c.id, "ticket");
      const base = {
        kind: store ? "store" : "list",
        obj: store || { name: c.listName || "?" },
        who: c,
        // En grille, la photo du ticket s'il y en a une.
        photo: ticket || (store && core.photo(snapshot, "stores", store.id, "icon")),
        onclick: () => openCheckout(c.id),
      };
      // Portefeuille : l'enseigne d'abord, la date dessous, le montant à droite.
      if (isWallet()) {
        const details = checkoutDetails(c);
        return {
          ...base,
          title: byStore ? checkoutDay(c) : store ? store.name : c.listName || "Sans enseigne",
          sub: byStore ? details : el("span", {}, checkoutDay(c), el("br"), details),
          aside: c.total != null && euros(c.total),
        };
      }
      return {
        ...base,
        title: byStore ? checkoutDay(c) : [checkoutDay(c), store && store.name].filter(Boolean).join(" · "),
        sub: [c.settledAt && "soldé", plural((c.items || []).length, "article", "articles") + (c.otherItems ? " +" : ""), c.total != null && euros(c.total), ticket && "ticket", c.listName].filter(Boolean).join(" · "),
      };
    };
    const groups = new Map();
    for (const c of all) {
      const store = core.ref(snapshot.stores, c.storeId);
      const k = byStore ? (store ? store.name : "") : new Date(c.at).toLocaleDateString("fr-FR", { month: "long", year: "numeric" });
      if (!groups.has(k)) groups.set(k, []);
      groups.get(k).push(c);
    }
    let keys = [...groups.keys()];
    if (byStore) keys = keys.sort((a, b) => (a === "") - (b === "") || a.localeCompare(b, "fr"));
    const titled = keys.map((k) => {
      const group = groups.get(k);
      const sum = group.reduce((t, c) => t + (c.from ? 0 : c.total || 0), 0); // seulement ce que j'ai payé
      const name = k ? k.charAt(0).toUpperCase() + k.slice(1) : "Sans enseigne";
      return [name, group.map(entry), sum > 0 ? euros(sum) : null];
    });
    const list = el("div");
    box.append(list);
    renderEntries(list, "purchases", titled, { headers: true, expandAll: !!q, unit: ["passage", "passages"] });
  }

  /** Un ticket que l'on ne peut pas modifier (0.8.1) : soldé, ou reçu en lecture seule. */
  function showCheckout(c) {
    const store = core.ref(snapshot.stores, c.storeId);
    const ticket = core.photo(snapshot, "checkouts", c.id, "ticket");
    const items = c.items || [];
    const close = () => $("edit-dialog").close();
    fill(
      $("edit-dialog"),
      el(
        "div",
        { class: "editor" },
        detailBand(icon("store", store || { name: "?" }, 40), checkoutDay(c), lockMark(c.settledAt ? "Soldé" : "Lecture seule")),
        sharedBy(c),
        c.settledAt &&
          el(
            "div",
            { class: "settled" },
            svgIcon("lock", 20),
            el("div", { class: "info" }, el("strong", {}, "Soldé"), el("div", { class: "sub" }, `Le ${new Date(c.settledAt).toLocaleDateString("fr-FR", { day: "numeric", month: "short", year: "numeric" })}${c.from ? "" : ", plus modifiable"}`)),
            !c.from && !readOnly && el("button", { type: "button", onclick: async () => (close(), (await write(() => core.settle(folder, c, false))) && openCheckout(c.id)) }, "Rouvrir"),
          ),
        fields(
          field("Total payé", c.total != null && el("strong", {}, euros(c.total))),
          field("Enseigne", store && store.name),
          field("Liste", c.listName),
          field("Articles hors liste", c.otherItems && "Oui"),
          field("Notes", c.notes),
          field("Partage", c.from ? shareNames(c) : null),
          field("Partagé avec", shareState(c)),
        ),
        ticket && el("div", { class: "ticket-photo" }, bigPhoto(ticket, "Photo du ticket")),
        items.length > 0 && [
          el("h3", { class: "group" }, plural(items.length, "article", "articles")),
          el("ul", { class: "items" }, items.map((i) => {
            const detail = [i.unit, i.notes].filter(Boolean).join(" · ");
            return el("li", {}, el("span", { class: "label" }, (core.ref(snapshot.products, i.productId) || {}).name || i.name || "?"), detail && el("span", { class: "qty" }, detail), el("span", { class: "amount" }, String(i.quantity == null ? 1 : i.quantity).replace(".", ",")));
          })),
        ],
        receivedActions("checkouts", c, close),
        floatingBack(),
      ),
    );
    if (!$("edit-dialog").open) $("edit-dialog").showModal();
  }

  /**
   * Un passage en caisse, modifiable ensuite (demande de Greg) : magasin, total, articles hors liste, notes, photo du
   * ticket, articles achetés (quantités, retrait, ajout depuis le catalogue ou en texte libre).
   */
  function openCheckout(id, draft) {
    const c = snapshot.checkouts.get(id);
    if (!c || core.isDeleted(c)) return;
    if (readOnly || !core.canEdit(c)) return showCheckout(c);
    const state = draft || { shares: c.shares, from: c.from, storeId: c.storeId || "", total: c.total != null ? String(c.total.toFixed(2)).replace(".", ",") : "", otherItems: !!c.otherItems, notes: c.notes || "", items: (c.items || []).map((i) => ({ ...i })), photos: { ticket: core.photo(snapshot, "checkouts", id, "ticket") } };
    const name = (i) => ((core.ref(snapshot.products, i.productId) || {}).name || i.name || "?");
    const form = el("form", { method: "dialog", class: "editor" });
    const sync = () => {
      const data = new FormData(form);
      state.storeId = data.get("storeId") || "";
      state.newStore = data.get("newStore") || "";
      state.total = data.get("total") || "";
      state.otherItems = data.get("otherItems") === "on";
      state.notes = data.get("notes") || "";
    };
    const redraw = () => (sync(), openCheckout(id, state));
    const setQty = (index, q) => {
      if (q <= 0) state.items.splice(index, 1);
      else state.items[index] = { ...state.items[index], quantity: q === 1 && state.items[index].quantity == null ? undefined : q };
      redraw();
    };
    const lines = state.items.map((i, index) => {
      const q = i.quantity == null ? 1 : i.quantity;
      return el(
        "li",
        {},
        el("span", { class: "label" }, name(i)),
        [i.unit, i.notes].filter(Boolean).length > 0 && el("span", { class: "qty" }, [i.unit, i.notes].filter(Boolean).join(" · ")),
        el(
          "div",
          { class: "stepper" },
          el("button", { type: "button", "aria-label": "Moins", onclick: () => setQty(index, q - 1) }, "−"),
          el("span", {}, String(q).replace(".", ",")),
          el("button", { type: "button", "aria-label": "Plus", onclick: () => setQty(index, q + 1) }, "+"),
        ),
      );
    });
    const free = el("input", { placeholder: "Autre article", "aria-label": "Autre article" });
    const addFree = () => {
      const v = free.value.trim();
      if (!v) return;
      state.items.push({ name: v });
      redraw();
    };
    free.addEventListener("keydown", (e) => e.key === "Enter" && (e.preventDefault(), addFree()));
    const browse = () => {
      sync();
      browseCatalog(null, {
        target: {
          title: checkoutDay(c),
          quantity: (p) => state.items.filter((i) => i.productId === p.id).reduce((t, i) => t + (i.quantity == null ? 1 : i.quantity), 0),
          step: (p, delta) => {
            const index = state.items.findIndex((i) => i.productId === p.id);
            if (index < 0) {
              if (delta > 0) state.items.push(core.clean({ productId: p.id, name: p.name, quantity: delta === 1 ? null : delta, unit: p.defaultUnit }));
              return;
            }
            const q = (state.items[index].quantity == null ? 1 : state.items[index].quantity) + delta;
            if (q <= 0) state.items.splice(index, 1);
            else state.items[index] = { ...state.items[index], quantity: q };
          },
          done: () => openCheckout(id, state),
        },
      });
    };
    const parts = [
      detailBand(bandIcon(), checkoutDay(c)),
      sharedBy(c),
      c.listName && el("p", { class: "hint" }, `Liste : ${c.listName}`),
      storeField(state.storeId, state.newStore),
      // Total du ticket en couleur d'accent (0.6.21, demande de Greg).
      Object.assign(input("Total payé (€)", "total", state.total, { inputmode: "decimal", placeholder: "0,00" }), { className: "input checkout-total" }),
      el("label", { class: "check" }, el("input", { type: "checkbox", name: "otherItems", checked: state.otherItems }), " Le ticket contient aussi des articles hors liste"),
      textarea("Notes", "notes", state.notes),
      photoSlot("Photo du ticket", state.photos.ticket, (k) => (state.photos.ticket = k), 0, true, null, { ticket: true }),
      el("h3", { class: "group" }, plural(state.items.length, "article", "articles")),
      el("ul", { class: "items" }, lines),
      tonalButton("+ Ajouter des articles du catalogue", browse),
      el("div", { class: "inline-add" }, free, el("button", { type: "button", onclick: addFree }, "+ Ajouter")),
      shareField(state, "checkout"),
      // Comptes réglés (0.8.1, demande de Greg) : enregistre, puis verrouille.
      !c.from && [
        el("button", { type: "button", class: "wide", onclick: () => ((state.settle = true), form.requestSubmit()) }, svgIcon("lock", 18), " Soldé"),
        el("p", { class: "hint" }, "Comptes réglés : le ticket n'est plus modifiable, sauf si vous le rouvrez."),
        el("div", { class: "dialog-actions" }, deleteButton(() => write(() => core.remove(folder, "checkouts", c)))),
      ],
      receivedActions("checkouts", c, () => $("edit-dialog").close()),
      floatingBar(),
    ];
    form.append(...parts.flat(Infinity).filter((x) => x != null && x !== false));
    // Icône du magasin choisi.
    const paintStore = () => paintBandIcon(form, "store", core.ref(snapshot.stores, form.elements.namedItem("storeId").value) || { name: "?" });
    form.addEventListener("change", paintStore);
    paintStore();
    form.addEventListener("submit", (e) => {
      e.preventDefault();
      sync();
      $("edit-dialog").close();
      write(async () => {
        const storeId = await storeFromForm(state.storeId, state.newStore);
        // « Autre article » tapé à la main : relié au catalogue, créé au besoin dans le rayon « À compléter » (0.6.16).
        // Pas pour un ticket reçu : ce n'est pas mon achat.
        const typed = state.items.map((i) => core.clean(i));
        const items = c.from ? typed : await core.linkFreeItems(folder, snapshot, typed);
        await core.save(folder, "checkouts", { ...c, storeId, total: parseEuros(state.total), otherItems: state.otherItems, notes: state.notes.trim() || null, items, shares: state.shares || null, ...(state.settle ? { settledAt: core.now() } : {}) });
        await applyPhotos("checkouts", id, state.photos);
        if (state.settle) toast("Ticket soldé. Pour le modifier, ouvrez-le et touchez « Rouvrir ».");
      });
    });
    $("edit-dialog").replaceChildren(form);
    // Les valeurs d'ouverture restent celles du passage, même après un nouvel affichage (articles ajoutés…).
    state.initialSign = guardEditor(form, () => JSON.stringify([state.items, state.photos, state.newStore || "", state.shares || null]), state.initialSign);
    if (!$("edit-dialog").open) $("edit-dialog").showModal();
  }

  /**
   * Petite fenêtre d'un article de la liste (0.6.22, demande de Greg) : « − quantité + » comme dans Parcourir, la
   * pastille « 2 kg ▾ » règle l'unité ; précision ; fiche de l'article et retrait. Enregistré à la fermeture si changé.
   */
  function editItem(listId, item) {
    const product = core.ref(snapshot.products, item.productId);
    const dlg = $("edit-dialog");
    const form = el("form", { method: "dialog", class: "editor item-dialog" });
    let qty = item.quantity == null ? 1 : item.quantity;
    let unit = item.unit || null;
    let skip = false;
    const nameField = product ? null : input("Nom", "name", item.name, { required: true });
    const notesField = input("Précisions pour la quantité dans cette liste", "notes", item.notes);
    const stepBox = el("div", { class: "center-line" });
    const drawStep = () =>
      stepBox.replaceChildren(
        quantityStepper(qty, (delta) => ((qty = Math.max(1, qty + delta)), drawStep()), {
          unit,
          minus: qty > 1,
          // Fenêtre d'unité par-dessus celle-ci, qui reste ouverte.
          onQuantity: async () => {
            const r = await unitDialog(core.itemName(snapshot, item), qty, unit);
            if (r) ((qty = r.quantity), (unit = r.unit));
            drawStep();
          },
        }),
      );
    drawStep();
    const save = () => {
      if (skip) return;
      const f = new FormData(form);
      const value = (k) => (f.get(k) || "").toString().trim() || null;
      const next = {
        ...item,
        name: product ? item.name : value("name") || item.name,
        quantity: qty === 1 && item.quantity == null && !unit ? null : qty,
        unit,
        notes: value("notes"),
      };
      const same = ["name", "quantity", "unit", "notes"].every((k) => (next[k] ?? null) === (item[k] ?? null));
      if (!same) write(() => core.save(folder, `lists/${listId}`, next));
    };
    const leave = (fn) => () => ((skip = true), dlg.close(), fn());
    form.append(
      el("h2", { class: "center" }, core.itemName(snapshot, item)),
      ...(nameField ? [nameField] : []),
      stepBox,
      notesField,
      el(
        "div",
        { class: "dialog-actions spread" },
        product
          ? el("button", { type: "button", class: "link", onclick: () => (save(), (skip = true), dlg.close(), openProduct(product.id)) }, "Fiche de l'article")
          : el("button", { type: "button", class: "link", onclick: leave(() => editProduct(null, { name: item.name }, (p) => core.save(folder, `lists/${listId}`, { ...item, productId: p.id, name: null }))) }, "Ajouter au catalogue"),
        el("button", { type: "button", class: "link danger-text", onclick: leave(() => write(() => core.remove(folder, `lists/${listId}`, item))) }, "Retirer de la liste"),
      ),
      el("div", { class: "dialog-actions" }, el("button", { type: "submit", class: "primary" }, "OK")),
    );
    form.addEventListener("submit", (e) => (e.preventDefault(), dlg.close()));
    dlg.replaceChildren(form);
    // Fermeture par OK, Échap ou à côté : on enregistre (sauf retrait ou passage à une autre fenêtre).
    const onClose = () => {
      if (!dlg.open) {
        dlg.removeEventListener("close", onClose);
        save();
      }
    };
    dlg.addEventListener("close", onClose);
    dlg.showModal();
  }

  /** « − quantité + » ; avec `onQuantity`, le nombre devient une pastille « 2 kg ▾ » (« 2 u ▾ » sans unité, 0.6.22). */
  function quantityStepper(q, onStep, { unit = null, onQuantity = null, minus = q > 0 } = {}) {
    return el(
      "div",
      { class: "stepper" + (q > 0 ? "" : " zero") },
      el("button", { type: "button", "aria-label": "Moins", disabled: !minus, onclick: () => onStep(-1) }, "−"),
      onQuantity && q > 0
        ? el("button", { type: "button", class: "qty-pill", title: "Quantité et unité", onclick: onQuantity }, `${String(q).replace(".", ",")} ${unit || "u"} ▾`)
        : el("span", {}, String(q).replace(".", ",")),
      el("button", { type: "button", class: q > 0 ? null : "primary", "aria-label": "Plus", onclick: () => onStep(1) }, "+"),
    );
  }

  /** Unités proposées d'un clic ; « u » = pièces, enregistré sans unité. */
  const COMMON_UNITS = ["u", "kg", "g", "L", "cl", "lot"];
  /** Réglage de la quantité et de l'unité (0.6.22) ; renvoie { quantity, unit } ou null. Fenêtre à part, par-dessus. */
  function unitDialog(title, q, unit) {
    return new Promise((resolve) => {
      const dlg = el("dialog", { class: "unit-dialog" });
      const qtyField = input("Quantité", "quantity", String(q).replace(".", ","), { inputmode: "decimal", autofocus: true });
      const unitField = input("Unité", "unit", unit || "");
      const unitInput = unitField.querySelector("input");
      const chips = el(
        "div",
        { class: "chips" },
        COMMON_UNITS.map((c) => el("button", { type: "button", class: "chip", onclick: () => ((unitInput.value = c === "u" ? "" : c), mark()) }, c)),
      );
      const mark = () => chips.querySelectorAll("button").forEach((b) => b.classList.toggle("selected", (b.textContent === "u" ? "" : b.textContent) === unitInput.value.trim()));
      unitInput.addEventListener("input", mark);
      mark();
      let result = null;
      const form = el(
        "form",
        { method: "dialog", class: "editor" },
        el("h2", { class: "center" }, title),
        el("div", { class: "two" }, qtyField, unitField),
        chips,
        el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: () => dlg.close() }, "Annuler"), el("button", { type: "submit", class: "primary" }, "OK")),
      );
      form.addEventListener("submit", (e) => {
        e.preventDefault();
        const n = parseQuantity(qtyField.querySelector("input").value);
        if (!n) return;
        result = { quantity: n, unit: unitInput.value.trim() || null };
        dlg.close();
      });
      dlg.addEventListener("close", () => (dlg.remove(), resolve(result)));
      dlg.append(form);
      document.body.append(dlg);
      dlg.showModal();
    });
  }

  function editList(list) {
    const isNew = !list;
    const form = el("form", { method: "dialog", class: "editor" });
    const draft = list ? { ...list } : {};
    form.append(
      detailBand(bandIcon(), isNew ? "Nouvelle liste" : `Modifier ${list.name}`),
      input("Nom de la liste", "name", list ? list.name : "", { required: true, autofocus: true }),
      // Comme une carte ou un article, en plus simple et sans photo ; plus d'enseigne (0.7.3, demande de Greg).
      ...iconColors("list", draft, form, null, { photo: false }),
      shareField(draft, "list"),
      el(
        "div",
        { class: "dialog-actions" },
        !isNew && !list.from &&
          deleteButton(async () => {
            openListId = null;
            await write(() => core.saveList(folder, { ...list, deletedAt: core.now() }));
          }),
      ),
      floatingBar(),
    );
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const f = new FormData(form);
      const value = (k) => (f.get(k) || "").toString().trim() || null;
      if (!value("name")) return;
      $("edit-dialog").close();
      await write(async () => {
        const fields = { name: value("name"), color: draft.color || null, textColor: draft.textColor || null, bgColor: draft.bgColor || null, iconText: value("iconText"), shares: draft.shares || null };
        const saved = await core.saveList(folder, isNew ? core.create(fields) : { ...list, ...fields });
        // Modifiée par un appui long dans l'onglet (0.6.23) : on reste sur les listes.
        if (isNew || openListId) openListId = saved.id;
      });
    });
    $("edit-dialog").replaceChildren(form);
    guardEditor(form, () => JSON.stringify(draft));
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
      dialogTitle("Corbeille"),
      el("p", { class: "hint" }, "Les éléments supprimés restent ici, sur tous vos appareils, jusqu'à ce que vous vidiez la corbeille."),
      [["card", "Cartes"], ["store", "Enseignes"], ["product", "Articles"], ["list", "Listes"]].map(([kind, title]) => {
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
    name: "Nom", notes: "Notes", storeId: "Enseigne", productId: "Article", barcode: "Code-barres", cardNumber: "Numéro",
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
    const box = el("div", { class: "problem" }, el("strong", {}, "…"), el("div", { class: "path" }, conflict.share ? `Partage ${(snapshot.sharing.shares.find((s) => s.key === conflict.share) || {}).name || "?"} · ${conflict.original}` : conflict.original));
    core.conflictDetail(conflictFolder(conflict), conflict).then((d) => {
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
                          if (await write(() => core.resolveConflict(conflictFolder(conflict), conflict, keepCopy))) {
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
      dialogTitle("Problèmes du dossier"),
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

  // --- Partages (0.8.0, DATA_FORMAT.md § 13) ---

  const RIGHTS = { "": "Non", read: "Lecture seule", edit: "Modification" };
  const isMe = (id) => !id || (!!snapshot.sharing && !!snapshot.sharing.me && snapshot.sharing.me.id === id);
  const openedShares = () => (snapshot.sharing ? snapshot.sharing.shares.filter((s) => !s.error) : []);

  /** Les autres personnes d'un partage, par nom. */
  const shareMembers = (s) => core.sharedWith(snapshot, { shares: [{ id: s.id }] });

  /** Partages rejoints d'après mon profil, hors démonstration : [{ id, name }]. */
  const joinedShares = () => ((folder.sharing.me && folder.sharing.me.shares) || []).filter((s) => !/\(démo\)$/.test(s.name));

  /** « MarkGo + 2 partages » : nom du dossier affiché en haut. */
  function folderLabel() {
    const n = folder.sharing.shares.length;
    return n ? `${folder.name} + ${plural(n, "partage", "partages")}` : folder.name;
  }

  /** Pastille d'une personne : pleine si ça vient d'elle, en contour si je partage avec elle. */
  function avatar(p, full, big) {
    const node = el("span", { class: "av" + (full ? "" : " o") + (big ? " big" : ""), title: p.name }, core.iconLabel(p.name, null));
    let c = color(p.color) || "#455A64";
    if (!full && core.contrastRatio(c, "#FFFFFF") < 1.6) c = "#455A64"; // couleur trop claire pour un contour sur fond blanc
    node.style.setProperty("--p", c);
    node.style.setProperty("--on", core.contrastColor(c));
    return node;
  }

  /** Deux pastilles au plus, puis « +n » ; `from` : la personne dont ça vient, sinon celles avec qui je partage `obj`. Null sans partage. */
  function avatars(obj, from = null) {
    const by = from || (obj && obj.from && obj.from.by);
    const people = by ? [core.person(snapshot, by)] : obj && obj.shares ? core.sharedWith(snapshot, obj) : [];
    if (!people.length) return null;
    const rest = people.length > 2 ? el("span", { class: "av o more" }, `+${people.length - 1}`) : null;
    return el("span", { class: "avs", title: by ? `Vient de ${people[0].name}` : `Partagé avec ${people.map((p) => p.name).join(", ")}` }, (rest ? people.slice(0, 1) : people).map((p) => avatar(p, !!by)), rest);
  }

  const lockMark = (label = "Lecture seule") => el("span", { class: "lock-mark", role: "img", "aria-label": label, title: label }, svgIcon("lock", 24));

  const joinNames = (names) => (names.length > 1 ? `${names.slice(0, -1).join(", ")} et ${names[names.length - 1]}` : names[0]);
  /** Noms des partages d'une fiche, « Maison, Courses avec Nadia ». */
  function shareNames(obj) {
    const ids = obj.from ? [obj.from.share] : (obj.shares || []).map((s) => s.id);
    return openedShares().filter((s) => ids.includes(s.id)).map((s) => s.name).join(", ") || null;
  }

  /** Ma fiche partagée : « Maison (lecture seule), Famille (modification) ». */
  function shareState(obj) {
    if (obj.from) return null;
    const names = openedShares().flatMap((s) => (obj.shares || []).filter((x) => x.id === s.id).map((x) => `${s.name} (${RIGHTS[x.right].toLowerCase()})`));
    return names.join(", ") || null;
  }
  /** « Partagée avec Léa et Tom », « Partagée par Léa, lecture seule » ; null sans partage. */
  function shareLine(obj) {
    if (obj.from) return `Partagée par ${core.person(snapshot, obj.from.by).name}${core.canEdit(obj) ? "" : ", lecture seule"}`;
    const names = core.sharedWith(snapshot, obj).map((p) => p.name);
    if (!names.length) return null;
    return `Partagée avec ${joinNames(names)}`;
  }

  /** En-tête d'une fiche reçue : qui la partage, avec quel droit, et quand elle a changé. */
  function sharedBy(obj) {
    if (!obj.from) return null;
    const p = core.person(snapshot, obj.from.by);
    return el("div", { class: "shared-by" }, avatar(p, true, true), el("div", {}, el("strong", {}, `${obj.at ? "Partagé" : "Partagée"} par ${p.name}`), el("div", { class: "sub" }, `${RIGHTS[obj.from.right]}, à jour ${core.ago(Date.parse(obj.updatedAt))}`)));
  }

  /** Personne qui a ajouté un article à la liste, si ce n'est ni moi ni celui qui la partage. */
  const addedBy = (meta, item) => (isMe(item.addedBy) || (meta.from && meta.from.by === item.addedBy) ? null : item.addedBy);
  /** « ajouté par Léa » tant que l'article est à prendre, « coché par Léa » dans le panier. */
  function itemAuthor(meta, item) {
    if (core.isPaid(snapshot, item)) return null;
    if (item.checked) return isMe(item.checkedBy) ? null : `coché par ${core.person(snapshot, item.checkedBy).name}`;
    return addedBy(meta, item) && `ajouté par ${core.person(snapshot, item.addedBy).name}`;
  }

  async function keepReceived(dir, obj) {
    let copy = null;
    if (!(await write(async () => (copy = await core.keepCopy(folder, snapshot, dir, obj.id))))) return;
    toast(`Copie de « ${obj.name} » gardée dans votre dossier.`);
    if (dir === "lists") openList(copy.id);
  }
  async function hideReceived(dir, obj) {
    const set = (hidden) => write(() => folder.saveReceived(obj.id, { hidden }));
    if (await set(true)) toast(`${dir === "checkouts" ? "Ticket masqué. Il" : `« ${obj.name} » masquée. Elle`} reste dans ⋮ → Partage et dossiers.`, false, { label: "Annuler", run: () => set(false) });
  }
  function receivedActions(dir, obj, close) {
    if (!obj.from || readOnly) return null;
    return el(
      "div",
      { class: "received-actions" },
      dir !== "checkouts" && el("button", { type: "button", onclick: () => (close(), keepReceived(dir, obj)) }, "Garder une copie chez moi"),
      el("button", { type: "button", onclick: () => (close(), hideReceived(dir, obj)) }, { cards: "Masquer cette carte", stores: "Masquer cette enseigne", checkouts: "Masquer ce ticket" }[dir]),
    );
  }

  /** Ce que permet chaque droit, sous « Partager avec » ; `none` : fiche pas encore partagée. */
  const SHARE_HINTS = {
    card: { read: "Lecture seule : les autres peuvent la présenter en caisse, vous seul pouvez la modifier.", edit: "Modification : les autres peuvent aussi la modifier." },
    list: { read: "Lecture seule : les autres voient la liste, vous seul pouvez la modifier et cocher.", edit: "Modification : les autres peuvent ajouter, cocher et acheter des articles." },
    store: { read: "Lecture seule : les autres voient l'enseigne, vous seul pouvez la modifier.", edit: "Modification : les autres peuvent aussi la modifier." },
    checkout: { read: "Lecture seule : les autres voient le montant, les articles et la photo du ticket.", edit: "Modification : les autres peuvent aussi le modifier, tant qu'il n'est pas soldé.", none: "Personne d'autre ne voit ce ticket ni son montant.", add: "Ajoutez un dossier partagé pour le montrer à d'autres personnes." },
  };
  /** « Partager avec », dans la modification d'une fiche : un droit par partage, posé dans `draft.shares`. */
  function shareField(draft, kind) {
    if (draft.from || readOnly) return null;
    const box = el("div", { class: "share-field" });
    const paint = () => {
      const rows = openedShares().filter((s) => !s.readOnly);
      const chosen = (id) => ((draft.shares || []).find((x) => x.id === id) || { right: "" }).right;
      const row = (s) => {
        const others = shareMembers(s);
        const select = el("select", { "aria-label": `Droit pour ${s.name}` }, Object.entries(RIGHTS).map(([v, label]) => el("option", { value: v, selected: v === chosen(s.id) }, label)));
        select.classList.toggle("on", !!chosen(s.id));
        select.addEventListener("change", () => {
          // Un partage fermé sur cet appareil garde son droit.
          const shares = (draft.shares || []).filter((x) => x.id !== s.id).concat(select.value ? { id: s.id, right: select.value } : []);
          draft.shares = shares.length ? shares : undefined;
          paint();
        });
        return el(
          "div",
          { class: "row tile" },
          el("span", { class: "avs static" }, others.length ? others.slice(0, 2).map((p) => avatar(p, true)) : svgIcon("folder", 24)),
          el("div", { class: "info" }, el("div", { class: "name" }, s.name), el("div", { class: "sub" }, others.map((p) => p.name).join(", ") || "Personne d'autre")),
          select,
        );
      };
      const right = (draft.shares || []).some((x) => x.right === "edit") ? "edit" : (draft.shares || []).length ? "read" : null;
      const hints = { none: "Personne d'autre ne la voit.", add: "Ajoutez un dossier partagé pour la montrer à d'autres personnes.", ...SHARE_HINTS[kind] };
      fill(
        box,
        el("h3", {}, "Partager avec"),
        rows.length > 0 && el("div", { class: "rows" }, rows.map(row)),
        el("p", { class: "hint" }, hints[right || (rows.length ? "none" : "add")]),
        !rows.length && el("button", { type: "button", class: "wide", onclick: async () => (await chooseShare()) && paint() }, svgIcon("plus", 18), " Ajouter un dossier partagé"),
      );
    };
    paint();
    return box;
  }

  // Ouverture des partages mémorisés dans ce navigateur

  let mountedShares = []; // [{ key, handle }]
  function mount() {
    folder = share.mount(personal, readOnly ? [] : mountedShares.map(({ key, handle, id, name }) => ({ key, id, name, folder: fsa.adapter(handle) })));
  }
  async function mountShares() {
    mountedShares = [];
    closedShares = [];
    for (const s of await fsa.savedShares()) ((await fsa.isGranted(s.handle).catch(() => false)) ? mountedShares : closedShares).push(s);
    mount();
  }
  async function reopenShares() {
    for (const s of [...closedShares]) {
      if (!(await fsa.reopen(s.handle).catch(() => false))) continue;
      closedShares = closedShares.filter((x) => x !== s);
      mountedShares.push(s);
    }
    mount();
    await refresh();
  }
  async function saveMounted() {
    await fsa.saveShares([...mountedShares, ...closedShares]);
    mount();
  }
  /** Garde l'id et le nom de chaque partage ouvert : ils servent encore si son dossier devient illisible. */
  function rememberShares() {
    let changed = false;
    for (const s of folder.sharing.shares) {
      const saved = !s.error && mountedShares.find((x) => x.key === s.key);
      if (saved && (saved.id !== s.id || saved.name !== s.name)) changed = !!Object.assign(saved, { id: s.id, name: s.name });
    }
    if (changed) fsa.saveShares([...mountedShares, ...closedShares]).catch(() => {});
  }
  const conflictFolder = (conflict) => (conflict.share ? folder.shareFolder(conflict.share) : folder);

  /** Petite fenêtre avec un formulaire ; renvoie ce que `read` en tire, ou null si l'on annule. */
  function askForm(title, okLabel, children, read) {
    return new Promise((resolve) => {
      const dialog = $("share-form-dialog");
      let answer = null;
      const form = el(
        "form",
        { method: "dialog", class: "editor" },
        el("h2", {}, title),
        children,
        el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: () => dialog.close() }, "Annuler"), el("button", { type: "submit", class: "primary" }, okLabel)),
      );
      form.addEventListener("submit", (e) => (e.preventDefault(), (answer = read(new FormData(form))), dialog.close()));
      dialog.onclose = () => resolve(answer);
      dialog.replaceChildren(form);
      dialog.showModal();
    });
  }
  const formText = (f, name) => (f.get(name) || "").toString().trim();

  /** Pseudo et couleur, demandés une fois puis modifiables dans ⋮ → Partage et dossiers. Renvoie true s'ils sont enregistrés. */
  async function editProfile() {
    const me = folder.sharing.me;
    let picked = (me && me.color) || "#1976D2";
    const fields = await askForm(
      "Votre pseudo",
      "Enregistrer",
      [
        input("Pseudo", "name", me ? me.name : "", { required: true, autofocus: true, maxlength: 20 }),
        el("div", { class: "input" }, el("span", {}, "Couleur"), colorPicker(picked, (c) => (picked = c || "#1976D2"))),
        el("p", { class: "hint" }, "Vu par les personnes de vos partages. Il suit votre dossier sur tous vos appareils."),
      ],
      (f) => ({ name: formText(f, "name"), color: picked }),
    );
    return !!fields && !!fields.name && write(() => share.saveProfile(folder, fields));
  }

  /**
   * Ajoute un dossier partagé (§ 13.2) : vide, il est préparé ; déjà préparé, il est rejoint. Avec `target` ({ id, name, key? }),
   * change le dossier de ce partage : ce que j'y partage suit dans le nouveau.
   */
  async function chooseShare(target = null) {
    if ((!folder.sharing.me || folder.sharing.me.demo) && !(await editProfile())) return false;
    let handle;
    try {
      handle = await fsa.pickShare();
    } catch (e) {
      if (e.name !== "AbortError") toast(friendlyError(e), true);
      return false;
    }
    const adapter = fsa.adapter(handle);
    const status = await share.shareStatus(adapter);
    if (status.kind === "personal") return toast("C'est un dossier MarkGo personnel : choisissez-en un autre pour le partage.", true), false;
    if (status.kind === "other") return toast("Ce dossier contient déjà d'autres fichiers : choisissez un dossier vide ou un dossier partagé MarkGo.", true), false;
    if (status.kind === "share" && openedShares().some((s) => s.id === status.id && !(target && target.key === s.key))) return toast(`Le dossier partagé « ${status.name} » est déjà ouvert.`, true), false;
    if (status.kind === "empty" && !(await askConfirm("Préparer ce dossier ?", `« ${handle.name} » est vide : MarkGo va en faire un dossier partagé. Si une autre personne l'a déjà préparé, attendez plutôt que ses fichiers y arrivent.`, "Préparer"))) return false;
    const ok = await write(async () => {
      // Partage pas encore ouvert sur cet appareil : même identifiant que sur mes autres appareils, même si leurs fichiers ne sont pas encore arrivés.
      const { id, name } = status.kind === "share" ? status : await share.createShare(adapter, target ? target.name : handle.name, null, (target && !target.key && target.id) || undefined);
      const mine = folder.sharing.shares;
      if (target && target.id && target.id !== id) await share.leaveShare(folder, target.id, { id, name });
      const { shares = [] } = JSON.parse(await folder.personal.readText("me.json"));
      if (!shares.some((s) => s.id === id)) await share.saveProfile(folder, { shares: [...shares, { id, name }] });
      const replaced = new Set([target && target.key, ...mine.filter((s) => s.id === id).map((s) => s.key)]);
      mountedShares = [...mountedShares.filter((s) => !replaced.has(s.key)), { key: crypto.randomUUID(), handle, id, name }];
      closedShares = closedShares.filter((s) => !replaced.has(s.key) && s.id !== id);
      await saveMounted();
    });
    if (ok) toast(target ? "Dossier du partage changé." : status.kind === "empty" ? `« ${handle.name} » est prêt. Synchronisez ce dossier avec les autres personnes.` : `Dossier partagé « ${status.name} » ajouté.`);
    return ok;
  }
  const forgetShare = (key) => ((mountedShares = mountedShares.filter((s) => s.key !== key)), (closedShares = closedShares.filter((s) => s.key !== key)), saveMounted());

  async function quitShare({ id, key, name }) {
    if (!(await askConfirm(`Quitter « ${name} » ?`, "Ce que vous y partagez disparaît chez les autres, et vous ne voyez plus ce qu'ils y partagent. Vos cartes et vos listes restent dans votre dossier personnel.", "Quitter"))) return;
    await write(async () => {
      if (id) await share.leaveShare(folder, id);
      if (key) await forgetShare(key);
    });
  }
  async function renameShare(s) {
    const name = await askForm("Renommer le partage", "Renommer", [input("Nom du partage", "name", s.name, { required: true, autofocus: true, maxlength: 40 }), el("p", { class: "hint" }, "Le nouveau nom est vu par toutes les personnes du partage.")], (f) => formText(f, "name"));
    if (!name) return;
    await write(() => share.renameShare(folder.shareFolder(s.key), name));
  }

  /** « Partage et dossiers » : mon pseudo, mon dossier personnel et les dossiers partagés, en une fenêtre (0.8.1, demande de Greg). */
  function openShares() {
    const { me, shares, hidden } = folder.sharing;
    const dialog = $("shares-dialog");
    const again = (action) => async () => (await action(), openShares());
    /** Ligne d'un dossier ; `options` : choix de son menu ⋮, `button` : { label, run, primary }. */
    const place = (title, lines, button, options = []) =>
      el(
        "div",
        { class: "place" },
        el(
          "div",
          { class: "row tile" },
          el("span", { class: "folder-mark" }, svgIcon("folder", 24)),
          el("div", { class: "info" }, el("div", { class: "name" }, title), lines.filter(Boolean).map((l) => el("div", { class: "sub" }, l))),
          options.length > 0 &&
            el(
              "details",
              { class: "menu" },
              el("summary", { "aria-label": `Options de ${title}` }, svgIcon("more")),
              el("div", { class: "menu-items" }, options.map(([label, run]) => el("button", { type: "button", onclick: again(run) }, label))),
            ),
        ),
        button && el("div", { class: "place-actions" }, el("button", { type: "button", class: button.primary ? "primary" : "", onclick: button.run }, button.label)),
      );
    const at = (handle, name) => handle && handle.name !== name && `Dossier « ${handle.name} »`;
    const change = (s, label = "Changer de dossier") => (readOnly ? null : { label, run: again(() => chooseShare(s)) });
    const quit = (s) => ["Quitter ce partage", () => quitShare(s)];
    const row = (s) => {
      const saved = mountedShares.find((x) => x.key === s.key);
      const demo = s.key === DEMO_KEY;
      const where = demo ? null : at(saved && saved.handle, s.name);
      if (s.left) return place(s.name, [where, s.error], { label: "Retirer", run: again(async () => (await forgetShare(s.key), refresh())) });
      if (s.error) return place(s.name, [where, s.error], change(s), readOnly ? [] : [quit(s)]);
      const names = shareMembers(s).map((p) => p.name);
      const counts = [s.sent && plural(s.sent, "partagé", "partagés"), s.received && plural(s.received, "reçu", "reçus")].filter(Boolean).join(", ") || "Rien de partagé";
      return place(
        s.name,
        [where, names.length ? `Avec ${joinNames(names)}` : "Personne d'autre pour l'instant", s.readOnly ? "Créé par une version plus récente de MarkGo : lecture seule" : counts],
        demo ? null : change(s),
        demo || readOnly ? [] : [...(s.readOnly ? [] : [["Renommer", () => renameShare(s)]]), quit(s)],
      );
    };
    // Rejoints sur un autre de mes appareils, à ouvrir ici aussi.
    const known = new Set([...shares, ...closedShares].map((s) => s.id));
    const missing = closedShares.some((s) => !s.id) ? [] : joinedShares().filter((s) => !known.has(s.id));
    fill(
      dialog,
      el(
        "div",
        { class: "editor shares" },
        dialogTitle("Partage et dossiers"),
        el("h3", { class: "group" }, "Pseudo"),
        el(
          "div",
          { class: "rows" },
          el(
            "button",
            { type: "button", class: "row tile", disabled: readOnly, onclick: again(editProfile) },
            me ? avatar(me, true, true) : el("span", { class: "folder-mark" }, svgIcon("people", 24)),
            el("div", { class: "info" }, el("div", { class: "name" }, me ? me.name : "Choisir un pseudo"), el("div", { class: "sub" }, "Pseudo et couleur vus par les autres")),
          ),
        ),
        el("h3", { class: "group" }, "Dossier personnel"),
        place(folder.name, ["Privé, jamais visible des autres"], { label: "Changer de dossier", run: () => (dialog.close(), pick()) }),
        el("h3", { class: "group" }, "Dossiers partagés"),
        shares.map(row),
        closedShares.map((s) => place(s.name || s.handle.name, [at(s.handle, s.name || s.handle.name), "Fermé : le navigateur redemande l'accès"], { label: "Rouvrir", primary: true, run: again(reopenShares) }, s.id && !readOnly ? [quit(s)] : [])),
        missing.map((s) => place(s.name, ["À choisir aussi sur cet appareil"], change(s, "Choisir le dossier"), readOnly ? [] : [quit(s)])),
        !readOnly && el("button", { type: "button", class: "wide primary", onclick: again(() => chooseShare()) }, svgIcon("plus", 18), " Ajouter un dossier partagé"),
        el("p", { class: "hint" }, "Un dossier partagé reçoit une copie de ce que vous y partagez. Synchronisez-le avec les autres personnes, avec Syncthing par exemple : chacun ajoute ce même dossier dans son MarkGo et y apparaît avec son pseudo."),
        el("p", { class: "hint" }, "Tous ceux qui y ont accès voient tout ce qui y est partagé. Pour montrer certaines choses à certaines personnes seulement, ajoutez un autre dossier partagé."),
        hidden.length > 0 && [
          el("h3", { class: "group" }, `Masqués (${hidden.length})`),
          el(
            "div",
            { class: "rows" },
            hidden.map((h) =>
              el(
                "div",
                { class: "row tile" },
                icon({ cards: "card", stores: "store" }[h.dir] || "list", { name: h.name || "?" }, 32),
                el("div", { class: "info" }, el("div", { class: "name" }, h.dir === "checkouts" ? `Ticket du ${checkoutDay(h).toLowerCase()}` : h.name), el("div", { class: "sub" }, `de ${core.person(snapshot, h.by).name}`)),
                el("button", { type: "button", onclick: again(() => write(() => folder.saveReceived(h.id, { hidden: false }))) }, "Afficher"),
              ),
            ),
          ),
        ],
      ),
    );
    if (!dialog.open) dialog.showModal();
  }

  // Données de démonstration : un partage fictif gardé dans le navigateur, avec deux personnes

  const DEMO_KEY = "demo";
  async function addDemo() {
    let handle = null;
    try {
      await fsa.removeDemoShare();
      handle = await fsa.demoShare();
    } catch (e) {
      console.warn("Partage de démonstration impossible ici", e); // page ouverte depuis le disque
    }
    await write(async () => {
      if (!handle) return tools.addDemoData(folder, deviceId);
      if (!folder.sharing.me) await share.saveProfile(folder, { name: "Moi", color: "#1976D2", demo: true });
      const adapter = fsa.adapter(handle);
      const name = "Maison (démo)";
      const { id } = await share.createShare(adapter, name);
      const weekly = await tools.addDemoData(folder, deviceId, id);
      await tools.fillDemoShare(adapter, weekly);
      await folder.sync(); // le profil vient d'être créé
      await share.saveProfile(folder, { shares: [...(folder.sharing.me.shares || []).filter((s) => s.name !== name), { id, name }], ...(folder.sharing.me.demo ? { demo: true } : {}) });
      mountedShares = [...mountedShares.filter((s) => s.key !== DEMO_KEY), { key: DEMO_KEY, handle }];
      await saveMounted();
    });
  }
  async function removeDemo() {
    await write(async () => {
      const demo = folder.sharing.shares.find((s) => s.key === DEMO_KEY);
      if (demo && demo.id) await share.leaveShare(folder, demo.id);
      if (demo) await forgetShare(DEMO_KEY);
      await fsa.removeDemoShare().catch(() => {});
      await tools.removeDemoData(folder, snapshot, deviceId);
      const me = await folder.personal.readText("me.json");
      if (me && JSON.parse(me).demo) await folder.personal.delete("me.json");
    });
  }

  // --- Réglages de ce navigateur : taille de l'interface (0.7.0), taille des photos (0.6.5) ---

  // --- Réglages › Catégories : types de magasin et rayons (0.6.11) ---

  /**
   * Écran des catégories : deux familles, chacune dans son ordre (▲ ▼), avec renommer, fusionner, types de magasin
   * d'un rayon et supprimer. `view` : sous-écran affiché à la place de la liste (formulaire d'une action).
   */
  function openCategories(view) {
    const dialog = $("edit-dialog");
    const again = () => openCategories();
    const act = async (fn) => {
      await write(fn);
      again();
    };
    const kinds = [[core.STORE_TYPE, "Types d'enseigne"], [core.AISLE, "Rayons"]];
    let body;
    if (view && view.action === "rename") {
      const field = el("input", { value: view.name, "aria-label": "Nouveau nom", autofocus: true });
      body = [
        dialogTitle(`Renommer « ${view.name} »`, again),
        el("p", { class: "hint" }, "Un nom déjà utilisé fusionne les deux catégories."),
        field,
        el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: again }, "Annuler"), el("button", { type: "button", class: "primary", onclick: () => act(() => core.renameCategory(folder, snapshot, view.kind, view.name, field.value)) }, "Renommer")),
      ];
    } else if (view && view.action === "merge") {
      const others = core.categoryNames(snapshot, view.kind).filter((n) => n !== view.name);
      body = [
        dialogTitle(`Fusionner « ${view.name} » avec`, again),
        el("p", { class: "hint" }, `Tout ce qui porte « ${view.name} » passe dans la catégorie choisie, puis « ${view.name} » disparaît.`),
        el("div", { class: "rows" }, others.map((n) => el("button", { type: "button", class: "row tile", onclick: () => act(() => core.mergeCategory(folder, snapshot, view.kind, view.name, n)) }, n))),
        el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: again }, "Annuler")),
      ];
    } else if (view && view.action === "links") {
      const entry = core.categoryList(snapshot, core.AISLE).find((e) => e.name === view.name);
      const chosen = new Set(entry ? entry.storeTypes : []);
      body = [
        dialogTitle(`Où trouve-t-on « ${view.name} » ?`, again),
        el(
          "div",
          { class: "choices" },
          core.categoryNames(snapshot, core.STORE_TYPE).map((t) =>
            el("label", { class: "check" }, el("input", { type: "checkbox", checked: chosen.has(t), onchange: (e) => (e.target.checked ? chosen.add(t) : chosen.delete(t)) }), ` ${t}`),
          ),
        ),
        el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: again }, "Annuler"), saveButton({ type: "button", onclick: () => act(() => core.setAisleStoreTypes(folder, snapshot, view.name, [...chosen])) })),
      ];
    } else if (view && view.action === "delete") {
      body = [
        dialogTitle(`Supprimer « ${view.name} » ?`, again),
        el("p", {}, view.kind === core.AISLE ? `Ses articles passent dans « ${core.AISLE_TO_COMPLETE} ».` : "Les éléments qui la portent n'auront plus de catégorie."),
        el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: again }, "Annuler"), el("button", { type: "button", class: "danger", onclick: () => act(() => core.deleteCategory(folder, snapshot, view.kind, view.name)) }, "Supprimer")),
      ];
    } else if (view && view.action === "add") {
      const field = el("input", { "aria-label": "Nom", placeholder: "Nom", autofocus: true });
      body = [
        dialogTitle(view.kind === core.STORE_TYPE ? "Nouveau type d'enseigne" : "Nouveau rayon", again),
        field,
        el("div", { class: "dialog-actions" }, el("button", { type: "button", onclick: again }, "Annuler"), el("button", { type: "button", class: "primary", onclick: () => act(() => core.createCategory(folder, snapshot, view.kind, field.value)) }, "Ajouter")),
      ];
    } else {
      const section = ([kind, title]) => {
        const entries = core.categoryList(snapshot, kind);
        const used = core.categoriesUsed(snapshot, kind);
        const sort = categorySort(kind);
        const bought = sort === "used" ? core.categoriesPurchased(snapshot, history, kind) : null;
        // Ordre au choix (0.7.3, demande de Greg) ; les flèches n'ont de sens que dans l'ordre manuel, qui est gardé.
        const pick = (k) => {
          localStorage.setItem(`markgo.categorySort.${kind}`, k);
          orderCategories();
          render();
          // Même endroit de la fenêtre : les rayons sont sous les types d'enseigne.
          const top = dialog.scrollTop;
          again();
          dialog.scrollTop = top;
          // La fenêtre est redessinée : la liste garde le focus, pour changer encore au clavier.
          dialog.querySelector(`select[data-kind="${kind}"]`).focus({ preventScroll: true });
        };
        return [
          el("h3", {}, title),
          entries.length > 1 &&
            // Liste de choix plutôt que des boutons (0.7.4, demande de Greg).
            el(
              "label",
              { class: "sort-by" },
              el("span", {}, "Trier par"),
              el(
                "select",
                { class: "filter", "aria-label": `Trier par : ${title}`, "data-kind": kind, onchange: (e) => pick(e.target.value) },
                Object.entries(CATEGORY_SORTS).map(([k, label]) => el("option", { value: k, selected: k === sort }, label)),
              ),
            ),
          !entries.length && el("p", { class: "empty" }, "Aucune pour l'instant."),
          el(
            "ul",
            { class: "categories" },
            entries.map((e, i) => {
              const sub = [
                plural(used.get(e.name) || 0, "élément", "éléments"),
                bought && plural(bought.get(e.name) || 0, "achat", "achats"),
                sort === "modified" && e.file && core.ago(Date.parse(e.file.updatedAt)),
                kind === core.AISLE && e.storeTypes.length ? e.storeTypes.join(", ") : null,
              ].filter(Boolean).join(" · ");
              const go = (action) => () => openCategories({ action, kind, name: e.name });
              // Rayon « À compléter » protégé (0.6.17, demande de Greg) : ni renommé, ni fusionné, ni supprimé.
              const locked = kind === core.AISLE && e.name === core.AISLE_TO_COMPLETE;
              const menu = el(
                "details",
                { class: "menu edit-only" },
                el("summary", { "aria-label": `Actions pour ${e.name}`, title: "Actions" }, svgIcon("more")),
                el(
                  "div",
                  { class: "menu-items" },
                  !locked && el("button", { type: "button", onclick: go("rename") }, "Renommer"),
                  !locked && entries.length > 1 && el("button", { type: "button", onclick: go("merge") }, "Fusionner avec…"),
                  kind === core.AISLE && el("button", { type: "button", onclick: go("links") }, "Types d'enseigne…"),
                  !locked && el("button", { type: "button", onclick: go("delete") }, "Supprimer"),
                ),
              );
              return el(
                "li",
                {},
                el("div", { class: "grow" }, el("div", { class: "name" }, e.name), el("div", { class: "sub" }, sub)),
                sort === "manual" && el("button", { type: "button", class: "icon-button", title: "Monter", "aria-label": "Monter", disabled: readOnly || i === 0, onclick: () => act(() => core.moveCategory(folder, snapshot, kind, e.name, -1)) }, "▲"),
                sort === "manual" && el("button", { type: "button", class: "icon-button", title: "Descendre", "aria-label": "Descendre", disabled: readOnly || i === entries.length - 1, onclick: () => act(() => core.moveCategory(folder, snapshot, kind, e.name, 1)) }, "▼"),
                menu,
              );
            }),
          ),
          !readOnly && el("button", { type: "button", class: "link", onclick: () => openCategories({ action: "add", kind }) }, "+ Ajouter"),
        ];
      };
      body = [
        dialogTitle("Catégories"),
        el("p", { class: "hint" }, "Les types d'enseigne se mettent sur les enseignes (une carte sans enseigne a le sien). Chaque rayon peut être lié aux types d'enseigne où on le trouve : une liste dont le nom contient celui d'une enseigne propose d'abord ces rayons."),
        kinds.map(section),
      ];
    }
    fill(dialog, el("div", { class: "editor" }, body));
    if (!dialog.open) dialog.showModal();
  }

  /** Applique le style choisi et redessine tout : les icônes et les lignes ne sont pas construites de la même façon. */
  function applyStyle() {
    applyTheme();
    for (const b of document.querySelectorAll(".layout-toggle")) b.refresh && b.refresh();
    if (snapshot) render();
  }

  /**
   * Aperçu des Réglages (0.7.2, demande de Greg) : un appui long sur un choix montre l'onglet Cartes avec ce choix, sans rien
   * enregistrer ; relâcher ramène aux réglages. Même remplissage que les autres appuis longs, et relâcher avant la fin
   * vaut un appui bref. [read] rend la valeur à montrer, ou null (choix sans effet pour l'instant).
   */
  function previewable(node, key, read) {
    const dialog = $("settings-dialog");
    let timers = [];
    let start = null;
    let restore = null; // aperçu affiché : ce qui remet l'écran en place
    let skipClick = false;
    const redraw = () => {
      applyUiScale();
      applyLayoutMode();
      applyTabNames();
      applyStyle();
      updateTopbar();
    };
    const show = (value) => {
      const tab = document.querySelector('.tabs button[aria-selected="true"]').dataset.tab;
      const [page, settings] = [window.scrollY, dialog.scrollTop];
      previewed.set(key, value);
      document.documentElement.classList.add("previewing");
      showTab("cards");
      redraw();
      window.scrollTo(0, 0);
      restore = () => {
        previewed.clear();
        document.documentElement.classList.remove("previewing");
        showTab(tab);
        redraw();
        window.scrollTo(0, page);
        dialog.scrollTop = settings;
      };
    };
    const end = () => {
      timers.forEach(clearTimeout);
      timers = [];
      start = null;
      node.classList.remove("holding");
      for (const type of ["pointerup", "pointercancel", "blur"]) window.removeEventListener(type, end);
      if (!restore) return;
      restore();
      restore = null;
      setTimeout(() => (skipClick = false), 400); // aucun clic n'a suivi
    };
    node.classList.add("holdable");
    node.addEventListener("pointerdown", (e) => {
      skipClick = false;
      if (e.button !== 0 || !e.isPrimary || read() === null) return;
      start = { x: e.clientX, y: e.clientY };
      for (const type of ["pointerup", "pointercancel", "blur"]) window.addEventListener(type, end);
      timers = [
        setTimeout(() => node.classList.add("holding"), HOLD_DELAY),
        setTimeout(() => {
          node.classList.remove("holding");
          skipClick = true;
          if (navigator.vibrate) navigator.vibrate(20);
          show(read());
        }, HOLD_DELAY + HOLD_FILL),
      ];
    });
    node.addEventListener("pointermove", (e) => {
      if (start && !restore && Math.hypot(e.clientX - start.x, e.clientY - start.y) >= 10) end();
    });
    // Le doigt peut bouger pendant l'aperçu : la page ne défile pas, ce qui l'interromprait.
    node.addEventListener("touchmove", (e) => restore && e.preventDefault(), { passive: false });
    node.addEventListener("contextmenu", (e) => start && e.preventDefault());
    node.addEventListener("dragstart", (e) => e.preventDefault());
    // Relâcher après un aperçu ne choisit rien.
    node.addEventListener("click", (e) => skipClick && ((skipClick = false), e.preventDefault(), e.stopImmediatePropagation()), true);
    return node;
  }

  function openSettings() {
    // Portefeuille : choix côte à côte, sans la précision entre parenthèses.
    const short = (label) => (isWallet() ? label.replace(/ \(.*\)$/, "") : label);
    const scales = Object.entries(UI_SCALES).map(([name, s]) =>
      previewable(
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
        "markgo.uiScale",
        () => name,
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
    const layouts = Object.entries(LAYOUT_MODES).map(([name, label]) =>
      previewable(
        el(
          "label",
          { class: "choice" },
          el("input", { type: "radio", name: "layout-mode", checked: name === layoutMode(), onchange: () => (localStorage.setItem("markgo.layoutMode", name), applyLayoutMode()) }),
          ` ${short(label)}`,
        ),
        "markgo.layoutMode",
        () => name,
      ),
    );
    const modes = Object.entries(THEME_MODES).map(([name, label]) =>
      previewable(
        el(
          "label",
          { class: "choice" },
          el("input", { type: "radio", name: "theme-mode", checked: name === themeMode(), onchange: () => (localStorage.setItem("markgo.theme", name), applyTheme()) }),
          ` ${short(label)}`,
        ),
        "markgo.theme",
        () => name,
      ),
    );
    // Style (0.7.0) : aperçus dessinés en CSS ; le changement est immédiat, sans quitter les réglages.
    const styles = Object.entries(STYLES).map(([name, label]) =>
      previewable(
        el(
          "label",
          { class: `style-tile ${name}` },
          el("input", { type: "radio", name: "style", checked: name === styleName(), onchange: () => (localStorage.setItem("markgo.style", name), applyStyle(), openSettings()) }),
          el("span", { class: "preview", "aria-hidden": "true" }, el("i"), el("i"), el("i"), el("i")),
          el("span", {}, label),
        ),
        "markgo.style",
        () => name,
      ),
    );
    const accentDots = Object.entries(accents()).map(([name, [label, color]]) =>
      previewable(
        el(
          "label",
          {},
          el("input", { type: "radio", name: "accent", checked: name === accentName(), onchange: () => (localStorage.setItem(accentKey(), name), applyTheme()) }),
          el("span", { class: `dot ${name}`, style: `--dot:${color}` }),
          label,
        ),
        accentKey(),
        () => name,
      ),
    );
    const bigIcons = el("input", {
      type: "checkbox",
      checked: bigTabIcons(),
      disabled: tabNames(),
      onchange: (e) => (localStorage.setItem("markgo.bigTabIcons", e.target.checked ? "1" : "0"), applyTabNames()),
    });
    const box = el(
      "div",
      { class: "editor" },
      dialogTitle("Réglages généraux"),
      // Plein écran (0.6.12, demande de Greg) ; l'affichage de chaque onglet est dans « Réglages de l'onglet » (0.6.19).
      el("h2", { class: "part" }, "Affichage"),
      el("p", { class: "hint" }, "Appui long sur un choix : aperçu, sans rien changer. Relâchez pour revenir ici."),
      el("h3", {}, "Style"),
      el("div", { class: "style-tiles" }, styles),
      el("h3", {}, "Thème"),
      el("div", { class: "choices segments" }, modes),
      previewable(
        el(
          "label",
          { class: "check" },
          el("input", { type: "checkbox", checked: themeBlack(), onchange: (e) => (localStorage.setItem("markgo.themeBlack", e.target.checked ? "1" : "0"), applyTheme()) }),
          " Noir pur en sombre (écrans OLED)",
        ),
        "markgo.themeBlack",
        () => (themeBlack() ? "0" : "1"),
      ),
      el("h3", {}, isWallet() ? "Couleur des boutons" : "Couleur d'accent"),
      el("div", { class: "accents" }, accentDots),
      el("h3", {}, "Taille de l'interface"),
      el("p", { class: "hint" }, "Texte, boutons et icônes de ce navigateur. Le zoom du navigateur (Ctrl +, Ctrl −) reste possible en plus."),
      el("div", { class: "choices segments" }, scales),
      el("h3", {}, "Barre d'onglets"),
      previewable(
        el(
          "label",
          { class: "check" },
          el("input", {
            type: "checkbox",
            checked: tabNames(),
            onchange: (e) => (localStorage.setItem("markgo.tabNames", e.target.checked ? "1" : "0"), applyTabNames(), (bigIcons.disabled = tabNames())),
          }),
          " Afficher le nom sous chaque icône",
        ),
        "markgo.tabNames",
        () => (tabNames() ? "0" : "1"),
      ),
      previewable(
        el("label", { class: "check" }, bigIcons, " Grandes icônes quand les noms sont masqués"),
        "markgo.bigTabIcons",
        () => (tabNames() ? null : bigTabIcons() ? "0" : "1"),
      ),
      // Réglages propres à la page web, bien séparés (0.6.19, demande de Greg).
      el("h2", { class: "part" }, "Page web"),
      el("h3", {}, "Disposition"),
      el("p", { class: "hint" }, "Version smartphone : en-tête réduit, onglets en bas de l'écran, boutons plus petits. Ce réglage n'existe que sur la page web."),
      el("div", { class: "choices segments" }, layouts),
      el("h2", { class: "part" }, "Photos"),
      el("h3", {}, "Taille des photos"),
      el("p", { class: "hint" }, "Pour les nouvelles photos de ce navigateur (côté le plus long). Les icônes restent à 256 px."),
      el("div", { class: "choices" }, choices),
    );
    $("settings-dialog").replaceChildren(box);
    if (!$("settings-dialog").open) $("settings-dialog").showModal();
  }

  /**
   * ⋮ › Réglages de l'onglet (0.6.19, demande de Greg) : tout l'affichage propre à l'onglet ouvert, réglé séparément pour
   * chaque onglet : disposition, infos sous le nom (ou nom seul), lignes compactes. Comme sur Android.
   */
  const TAB_NAMES = { cards: "Cartes", stores: "Enseignes", products: "Articles", lists: "Listes", purchases: "Achats" };
  const TAB_INFOS = { stores: "Type, adresse et nombre de cartes", products: "Marque, rayon, enseigne et code-barres", lists: "Articles pris" };
  function openTabSettings() {
    const tab = document.querySelector('.tabs button[aria-selected="true"]').dataset.tab;
    const changed = () => {
      for (const b of document.querySelectorAll(".layout-toggle")) b.refresh && b.refresh();
      render();
    };
    const radios = (name, options, current, onPick) =>
      el(
        "div",
        { class: "choices" },
        options.map(([value, label]) =>
          el("label", { class: "choice" }, el("input", { type: "radio", name, checked: value === current, onchange: () => (onPick(value), changed()) }), ` ${label}`),
        ),
      );
    const info =
      tab === "cards"
        ? radios("tab-info", Object.entries(CARD_INFOS), cardInfo(), (v) => localStorage.setItem("markgo.cardInfo", v))
        : radios("tab-info", [["0", "Nom seul"], ["1", TAB_INFOS[tab]]], tabInfo(tab) ? "1" : "0", (v) => localStorage.setItem(`markgo.info.${tab}`, v));
    const compactKey = tab === "cards" ? "markgo.cardCompact" : `markgo.compact.${tab}`;
    const box = el(
      "div",
      { class: "editor" },
      dialogTitle(`Réglages : ${TAB_NAMES[tab]}`),
      // Plus de « Disposition » (0.6.20, demande de Greg) : le bouton d'affichage de l'onglet suffit.
      // Achats : les infos (total, articles) restent toujours affichées.
      tab !== "purchases" && [el("h3", {}, "Infos sous le nom"), info],
      el(
        "label",
        { class: "check" },
        el("input", { type: "checkbox", checked: tabCompact(tab), onchange: (e) => (localStorage.setItem(compactKey, e.target.checked ? "1" : "0"), changed()) }),
        " Affichage compact (lignes plus serrées, petites icônes)",
      ),
    );
    $("settings-dialog").replaceChildren(box);
    if (!$("settings-dialog").open) $("settings-dialog").showModal();
  }

  /** Importer un zip MarkGo (0.6.12) : choix explicite entre fusionner et remplacer. */
  function importZipDialog(file) {
    let armed = false;
    const run = async (mode) => {
      $("edit-dialog").close();
      await write(async () => {
        const res = await core.importZip(folder.personal, new Uint8Array(await file.arrayBuffer()), mode);
        toast(
          mode === "replace"
            ? `Dossier remplacé par « ${file.name} » : ${plural(res.written, "fichier écrit", "fichiers écrits")}, ${plural(res.deleted, "fiche mise", "fiches mises")} à la corbeille.`
            : `« ${file.name} » fusionné : ${plural(res.written, "fichier ajouté ou mis à jour", "fichiers ajoutés ou mis à jour")}.`,
        );
      });
    };
    const replaceBtn = el("button", { type: "button", class: "danger" }, "Remplacer");
    replaceBtn.addEventListener("click", () => {
      if (!armed) {
        armed = true;
        replaceBtn.textContent = "Confirmer : remplacer";
        return;
      }
      run("replace");
    });
    fill(
      $("edit-dialog"),
      el(
        "div",
        { class: "editor" },
        dialogTitle("Importer un zip MarkGo"),
        el("p", {}, `Fichier : « ${file.name} ». Que faire de son contenu ?`),
        el("h3", {}, "Fusionner (conseillé)"),
        el("p", { class: "hint" }, "Ajoute au dossier ce qui lui manque. Quand une fiche existe des deux côtés, la version modifiée le plus récemment est gardée. Rien n'est supprimé."),
        el("h3", {}, "Remplacer"),
        el("p", { class: "hint" }, "Le dossier prend le contenu du zip : ses fiches remplacent celles du dossier, et ce qui n'est pas dans le zip part à la corbeille (récupérable). Sur tous les appareils synchronisés."),
        el("p", { class: "hint" }, "Dans les deux cas, l'historique des achats est réuni, sans doublon."),
        el(
          "div",
          { class: "dialog-actions" },
          el("button", { type: "button", onclick: () => $("edit-dialog").close() }, "Annuler"),
          replaceBtn,
          el("button", { type: "button", class: "primary", onclick: () => run("merge") }, "Fusionner"),
        ),
      ),
    );
    $("edit-dialog").showModal();
  }

  /** Réduit les photos déjà enregistrées à la taille choisie ; seules celles qui gagnent au moins 10 % sont réécrites. */
  async function shrinkPhotos() {
    const ok = window.confirm(
      "Toutes les photos du dossier plus grandes que la taille choisie seront réduites et réenregistrées, sur tous les appareils synchronisés. Une photo réduite ne peut pas retrouver sa taille d'origine.",
    );
    if (!ok) return;
    $("settings-dialog").close();
    toast("Réduction des photos en cours…");
    let count = 0;
    let gained = 0;
    try {
      for (const path of [...snapshot.photos].sort()) {
        // Photo d'une fiche reçue (0.8.0) : à celui qui la partage de la réduire.
        const owner = path.split("/")[1].slice(0, 36);
        if (["cards", "stores", "checkouts", "products"].some((dir) => ((o) => o && (o.from || o.foreign))(snapshot[dir].get(owner)))) continue;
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
      const { bytes, count } = await core.exportZip(folder.personal);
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
  $("btn-refresh").addEventListener("click", () => refresh());
  // Boutons flottants « nouveau… » : le picto de ce qu'on ajoute avec un petit + (0.6.22, demande de Greg).
  for (const [id, name] of [["btn-new-card", "cardAdd"], ["btn-new-store", "storeAdd"], ["btn-new-product", "productAdd"], ["btn-new-list", "listAdd"]]) $(id).append(svgIcon(name, 28));
  $("btn-new-card").addEventListener("click", () => editCard(null));
  $("btn-new-store").addEventListener("click", () => editStore(null));
  $("btn-new-product").addEventListener("click", () => editProduct(null));
  $("btn-new-list").addEventListener("click", () => editList(null));
  $("menu-import").addEventListener("click", () => $("import-file").click());
  $("import-file").addEventListener("change", async (e) => {
    const file = e.target.files[0];
    e.target.value = "";
    if (file) await importLoyalty(file);
  });
  $("menu-trash").addEventListener("click", openTrash);
  $("menu-import-zip").addEventListener("click", () => $("import-zip-file").click());
  $("import-zip-file").addEventListener("change", async (e) => {
    const file = e.target.files[0];
    e.target.value = "";
    if (file) importZipDialog(file);
  });
  $("menu-problems").addEventListener("click", openProblems);
  $("menu-export").addEventListener("click", exportZip);
  $("menu-settings").addEventListener("click", openSettings);
  $("menu-tab-settings").addEventListener("click", openTabSettings);
  $("menu-shrink").addEventListener("click", shrinkPhotos);
  $("menu-demo-add").addEventListener("click", addDemo);
  $("menu-demo-remove").addEventListener("click", removeDemo);
  $("menu-shares").addEventListener("click", openShares);
  for (const item of document.querySelectorAll("#menu button")) {
    item.addEventListener("click", () => $("menu").removeAttribute("open"));
  }
  document.addEventListener("visibilitychange", () => {
    // Syncthing a pu modifier le dossier pendant que l'onglet était caché.
    // Pas pendant une lecture en cours : sur Chrome Android, la fenêtre d'autorisation du dossier déclenche cet événement.
    if (document.visibilityState === "visible" && folder && !refreshing && !document.querySelector("dialog[open]")) refresh();
  });
  const TAB_ICONS = { cards: "card", stores: "store", products: "product", lists: "list", purchases: "purchases" };
  for (const tab of document.querySelectorAll(".tabs button")) {
    tab.prepend(svgIcon(TAB_ICONS[tab.dataset.tab], 22));
    tab.title = tab.ariaLabel = tab.querySelector(".tab-label").textContent; // le nom peut être masqué
    tab.addEventListener("click", () => {
      for (const t of document.querySelectorAll(".tabs button")) t.setAttribute("aria-selected", String(t === tab));
      for (const name of TABS) $(`tab-${name}`).hidden = name !== tab.dataset.tab;
      if (tab.dataset.tab === "lists" && openListId) ((openListId = null), renderLists());
      updateTopbar();
    });
  }

  // Dans la barre de chaque onglet : la loupe (0.6.11) et le bouton d'affichage (0.6.9) ; la recherche s'ouvre dessous.
  const renderers = { cards: () => renderCards(), stores: () => renderStores(), products: () => renderProducts(), lists: () => renderLists(), purchases: () => renderPurchases() };
  for (const [tab, draw] of Object.entries(renderers)) {
    const toolbar = tab === "lists" ? $("lists-toolbar") : $(`tab-${tab}`).querySelector(".toolbar");
    toolbar.prepend(searchToggle(tab, draw));
    // Catégories : étiquette à gauche de la loupe dans l'onglet Articles, plus dans le menu ⋮ (0.6.16, demande de Greg).
    if (tab === "products") toolbar.prepend(el("button", { type: "button", class: "icon-button", title: "Catégories", "aria-label": "Catégories", onclick: () => openCategories() }, svgIcon("tag")));
    toolbar.append(layoutToggle(tab, draw));
    toolbar.prepend(el("h1", { class: "page-title" }, TAB_NAMES[tab]), pageCounts[tab]); // le nom en Portefeuille, le nombre en Précision
    toolbar.after(searchPanel(tab, draw));
  }
  $("cards").before(el("div", { id: "card-sorts", class: "chips sort-chips", hidden: true }));

  window.MarkGoApp = { useFolder, VERSION };
  start();
})();
