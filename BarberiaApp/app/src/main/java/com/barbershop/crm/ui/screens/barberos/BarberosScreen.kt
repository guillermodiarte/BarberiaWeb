package com.barbershop.crm.ui.screens.barberos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.barbershop.crm.core.network.NetworkClient
import com.barbershop.crm.data.models.UserCreateDto
import com.barbershop.crm.data.models.UserDto
import com.barbershop.crm.data.models.UserUpdateDto
import com.barbershop.crm.ui.theme.*
import kotlinx.coroutines.launch

private val WEEKDAY_LABELS = listOf(
    0 to "Lunes",
    1 to "Martes",
    2 to "Miércoles",
    3 to "Jueves",
    4 to "Viernes",
    5 to "Sábado",
    6 to "Domingo"
)

private fun formatPayoutLabel(b: UserDto): String {
    return when (b.payoutFrequency) {
        "weekly" -> {
            val dayName = WEEKDAY_LABELS.firstOrNull { it.first == (b.payoutWeekday ?: 6) }?.second ?: "Domingo"
            "Semanal ($dayName)"
        }
        "biweekly" -> {
            val d = b.payoutMonthDay ?: 15
            "Quincenal (Día $d)"
        }
        "monthly" -> {
            val d = b.payoutMonthDay ?: 0
            if (d == 0) "Mensual (Fin de mes)" else "Mensual (Día $d)"
        }
        else -> "Diario / Turno"
    }
}

