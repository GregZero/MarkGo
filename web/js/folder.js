/*
 * MarkGo — accès au dossier par la File System Access API (Chrome, Edge…).
 * Le handle du dossier est mémorisé dans IndexedDB pour le rouvrir au prochain lancement.
 */
(function (root) {
  "use strict";

  const supported = typeof root.showDirectoryPicker === "function";

  /** Adapte un FileSystemDirectoryHandle à l'interface attendue par core.js. */
  function adapter(rootHandle) {
    // Handles déjà obtenus (0.6.18) : sur Chrome Android chaque appel à l'API est lent, et relire un fichier
    // reparcourait tout son chemin. Les fichiers vus par list() sont gardés ; un handle périmé (fichier effacé)
    // lève NotFoundError, traité comme un fichier absent.
    const dirs = new Map([["", rootHandle]]);
    const files = new Map();

    async function dirHandle(path) {
      const key = path.split("/").filter(Boolean).join("/");
      if (dirs.has(key)) return dirs.get(key);
      const parts = key.split("/");
      const name = parts.pop();
      const handle = await (await dirHandle(parts.join("/"))).getDirectoryHandle(name);
      dirs.set(key, handle);
      return handle;
    }

    async function fileHandle(path) {
      if (files.has(path)) return files.get(path);
      const parts = path.split("/");
      const name = parts.pop();
      const dir = await dirHandle(parts.join("/"));
      const handle = await dir.getFileHandle(name);
      files.set(path, handle);
      return handle;
    }

    async function write(handle, data) {
      const w = await handle.createWritable();
      await w.write(data);
      await w.close();
    }

    const missing = (e) => e && (e.name === "NotFoundError" || e.name === "TypeMismatchError");

    return {
      name: rootHandle.name,
      async list(dir) {
        try {
          const handle = await dirHandle(dir);
          const prefix = dir ? `${dir.split("/").filter(Boolean).join("/")}/` : "";
          const entries = [];
          for await (const [name, child] of handle.entries()) {
            entries.push({ name, isDirectory: child.kind === "directory" });
            (child.kind === "directory" ? dirs : files).set(prefix + name, child);
          }
          return entries;
        } catch (e) {
          if (missing(e)) {
            dirs.delete(dir);
            return [];
          }
          throw e;
        }
      },
      async readText(path) {
        try {
          return await (await (await fileHandle(path)).getFile()).text();
        } catch (e) {
          if (missing(e)) return null;
          throw e;
        }
      },
      /**
       * Écriture (DATA_FORMAT.md § 6.1). createWritable() écrit dans un fichier d'échange puis le remplace
       * à la fermeture : atomique pour un fichier existant. Un nouveau fichier est d'abord écrit sous un nom
       * temporaire puis renommé, pour que Syncthing ne voie jamais un fichier vide.
       */
      async writeBytes(path, data) {
        const parts = path.split("/");
        const name = parts.pop();
        let dir = rootHandle;
        for (const part of parts) dir = await dir.getDirectoryHandle(part, { create: true });
        let existing = null;
        try {
          existing = await dir.getFileHandle(name);
        } catch (e) {
          if (!missing(e)) throw e;
        }
        if (existing) return write(existing, data);
        const tmpName = `.${name}.${Math.random().toString(36).slice(2, 10)}.tmp`;
        const tmp = await dir.getFileHandle(tmpName, { create: true });
        if (typeof tmp.move !== "function") {
          // Navigateur sans renommage : écrire directement le fichier final.
          await dir.removeEntry(tmpName);
          return write(await dir.getFileHandle(name, { create: true }), data);
        }
        try {
          await write(tmp, data);
          await tmp.move(name);
        } catch (e) {
          await dir.removeEntry(tmpName).catch(() => {});
          throw e;
        }
      },
      writeText(path, text) {
        return this.writeBytes(path, new TextEncoder().encode(text));
      },
      /** Efface un fichier s'il existe (vidage de la corbeille seulement). */
      async delete(path) {
        const parts = path.split("/");
        const name = parts.pop();
        files.delete(path);
        try {
          await (await dirHandle(parts.join("/"))).removeEntry(name);
        } catch (e) {
          if (!missing(e)) throw e;
        }
      },
      async readBytes(path) {
        const blob = await this.readBlob(path);
        return blob ? new Uint8Array(await blob.arrayBuffer()) : null;
      },
      async readBlob(path) {
        try {
          return await (await fileHandle(path)).getFile();
        } catch (e) {
          if (missing(e)) return null;
          throw e;
        }
      },
    };
  }

  // --- Mémorisation du dossier dans IndexedDB ---

  function db() {
    return new Promise((resolve, reject) => {
      const req = indexedDB.open("markgo", 1);
      req.onupgradeneeded = () => req.result.createObjectStore("handles");
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
  }

  async function idb(mode, fn) {
    const d = await db();
    return new Promise((resolve, reject) => {
      const tx = d.transaction("handles", mode);
      const req = fn(tx.objectStore("handles"));
      tx.oncomplete = () => resolve(req && req.result);
      tx.onerror = () => reject(tx.error);
    });
  }

  const saveHandle = (handle) => idb("readwrite", (s) => s.put(handle, "folder"));
  const savedHandle = () => idb("readonly", (s) => s.get("folder")).catch(() => null);
  /** Copie locale des fichiers lus au dernier chargement (0.6.19), pour afficher tout de suite au lancement suivant. */
  const saveCache = (data) => idb("readwrite", (s) => s.put(data, "cache"));
  const savedCache = () => idb("readonly", (s) => s.get("cache")).catch(() => null);

  /** Ouvre le sélecteur de dossier, en lecture et écriture. */
  async function pick() {
    const handle = await root.showDirectoryPicker({ id: "markgo", mode: "readwrite" });
    await saveHandle(handle);
    return handle;
  }

  /** Redemande l'accès au dossier mémorisé (doit suivre un clic de l'utilisateur). */
  async function reopen(handle) {
    const opts = { mode: "readwrite" };
    if ((await handle.queryPermission(opts)) === "granted") return true;
    return (await handle.requestPermission(opts)) === "granted";
  }

  // --- Partages (§ 13, 0.8.0) : [{ key, handle }], propres à ce navigateur ---

  const savedShares = async () => (await idb("readonly", (s) => s.get("shares")).catch(() => null)) || [];
  const saveShares = (list) => idb("readwrite", (s) => s.put(list, "shares"));
  /** Choisit le dossier d'un partage, sans remplacer le dossier personnel mémorisé. */
  const pickShare = () => root.showDirectoryPicker({ id: "markgo-share", mode: "readwrite" });
  /** Accès déjà accordé, sans rien demander. */
  const isGranted = async (handle) => !handle.queryPermission || (await handle.queryPermission({ mode: "readwrite" })) === "granted";
  /** Dossier du partage de démonstration, dans l'espace privé du navigateur : jamais sur le disque de l'utilisateur. */
  const demoShare = async () => (await navigator.storage.getDirectory()).getDirectoryHandle(DEMO_SHARE, { create: true });
  const removeDemoShare = async () => (await navigator.storage.getDirectory()).removeEntry(DEMO_SHARE, { recursive: true }).catch(() => {});
  const DEMO_SHARE = "markgo-demo-share";

  root.MarkGoFolder = { savedShares, saveShares, pickShare, isGranted, demoShare, removeDemoShare, supported, adapter, pick, reopen, savedHandle, saveCache, savedCache };
})(globalThis);
