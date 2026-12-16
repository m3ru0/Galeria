package com.meru.galeria.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.meru.galeria.data.MediaRepository
import com.meru.galeria.model.AlbumItem
import com.meru.galeria.model.GalleryTab
import com.meru.galeria.model.MediaItem
import com.meru.galeria.ui.components.MediaViewer
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private sealed interface TimelineEntry {
    data class Header(val title: String) : TimelineEntry
    data class Media(val item: MediaItem) : TimelineEntry
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    allMedia: List<MediaItem>,
    isLoading: Boolean,
    repository: MediaRepository,
    onRefresh: () -> Unit,
    onFavoritesUpdated: (Set<Long>) -> Unit
) {
    var currentTab by remember { mutableStateOf(GalleryTab.ALL) }
    var selectedAlbum by remember { mutableStateOf<AlbumItem?>(null) }
    var gridColumns by remember { mutableIntStateOf(4) }
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val isSelectionMode = selectedIds.isNotEmpty()

    var viewerItems by remember { mutableStateOf<List<MediaItem>?>(null) }
    var viewerInitialIndex by remember { mutableIntStateOf(0) }

    var moveDialogTargets by remember { mutableStateOf<List<MediaItem>?>(null) }
    var newAlbumInput by remember { mutableStateOf("") }
    var pendingMoveAfterDelete by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            selectedIds = emptySet()
            onRefresh()
            scope.launch {
                snackbarHostState.showSnackbar(
                    if (pendingMoveAfterDelete) "Archivo movido correctamente" else "Eliminado"
                )
                pendingMoveAfterDelete = false
            }
        } else {
            pendingMoveAfterDelete = false
        }
    }

    fun triggerDelete(targets: List<MediaItem>, isMove: Boolean = false) {
        if (targets.isEmpty()) return
        pendingMoveAfterDelete = isMove
        val pendingIntent = repository.buildDeletePendingIntent(targets.map { it.uri })
        if (pendingIntent != null) {
            deleteLauncher.launch(
                IntentSenderRequest.Builder(pendingIntent.intentSender).build()
            )
        } else {
            repository.deleteLegacy(targets.map { it.uri })
            selectedIds = emptySet()
            onRefresh()
        }
    }

    BackHandler(enabled = isSelectionMode || selectedAlbum != null || searchActive) {
        when {
            isSelectionMode -> selectedIds = emptySet()
            searchActive -> {
                searchActive = false
                searchQuery = ""
            }
            selectedAlbum != null -> selectedAlbum = null
        }
    }

    val albums = remember(allMedia) {
        allMedia.groupBy { it.bucketId }
            .map { (bucketId, list) ->
                val latest = list.maxByOrNull { it.dateAdded } ?: list.first()
                AlbumItem(
                    bucketId = bucketId,
                    name = latest.bucketName,
                    coverUri = latest.uri,
                    count = list.size,
                    latestDate = latest.dateAdded
                )
            }
            .sortedByDescending { it.latestDate }
    }

    val filteredMedia = remember(allMedia, currentTab, selectedAlbum, searchQuery) {
        val base = when {
            selectedAlbum != null -> allMedia.filter { it.bucketId == selectedAlbum!!.bucketId }
            currentTab == GalleryTab.ALL -> allMedia
            currentTab == GalleryTab.VIDEOS -> allMedia.filter { it.isVideo }
            currentTab == GalleryTab.FAVORITES -> allMedia.filter { it.isFavorite }
            else -> allMedia
        }
        if (searchQuery.isBlank()) {
            base
        } else {
            val q = searchQuery.trim().lowercase()
            base.filter {
                it.name.lowercase().contains(q) || it.bucketName.lowercase().contains(q)
            }
        }
    }

    val timelineEntries = remember(filteredMedia) {
        buildTimelineEntries(filteredMedia)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    title = {
                        Text(
                            text = "${selectedIds.size} seleccionados",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancelar selección")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val allVisibleIds = filteredMedia.map { it.id }.toSet()
                                selectedIds = if (selectedIds.containsAll(allVisibleIds)) {
                                    emptySet()
                                } else {
                                    allVisibleIds
                                }
                            }
                        ) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Seleccionar todo")
                        }
                        IconButton(
                            onClick = {
                                val updated = repository.setFavoritesLocal(selectedIds, true)
                                onFavoritesUpdated(updated)
                                selectedIds = emptySet()
                            }
                        ) {
                            Icon(Icons.Default.Favorite, contentDescription = "Añadir a favoritos")
                        }
                        IconButton(
                            onClick = {
                                val chosen = allMedia.filter { selectedIds.contains(it.id) }
                                if (chosen.isNotEmpty()) {
                                    val uris = ArrayList(chosen.map { it.uri })
                                    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                        type = "*/*"
                                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Compartir"))
                                }
                            }
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Compartir")
                        }
                        IconButton(
                            onClick = {
                                moveDialogTargets = allMedia.filter { selectedIds.contains(it.id) }
                            }
                        ) {
                            Icon(Icons.Default.DriveFileMove, contentDescription = "Mover a álbum")
                        }
                        IconButton(
                            onClick = {
                                val targets = allMedia.filter { selectedIds.contains(it.id) }
                                triggerDelete(targets, isMove = false)
                            }
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar")
                        }
                    }
                )
            } else if (searchActive) {
                TopAppBar(
                    title = {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Buscar foto, video o álbum...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                searchActive = false
                                searchQuery = ""
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cerrar búsqueda")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = selectedAlbum?.name ?: if (currentTab == GalleryTab.ALL) "Galería" else currentTab.label,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        if (selectedAlbum != null) {
                            IconButton(onClick = { selectedAlbum = null }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver a álbumes")
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { searchActive = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Buscar")
                        }
                        if (currentTab != GalleryTab.ALBUMS || selectedAlbum != null) {
                            IconButton(
                                onClick = {
                                    gridColumns = when (gridColumns) {
                                        3 -> 4
                                        4 -> 5
                                        else -> 3
                                    }
                                }
                            ) {
                                Icon(Icons.Default.GridView, contentDescription = "Cambiar columnas")
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (!isSelectionMode) {
                NavigationBar(
                    tonalElevation = 0.dp,
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    GalleryTab.entries.forEach { tab ->
                        val selected = currentTab == tab && selectedAlbum == null
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                selectedAlbum = null
                                currentTab = tab
                            },
                            icon = {
                                Icon(
                                    imageVector = when (tab) {
                                        GalleryTab.ALL -> if (selected) Icons.Filled.PhotoLibrary else Icons.Outlined.PhotoLibrary
                                        GalleryTab.ALBUMS -> if (selected) Icons.Filled.Folder else Icons.Outlined.Folder
                                        GalleryTab.VIDEOS -> if (selected) Icons.Filled.VideoLibrary else Icons.Outlined.VideoLibrary
                                        GalleryTab.FAVORITES -> if (selected) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder
                                    },
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                isLoading && allMedia.isEmpty() -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                currentTab == GalleryTab.ALBUMS && selectedAlbum == null -> {
                    val shownAlbums = if (searchQuery.isBlank()) {
                        albums
                    } else {
                        albums.filter { it.name.lowercase().contains(searchQuery.trim().lowercase()) }
                    }

                    if (shownAlbums.isEmpty()) {
                        EmptyStateView("No hay álbumes para mostrar")
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            gridItems(shownAlbums, key = { it.bucketId }) { album ->
                                AlbumCard(
                                    album = album,
                                    onClick = { selectedAlbum = album }
                                )
                            }
                        }
                    }
                }

                filteredMedia.isEmpty() -> {
                    val msg = when (currentTab) {
                        GalleryTab.VIDEOS -> "No hay videos en el dispositivo"
                        GalleryTab.FAVORITES -> "Aún no tienes favoritos"
                        else -> "No se encontraron archivos"
                    }
                    EmptyStateView(msg)
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridColumns),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        gridItems(
                            items = timelineEntries,
                            key = { entry ->
                                when (entry) {
                                    is TimelineEntry.Header -> "header_${entry.title}"
                                    is TimelineEntry.Media -> "media_${entry.item.id}"
                                }
                            },
                            span = { entry ->
                                when (entry) {
                                    is TimelineEntry.Header -> GridItemSpan(gridColumns)
                                    is TimelineEntry.Media -> GridItemSpan(1)
                                }
                            }
                        ) { entry ->
                            when (entry) {
                                is TimelineEntry.Header -> {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 8.dp, top = 12.dp, bottom = 6.dp)
                                    )
                                }

                                is TimelineEntry.Media -> {
                                    val item = entry.item
                                    val isSelected = selectedIds.contains(item.id)
                                    MediaThumbnailTile(
                                        item = item,
                                        isSelected = isSelected,
                                        isSelectionMode = isSelectionMode,
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedIds = if (isSelected) {
                                                    selectedIds - item.id
                                                } else {
                                                    selectedIds + item.id
                                                }
                                            } else {
                                                val idx = filteredMedia.indexOfFirst { it.id == item.id }
                                                viewerItems = filteredMedia
                                                viewerInitialIndex = idx.coerceAtLeast(0)
                                            }
                                        },
                                        onLongClick = {
                                            selectedIds = selectedIds + item.id
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Visor de pantalla completa
    if (viewerItems != null) {
        val syncedList = remember(viewerItems, allMedia) {
            val mapById = allMedia.associateBy { it.id }
            viewerItems!!.mapNotNull { mapById[it.id] }
        }
        MediaViewer(
            items = syncedList,
            initialIndex = viewerInitialIndex,
            repository = repository,
            onDismiss = { viewerItems = null },
            onToggleFavorite = { target ->
                val updated = repository.toggleFavoriteLocal(target.id)
                onFavoritesUpdated(updated)
            },
            onRequestDelete = { target ->
                triggerDelete(listOf(target), isMove = false)
            },
            onRequestMove = { target ->
                moveDialogTargets = listOf(target)
            }
        )
    }

    // Diálogo para mover / copiar a álbum
    if (moveDialogTargets != null) {
        val targets = moveDialogTargets!!
        AlertDialog(
            onDismissRequest = {
                moveDialogTargets = null
                newAlbumInput = ""
            },
            title = { Text("Mover o copiar a álbum") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newAlbumInput,
                        onValueChange = { newAlbumInput = it },
                        label = { Text("Crear nuevo álbum") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (newAlbumInput.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val folder = newAlbumInput.trim()
                                    moveDialogTargets = null
                                    newAlbumInput = ""
                                    scope.launch {
                                        var ok = true
                                        targets.forEach { if (!repository.copyMediaToAlbum(it, folder)) ok = false }
                                        if (ok) triggerDelete(targets, isMove = true)
                                    }
                                }
                            ) {
                                Text("Mover aquí")
                            }
                            OutlinedButton(
                                onClick = {
                                    val folder = newAlbumInput.trim()
                                    moveDialogTargets = null
                                    newAlbumInput = ""
                                    scope.launch {
                                        targets.forEach { repository.copyMediaToAlbum(it, folder) }
                                        onRefresh()
                                        snackbarHostState.showSnackbar("Copiado a $folder")
                                    }
                                }
                            ) {
                                Text("Copiar")
                            }
                        }
                    }

                    HorizontalDivider()
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                        listItems(albums) { album ->
                            ListItem(
                                headlineContent = { Text(album.name) },
                                supportingContent = { Text("${album.count} elementos") },
                                trailingContent = {
                                    Row {
                                        TextButton(
                                            onClick = {
                                                moveDialogTargets = null
                                                scope.launch {
                                                    targets.forEach { repository.copyMediaToAlbum(it, album.name) }
                                                    onRefresh()
                                                    snackbarHostState.showSnackbar("Copiado a ${album.name}")
                                                }
                                            }
                                        ) {
                                            Text("Copiar")
                                        }
                                        TextButton(
                                            onClick = {
                                                moveDialogTargets = null
                                                scope.launch {
                                                    var ok = true
                                                    targets.forEach {
                                                        if (!repository.copyMediaToAlbum(it, album.name)) ok = false
                                                    }
                                                    if (ok) triggerDelete(targets, isMove = true)
                                                }
                                            }
                                        ) {
                                            Text("Mover")
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        moveDialogTargets = null
                        newAlbumInput = ""
                    }
                ) {
                    Text("Cerrar")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaThumbnailTile(
    item: MediaItem,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(item.uri)
                .crossfade(true)
                .size(360)
                .build(),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isSelected) 6.dp else 0.dp)
        )

        if (item.isVideo) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = MediaRepository.formatDuration(item.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        if (item.isFavorite && !isSelectionMode) {
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = "Favorito",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
                    .size(15.dp)
            )
        }

        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f))
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumCard(
    album: AlbumItem,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(album.coverUri)
                    .crossfade(true)
                    .size(480)
                    .build(),
                contentDescription = album.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = album.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${album.count}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyStateView(message: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun buildTimelineEntries(items: List<MediaItem>): List<TimelineEntry> {
    if (items.isEmpty()) return emptyList()

    val todayCal = Calendar.getInstance()
    val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val itemCal = Calendar.getInstance()
    val fullDateFormat = SimpleDateFormat("d MMM yyyy", Locale("es", "CO"))

    val entries = mutableListOf<TimelineEntry>()
    var lastHeader: String? = null

    for (item in items) {
        itemCal.timeInMillis = item.dateAdded * 1000L
        val header = when {
            isSameDay(todayCal, itemCal) -> "Hoy"
            isSameDay(yesterdayCal, itemCal) -> "Ayer"
            else -> fullDateFormat.format(Date(item.dateAdded * 1000L))
        }
        if (header != lastHeader) {
            entries.add(TimelineEntry.Header(header))
            lastHeader = header
        }
        entries.add(TimelineEntry.Media(item))
    }
    return entries
}

private fun isSameDay(a: Calendar, b: Calendar): Boolean {
    return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
        a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}
