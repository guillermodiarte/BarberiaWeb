package com.barbershop.crm.ui.screens.ventas

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.barbershop.crm.core.database.entities.CustomerEntity
import com.barbershop.crm.core.database.entities.ProductEntity
import com.barbershop.crm.core.session.SessionManager
import com.barbershop.crm.core.utils.SaleInvoicePdfUtils
import com.barbershop.crm.core.utils.formatPrice
import com.barbershop.crm.data.models.ProductSaleDto
import com.barbershop.crm.data.repository.BarberRepository
import com.barbershop.crm.ui.screens.cortes.PaymentOptionChip
import com.barbershop.crm.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun VentasScreen(
    repository: BarberRepository,
    sessionManager: SessionManager
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val allProducts by repository.getLocalProducts().collectAsState(initial = emptyList())
    val products = remember(allProducts) { allProducts.filter { it.category == "resale" } }

    val role by sessionManager.roleFlow.collectAsState(initial = "barber")
    val salonName by sessionManager.salonNameFlow.collectAsState(initial = "BarberShop Elite")
    val redemptionEnabled by sessionManager.productPointsEnabledFlow.collectAsState(initial = false)
    val pointsRequired by sessionManager.pointsForProductDiscountFlow.collectAsState(initial = 50)
    val commType by sessionManager.productCommissionTypeFlow.collectAsState(initial = "percentage")
    val commValue by sessionManager.productCommissionValueFlow.collectAsState(initial = 10.0)

    var selectedProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var quantity by remember { mutableStateOf(1) }
    var paymentMethod by remember { mutableStateOf("cash") }

    // Cliente existente o nuevo
    var customerQuery by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var suggestedCustomers by remember { mutableStateOf<List<CustomerEntity>>(emptyList()) }
    var redeemPointsDiscount by remember { mutableStateOf(false) }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    // Diálogo de factura PDF y WhatsApp post-venta
    var completedSale by remember { mutableStateOf<ProductSaleDto?>(null) }
    var completedPdfUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(products) {
        if (selectedProduct == null && products.isNotEmpty()) {
            selectedProduct = products.first()
        }
    }

    LaunchedEffect(customerQuery) {
        if (customerQuery.length >= 2 && selectedCustomer == null) {
            suggestedCustomers = repository.searchCustomersLocal(customerQuery)
        } else {
            suggestedCustomers = emptyList()
        }
    }

    val canUseDiscount = redemptionEnabled &&
        selectedProduct?.discountPrice != null &&
        selectedCustomer != null &&
        selectedCustomer!!.loyaltyPoints >= pointsRequired

    LaunchedEffect(canUseDiscount) {
        if (!canUseDiscount) redeemPointsDiscount = false
    }

    val unitPrice = when {
        selectedProduct == null -> 0.0
        redeemPointsDiscount && selectedProduct!!.discountPrice != null -> selectedProduct!!.discountPrice!!
        else -> selectedProduct!!.salePrice
    }
    val totalSale = unitPrice * quantity
    val isBarberSeller = role == "barber"
    val estimatedCommission = if (isBarberSeller) {
        if (commType == "fixed") minOf(totalSale, commValue) else totalSale * (commValue / 100.0)
    } else 0.0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Slate950),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Ventas de Productos",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Slate50
            )
        }

        if (errorMessage != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Rose500.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = errorMessage!!,
                        color = Rose500,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 1. PRODUCTO
        item {
            Text(text = "Seleccionar Producto:", color = Slate200, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }

        if (products.isEmpty()) {
            item { Text(text = "No hay productos de reventa en inventario.", color = Slate400) }
        } else {
            items(products.size) { index ->
                val p = products[index]
                val isSelected = selectedProduct?.id == p.id

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedProduct = p },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) Amber500.copy(alpha = 0.15f) else Slate900
                    ),
                    border = if (isSelected) BorderStroke(1.dp, Amber500) else null,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = p.name,
                                color = if (isSelected) Amber400 else Slate50,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Stock: ${p.stockQuantity}",
                                color = if (p.stockQuantity > 0) Emerald500 else Rose500,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = formatPrice(p.salePrice),
                                color = Amber400,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (redemptionEnabled && p.discountPrice != null) {
                                Text(
                                    text = "Canje: ${formatPrice(p.discountPrice)}",
                                    color = Cyan400,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. CLIENTE (EXISTENTE O NUEVO)
        item {
            Text(text = "Cliente (Opcional):", color = Slate200, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))

            if (selectedCustomer != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Emerald500.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(selectedCustomer!!.name, color = Emerald500, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${if (selectedCustomer!!.phone.isNotBlank() && selectedCustomer!!.phone != "S/T") selectedCustomer!!.phone else "Sin teléfono"} · ⭐ ${selectedCustomer!!.loyaltyPoints} pts",
                                color = Slate300,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        IconButton(onClick = {
                            selectedCustomer = null
                            customerQuery = ""
                            customerPhone = ""
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Quitar cliente", tint = Slate300)
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = customerQuery,
                    onValueChange = { customerQuery = it },
                    label = { Text("Buscar o ingresar nombre de cliente", color = Slate400) },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = Amber500) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Slate50,
                        unfocusedTextColor = Slate200,
                        focusedBorderColor = Amber500,
                        unfocusedBorderColor = Slate700
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                if (suggestedCustomers.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Slate900),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Column(modifier = Modifier.padding(6.dp)) {
                            suggestedCustomers.forEach { c ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedCustomer = c
                                            customerQuery = c.name
                                            customerPhone = c.phone
                                            suggestedCustomers = emptyList()
                                        }
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(c.name, color = Slate50, fontWeight = FontWeight.Bold)
                                        Text(c.phone, color = Slate400, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Text("⭐ ${c.loyaltyPoints} pts", color = Amber400, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = customerPhone,
                    onValueChange = { customerPhone = it },
                    label = { Text("WhatsApp / Teléfono (opcional)", color = Slate400) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Slate50,
                        unfocusedTextColor = Slate200,
                        focusedBorderColor = Amber500,
                        unfocusedBorderColor = Slate700
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }

        // CANJE DE PUNTOS POR DESCUENTO
        if (canUseDiscount) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Cyan500.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, Cyan500.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { redeemPointsDiscount = !redeemPointsDiscount }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = redeemPointsDiscount,
                            onCheckedChange = { redeemPointsDiscount = it },
                            colors = CheckboxDefaults.colors(checkedColor = Cyan400)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Canjear $pointsRequired pts por descuento",
                                color = Cyan400,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "Precio unitario con descuento: ${formatPrice(selectedProduct!!.discountPrice!!)}",
                                color = Slate300,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        // 3. CANTIDAD Y PAGO
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Cantidad:", color = Slate200, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { if (quantity > 1) quantity-- },
                        shape = RoundedCornerShape(8.dp)
                    ) { Text("-", color = Slate50, fontWeight = FontWeight.Bold) }
                    Text(text = "  $quantity  ", color = Slate50, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    OutlinedButton(
                        onClick = { quantity++ },
                        shape = RoundedCornerShape(8.dp)
                    ) { Text("+", color = Slate50, fontWeight = FontWeight.Bold) }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PaymentOptionChip(
                    title = "Efectivo",
                    isSelected = paymentMethod == "cash",
                    onClick = { paymentMethod = "cash" },
                    modifier = Modifier.weight(1f)
                )
                PaymentOptionChip(
                    title = "Transferencia",
                    isSelected = paymentMethod == "transfer_shop",
                    onClick = { paymentMethod = "transfer_shop" },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // RESUMEN DE COMISIÓN Y TOTAL
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Slate900),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total a cobrar:", color = Slate400, style = MaterialTheme.typography.bodySmall)
                        Text(formatPrice(totalSale), color = Slate50, fontWeight = FontWeight.Bold)
                    }
                    if (isBarberSeller) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = if (commType == "fixed") "Tu comisión (Fija):" else "Tu comisión (${commValue.toInt()}%):",
                                color = Slate400,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text("+${formatPrice(estimatedCommission)}", color = Emerald500, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // BOTÓN COBRAR
        item {
            Button(
                onClick = {
                    if (selectedProduct != null) {
                        submitting = true
                        errorMessage = null
                        coroutineScope.launch {
                            val barberId = sessionManager.getUserId()
                            val res = repository.sellProduct(
                                productId = selectedProduct!!.id,
                                barberId = if (barberId > 0) barberId else null,
                                customerId = selectedCustomer?.id,
                                customerName = if (selectedCustomer == null) customerQuery.ifBlank { null } else null,
                                customerPhone = if (selectedCustomer == null) customerPhone.ifBlank { null } else null,
                                quantity = quantity,
                                collectedBy = "barber",
                                paymentMethod = paymentMethod,
                                redeemPointsDiscount = redeemPointsDiscount
                            )
                            submitting = false
                            res.onSuccess { saleDto ->
                                val pdfUri = SaleInvoicePdfUtils.generateInvoicePdf(context, saleDto, salonName)
                                completedSale = saleDto
                                completedPdfUri = pdfUri
                                quantity = 1
                                selectedCustomer = null
                                customerQuery = ""
                                customerPhone = ""
                                redeemPointsDiscount = false
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Error al registrar venta"
                            }
                        }
                    }
                },
                enabled = !submitting && selectedProduct != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Amber500),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (submitting) {
                    CircularProgressIndicator(color = Slate950, modifier = Modifier.size(22.dp))
                } else {
                    Icon(Icons.Default.ShoppingBag, contentDescription = null, tint = Slate950)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Cobrar Venta (${formatPrice(totalSale)})",
                        color = Slate950,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    // DIÁLOGO POST-VENTA: FACTURA PDF Y ENVÍO POR WHATSAPP
    if (completedSale != null) {
        val sale = completedSale!!
        AlertDialog(
            onDismissRequest = { completedSale = null },
            title = { Text("¡Venta Registrada!", color = Emerald500, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${sale.productName ?: "Producto"} x${sale.quantity} — ${formatPrice(sale.totalAmount)}",
                        color = Slate50,
                        fontWeight = FontWeight.Bold
                    )
                    if (!sale.customerName.isNullOrBlank()) {
                        Text("Cliente: ${sale.customerName}", color = Slate300, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        text = if (!sale.customerPhone.isNullOrBlank() && sale.customerPhone != "S/T") {
                            "Factura PDF lista para enviar al WhatsApp (${sale.customerPhone})."
                        } else {
                            "Factura PDF generada. El cliente no brindó teléfono: al tocar WhatsApp podrás elegir el contacto."
                        },
                        color = Slate400,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val uri = completedPdfUri
                        if (uri != null) {
                            val msg = "Hola${sale.customerName?.let { " $it" } ?: ""}! Te compartimos tu factura de compra en $salonName por ${formatPrice(sale.totalAmount)}."
                            SaleInvoicePdfUtils.sharePdfViaWhatsApp(context, uri, sale.customerPhone, msg)
                        } else {
                            Toast.makeText(context, "No se pudo generar el PDF", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald500)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = Slate950, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("WhatsApp PDF", color = Slate950, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row {
                    if (completedPdfUri != null) {
                        TextButton(onClick = { SaleInvoicePdfUtils.openPdf(context, completedPdfUri!!) }) {
                            Text("Ver PDF", color = Amber400)
                        }
                    }
                    TextButton(onClick = { completedSale = null }) {
                        Text("Cerrar", color = Slate400)
                    }
                }
            },
            containerColor = Slate900,
            shape = RoundedCornerShape(16.dp)
        )
    }
}
