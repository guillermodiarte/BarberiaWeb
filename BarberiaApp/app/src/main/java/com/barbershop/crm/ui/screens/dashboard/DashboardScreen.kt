package com.barbershop.crm.ui.screens.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barbershop.crm.core.session.SessionManager
import com.barbershop.crm.core.utils.formatPrice
import com.barbershop.crm.data.repository.BarberRepository
import com.barbershop.crm.ui.theme.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardScreen(
    repository: BarberRepository,
    sessionManager: SessionManager,
    onNavigateToNuevoCorte: () -> Unit,
    onNavigateToCaja: () -> Unit,
    onNavigateToClientes: () -> Unit,
    onNavigateToCortes: () -> Unit = {},
    onNavigateToEstadisticas: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val fullName by sessionManager.fullNameFlow.collectAsState(initial = "")
    val role by sessionManager.roleFlow.collectAsState(initial = "barber")
    val selectedPeriod by sessionManager.dashboardPeriodFlow.collectAsState(initial = "DAY")
    val paymentScheme by sessionManager.paymentSchemeFlow.collectAsState(initial = "commission")
    val commissionPct by sessionManager.commissionPercentageFlow.collectAsState(initial = 50.0)

    val records by repository.getLocalRecords().collectAsState(initial = emptyList())
    val pendingCount = records.count { it.syncStatus.name.startsWith("PENDING") }

    val today = remember { LocalDate.now() }
    val todayFormatted = remember(today) {
        today.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale("es", "AR")))
            .replaceFirstChar { it.uppercase() }
    }

    val filteredRecords = remember(records, selectedPeriod) {
        records.filter { record ->
            try {
                val date = LocalDate.parse(record.createdAt.take(10))
                when (selectedPeriod) {
                    "WEEK" -> !date.isBefore(today.minusDays(6))
                    "MONTH" -> date.year == today.year && date.monthValue == today.monthValue
                    "YEAR" -> date.year == today.year
                    else -> date == today // "DAY" por defecto
                }
            } catch (e: Exception) {
                false
            }
        }
    }

    val periodLabel = when (selectedPeriod) {
        "WEEK" -> "Semana"
        "MONTH" -> "Mes"
        "YEAR" -> "Año"
        else -> "Hoy"
    }

    val isAdminUser = role == "admin" || role == "superadmin"
    val periodRevenue = filteredRecords.sumOf { it.price }
    val periodCommission = filteredRecords.sumOf { rec ->
        if (rec.barberEarnings > 0.0 || rec.shopEarnings > 0.0 || isAdminUser) {
            rec.barberEarnings
        } else if (paymentScheme == "commission") {
            rec.price * (commissionPct / 100.0)
        } else {
            rec.price
        }
    }
    val periodCash = filteredRecords.filter { it.paymentMethod == "cash" }.sumOf { it.price }
    val periodTransfer = filteredRecords.filter { it.paymentMethod != "cash" }.sumOf { it.price }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Slate950),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Encabezado con saludo y fecha
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (fullName.isNotBlank()) "¡Hola, $fullName!" else "¡Bienvenido!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Slate50,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = todayFormatted,
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate400
                    )
                }
                Surface(
                    color = Amber500.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Amber500.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = when (role.lowercase()) {
                            "superadmin" -> "SUPERADMIN"
                            "admin" -> "ADMIN"
                            else -> "BARBERO"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Amber400,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Estado de sincronización Offline
        if (pendingCount > 0) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Amber500.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CloudQueue, contentDescription = null, tint = Amber500)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$pendingCount corte(s) guardado(s) en local pendientes de sincronizar.",
                            color = Amber400,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        // 2. Selector de Período Persistente (Día / Semana / Mes / Año)
        item {
            val periods = listOf(
                "DAY" to "Día",
                "WEEK" to "Semana",
                "MONTH" to "Mes",
                "YEAR" to "Año"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                periods.forEach { (key, label) ->
                    val isSelected = selectedPeriod == key
                    Surface(
                        onClick = {
                            coroutineScope.launch {
                                sessionManager.setDashboardPeriod(key)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) Amber500 else Slate900,
                        border = BorderStroke(1.dp, if (isSelected) Amber500 else Slate800)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) Slate950 else Slate400,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        // 3. Tarjetas Métricas: Cortes + Recaudación + Tarjeta destacada de Comisión
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricCard(
                        title = "Cortes ($periodLabel)",
                        value = "${filteredRecords.size}",
                        subtitle = "servicios realizados",
                        icon = Icons.Default.ContentCut,
                        color = Amber500,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = "Recaudación ($periodLabel)",
                        value = formatPrice(periodRevenue),
                        subtitle = "total facturado",
                        icon = Icons.Default.AttachMoney,
                        color = Emerald500,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Tarjeta de Comisión (lo que le corresponde al barbero según el % configurado)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Slate900),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Cyan400.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.TrendingUp, contentDescription = null, tint = Cyan400, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Comisión ($periodLabel)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Slate200
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = when {
                                    isAdminUser -> "Cuenta Administrador (100% salón)"
                                    paymentScheme == "commission" -> "Tu ganancia neta (${commissionPct.toInt()}% configurado)"
                                    else -> "Esquema alquiler fijo (100% barbero)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate400
                            )
                        }
                        Text(
                            text = formatPrice(periodCommission),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Cyan400,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // 4. Desglose de Cobros del Período (Efectivo vs Transferencia)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Slate900),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Payments, contentDescription = null, tint = Emerald500, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Efectivo ($periodLabel)", style = MaterialTheme.typography.labelSmall, color = Slate400)
                            Text(formatPrice(periodCash), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Slate50)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(Slate800)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = Cyan400, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Transferencia ($periodLabel)", style = MaterialTheme.typography.labelSmall, color = Slate400)
                            Text(formatPrice(periodTransfer), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Slate50)
                        }
                    }
                }
            }
        }

        // 5. Acciones Rápidas
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Acciones Rápidas",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Slate50
                )

                Button(
                    onClick = onNavigateToNuevoCorte,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Amber500),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Slate950)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Registrar Nuevo Corte", color = Slate950, fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionTile(
                        title = "Finanzas",
                        icon = Icons.Default.BarChart,
                        tint = Amber400,
                        onClick = onNavigateToEstadisticas,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        title = "Caja",
                        icon = Icons.Default.PointOfSale,
                        tint = Cyan400,
                        onClick = onNavigateToCaja,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        title = "Clientes",
                        icon = Icons.Default.People,
                        tint = Emerald500,
                        onClick = onNavigateToClientes,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 6. Últimos Cortes del Período
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Actividad reciente ($periodLabel)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Slate50
                )
                TextButton(
                    onClick = onNavigateToCortes,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("Ver Turno →", color = Cyan400, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (filteredRecords.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Slate900),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.EventNote,
                            contentDescription = null,
                            tint = Slate400,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Sin cortes registrados en este período ($periodLabel)",
                            color = Slate400,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(filteredRecords.take(5)) { record ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Slate900),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = record.serviceName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Slate50,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${record.customerName ?: "Cliente ocasional"} · ${record.createdAt.take(16).replace("T", " ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate400,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = formatPrice(record.price),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Amber400
                            )
                            Text(
                                text = if (record.isSettled) "Liquidado" else "Abierto",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = if (record.isSettled) Emerald500 else Cyan400
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MetricCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Slate900),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate400,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = Slate400.copy(alpha = 0.8f),
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(46.dp),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = tint),
        border = BorderStroke(1.dp, Slate800)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