@Composable
fun BarberosScreen(
    networkClient: NetworkClient,
    currentUserRole: String
) {
    val coroutineScope = rememberCoroutineScope()
    var barbers by remember { mutableStateOf<List<UserDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var actionError by remember { mutableStateOf<String?>(null) }

    var showFormDialog by remember { mutableStateOf(false) }
    var editingBarber by remember { mutableStateOf<UserDto?>(null) }

    fun loadBarbers() {
        loading = true
        coroutineScope.launch {
            try {
                val resp = networkClient.getApiService().getBarbers(includeInactive = true, includeAdmins = true)
                if (resp.isSuccessful && resp.body() != null) {
                    val list = resp.body()!!
                    barbers = if (currentUserRole == "superadmin") {
                        list
                    } else {
                        list.filter { it.role != "superadmin" }
                    }
                }
            } catch (e: Exception) {
                actionError = "Error al conectar: ${e.message}"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadBarbers()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Slate950)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Barberos & Esquemas",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Slate50
            )
            Button(
                onClick = {
                    editingBarber = null
                    showFormDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = Amber500),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = Slate950, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Nuevo", color = Slate950, fontWeight = FontWeight.Bold)
            }
        }

        if (actionError != null) {
            Text(
                text = actionError!!,
                color = Rose500,
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Amber500)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(barbers, key = { it.id }) { b ->
                    val isAdminRole = b.role == "admin" || b.role == "superadmin"
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Slate900),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = b.fullName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Slate50
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = b.role.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (b.role == "superadmin") Purple500 else if (b.role == "admin") Cyan400 else Amber400
                                    )
                                }

                                Text(
                                    text = if (b.isActive) "Activo" else "Suspendido",
                                    color = if (b.isActive) Emerald500 else Rose500,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = b.email, style = MaterialTheme.typography.bodySmall, color = Slate400)
                            if (!b.phone.isNullOrBlank()) {
                                Text(text = b.phone, style = MaterialTheme.typography.labelSmall, color = Slate500)
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!isAdminRole) {
                                    val schemeText = if (b.paymentScheme == "fixed_rent") {
                                        "ALQUILER FIJO: $${(b.fixedRentAmount ?: 0.0).toInt()}"
                                    } else {
                                        "COMISIÓN: ${(b.commissionPercentage ?: 50.0).toInt()}%"
                                    }
                                    Text(
                                        text = schemeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Cyan400,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    Text(
                                        text = "100% Casa / Administrador",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Emerald500,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = "Cierre: ${formatPayoutLabel(b)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate400
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // ACCIONES
                            if (b.role == "superadmin") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Shield, contentDescription = null, tint = Purple500, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(text = "Cuenta Protegida", color = Slate400, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (currentUserRole == "superadmin") {
                                        OutlinedButton(
                                            onClick = {
                                                editingBarber = b
                                                showFormDialog = true
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = null, tint = Amber400, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Editar", color = Amber400)
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            editingBarber = b
                                            showFormDialog = true
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = null, tint = Amber400, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Editar", color = Amber400)
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                try {
                                                    networkClient.getApiService().toggleBarber(b.id)
                                                    loadBarbers()
                                                } catch (e: Exception) {
                                                    actionError = e.message
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(text = if (b.isActive) "Suspender" else "Activar", color = if (b.isActive) Rose500 else Emerald500)
                                    }

                                    if (!b.isActive) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(
                                            onClick = {
                                                coroutineScope.launch {
                                                    try {
                                                        val resp = networkClient.getApiService().deleteBarber(b.id)
                                                        if (resp.isSuccessful) {
                                                            loadBarbers()
                                                        } else {
                                                            actionError = "No se puede eliminar: tiene registros o restricciones activas."
                                                        }
                                                    } catch (e: Exception) {
                                                        actionError = e.message
                                                    }
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = Rose500),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text("Eliminar", color = Slate50)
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

    if (showFormDialog) {
        BarberFormDialog(
            editing = editingBarber,
            onDismiss = { showFormDialog = false },
            onSave = { createDto, updateDto ->
                coroutineScope.launch {
                    actionError = null
                    try {
                        val resp = if (editingBarber == null) {
                            networkClient.getApiService().createBarber(createDto!!)
                        } else {
                            networkClient.getApiService().updateBarber(editingBarber!!.id, updateDto!!)
                        }
                        if (resp.isSuccessful) {
                            showFormDialog = false
                            loadBarbers()
                        } else {
                            actionError = "Error (${resp.code()}): no se pudo guardar el usuario."
                        }
                    } catch (e: Exception) {
                        actionError = "Error de conexión: ${e.message}"
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BarberFormDialog(
    editing: UserDto?,
    onDismiss: () -> Unit,
    onSave: (UserCreateDto?, UserUpdateDto?) -> Unit
) {
    val isEditingSuperAdmin = editing?.role == "superadmin"

    var fullName by remember { mutableStateOf(editing?.fullName ?: "") }
    var email by remember { mutableStateOf(editing?.email ?: "") }
    var phone by remember { mutableStateOf(editing?.phone ?: "") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    var role by remember { mutableStateOf(editing?.role ?: "barber") }
    var payoutFrequency by remember { mutableStateOf(editing?.payoutFrequency ?: "daily") }
    var payoutWeekday by remember { mutableStateOf(editing?.payoutWeekday ?: 6) }
    var payoutMonthDay by remember {
        mutableStateOf(
            editing?.payoutMonthDay ?: if ((editing?.payoutFrequency ?: "daily") == "biweekly") 15 else 0
        )
    }

    var paymentScheme by remember { mutableStateOf(editing?.paymentScheme ?: "commission") }
    var commissionPct by remember { mutableStateOf((editing?.commissionPercentage ?: 50.0).toInt().toString()) }
    var fixedRentAmount by remember { mutableStateOf((editing?.fixedRentAmount ?: 0.0).toInt().toString()) }
    var fixedRentPeriod by remember { mutableStateOf(editing?.fixedRentPeriod ?: "monthly") }

    var formError by remember { mutableStateOf<String?>(null) }
    var roleExpanded by remember { mutableStateOf(false) }
    var freqExpanded by remember { mutableStateOf(false) }
    var weekdayExpanded by remember { mutableStateOf(false) }

    val isAdminRole = role == "admin" || role == "superadmin"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Slate900,
        title = {
            Text(
                text = if (editing == null) "Nuevo Barbero / Admin" else "Editar: ${editing.fullName}",
                color = Slate50,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (formError != null) {
                    Text(formError!!, color = Rose500, style = MaterialTheme.typography.bodySmall)
                }

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Nombre Completo *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Correo Electrónico *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Teléfono / WhatsApp") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text(if (editing == null) "Contraseña *" else "Contraseña (dejar vacío para no cambiar)")
                    },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (passwordVisible) "Ocultar" else "Ver",
                                tint = Slate400
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // Rol (oculto cuando se edita SuperAdmin)
                if (!isEditingSuperAdmin) {
                    ExposedDropdownMenuBox(
                        expanded = roleExpanded,
                        onExpandedChange = { roleExpanded = !roleExpanded }
                    ) {
                        OutlinedTextField(
                            value = if (role == "admin") "Administrador" else "Barbero",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Rol de Usuario *") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = roleExpanded) },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = roleExpanded,
                            onDismissRequest = { roleExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Barbero") },
                                onClick = {
                                    role = "barber"
                                    roleExpanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Administrador") },
                                onClick = {
                                    role = "admin"
                                    roleExpanded = false
                                }
                            )
                        }
                    }
                }

                // Liquidación (Cierre de Caja) - siempre visible
                ExposedDropdownMenuBox(
                    expanded = freqExpanded,
                    onExpandedChange = { freqExpanded = !freqExpanded }
                ) {
                    val freqLabel = when (payoutFrequency) {
                        "weekly" -> "Semanal"
                        "biweekly" -> "Quincenal"
                        "monthly" -> "Mensual"
                        else -> "Por Día / Turno"
                    }
                    OutlinedTextField(
                        value = freqLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Liquidación (Cierre de Caja) *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = freqExpanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = freqExpanded,
                        onDismissRequest = { freqExpanded = false }
                    ) {
                        listOf(
                            "daily" to "Por Día / Turno",
                            "weekly" to "Semanal",
                            "biweekly" to "Quincenal",
                            "monthly" to "Mensual"
                        ).forEach { (key, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    payoutFrequency = key
                                    if (key == "weekly") payoutWeekday = 6
                                    if (key == "biweekly") payoutMonthDay = 15
                                    if (key == "monthly") payoutMonthDay = 0
                                    freqExpanded = false
                                }
                            )
                        }
                    }
                }

                // Selector de día/fecha de cierre automático
                if (payoutFrequency == "weekly") {
                    ExposedDropdownMenuBox(
                        expanded = weekdayExpanded,
                        onExpandedChange = { weekdayExpanded = !weekdayExpanded }
                    ) {
                        val currentDayName = WEEKDAY_LABELS.firstOrNull { it.first == payoutWeekday }?.second ?: "Domingo"
                        OutlinedTextField(
                            value = currentDayName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Día de Cierre Automático") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = weekdayExpanded) },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = weekdayExpanded,
                            onDismissRequest = { weekdayExpanded = false }
                        ) {
                            WEEKDAY_LABELS.forEach { (num, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        payoutWeekday = num
                                        weekdayExpanded = false
                                    }
                                )
                            }
                        }
                    }
                } else if (payoutFrequency == "biweekly") {
                    OutlinedTextField(
                        value = payoutMonthDay.toString(),
                        onValueChange = { v ->
                            val n = v.filter { it.isDigit() }.toIntOrNull()
                            if (n != null && n in 1..28) payoutMonthDay = n
                            else if (v.isEmpty()) payoutMonthDay = 15
                        },
                        label = { Text("Día de Cierre Quincenal (1-28, defecto 15)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (payoutFrequency == "monthly") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = payoutMonthDay == 0,
                            onClick = { payoutMonthDay = 0 },
                            label = { Text("Fin de Mes") }
                        )
                        FilterChip(
                            selected = payoutMonthDay > 0,
                            onClick = { if (payoutMonthDay == 0) payoutMonthDay = 1 },
                            label = { Text("Día fijo") }
                        )
                    }
                    if (payoutMonthDay > 0) {
                        OutlinedTextField(
                            value = payoutMonthDay.toString(),
                            onValueChange = { v ->
                                val n = v.filter { it.isDigit() }.toIntOrNull()
                                if (n != null && n in 1..28) payoutMonthDay = n
                            },
                            label = { Text("Día del Mes (1-28)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Esquema de liquidación y comisión (solo para barberos, oculto para Admin/SuperAdmin)
                if (!isAdminRole) {
                    Text(
                        text = "Esquema de Liquidación y Cobro",
                        style = MaterialTheme.typography.labelMedium,
                        color = Amber400,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = paymentScheme == "commission",
                            onClick = { paymentScheme = "commission" },
                            label = { Text("Comisión %") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = paymentScheme == "fixed_rent",
                            onClick = { paymentScheme = "fixed_rent" },
                            label = { Text("Alquiler Fijo") },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (paymentScheme == "commission") {
                        OutlinedTextField(
                            value = commissionPct,
                            onValueChange = { commissionPct = it.filter { c -> c.isDigit() } },
                            label = { Text("Comisión para el Barbero (%)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        OutlinedTextField(
                            value = fixedRentAmount,
                            onValueChange = { fixedRentAmount = it.filter { c -> c.isDigit() } },
                            label = { Text("Monto Alquiler Fijo ($)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("daily" to "Diario", "weekly" to "Semanal", "monthly" to "Mensual").forEach { (k, lbl) ->
                                FilterChip(
                                    selected = fixedRentPeriod == k,
                                    onClick = { fixedRentPeriod = k },
                                    label = { Text(lbl) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (fullName.isBlank() || email.isBlank() || (editing == null && password.isBlank())) {
                        formError = "Completa nombre, correo y contraseña."
                        return@Button
                    }
                    val finalScheme = if (isAdminRole) "commission" else paymentScheme
                    val finalComm = if (isAdminRole) 100.0 else (commissionPct.toDoubleOrNull() ?: 50.0)
                    val finalRent = if (isAdminRole) 0.0 else (fixedRentAmount.toDoubleOrNull() ?: 0.0)

                    if (editing == null) {
                        onSave(
                            UserCreateDto(
                                email = email.trim(),
                                fullName = fullName.trim(),
                                phone = phone.trim().ifBlank { null },
                                role = role,
                                paymentScheme = finalScheme,
                                commissionPercentage = finalComm,
                                fixedRentAmount = finalRent,
                                fixedRentPeriod = fixedRentPeriod,
                                payoutFrequency = payoutFrequency,
                                payoutWeekday = payoutWeekday,
                                payoutMonthDay = payoutMonthDay,
                                password = password
                            ),
                            null
                        )
                    } else {
                        onSave(
                            null,
                            UserUpdateDto(
                                email = email.trim(),
                                fullName = fullName.trim(),
                                phone = phone.trim().ifBlank { null },
                                role = if (isEditingSuperAdmin) null else role,
                                paymentScheme = finalScheme,
                                commissionPercentage = finalComm,
                                fixedRentAmount = finalRent,
                                fixedRentPeriod = fixedRentPeriod,
                                payoutFrequency = payoutFrequency,
                                payoutWeekday = payoutWeekday,
                                payoutMonthDay = payoutMonthDay,
                                password = password.ifBlank { null }
                            )
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Amber500)
            ) {
                Text("Guardar", color = Slate950, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = Slate400)
            }
        }
    )
}
