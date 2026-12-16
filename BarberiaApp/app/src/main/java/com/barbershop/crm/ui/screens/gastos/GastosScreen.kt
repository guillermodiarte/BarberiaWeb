package com.barbershop.crm.ui.screens.gastos

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.barbershop.crm.core.utils.formatPrice
import com.barbershop.crm.data.repository.BarberRepository
import com.barbershop.crm.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private fun normalizeExpenseCategory(cat: String): String {
    return when (cat.lowercase()) {
        "fixed", "services" -> "services"
        "maintenance" -> "maintenance"
        else -> "supplies"
    }
}

private fun categoryLabel(cat: String): String {
    return when (normalizeExpenseCategory(cat)) {
        "services" -> "Servicios"
        "maintenance" -> "Mantenimiento"
        else -> "Insumos"
    }
}

private fun formatMonthKey(cal: Calendar): String {
    val sdf = SimpleDateFormat("yyyy-MM", Locale.getDefault())
    return sdf.format(cal.time)
}

private fun formatMonthTitle(cal: Calendar): String {
    val sdf = SimpleDateFormat("MMMM yyyy", Locale("es", "AR"))
    return sdf.format(cal.time).replaceFirstChar { it.uppercase() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GastosScreen(
    repository: BarberRepository
) {
    val coroutineScope = rememberCoroutineScope()
    val allExpenses by repository.getLocalExpenses().collectAsState(initial = emptyList())
    var isRefreshing by remember { mutableStateOf(false) }

    var monthOffset by remember { mutableStateOf(0) }
    var categoryFilter by remember { mutableStateOf("") } // "", "services", "maintenance", "supplies"

    val selectedCalendar = remember(monthOffset) {
        Calendar.getInstance().apply { add(Calendar.MONTH, monthOffset) }
    }
    val selectedMonthKey = remember(selectedCalendar) { formatMonthKey(selectedCalendar) }
    val selectedMonthTitle = remember(selectedCalendar) { formatMonthTitle(selectedCalendar) }

    LaunchedEffect(Unit) {
        isRefreshing = true
        repository.refreshExpenses()
        isRefreshing = false
    }

    val monthExpenses = remember(allExpenses, selectedMonthKey) {
        allExpenses.filter { it.expenseDate.startsWith(selectedMonthKey) }
    }

    val filteredExpenses = remember(monthExpenses, categoryFilter) {
        if (categoryFilter.isBlank()) monthExpenses
        else monthExpenses.filter { normalizeExpenseCategory(it.category) == categoryFilter }
    }

    val totalServices = monthExpenses.filter { normalizeExpenseCategory(it.category) == "services" }.sumOf { it.amount }
    val totalMaintenance = monthExpenses.filter { normalizeExpenseCategory(it.category) == "maintenance" }.sumOf { it.amount }
    val totalSupplies = monthExpenses.filter { normalizeExpenseCategory(it.category) == "supplies" }.sumOf { it.amount }
    val totalMonthExpenses = totalServices + totalMaintenance + totalSupplies

    var showCreateDialog by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("services") }
    var description by remember { mutableStateOf("") }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = Amber500,
                contentColor = Slate950
            ) {
                Icon(Icons.Default.Add, contentDescription = "Nuevo Gasto")
            }
        },
        containerColor = Slate950
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Gastos del Salón",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Slate50
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { monthOffset -= 1 }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Mes anterior", tint = Slate300)
                    }
                    Text(
                        text = selectedMonthTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = Amber400,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = { monthOffset += 1 }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Mes siguiente", tint = Slate300)
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = Slate900),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(text = "Total Egresos ($selectedMonthTitle)", color = Slate400, style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = formatPrice(totalMonthExpenses),
                        color = Rose500,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "Serv: ${formatPrice(totalServices)} · Mant: ${formatPrice(totalMaintenance)} · Ins: ${formatPrice(totalSupplies)}",
                        color = Slate400,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            // Filtros por categoría
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "" to "Todos",
                    "services" to "Servicios",
                    "maintenance" to "Mantenimiento",
                    "supplies" to "Insumos"
                ).forEach { (key, lbl) ->
                    FilterChip(
                        selected = categoryFilter == key,
                        onClick = { categoryFilter = key },
                        label = { Text(lbl) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Amber500,
                            selectedLabelColor = Slate950,
                            containerColor = Slate900,
                            labelColor = Slate400
                        )
                    )
                }
            }

            if (isRefreshing && allExpenses.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Amber500)
                }
            } else if (filteredExpenses.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = "No hay gastos registrados en $selectedMonthTitle.", color = Slate400)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(filteredExpenses, key = { it.id }) { e ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Slate900),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = Rose500, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(text = e.title, color = Slate50, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "${e.expenseDate} • ${categoryLabel(e.category)}",
                                            color = Slate400,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = formatPrice(e.amount),
                                    color = Rose500,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Registrar Gasto del Salón", color = Slate50, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Concepto (ej. Alquiler, Luz, Insumos)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "services" to "Servicios",
                            "maintenance" to "Mantenimiento",
                            "supplies" to "Insumos"
                        ).forEach { (key, lbl) ->
                            FilterChip(
                                selected = category == key,
                                onClick = { category = key },
                                label = { Text(lbl) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Monto (ARS)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Detalle o notas adicionales") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amountNum = amount.toDoubleOrNull() ?: 0.0
                        if (title.isNotBlank() && amountNum > 0) {
                            coroutineScope.launch {
                                repository.createExpense(title, category, amountNum, description.ifBlank { null })
                                showCreateDialog = false
                                title = ""
                                amount = ""
                                description = ""
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Amber500)
                ) {
                    Text("Guardar", color = Slate950, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancelar", color = Slate400)
                }
            },
            containerColor = Slate900,
            shape = RoundedCornerShape(16.dp)
        )
    }
}
