package com.barbershop.crm.ui.screens.inventario

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.barbershop.crm.core.network.NetworkClient
import com.barbershop.crm.core.session.SessionManager
import com.barbershop.crm.core.utils.formatPrice
import com.barbershop.crm.data.models.SalonAssetCreateDto
import com.barbershop.crm.data.models.SalonAssetDto
import com.barbershop.crm.data.repository.BarberRepository
import com.barbershop.crm.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.FileOutputStream

private val ASSET_CATEGORIES = listOf("Mobiliario", "Herramientas", "Electrónica", "Equipamiento", "Otros")

@Composable
fun InventarioScreen(
    repository: BarberRepository,
    networkClient: NetworkClient? = null,
    tenantUrl: String = SessionManager.DEFAULT_TENANT_URL,
    isAdmin: Boolean = false
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val allProducts by repository.getLocalProducts().collectAsState(initial = emptyList())
    val stockProducts = remember(allProducts) {
        allProducts.filter { it.category == "resale" }
    }

    var activeTab by remember { mutableStateOf(0) } // 0 = Stock (default), 1 = Inventario del Local
    var isRefreshing by remember { mutableStateOf(false) }

    var assets by remember { mutableStateOf<List<SalonAssetDto>>(emptyList()) }
    var assetsLoading by remember { mutableStateOf(false) }

    var showAssetDialog by remember { mutableStateOf(false) }
    var editingAsset by remember { mutableStateOf<SalonAssetDto?>(null) }

    fun loadAssets() {
        val client = networkClient ?: return
        assetsLoading = true
        coroutineScope.launch {
            try {
                val resp = client.getApiService().getSalonAssets()
                if (resp.isSuccessful && resp.body() != null) {
                    assets = resp.body()!!
                }
            } catch (_: Exception) {
            } finally {
                assetsLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        isRefreshing = true
        repository.refreshProducts()
        isRefreshing = false
        loadAssets()
    }

    Scaffold(
        containerColor = Slate950,
        floatingActionButton = {
            if (activeTab == 1 && isAdmin && networkClient != null) {
                FloatingActionButton(
                    onClick = {
                        editingAsset = null
                        showAssetDialog = true
                    },
                    containerColor = Amber500,
                    contentColor = Slate950
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Cargar Artículo")
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Inventario & Stock",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Slate50
            )

            // Pestañas Stock (defecto) e Inventario del Local
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    label = { Text("Stock de Productos") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Amber500,
                        selectedLabelColor = Slate950,
                        containerColor = Slate900,
                        labelColor = Slate400
                    ),
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    label = { Text("Inventario del Local") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Amber500,
                        selectedLabelColor = Slate950,
                        containerColor = Slate900,
                        labelColor = Slate400
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            if (activeTab == 0) {
                if (isRefreshing && stockProducts.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Amber500)
                    }
                } else if (stockProducts.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = "No hay productos en stock.", color = Slate400)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(stockProducts, key = { it.id }) { p ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Slate900),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = p.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Slate50
                                        )
                                        Text(
                                            text = "Stock: ${p.stockQuantity} unidades",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (p.stockQuantity <= p.minStockAlert) Rose500 else Emerald500,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = formatPrice(p.salePrice),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Amber400,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (assetsLoading && assets.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Amber500)
                    }
                } else if (assets.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = "No hay artículos cargados en el local.", color = Slate400)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(assets, key = { it.id }) { asset ->
                            val fullPhotoUrl = asset.photoUrl?.let { raw ->
                                if (raw.startsWith("http")) raw else "${tenantUrl.trimEnd('/')}$raw"
                            }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Slate900),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (fullPhotoUrl != null) {
                                        AsyncImage(
                                            model = fullPhotoUrl,
                                            contentDescription = asset.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Slate800)
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Slate800),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Image, contentDescription = null, tint = Slate500)
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = asset.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Slate50,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "x${asset.quantity}",
                                                color = Amber400,
                                                fontWeight = FontWeight.ExtraBold,
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                        Text(
                                            text = "${asset.category} · Cargado: ${asset.createdAt.take(10)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Slate400
                                        )
                                        if (!asset.serialNumber.isNullOrBlank()) {
                                            Text(
                                                text = "Serie: ${asset.serialNumber}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Cyan400
                                            )
                                        }
                                    }
                                    if (isAdmin && networkClient != null) {
                                        IconButton(onClick = {
                                            editingAsset = asset
                                            showAssetDialog = true
                                        }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Editar", tint = Amber400, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = {
                                            coroutineScope.launch {
                                                val resp = networkClient.getApiService().deleteSalonAsset(asset.id)
                                                if (resp.isSuccessful) loadAssets()
                                            }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = Rose500, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAssetDialog && networkClient != null) {
        val editing = editingAsset
        var name by remember { mutableStateOf(editing?.name ?: "") }
        var category by remember { mutableStateOf(editing?.category ?: "Equipamiento") }
        var quantity by remember { mutableStateOf((editing?.quantity ?: 1).toString()) }
        var serialNumber by remember { mutableStateOf(editing?.serialNumber ?: "") }
        var photoUrl by remember { mutableStateOf(editing?.photoUrl ?: "") }
        var notes by remember { mutableStateOf(editing?.notes ?: "") }
        var uploading by remember { mutableStateOf(false) }

        val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                uploading = true
                coroutineScope.launch {
                    try {
                        val tmp = withContext(Dispatchers.IO) {
                            val f = File(context.cacheDir, "asset_${System.currentTimeMillis()}.jpg")
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                FileOutputStream(f).use { out -> input.copyTo(out) }
                            }
                            f
                        }
                        val req = tmp.asRequestBody("image/*".toMediaTypeOrNull())
                        val part = MultipartBody.Part.createFormData("file", tmp.name, req)
                        val resp = networkClient.getApiService().uploadSalonAssetPhoto(part)
                        tmp.delete()
                        if (resp.isSuccessful && resp.body() != null) {
                            photoUrl = resp.body()!!.url
                        }
                    } catch (e: Exception) {
                        Toast.makeText(context, "Error al subir foto", Toast.LENGTH_SHORT).show()
                    } finally {
                        uploading = false
                    }
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showAssetDialog = false },
            containerColor = Slate900,
            title = {
                Text(
                    text = if (editing == null) "Cargar al Inventario" else "Editar Artículo",
                    color = Slate50,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nombre (sillas, peines, cortadoras...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ASSET_CATEGORIES.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = { quantity = it.filter { c -> c.isDigit() } },
                        label = { Text("Cantidad") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = serialNumber,
                        onValueChange = { serialNumber = it },
                        label = { Text("Número de serie (opcional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { photoPicker.launch("image/*") },
                        enabled = !uploading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = Amber400)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                uploading -> "Subiendo foto..."
                                photoUrl.isNotBlank() -> "Foto cargada (cambiar)"
                                else -> "Subir foto del artículo"
                            },
                            color = Amber400
                        )
                    }
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notas / estado (opcional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isBlank()) return@Button
                        coroutineScope.launch {
                            val dto = SalonAssetCreateDto(
                                name = name.trim(),
                                category = category,
                                quantity = quantity.toIntOrNull() ?: 1,
                                serialNumber = serialNumber.trim().ifBlank { null },
                                photoUrl = photoUrl.ifBlank { null },
                                notes = notes.trim().ifBlank { null }
                            )
                            val resp = if (editing == null) {
                                networkClient.getApiService().createSalonAsset(dto)
                            } else {
                                networkClient.getApiService().updateSalonAsset(editing.id, dto)
                            }
                            if (resp.isSuccessful) {
                                showAssetDialog = false
                                loadAssets()
                            }
                        }
                    },
                    enabled = !uploading,
                    colors = ButtonDefaults.buttonColors(containerColor = Amber500)
                ) {
                    Text("Guardar", color = Slate950, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAssetDialog = false }) {
                    Text("Cancelar", color = Slate400)
                }
            }
        )
    }
}
