package com.gregzero.markgo.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gregzero.markgo.R
import com.gregzero.markgo.core.FolderExport
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Categories
import com.gregzero.markgo.core.CategoryKind

@Composable
fun MarkGoApp(vm: AppViewModel = viewModel()) {
    val theme by remember(vm) { vm.state.map { it.theme }.distinctUntilChanged() }.collectAsStateWithLifecycle(vm.state.value.theme)
    com.gregzero.markgo.ui.theme.MarkGoTheme(theme) { MarkGoContent(vm) }
}

@Composable
private fun MarkGoContent(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) vm.onFolderPicked(uri)
    }
    val pickFolder = { picker.launch(null) }

    // Syncthing a pu modifier le dossier pendant que l'application était en arrière-plan.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.reload() }

    BackHandler(enabled = state.screen != Screen.Cards) { vm.back() }

    ScaledUi(state.uiScale) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (val folder = state.folder) {
                FolderState.Loading -> Centered { CircularProgressIndicator() }
                FolderState.None -> FolderScreen(null, pickFolder)
                FolderState.PermissionLost -> FolderScreen(stringResource(R.string.folder_permission_lost), pickFolder)
                is FolderState.IsShare -> FolderScreen(stringResource(R.string.share_error_is_share), pickFolder)
                is FolderState.Invalid -> FolderScreen(stringResource(R.string.folder_invalid, folder.message), pickFolder)
                FolderState.NeedsConfirmation -> {
                    FolderScreen(null, pickFolder)
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text(stringResource(R.string.folder_confirm_title)) },
                        text = { Text(stringResource(R.string.folder_confirm_text)) },
                        confirmButton = {
                            TextButton(onClick = vm::confirmInitialize) { Text(stringResource(R.string.folder_confirm_ok)) }
                        },
                        dismissButton = {
                            TextButton(onClick = pickFolder) { Text(stringResource(R.string.folder_change)) }
                        },
                    )
                }
                is FolderState.Ready -> ProvideSharing(vm, state, folder.snapshot, folder.readOnly) { ReadyContent(vm, state, folder, pickFolder) }
            }
            // Recadrage par-dessus l'écran en cours, qui garde sa saisie.
            state.crop?.let { CropScreen(it, vm::finishCrop) }
        }
    }

    state.info?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = vm::clearInfo,
            title = { Text(title) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = vm::clearInfo) { Text("OK") } },
        )
    }

    state.error?.let { message ->
        AlertDialog(
            onDismissRequest = vm::clearError,
            text = { Text(message) },
            confirmButton = { TextButton(onClick = vm::clearError) { Text("OK") } },
        )
    }
}

