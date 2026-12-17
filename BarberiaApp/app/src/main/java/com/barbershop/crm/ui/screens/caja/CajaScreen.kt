package com.barbershop.crm.ui.screens.caja

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barbershop.crm.core.database.entities.ServiceRecordEntity
import com.barbershop.crm.core.network.NetworkClient
import com.barbershop.crm.core.session.SessionManager
import com.barbershop.crm.core.utils.ClosingPdfUtils
import com.barbershop.crm.core.utils.formatPrice
import com.barbershop.crm.data.models.CashClosingHistoryDto
import com.barbershop.crm.data.models.CashClosingReportDto
import com.barbershop.crm.data.repository.BarberRepository
import com.barbershop.crm.ui.screens.dashboard.MetricCard
import com.barbershop.crm.ui.theme.*
import kotlinx.coroutines.launch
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
    sessionManager: SessionManager? = null,
    networkClient: NetworkClient? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val allRecords by repository.getLocalRecords().collectAsState(initial = emptyList())
    val activeRecords by repository.getActiveShiftRecords().collectAsState(initial = emptyList())
    val settledRecords = remember(allRecords) { allRecords.filter { it.isSettled } }

    val role by (sessionManager?.roleFlow?.collectAsState(initial = "barber") ?: remember { mutableStateOf("barber") })
    val salonName by (sessionManager?.salonNameFlow?.collectAsState(initial = SessionManager.DEFAULT_SALON_NAME) ?: remember { mutableStateOf(SessionManager.DEFAULT_SALON_NAME) })
    val paymentScheme by (sessionManager?.paymentSchemeFlow?.collectAsState(initial = "commission") ?: remember { mutableStateOf("commission") })
    val commissionPct by (sessionManager?.commissionPercentageFlow?.collectAsState(initial = 50.0) ?: remember { mutableStateOf(50.0) })
    val isAdminUser = role == "admin" || role == "superadmin"

    var closingsHistory by remember { mutableStateOf<List<CashClosingHistoryDto>>(emptyList()) }
    var selectedBarberHistoryFilter by remember { mutableStateOf<String?>(null) }
    var selectedReport by remember { mutableStateOf<CashClosingReportDto?>(null) }

    val barberNamesInHistory = remember(closingsHistory) {
        closingsHistory.mapNotNull { it.barberName }.distinct().sorted()
    }
    val filteredHistory = remember(closingsHistory, selectedBarberHistoryFilter) {
        if (selectedBarberHistoryFilter == null) closingsHistory
        else closingsHistory.filter { it.barberName == selectedBarberHistoryFilter }
    }

    LaunchedEffect(isAdminUser) {
        if (isAdminUser && networkClient != null) {
            try {
                val resp = networkClient.getApiService().getCashClosingHistory()
                if (resp.isSuccessful && resp.body() != null) {
                    closingsHistory = resp.body()!!
                }
            } catch (_: Exception) {
            }
        }
    }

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

        if (isAdminUser && closingsHistory.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Historial de Liquidaciones (Ver / PDF)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Amber400,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    if (barberNamesInHistory.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedBarberHistoryFilter == null,
                                onClick = { selectedBarberHistoryFilter = null },
                                label = { Text("Todos") }
                            )
                            barberNamesInHistory.forEach { bName ->
                                FilterChip(
                                    selected = selectedBarberHistoryFilter == bName,
                                    onClick = {
                                        selectedBarberHistoryFilter =
                                            if (selectedBarberHistoryFilter == bName) null else bName
                                    },
                                    label = { Text(bName) }
                                )
                            }
                        }
                    }
                }
            }
            items(filteredHistory.take(30), key = { it.id }) { c ->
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (c.closingType == "barber_shift") "Turno: ${c.barberName ?: "Barbero"}" else "Cierre Global",
                                color = Slate50,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Bruto: ${formatPrice(c.totalGrossRevenue)} · Barbero: ${formatPrice(c.totalBarberPayouts)} · Dueño: ${formatPrice(c.netAdminProfit)}",
                                color = Slate400,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        TextButton(onClick = {
                            val client = networkClient ?: return@TextButton
                            coroutineScope.launch {
                                val resp = client.getApiService().getCashClosingReport(c.id)
                                if (resp.isSuccessful && resp.body() != null) {
                                    selectedReport = resp.body()
                                }
                            }
                        }) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Amber400, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Ver / PDF", color = Amber400, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (selectedReport != null) {
        val report = selectedReport!!
        AlertDialog(
            onDismissRequest = { selectedReport = null },
            containerColor = Slate900,
            title = {
                Text(
                    text = "Liquidación #${report.id} (${if (report.closingType == "barber_shift") report.barberName ?: "Barbero" else "Global"})",
                    color = Slate50,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Bruto: ${formatPrice(report.totalGrossRevenue)} | Barberos: ${formatPrice(report.totalBarberPayouts)} | Dueño: ${formatPrice(report.netAdminProfit)}",
                        color = Emerald500,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )

                    report.barberSummaries.forEach { bs ->
                        Card(colors = CardDefaults.cardColors(containerColor = Slate950)) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(bs.barberName, color = Slate50, fontWeight = FontWeight.Bold)
                                Text(bs.summaryText.ifBlank { "Ganó: ${formatPrice(bs.totalBarberEarnings)}" }, color = Amber400, style = MaterialTheme.typography.labelSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        val uri = ClosingPdfUtils.generateBarberPdf(context, report, bs, salonName)
                                        if (uri != null) ClosingPdfUtils.sharePdf(context, uri, "Liquidación ${bs.barberName}")
                                    }) {
                                        Text("PDF Barbero / WA", color = Amber400, fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = {
                                        val uri = ClosingPdfUtils.generateOwnerPdf(context, report, salonName)
                                        if (uri != null) ClosingPdfUtils.sharePdf(context, uri, "Reporte Dueño #${report.id}")
                                    }) {
                                        Text("PDF Dueño", color = Cyan400, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    if (report.barberSummaries.isEmpty()) {
                        OutlinedButton(onClick = {
                            val uri = ClosingPdfUtils.generateOwnerPdf(context, report, salonName)
                            if (uri != null) ClosingPdfUtils.sharePdf(context, uri, "Reporte Dueño #${report.id}")
                        }) {
                            Text("Exportar PDF Dueño", color = Cyan400)
                        }
                    }

                    Text("Cortes (${report.services.size}):", color = Slate300, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    report.services.forEach { s ->
                        Text(
                            text = "• ${s.serviceName} (${s.barberName}): ${formatPrice(s.price)} · Barbero ${formatPrice(s.barberEarnings)} · Dueño ${formatPrice(s.shopEarnings)}",
                            color = Slate400,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedReport = null }) {
                    Text("Cerrar", color = Amber400)
                }
            }
        )
    }
}
