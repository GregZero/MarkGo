/*
 * MarkGo — accès au dossier par la File System Access API (Chrome, Edge…).
 * Le handle du dossier est mémorisé dans IndexedDB pour le rouvrir au prochain lancement.
 */
(function (root) {
  "use strict";

  const supported = typeof root.showDirectoryPicker === "function";

  /** Adapte un FileSystemDirectoryHandle à l'interface attendue par core.js. */
  function adapter(rootHandle) {
    async function dirHandle(path) {
      let handle = rootHandle;
      for (const part of path.split("/").filter(Boolean)) {
        handle = await handle.getDirectoryHandle(part);
      }
      return handle;
    }

    async function fileHandle(path) {
      const parts = path.split("/");
      const name = parts.pop();
      const dir = await dirHandle(parts.join("/"));
      return dir.getFileHandle(name);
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
          const entries = [];
          for await (const [name, child] of handle.entries()) {
            entries.push({ name, isDirectory: child.kind === "directory" });
          }
          return entries;
        } catch (e) {
          if (missing(e)) return [];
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

  root.MarkGoFolder = { supported, adapter, pick, reopen, savedHandle };
})(globalThis);