@Composable
private fun ReadyContent(vm: AppViewModel, state: UiState, folder: FolderState.Ready, pickFolder: () -> Unit) {
    val snapshot = folder.snapshot
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.importLoyaltyCard(uri)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) vm.exportZip(uri)
    }
    // Importer un zip MarkGo (0.6.12) : le fichier choisi, puis Fusionner ou Remplacer.
    var zipToImport by remember { mutableStateOf<Uri?>(null) }
    val importZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) zipToImport = uri
    }
    zipToImport?.let { uri ->
        ImportZipDialog(
            onDismiss = { zipToImport = null },
            onImport = { mode -> zipToImport = null; vm.importZip(uri, mode) },
        )
    }
    when (val screen = state.screen) {
        is Screen.Home -> HomeScreen(
            tab = screen.tab,
            snapshot = snapshot,
            readOnly = folder.readOnly,
            banners = { Banners(folder) { vm.navigate(Screen.Problems) } },
            actions = HomeActions(
                onSelectTab = { vm.navigate(Screen.Home(it)) },
                onOpenCard = vm::openCard,
                onAddCard = { vm.navigate(Screen.CardEdit(null)) },
                onOpenStore = { vm.navigate(Screen.StoreDetail(it)) },
                onAddStore = { vm.navigate(Screen.StoreEdit(null)) },
                onRefresh = vm::reload,
                onAddDemo = vm::addDemoData,
                onRemoveDemo = vm::removeDemoData,
                onImportLoyalty = { importLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*")) },
                onOpenTrash = { vm.navigate(Screen.Trash) },
                onOpenShares = { vm.navigate(Screen.Shares) },
                onOpenProduct = { vm.navigate(Screen.ProductDetail(it)) },
                onAddProduct = { vm.navigate(Screen.ProductEdit(null)) },
                onOpenList = { vm.navigate(Screen.ListView(it)) },
                onCreateList = { vm.saveList(it, null) },
                onOpenCheckout = { vm.navigate(Screen.Checkout(it)) },
                onEditCard = { vm.navigate(Screen.CardEdit(it, direct = true)) },
                onEditStore = { vm.navigate(Screen.StoreEdit(it, direct = true)) },
                onEditProduct = { vm.navigate(Screen.ProductEdit(it, direct = true)) },
                onSaveList = { stored, edit -> vm.saveList(edit, stored, open = false) },
                lastListId = state.lastListId,
                onSwipe = vm::swipeToList,
                swipeNotice = state.swipeNotice,
                onSwipeNoticeShown = vm::clearSwipeNotice,
                onUndoSwipe = vm::undoSwipe,
                onOpenProblems = { vm.navigate(Screen.Problems) },
                onExport = { exportLauncher.launch(FolderExport.fileName()) },
                onImportZip = { importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                onOpenPerformance = { vm.navigate(Screen.Performance) },
                photoSize = state.photoSize,
                uiScale = state.uiScale,
                onSetUiScale = vm::setUiScale,
                tabNames = state.tabNames,
                onSetTabNames = vm::setTabNames,
                bigTabIcons = state.bigTabIcons,
                onSetBigTabIcons = vm::setBigTabIcons,
                theme = state.theme,
                onSetTheme = vm::setTheme,
                styleSettings = vm::styleSettings,
                layouts = state.layouts,
                onSetLayout = vm::setLayout,
                onSetPhotoSize = vm::setPhotoSize,
                onShrinkPhotos = vm::shrinkPhotos,
                cardDisplay = state.cardDisplay,
                onSetCardDisplay = vm::setCardDisplay,
                tabDisplays = state.tabDisplays,
                onSetTabDisplay = vm::setTabDisplay,
                onOpenCategories = { vm.navigate(Screen.Categories(state.screen)) },
            ),
            lists = sortedLists(snapshot, state.lastListId),
            loadPhoto = vm::loadPhoto,
            history = folder.history,
        )
        is Screen.Categories -> CategoriesScreen(snapshot, folder.readOnly, onBack = { vm.back() }, onSort = vm::setCategorySort, onEdit = vm::editCategories)
        is Screen.StoreDetail -> {
            val store = snapshot.store(screen.id)
            if (store == null) {
                LaunchedEffect(screen.id) { vm.navigate(Screen.Home(Tab.Stores)) }
            } else {
                StoreDetailScreen(
                    store = store,
                    snapshot = snapshot,
                    readOnly = folder.readOnly,
                    loadPhoto = vm::loadPhoto,
                    onBack = { vm.back() },
                    onEdit = { vm.navigate(Screen.StoreEdit(store.id)) },
                    onOpenCard = vm::openCard,
                    onOpenList = { vm.navigate(Screen.ListView(it)) },
                    onOpenCheckout = { vm.navigate(Screen.Checkout(it)) },
                    onKeepCopy = { vm.keepCopy(MarkGoFolder.STORES, screen.id) },
                    onHide = { vm.setHidden(screen.id, true, Screen.Home(Tab.Stores)) },
                )
            }
        }
        is Screen.ProductDetail -> {
            val product = snapshot.product(screen.id)
            if (product == null) {
                LaunchedEffect(screen.id) { vm.navigate(Screen.Home(Tab.Products)) }
            } else {
                ProductDetailScreen(
                    product = product,
                    snapshot = snapshot,
                    history = folder.history,
                    readOnly = folder.readOnly,
                    loadPhoto = vm::loadPhoto,
                    lists = sortedLists(snapshot, state.lastListId),
                    lastListId = state.lastListId,
                    onBack = { vm.back() },
                    onEdit = { vm.navigate(Screen.ProductEdit(product.id, addToList = screen.listId)) },
                    onAddToList = vm::addToList,
                    onOpenCheckout = { vm.navigate(Screen.Checkout(it)) },
                    onLookupFacts = vm::lookupFacts,
                    onAdopt = { snapshot.products[product.id]?.let(vm::adoptProduct) },
                )
            }
        }
        is Screen.Checkout -> {
            val stored = snapshot.checkouts[screen.id]?.takeUnless { it.value.isDeleted }
            if (stored == null) {
                LaunchedEffect(screen.id) { vm.navigate(Screen.Home(Tab.Lists)) }
            } else if (folder.readOnly || !stored.value.canEdit) {
                LockedCheckoutScreen(
                    c = stored.value,
                    snapshot = snapshot,
                    readOnly = folder.readOnly,
                    loadPhoto = vm::loadPhoto,
                    onBack = { vm.back() },
                    onReopen = { vm.reopenCheckout(stored) },
                    onHide = { vm.setHidden(screen.id, true, Screen.Home(Tab.Purchases)) },
                )
            } else {
                CheckoutScreen(
                    original = stored,
                    snapshot = snapshot,
                    stores = snapshot.activeStores().sortedWith(com.gregzero.markgo.core.FrenchOrder.by { it.name }),
                    loadPhoto = vm::loadPhoto,
                    onAddTicket = vm::addTicketPhoto,
                    browseLayout = state.layouts[LayoutScreen.BROWSE] ?: BrowseLayout.ROWS,
                    onBrowseLayout = { vm.setLayout(LayoutScreen.BROWSE, it) },
                    onBack = { vm.back() },
                    onSave = { c, ticket -> vm.saveCheckout(c, stored, ticket) },
                    onDelete = { vm.deleteCheckout(stored) },
                    onCreateStore = vm::createStore,
                    onSettle = { c, ticket -> vm.saveCheckout(c, stored, ticket, settle = true) },
                    onHide = { vm.setHidden(screen.id, true, Screen.Home(Tab.Purchases)) },
                )
            }
        }
        Screen.Trash -> TrashScreen(
            snapshot = snapshot,
            loadPhoto = vm::loadPhoto,
            onBack = { vm.back() },
            onRestoreCard = vm::restoreCard,
            onRestoreStore = vm::restoreStore,
            onRestoreProduct = vm::restoreProduct,
            onRestoreList = vm::restoreList,
            onEmpty = vm::emptyTrash,
        )
        Screen.Shares -> SharesScreen(
            snapshot = snapshot,
            readOnly = folder.readOnly,
            folderNames = state.folderNames,
            onBack = { vm.back() },
            onChangePersonal = pickFolder,
            onForget = vm::forgetShare,
            onRename = vm::renameShare,
            onLeave = vm::leaveShare,
            onShow = { vm.setHidden(it, false) },
        )
        Screen.Performance -> PerfScreen(snapshot, onBack = { vm.back() })
        Screen.Problems -> ProblemsScreen(
            snapshot = snapshot,
            readOnly = folder.readOnly,
            onBack = { vm.back() },
            loadDetail = vm::conflictDetail,
            onResolve = vm::resolveConflict,
            onDeleteFile = vm::deleteProblemFile,
        )
        is Screen.ProductEdit -> {
            val stored = screen.id?.let { id -> snapshot.products[id]?.takeUnless { it.value.isDeleted } }
            if (screen.id != null && stored == null) {
                LaunchedEffect(screen.id) { vm.navigate(Screen.Home(Tab.Products)) }
            } else {
                ProductEditScreen(
                    original = stored,
                    preset = screen.barcode,
                    presetName = screen.name,
                    presetCategory = screen.category,
                    stores = snapshot.activeStores().sortedWith(com.gregzero.markgo.core.FrenchOrder.by { it.name }),
                    categories = Categories.names(snapshot, CategoryKind.AISLE),
                    photo = screen.id?.let { snapshot.photo(MarkGoFolder.PRODUCTS, it, PhotoSlot.PHOTO) } ?: screen.photo,
                    onBack = { vm.back() },
                    onSave = { product, original, photos -> vm.saveProduct(product, original, photos, screen.addToList, screen.check) },
                    onDelete = vm::deleteProduct,
                    onAddPhoto = vm::addProductPhoto,
                    loadPhoto = vm::loadPhoto,
                    lists = sortedLists(snapshot, state.lastListId),
                    lastListId = state.lastListId,
                    onAddToList = vm::addToList,
                    onCreateStore = vm::createStore,
                    onLookup = vm::lookupOpenFoodFacts,
                    photoBytes = vm::photoBytes,
                    onExtractColors = vm::extractColors,
                )
            }
        }
        is Screen.ListView -> {
            val listFolder = snapshot.lists[screen.id]?.takeUnless { it.list.value.isDeleted }
            if (listFolder == null) {
                LaunchedEffect(screen.id) { vm.navigate(Screen.Home(Tab.Lists)) }
            } else {
                val id = screen.id
                ListScreen(
                    folder = listFolder,
                    snapshot = snapshot,
                    history = folder.history,
                    readOnly = folder.readOnly,
                    stores = snapshot.activeStores().sortedWith(com.gregzero.markgo.core.FrenchOrder.by { it.name }),
                    loadPhoto = vm::loadPhoto,
                    actions = ListActions(
                        onBack = { vm.back() },
                        onAdd = { product, name, qty -> vm.addItem(id, product, name, qty) },
                        onUnknownBarcode = { vm.navigate(Screen.ProductEdit(null, it, id)) },
                        onCheck = { itemId, checked -> vm.setChecked(id, itemId, checked) },
                        onSaveItem = { item, stored -> vm.saveItem(id, item, stored) },
                        onDeleteItem = { vm.deleteItem(id, it) },
                        onOpenProduct = { vm.navigate(Screen.ProductDetail(it, id)) },
                        onShowCard = { vm.recordOpen(it.id) },
                        onAddToCatalogue = { vm.addToCatalogue(id, it) },
                        onCreateProduct = { name, brand, category, qty -> vm.createProductAndAdd(id, name, brand, category, qty) },
                        onFullProduct = { name, category, photo -> vm.navigate(Screen.ProductEdit(null, null, id, name = name, category = category, photo = photo)) },
                        onQuickAdd = { name, category, photo -> vm.quickAdd(id, name, category, photo) },
                        onQuickPhoto = vm::addQuickPhoto,
                        shopping = id in state.shoppingLists,
                        onSetShopping = { vm.setShopping(id, it) },
                        onKeepCopy = { vm.keepCopy(MarkGoFolder.LISTS, id) },
                        onHide = { vm.setHidden(id, true, Screen.Home(Tab.Lists)) },
                        onScanned = { vm.scanInList(id, it) },
                        onSaveList = { vm.saveList(it, listFolder.list) },
                        onArchive = { vm.setArchived(listFolder.list, it) },
                        onCopy = { vm.copyList(id, it) },
                        onDelete = { vm.deleteList(listFolder.list) },
                        layout = state.layouts[LayoutScreen.BROWSE] ?: BrowseLayout.ROWS,
                        onSetLayout = { vm.setLayout(LayoutScreen.BROWSE, it) },
                        onStep = { product, delta -> vm.stepInList(id, product, delta) },
                        onSetQuantity = { product, q, unit -> vm.setInList(id, product, q, unit) },
                        onCheckout = { storeId, total, otherItems, ticket -> vm.checkout(id, storeId, total, otherItems, ticket) },
                        onOpenCheckout = { vm.navigate(Screen.Checkout(it, id)) },
                        onCreateStore = vm::createStore,
                        onAddTicket = vm::addTicketPhoto,
                    ),
                )
            }
        }
        is Screen.CardDetail -> {
            val stored = snapshot.cards[screen.id]?.takeUnless { it.value.isDeleted }
            if (stored == null) {
                LaunchedEffect(screen.id) { vm.navigate(Screen.Cards) }
            } else {
                CardDetailScreen(
                    stored = stored,
                    store = snapshot.store(stored.value.storeId),
                    readOnly = folder.readOnly,
                    onBack = { vm.back() },
                    onEdit = { vm.navigate(Screen.CardEdit(screen.id)) },
                    onToggleFavorite = { vm.toggleFavorite(stored) },
                    onDelete = { vm.deleteCard(stored) },
                    loadPhoto = vm::loadPhoto,
                    photo = { slot -> snapshot.photo(MarkGoFolder.CARDS, screen.id, slot) },
                    onKeepCopy = { vm.keepCopy(MarkGoFolder.CARDS, screen.id) },
                    onHide = { vm.setHidden(screen.id, true, Screen.Cards) },
                )
            }
        }
        is Screen.CardEdit -> CardEditScreen(
            original = screen.id?.let { snapshot.cards[it] },
            // L'enseigne d'une carte reçue peut manquer dans mon dossier (0.8.0) : proposée aussi, pour ne pas la perdre.
            stores = snapshot.activeStores().sortedWith(com.gregzero.markgo.core.FrenchOrder.by { it.name }) +
                listOfNotNull(screen.id?.let { snapshot.cards[it]?.value?.storeId }?.let { snapshot.stores[it]?.value }?.takeIf { it.foreign }),
            onBack = { vm.back() },
            photos = screen.id?.let { id ->
                listOf(PhotoSlot.FRONT, PhotoSlot.BACK, PhotoSlot.ICON).associateWith { snapshot.photo(MarkGoFolder.CARDS, id, it) }
            }.orEmpty(),
            onSave = vm::saveCard,
            onCreateStore = vm::createStore,
            onAddPhoto = vm::addPhoto,
            onAddIconPhoto = vm::addIconPhoto,
            loadPhoto = vm::loadPhoto,
            storeTypes = Categories.names(snapshot, CategoryKind.STORE_TYPE),
            onExtractColors = vm::extractColors,
        )
        is Screen.StoreEdit -> {
            val stored = screen.id?.let { id -> snapshot.stores[id]?.takeUnless { it.value.isDeleted } }
            if (screen.id != null && stored == null) {
                LaunchedEffect(screen.id) { vm.navigate(Screen.Home(Tab.Stores)) }
            } else {
                StoreEditScreen(
                    original = stored,
                    onBack = { vm.back() },
                    photos = mapOf(PhotoSlot.ICON to screen.id?.let { snapshot.photo(MarkGoFolder.STORES, it, PhotoSlot.ICON) }),
                    onSave = vm::saveStore,
                    onDelete = vm::deleteStore,
                    onAddIconPhoto = vm::addIconPhoto,
                    loadPhoto = vm::loadPhoto,
                    storeTypes = Categories.names(snapshot, CategoryKind.STORE_TYPE),
                    onExtractColors = vm::extractColors,
                )
            }
        }
    }
}

/** Listes en cours, la dernière utilisée en premier, pour « Ajouter à une liste ». */
private fun sortedLists(snapshot: com.gregzero.markgo.core.Snapshot, lastListId: String?) =
    snapshot.activeLists().filter { it.canEdit }.sortedWith(compareBy<com.gregzero.markgo.core.ShoppingList> { it.id != lastListId }.thenBy(com.gregzero.markgo.core.FrenchOrder) { it.name })

@Composable
private fun Banners(folder: FolderState.Ready, onOpenProblems: () -> Unit) {
    val snapshot = folder.snapshot
    val shown = folder.readOnly || snapshot.conflicts.isNotEmpty() || snapshot.problems.isNotEmpty()
    Column(Modifier.padding(top = if (precision && shown) 10.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (folder.readOnly) Banner(stringResource(R.string.banner_read_only))
        if (snapshot.conflicts.isNotEmpty()) {
            Banner(pluralStringResource(R.plurals.banner_conflicts, snapshot.conflicts.size, snapshot.conflicts.size), onOpenProblems)
        }
        if (snapshot.problems.isNotEmpty()) {
            Banner(pluralStringResource(R.plurals.banner_problems, snapshot.problems.size, snapshot.problems.size), onOpenProblems)
        }
    }
}

@Composable
private fun Banner(text: String, onClick: (() -> Unit)? = null) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconRes(R.drawable.ic_warning, null, MaterialTheme.colorScheme.onErrorContainer)
            Column(Modifier.padding(start = 12.dp)) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                if (onClick != null) Text(stringResource(R.string.banner_open_problems), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun FolderScreen(message: String?, onPick: () -> Unit) {
    // Précision : l'heure est toujours en blanc, il lui faut son bandeau bleu ici aussi.
    if (precision) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(MaterialTheme.colorScheme.surfaceContainer))
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OutlineIcon(IconShape.Card, "M", "#2E7D32", height = 80.dp)
        Text(
            stringResource(R.string.folder_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            stringResource(R.string.folder_explanation),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (message != null) {
            Text(
                message,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        Button(onClick = onPick, modifier = Modifier.padding(top = 32.dp)) {
            Text(stringResource(R.string.folder_choose))
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

/** Choix explicite à l'import d'un zip MarkGo (0.6.12) ; « Remplacer » demande une confirmation. */
@Composable
private fun ImportZipDialog(onDismiss: () -> Unit, onImport: (com.gregzero.markgo.core.FolderImport.Mode) -> Unit) {
    var armed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(androidx.compose.ui.res.stringResource(R.string.import_zip_title)) },
        text = {
            androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                Text(androidx.compose.ui.res.stringResource(R.string.import_zip_merge), style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
                Text(androidx.compose.ui.res.stringResource(R.string.import_zip_merge_hint), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                Text(androidx.compose.ui.res.stringResource(R.string.import_zip_replace), style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
                Text(androidx.compose.ui.res.stringResource(R.string.import_zip_replace_hint), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                Text(androidx.compose.ui.res.stringResource(R.string.import_zip_history), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { onImport(com.gregzero.markgo.core.FolderImport.Mode.MERGE) }) {
                Text(androidx.compose.ui.res.stringResource(R.string.import_zip_merge))
            }
        },
        dismissButton = {
            DialogButtons {
                TextButton(onClick = onDismiss) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) }
                TextButton(onClick = { if (armed) onImport(com.gregzero.markgo.core.FolderImport.Mode.REPLACE) else armed = true }) {
                    Text(
                        androidx.compose.ui.res.stringResource(if (armed) R.string.import_zip_replace_confirm else R.string.import_zip_replace),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
    )
}
