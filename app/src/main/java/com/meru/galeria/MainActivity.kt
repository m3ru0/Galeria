package com.meru.galeria

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.Coil
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import com.meru.galeria.data.MediaRepository
import com.meru.galeria.model.MediaItem
import com.meru.galeria.ui.GalleryScreen
import com.meru.galeria.ui.theme.GaleriaTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configurar Coil para decodificar miniaturas de video en toda la app
        val imageLoader = ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .build()
        Coil.setImageLoader(imageLoader)

        setContent {
            GaleriaTheme {
                GaleriaRoot()
            }
        }
    }
}

@Composable
private fun GaleriaRoot() {
    val context = LocalContext.current
    val repository = remember { MediaRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    var hasPermission by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    var allMedia by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    fun reloadMedia() {
        scope.launch {
            isLoading = true
            allMedia = repository.loadAllMedia()
            isLoading = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasPermission = results.values.any { it }
        if (hasPermission) reloadMedia()
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            reloadMedia()
        } else {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            repository.observeMediaChanges().collect {
                allMedia = repository.loadAllMedia()
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        if (!hasPermission) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Permiso multimedia requerido",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Galería necesita acceso a tus fotos y videos locales para mostrarlos.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = { permissionLauncher.launch(requiredPermissions) }) {
                    Text("Conceder acceso")
                }
            }
        } else {
            GalleryScreen(
                allMedia = allMedia,
                isLoading = isLoading,
                repository = repository,
                onRefresh = { reloadMedia() },
                onFavoritesUpdated = { updatedFavIds ->
                    allMedia = allMedia.map { item ->
                        item.copy(isFavorite = updatedFavIds.contains(item.id))
                    }
                }
            )
        }
    }
}
