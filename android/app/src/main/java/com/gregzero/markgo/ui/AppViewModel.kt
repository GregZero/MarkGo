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
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.FolderStatus
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.Stored
import com.gregzero.markgo.core.Timestamps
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
    data object Cards : Screen
    data class CardDetail(val id: String) : Screen
    /** [id] nul : nouvelle carte. */
    data class CardEdit(val id: String?) : Screen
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
    /** Message d'erreur ponctuel, affiché dans une barre en bas. */
    val error: String? = null,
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
            is Screen.CardDetail -> Screen.Cards
            is Screen.CardEdit -> s.id?.let { Screen.CardDetail(it) } ?: Screen.Cards
        }
        navigate(target)
        return true
    }

    fun saveCard(card: Card, original: Stored<Card>?) = io {
        val now = Timestamps.now()
        folder!!.saveCard(card.copy(updatedAt = now), original?.raw)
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
        val next = when (val status = f.status()) {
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
    }
}
