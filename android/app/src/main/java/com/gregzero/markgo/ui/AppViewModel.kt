package com.gregzero.markgo.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gregzero.markgo.core.Card
import com.gregzero.markgo.core.DemoData
import com.gregzero.markgo.core.LoyaltyCardImport
import com.gregzero.markgo.R
import com.gregzero.markgo.media.PhotoProcessor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.IOException
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.FolderStatus
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.Stored
import com.gregzero.markgo.core.Timestamps
import com.gregzero.markgo.core.photoPath
import com.gregzero.markgo.data.SafFolderStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Écran affiché. La navigation tient en un état simple, sans bibliothèque. */
sealed interface Screen {
    /** Écran principal, sur l'onglet [tab]. */
    data class Home(val tab: Tab = Tab.Cards) : Screen
    data class CardDetail(val id: String) : Screen
    /** [id] nul : nouvelle carte. */
    data class CardEdit(val id: String?) : Screen
    /** [id] nul : nouveau magasin. */
    data class StoreEdit(val id: String?) : Screen
    data object Trash : Screen

    companion object {
        val Cards = Home(Tab.Cards)
    }
}

sealed interface FolderState {
    data object None : FolderState
    data object PermissionLost : FolderState
    data object Loading : FolderState
    data object NeedsConfirmation : FolderState
    data class Invalid(val message: String) : FolderState
    data class Ready(val snapshot: Snapshot, val readOnly: Boolean) : FolderState
}

