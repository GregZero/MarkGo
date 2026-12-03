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

  /** Ouvre le sélecteur de dossier. La version 0.3 ne fait que lire. */
  async function pick() {
    const handle = await root.showDirectoryPicker({ id: "markgo", mode: "read" });
    await saveHandle(handle);
    return handle;
  }

  /** Redemande l'accès au dossier mémorisé (doit suivre un clic de l'utilisateur). */
  async function reopen(handle) {
    const opts = { mode: "read" };
    if ((await handle.queryPermission(opts)) === "granted") return true;
    return (await handle.requestPermission(opts)) === "granted";
  }

  root.MarkGoFolder = { supported, adapter, pick, reopen, savedHandle };
})(globalThis);
