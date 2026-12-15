package com.barbershop.crm.ui.screens.config

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.barbershop.crm.core.network.NetworkClient
import com.barbershop.crm.data.models.BackupItemDto
import com.barbershop.crm.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.ResponseBody
import java.io.File
import java.io.FileOutputStream

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    return String.format("%.2f MB", kb / 1024.0)
}

private fun getFileNameFromUri(context: Context, uri: Uri, fallback: String): String {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIdx >= 0 && cursor.moveToFirst()) {
            return cursor.getString(nameIdx) ?: fallback
        }
    }
    return fallback
}

private suspend fun saveResponseToDownloads(
    context: Context,
    body: ResponseBody,
    filename: String,
    mimeType: String
): String = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, filename)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("No se pudo crear archivo en Descargas")
        resolver.openOutputStream(uri)?.use { out ->
            body.byteStream().use { input -> input.copyTo(out) }
        }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        "Descargas/$filename"
    } else {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, filename)
        FileOutputStream(outFile).use { out ->
            body.byteStream().use { input -> input.copyTo(out) }
        }
        outFile.absolutePath
    }
}

@Composable
fun BackupsCard(networkClient: NetworkClient) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var autoBackupEnabled by remember { mutableStateOf(true) }
    var dbBackups by remember { mutableStateOf<List<BackupItemDto>>(emptyList()) }
    var mediaBackups by remember { mutableStateOf<List<BackupItemDto>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    var pendingRestoreKind by remember { mutableStateOf<String?>(null) } // "db" | "media"
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreName by remember { mutableStateOf("") }

    fun loadBackups() {
        coroutineScope.launch {
            try {
                val resp = networkClient.getApiService().getBackups()
                if (resp.isSuccessful && resp.body() != null) {
                    val data = resp.body()!!
                    autoBackupEnabled = data.autoBackupEnabled
                    dbBackups = data.dbBackups
                    mediaBackups = data.mediaBackups
                }
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(Unit) {
        loadBackups()
    }

    val dbPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingRestoreKind = "db"
            pendingRestoreUri = uri
            pendingRestoreName = getFileNameFromUri(context, uri, "backup.db")
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingRestoreKind = "media"
            pendingRestoreUri = uri
            pendingRestoreName = getFileNameFromUri(context, uri, "galeria.zip")
        }
    }

    fun downloadBackup(kind: String, filename: String? = null) {
        coroutineScope.launch {
            busy = true
            try {
                val api = networkClient.getApiService()
                val resp = if (kind == "db") api.downloadDbBackup(filename) else api.downloadMediaBackup(filename)
                if (resp.isSuccessful && resp.body() != null) {
                    val dlName = filename ?: if (kind == "db") "barbershop_db_backup.db" else "barbershop_galeria_backup.zip"
                    val mime = if (kind == "db") "application/octet-stream" else "application/zip"
                    val savedPath = saveResponseToDownloads(context, resp.body()!!, dlName, mime)
                    Toast.makeText(context, "Guardado en $savedPath", Toast.LENGTH_LONG).show()
                } else {
                    statusMsg = "Error al descargar backup (${resp.code()})"
                }
            } catch (e: Exception) {
                statusMsg = "Error de descarga: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Slate900),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Backup, contentDescription = null, tint = Purple500)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Backups & Restauración",
                    color = Purple500,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            if (statusMsg != null) {
                Text(text = statusMsg!!, color = Emerald500, style = MaterialTheme.typography.bodySmall)
            }

            // Toggle Auto Backup 7 días
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Backup automático diario (7 días)", color = Slate50, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Guarda la base de datos cada día y elimina los respaldos más antiguos",
                        color = Slate400,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = autoBackupEnabled,
                    onCheckedChange = { checked ->
                        autoBackupEnabled = checked
                        coroutineScope.launch {
                            try {
                                networkClient.getApiService().updateSetting("auto_backup_enabled", mapOf("value" to checked.toString()))
                                statusMsg = if (checked) "Backup automático activado" else "Backup automático desactivado"
                            } catch (e: Exception) {
                                statusMsg = "Error al guardar preferencia: ${e.message}"
                            }
                        }
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = Purple500, checkedTrackColor = Purple500.copy(alpha = 0.5f))
                )
            }

            Divider(color = Slate800)

            // Base de Datos
            Text(text = "Base de Datos (.db)", color = Slate50, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            busy = true
                            try {
                                val resp = networkClient.getApiService().createDbBackup()
                                if (resp.isSuccessful && resp.body() != null) {
                                    statusMsg = resp.body()!!.message
                                    loadBackups()
                                }
                            } catch (e: Exception) {
                                statusMsg = "Error: ${e.message}"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan500),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Crear BD", color = Slate950, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { downloadBackup("db", null) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp), tint = Amber400)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Descargar", color = Amber400)
                }
            }
            OutlinedButton(
                onClick = { dbPicker.launch(arrayOf("*/*")) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = Rose500)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Importar y Sobrescribir BD (.db)", color = Rose500)
            }

            Divider(color = Slate800)

            // Galería / Imágenes
            Text(text = "Galería e Imágenes (.zip)", color = Slate50, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            busy = true
                            try {
                                val resp = networkClient.getApiService().createMediaBackup()
                                if (resp.isSuccessful && resp.body() != null) {
                                    statusMsg = resp.body()!!.message
                                    loadBackups()
                                }
                            } catch (e: Exception) {
                                statusMsg = "Error: ${e.message}"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald500),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Crear ZIP", color = Slate950, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { downloadBackup("media", null) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp), tint = Amber400)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Descargar", color = Amber400)
                }
            }
            OutlinedButton(
                onClick = { mediaPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp), tint = Rose500)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Importar y Sobrescribir Galería (.zip)", color = Rose500)
            }

            // Historial en servidor (últimos backups)
            if (dbBackups.isNotEmpty() || mediaBackups.isNotEmpty()) {
                Divider(color = Slate800)
                Text(text = "Backups en el Servidor", color = Slate400, style = MaterialTheme.typography.labelMedium)

                dbBackups.take(7).forEach { item ->
                    ServerBackupRow(
                        item = item,
                        kindLabel = "BD",
                        onDownload = { downloadBackup("db", item.filename) },
                        onDelete = {
                            coroutineScope.launch {
                                networkClient.getApiService().deleteBackup("db", item.filename)
                                loadBackups()
                            }
                        }
                    )
                }
                mediaBackups.take(5).forEach { item ->
                    ServerBackupRow(
                        item = item,
                        kindLabel = "ZIP",
                        onDownload = { downloadBackup("media", item.filename) },
                        onDelete = {
                            coroutineScope.launch {
                                networkClient.getApiService().deleteBackup("media", item.filename)
                                loadBackups()
                            }
                        }
                    )
                }
            }
        }
    }

    if (pendingRestoreUri != null && pendingRestoreKind != null) {
        val kind = pendingRestoreKind!!
        val uri = pendingRestoreUri!!
        AlertDialog(
            onDismissRequest = {
                pendingRestoreUri = null
                pendingRestoreKind = null
            },
            containerColor = Slate900,
            title = {
                Text(
                    text = if (kind == "db") "Sobrescribir Base de Datos" else "Sobrescribir Galería",
                    color = Rose500,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Vas a importar '$pendingRestoreName'. Esto sobrescribirá TODOS los datos actuales. ¿Deseas continuar?",
                    color = Slate300
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreUri = null
                        pendingRestoreKind = null
                        coroutineScope.launch {
                            busy = true
                            try {
                                val tmpFile = withContext(Dispatchers.IO) {
                                    val f = File(context.cacheDir, pendingRestoreName)
                                    context.contentResolver.openInputStream(uri)?.use { input ->
                                        FileOutputStream(f).use { out -> input.copyTo(out) }
                                    }
                                    f
                                }
                                val reqBody = tmpFile.asRequestBody("application/octet-stream".toMediaTypeOrNull())
                                val part = MultipartBody.Part.createFormData("file", tmpFile.name, reqBody)
                                val api = networkClient.getApiService()
                                val resp = if (kind == "db") api.restoreDbBackup(part) else api.restoreMediaBackup(part)
                                tmpFile.delete()
                                if (resp.isSuccessful && resp.body() != null) {
                                    statusMsg = resp.body()!!.message
                                    loadBackups()
                                } else {
                                    statusMsg = "Error al restaurar (${resp.code()})"
                                }
                            } catch (e: Exception) {
                                statusMsg = "Error al restaurar: ${e.message}"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Rose500)
                ) {
                    Text("Sobrescribir Todo", color = Slate50, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingRestoreUri = null
                    pendingRestoreKind = null
                }) {
                    Text("Cancelar", color = Slate400)
                }
            }
        )
    }
}

@Composable
private fun ServerBackupRow(
    item: BackupItemDto,
    kindLabel: String,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "[$kindLabel · ${item.kind.uppercase()}] ${item.filename}",
                color = Slate200,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
            Text(
                text = formatBytes(item.sizeBytes),
                color = Slate500,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Row {
            IconButton(onClick = onDownload, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.CloudDownload, contentDescription = "Descargar", tint = Cyan400, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = Rose500, modifier = Modifier.size(18.dp))
            }
        }
    }
}