data class UiState(
    val folder: FolderState = FolderState.Loading,
    val screen: Screen = Screen.Cards,
    /** Message d'erreur ponctuel, affiché dans une boîte de dialogue. */
    val error: String? = null,
    /** Message d'information ponctuel (titre, texte). */
    val info: Pair<String, String>? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("markgo", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var store: SafFolderStore? = null
    private var folder: MarkGoFolder? = null
    private val ioLock = Mutex()

    init {
        val saved = prefs.getString(KEY_TREE, null)?.toUri()
        when {
            saved == null -> _state.update { it.copy(folder = FolderState.None) }
            !hasPermission(saved) -> _state.update { it.copy(folder = FolderState.PermissionLost) }
            else -> open(saved)
        }
    }

    /** Dossier choisi par ACTION_OPEN_DOCUMENT_TREE. */
    fun onFolderPicked(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.takePersistableUriPermission(uri, flags) }
            .onFailure { e -> return showError(e) }
        // Libérer l'ancien dossier pour ne pas accumuler de permissions.
        prefs.getString(KEY_TREE, null)?.toUri()?.takeIf { it != uri }?.let { old ->
            runCatching { resolver.releasePersistableUriPermission(old, flags) }
        }
        prefs.edit { putString(KEY_TREE, uri.toString()) }
        _state.update { it.copy(screen = Screen.Cards) }
        open(uri)
    }

    fun confirmInitialize() = io {
        folder!!.initialize()
        loadNow()
    }

    fun reload() {
        if (folder != null) io { loadNow() }
    }

    fun navigate(screen: Screen) = _state.update { it.copy(screen = screen) }

    fun back(): Boolean {
        val target = when (val s = _state.value.screen) {
            Screen.Cards -> return false
            is Screen.Home -> Screen.Cards
            is Screen.CardDetail -> Screen.Cards
            is Screen.StoreEdit -> Screen.Home(Tab.Stores)
            Screen.Trash -> Screen.Cards
            is Screen.CardEdit -> s.id?.let { Screen.CardDetail(it) } ?: Screen.Cards
        }
        navigate(target)
        return true
    }

    fun saveCard(card: Card, original: Stored<Card>?, photos: Map<String, String?>) = io {
        val now = Timestamps.now()
        folder!!.saveCard(card.copy(updatedAt = now), original?.raw)
        applyPhotos(MarkGoFolder.CARDS, card.id, photos)
        loadNow()
        _state.update { it.copy(screen = Screen.CardDetail(card.id)) }
    }

    fun toggleFavorite(stored: Stored<Card>) = io {
        val card = stored.value
        folder!!.saveCard(card.copy(favorite = !card.favorite, updatedAt = Timestamps.now()), stored.raw)
        loadNow()
    }

    fun deleteCard(stored: Stored<Card>) = io {
        folder!!.deleteCard(stored)
        _state.update { it.copy(screen = Screen.Cards) }
        loadNow()
    }

    fun addDemoData() = io {
        DemoData.add(folder!!)
        loadNow()
    }

    fun removeDemoData() = io {
        val f = folder!!
        DemoData.remove(f, f.load())
        loadNow()
    }

    fun saveStore(store: Store, original: Stored<Store>?, photos: Map<String, String?>) = io {
        folder!!.saveStore(store.copy(updatedAt = Timestamps.now()), original?.raw)
        applyPhotos(MarkGoFolder.STORES, store.id, photos)
        loadNow()
        _state.update { it.copy(screen = Screen.Home(Tab.Stores)) }
    }

    fun deleteStore(stored: Stored<Store>) = io {
        folder!!.deleteStore(stored)
        loadNow()
        _state.update { it.copy(screen = Screen.Home(Tab.Stores)) }
    }

    /** Crée un magasin et renvoie son id tout de suite, pour l'associer à la carte en cours d'édition. */
    fun createStore(name: String): String {
        val now = Timestamps.now()
        val store = Store(id = com.gregzero.markgo.core.newId(), name = name.trim(), createdAt = now, updatedAt = now)
        io {
            folder!!.saveStore(store)
            loadNow()
        }
        return store.id
    }

    /** Import d'un export CSV de Loyalty Card Keychain (docs/IMPORT.md). */
    fun importLoyaltyCard(uri: Uri) = io {
        val app = getApplication<Application>()
        val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IOException(app.getString(R.string.import_not_loyalty))
        if (!LoyaltyCardImport.accepts(text)) throw IOException(app.getString(R.string.import_not_loyalty))
        val result = LoyaltyCardImport.import(folder!!, text)
        loadNow()
        val res = app.resources
        val message = buildList {
            add(res.getQuantityString(R.plurals.import_result_imported, result.imported, result.imported))
            if (result.duplicates > 0) add(res.getQuantityString(R.plurals.import_result_duplicates, result.duplicates, result.duplicates))
            if (result.invalid > 0) add(res.getQuantityString(R.plurals.import_result_invalid, result.invalid, result.invalid))
        }.joinToString("\n")
        _state.update { it.copy(info = app.getString(R.string.import_title) to message) }
    }

    fun restoreCard(stored: Stored<Card>) = io {
        folder!!.restoreCard(stored)
        loadNow()
    }

    fun restoreStore(stored: Stored<Store>) = io {
        folder!!.restoreStore(stored)
        loadNow()
    }

    /** Vide la corbeille (DATA_FORMAT.md § 5.1). */
    fun emptyTrash() = io {
        val f = folder!!
        val n = f.emptyTrash(f.load())
        loadNow()
        val app = getApplication<Application>()
        _state.update {
            it.copy(info = app.getString(R.string.trash_title) to app.resources.getQuantityString(R.plurals.trash_emptied, n, n))
        }
    }

    /**
     * Photos choisies pendant une modification, gardées en mémoire jusqu'à l'enregistrement de la fiche
     * (clé `pending:<uuid>`), pour ne rien écrire si l'on annule.
     */
    private val pendingPhotos = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    /** Petite photo d'icône : PNG, côté long réduit à 256 px (DATA_FORMAT.md § 7). */
    fun addIconPhoto(uri: Uri, onSaved: (String) -> Unit) = stagePhoto(uri, 256, onSaved, png = true)

    /** Prépare une photo (réduction, sans EXIF) et renvoie sa clé provisoire sur le fil principal. */
    fun addPhoto(uri: Uri, onSaved: (String) -> Unit) = stagePhoto(uri, 1280, onSaved)

    private fun stagePhoto(uri: Uri, maxSide: Int, onSaved: (String) -> Unit, png: Boolean = false) = io {
        val jpeg = PhotoProcessor.prepare(getApplication<Application>().contentResolver, uri, maxSide, png)
        val key = "$PENDING${java.util.UUID.randomUUID()}"
        pendingPhotos[key] = jpeg
        withContext(Dispatchers.Main) { onSaved(key) }
    }

    /** Écrit ou efface les photos d'une fiche ([photos] : nom → chemin actuel, clé provisoire ou null). À appeler dans [io]. */
    private fun applyPhotos(dir: String, id: String, photos: Map<String, String?>) {
        val f = folder!!
        val existing = f.load().photos
        for ((slot, value) in photos) {
            val target = photoPath(dir, id, slot)
            if (value == target) continue
            val bytes = value?.let { pendingPhotos.remove(it) }
            when {
                bytes != null -> f.savePhoto(target, bytes)
                value == null && target in existing -> f.deletePhoto(target)
            }
        }
    }

    private val photoCache = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 24
    }

    /** Photo du dossier (chemin) ou photo choisie pas encore enregistrée (clé provisoire). */
    suspend fun loadPhoto(key: String): ImageBitmap? {
        synchronized(photoCache) { photoCache[key] }?.let { return it }
        val f = folder ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = pendingPhotos[key] ?: f.readPhoto(key)
                bytes?.let { PhotoProcessor.decode(it, 1280)?.asImageBitmap() }
            }.getOrNull()
        }?.also { synchronized(photoCache) { photoCache[key] = it } }
    }

    fun clearInfo() = _state.update { it.copy(info = null) }

    fun clearError() = _state.update { it.copy(error = null) }

    private fun open(uri: Uri) {
        val s = SafFolderStore(getApplication<Application>().contentResolver, uri)
        store = s
        folder = MarkGoFolder(s)
        _state.update { it.copy(folder = FolderState.Loading) }
        io { loadNow() }
    }

    /** À appeler dans [io]. */
    private fun loadNow() {
        val f = folder ?: return
        store?.invalidate()
        // Une photo peut avoir changé sous le même nom (autre appareil, Syncthing).
        synchronized(photoCache) { photoCache.clear() }
        var status = f.status()
        if (status is FolderStatus.Ready && status.needsMigration && !status.readOnly) {
            val moved = f.migrate()
            status = f.status()
            if (moved > 0) {
                val app = getApplication<Application>()
                _state.update { it.copy(info = app.getString(R.string.migration_title) to app.resources.getQuantityString(R.plurals.migration_photos, moved, moved)) }
            }
        }
        val next = when (status) {
            FolderStatus.Empty -> {
                f.initialize()
                FolderState.Ready(f.load(), readOnly = false)
            }
            FolderStatus.NotMarkGo -> FolderState.NeedsConfirmation
            is FolderStatus.Invalid -> FolderState.Invalid(status.message)
            is FolderStatus.Ready -> FolderState.Ready(f.load(), status.readOnly)
        }
        _state.update { it.copy(folder = next) }
    }

    private fun io(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ioLock.withLock { block() } }
            } catch (e: SecurityException) {
                _state.update { it.copy(folder = FolderState.PermissionLost) }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    private fun showError(e: Throwable) = _state.update { it.copy(error = e.message ?: e.toString()) }

    private fun hasPermission(uri: Uri): Boolean =
        getApplication<Application>().contentResolver.persistedUriPermissions
            .any { it.uri == uri && it.isReadPermission && it.isWritePermission }

    private companion object {
        const val KEY_TREE = "treeUri"
        const val PENDING = "pending:"
    }
}
