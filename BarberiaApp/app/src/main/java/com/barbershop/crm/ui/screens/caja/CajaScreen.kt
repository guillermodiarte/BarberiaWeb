package com.barbershop.crm.ui.screens.caja

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barbershop.crm.core.database.entities.ServiceRecordEntity
import com.barbershop.crm.core.session.SessionManager
import com.barbershop.crm.core.utils.formatPrice
import com.barbershop.crm.data.repository.BarberRepository
import com.barbershop.crm.ui.screens.dashboard.MetricCard
import com.barbershop.crm.ui.theme.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun formatShortDateTime(raw: String): String {
    return try {
        val datePart = raw.take(10)
        val timePart = if (raw.length >= 16) raw.substring(11, 16) else ""
        val d = LocalDate.parse(datePart)
        val formattedDate = d.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale("es", "AR")))
        if (timePart.isNotBlank()) "$formattedDate $timePart" else formattedDate
    } catch (e: Exception) {
        raw.take(16).replace("T", " ")
    }
}

@Composable
fun CajaScreen(
    repository: BarberRepository,
    sessionManager: SessionManager? = null
) {
    val allRecords by repository.getLocalRecords().collectAsState(initial = emptyList())
    val activeRecords by repository.getActiveShiftRecords().collectAsState(initial = emptyList())
    val settledRecords = remember(allRecords) { allRecords.filter { it.isSettled } }

    val role by (sessionManager?.roleFlow?.collectAsState(initial = "barber") ?: remember { mutableStateOf("barber") })
    val paymentScheme by (sessionManager?.paymentSchemeFlow?.collectAsState(initial = "commission") ?: remember { mutableStateOf("commission") })
    val commissionPct by (sessionManager?.commissionPercentageFlow?.collectAsState(initial = 50.0) ?: remember { mutableStateOf(50.0) })
    val isAdminUser = role == "admin" || role == "superadmin"

    fun computeBarberShare(list: List<ServiceRecordEntity>): Double {
        return list.sumOf { rec ->
            if (rec.barberEarnings > 0.0 || rec.shopEarnings > 0.0 || isAdminUser) {
                rec.barberEarnings
            } else if (paymentScheme == "commission") {
                rec.price * (commissionPct / 100.0)
            } else {
                rec.price
            }
        }
    }

    val openCash = activeRecords.filter { it.paymentMethod == "cash" }.sumOf { it.price }
    val openDigital = activeRecords.filter { it.paymentMethod != "cash" }.sumOf { it.price }
    val openTotal = openCash + openDigital
    val openBarberShare = computeBarberShare(activeRecords)
    val openShopShare = (openTotal - openBarberShare).coerceAtLeast(0.0)

    val openDateRangeText = remember(activeRecords) {
        if (activeRecords.isEmpty()) {
            "Sin cortes pendientes de liquidar"
        } else {
            val oldest = activeRecords.minByOrNull { it.createdAt }?.createdAt ?: ""
            val newest = activeRecords.maxByOrNull { it.createdAt }?.createdAt ?: ""
            val fromStr = formatShortDateTime(oldest)
            val toStr = formatShortDateTime(newest)
            if (fromStr == toStr) "Fecha: $fromStr" else "Desde $fromStr · Hasta $toStr"
        }
    }

    val settledTotal = settledRecords.sumOf { it.price }
    val settledBarberShare = computeBarberShare(settledRecords)
    val lastSettledDate = settledRecords.maxByOrNull { it.createdAt }?.createdAt?.let { formatShortDateTime(it) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Slate950),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Control de Caja & Liquidaciones",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Slate50
                )
                Text(
                    text = "Separado entre tu turno abierto actual y lo ya liquidado.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate400
                )
            }
        }

        // SECCIÓN 1: TURNO ABIERTO (PENDIENTE DE CIERRE DE CAJA)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Slate900),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Amber500.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = Amber500, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "TURNO ABIERTO (SIN LIQUIDAR)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Amber400
                            )
                        }
                        Text(
                            text = "${activeRecords.size} corte${if (activeRecords.size != 1) "s" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate400
                        )
                    }

                    Text(
                        text = openDateRangeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Cyan400
                    )

                    Text(
                        text = formatPrice(openTotal),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Slate50
                    )

                    Divider(color = Slate800)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Efectivo", style = MaterialTheme.typography.labelSmall, color = Slate400)
                            Text(formatPrice(openCash), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Emerald500)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Transferencias", style = MaterialTheme.typography.labelSmall, color = Slate400)
                            Text(formatPrice(openDigital), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Cyan400)
                        }
                    }

                    if (!isAdminUser && activeRecords.isNotEmpty()) {
                        Divider(color = Slate800)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = if (paymentScheme == "commission") "Tu Comisión (${commissionPct.toInt()}%)" else "Tu Ganancia",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate400
                                )
                                Text(formatPrice(openBarberShare), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Cyan400)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Para la Barbería", style = MaterialTheme.typography.labelSmall, color = Slate400)
                                Text(formatPrice(openShopShare), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Amber400)
                            }
                        }
                    }

                    Text(
                        text = "Este monto se reinicia a \$0 cuando el administrador ejecuta el Cierre de Caja.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate400.copy(alpha = 0.85f),
                        fontSize = 11.sp
                    )
                }
            }
        }

        // SECCIÓN 2: YA LIQUIDADO (CIERRES ANTERIORES)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Slate900),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Emerald500.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Emerald500, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "HISTÓRICO YA LIQUIDADO",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Emerald500
                            )
                        }
                        Text(
                            text = "${settledRecords.size} corte${if (settledRecords.size != 1) "s" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate400
                        )
                    }

                    if (lastSettledDate != null) {
                        Text(
                            text = "Último corte liquidado: $lastSettledDate",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate400
                        )
                    } else {
                        Text(
                            text = "Aún no tienes cortes liquidados en cierres anteriores.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate400
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Total facturado cerrado", style = MaterialTheme.typography.labelSmall, color = Slate400)
                            Text(formatPrice(settledTotal), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Slate50)
                        }
                        if (!isAdminUser) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Tu comisión cerrada", style = MaterialTheme.typography.labelSmall, color = Slate400)
                                Text(formatPrice(settledBarberShare), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Emerald500)
                            }
                        }
                    }
                }
            }
        }

        // DETALLE DE CORTES DEL TURNO ABIERTO (CON FECHAS)
        if (activeRecords.isNotEmpty()) {
            item {
                Text(
                    text = "Cortes incluidos en este Turno Abierto",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Slate200,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(activeRecords) { rec ->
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
                                text = rec.serviceName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Slate50,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatShortDateTime(rec.createdAt)} · ${if (rec.paymentMethod == "cash") "Efectivo" else "Transferencia"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate400
                            )
                        }
                        Text(
                            text = formatPrice(rec.price),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = Amber400
                        )
                    }
                }
            }
        }
    }
}
