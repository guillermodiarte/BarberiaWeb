package com.barbershop.crm.ui.screens.ventas

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.barbershop.crm.core.database.entities.CustomerEntity
import com.barbershop.crm.core.database.entities.ProductEntity
import com.barbershop.crm.core.session.SessionManager
import com.barbershop.crm.core.utils.SaleInvoicePdfUtils
import com.barbershop.crm.core.utils.formatPrice
import com.barbershop.crm.data.models.ProductSaleBatchItemDto
import com.barbershop.crm.data.models.ProductSaleDto
import com.barbershop.crm.data.repository.BarberRepository
import com.barbershop.crm.ui.screens.cortes.PaymentOptionChip
import com.barbershop.crm.ui.theme.*
import kotlinx.coroutines.launch

data class CartProductItem(
    val product: ProductEntity,
    val quantity: Int = 1,
    val redeemPointsDiscount: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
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
    val tenantUrl by sessionManager.tenantUrlFlow.collectAsState(initial = SessionManager.DEFAULT_TENANT_URL)
    val redemptionEnabled by sessionManager.productPointsEnabledFlow.collectAsState(initial = false)
    val pointsRequired by sessionManager.pointsForProductDiscountFlow.collectAsState(initial = 50)
    val commType by sessionManager.productCommissionTypeFlow.collectAsState(initial = "percentage")
    val commValue by sessionManager.productCommissionValueFlow.collectAsState(initial = 10.0)

    var cartItems by remember { mutableStateOf<List<CartProductItem>>(emptyList()) }
    var showProductPicker by remember { mutableStateOf(false) }
    var paymentMethod by remember { mutableStateOf("cash") }

    // Cliente existente o nuevo
    var customerQuery by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var suggestedCustomers by remember { mutableStateOf<List<CustomerEntity>>(emptyList()) }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    // Diálogo de factura PDF y WhatsApp post-venta
    var completedBatchSales by remember { mutableStateOf<List<ProductSaleDto>?>(null) }
    var completedPdfUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(customerQuery) {
        if (customerQuery.length >= 2 && selectedCustomer == null) {
            suggestedCustomers = repository.searchCustomersLocal(customerQuery)
        } else {
            suggestedCustomers = emptyList()
        }
    }

    LaunchedEffect(selectedCustomer, redemptionEnabled, pointsRequired) {
        if (!redemptionEnabled || selectedCustomer == null || selectedCustomer!!.loyaltyPoints < pointsRequired) {
            cartItems = cartItems.map { it.copy(redeemPointsDiscount = false) }
        }
    }

    fun toggleOrAddProduct(p: ProductEntity) {
        if (p.stockQuantity <= 0) return
        val existing = cartItems.find { it.product.id == p.id }
        cartItems = if (existing != null) {
            if (existing.quantity < p.stockQuantity) {
                cartItems.map { if (it.product.id == p.id) it.copy(quantity = it.quantity + 1) else it }
            } else {
                cartItems
            }
        } else {
            cartItems + CartProductItem(p, 1, false)
        }
    }

    fun updateQty(prodId: Int, delta: Int) {
        cartItems = cartItems.mapNotNull { item ->
            if (item.product.id != prodId) return@mapNotNull item
            val next = item.quantity + delta
            if (next <= 0) null
            else if (next > item.product.stockQuantity) item
            else item.copy(quantity = next)
        }
    }

    val totalSale = cartItems.sumOf { item ->
        val unit = if (item.redeemPointsDiscount && item.product.discountPrice != null) {
            item.product.discountPrice!!
        } else {
            item.product.salePrice
        }
        unit * item.quantity
    }

    val isBarberSeller = role == "barber"
    val estimatedCommission = if (isBarberSeller && totalSale > 0) {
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
            Text(
                text = "Selecciona productos del catálogo, asocia al cliente y genera la factura PDF",
                style = MaterialTheme.typography.bodySmall,
                color = Slate400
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

        // 1. BOTÓN QUE ABRE LA PANTALLA DE CATÁLOGO CON BUSCADOR Y CUADRÍCULA
        item {
            Button(
                onClick = { showProductPicker = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Slate900),
                border = BorderStroke(1.dp, Amber500.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.GridView, contentDescription = null, tint = Amber400)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (cartItems.isEmpty()) {
                        "Seleccionar Productos (${products.size} disponibles)"
                    } else {
                        "Agregar / Cambiar Productos (${cartItems.sumOf { it.quantity }} en carrito)"
                    },
                    color = Amber400,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 2. CARRITO DE PRODUCTOS SELECCIONADOS
        if (cartItems.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Slate900),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Amber500.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Carrito (${cartItems.size} producto${if (cartItems.size != 1) "s" else ""})",
                                color = Amber400,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                            TextButton(
                                onClick = { cartItems = emptyList() },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("Vaciar", color = Rose500, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        cartItems.forEach { item ->
                            val canRedeemItem = redemptionEnabled &&
                                item.product.discountPrice != null &&
                                selectedCustomer != null &&
                                selectedCustomer!!.loyaltyPoints >= pointsRequired
                            val unitP = if (item.redeemPointsDiscount && item.product.discountPrice != null) {
                                item.product.discountPrice!!
                            } else {
                                item.product.salePrice
                            }

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.product.name, color = Slate50, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            text = "${formatPrice(unitP)} c/u · Sub: ${formatPrice(unitP * item.quantity)}",
                                            color = Slate400,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { updateQty(item.product.id, -1) }, modifier = Modifier.size(30.dp)) {
                                            Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Restar", tint = Slate300, modifier = Modifier.size(18.dp))
                                        }
                                        Text("${item.quantity}", color = Slate50, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp))
                                        IconButton(onClick = { updateQty(item.product.id, 1) }, modifier = Modifier.size(30.dp)) {
                                            Icon(Icons.Default.AddCircleOutline, contentDescription = "Sumar", tint = Amber400, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }

                                if (canRedeemItem) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable {
                                            cartItems = cartItems.map {
                                                if (it.product.id == item.product.id) it.copy(redeemPointsDiscount = !it.redeemPointsDiscount) else it
                                            }
                                        }
                                    ) {
                                        Checkbox(
                                            checked = item.redeemPointsDiscount,
                                            onCheckedChange = { checked ->
                                                cartItems = cartItems.map {
                                                    if (it.product.id == item.product.id) it.copy(redeemPointsDiscount = checked) else it
                                                }
                                            },
                                            colors = CheckboxDefaults.colors(checkedColor = Cyan400)
                                        )
                                        Text(
                                            text = "Canjear $pointsRequired pts (${formatPrice(item.product.discountPrice!!)} c/u)",
                                            color = Cyan400,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Divider(color = Slate800, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
        }

        // 3. CLIENTE (EXISTENTE O NUEVO)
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

        // 4. MÉTODO DE PAGO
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

        // 5. RESUMEN DE COMISIÓN Y TOTAL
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
                    if (isBarberSeller && totalSale > 0) {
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

        // 6. BOTÓN COBRAR
        item {
            Button(
                onClick = {
                    if (cartItems.isNotEmpty()) {
                        submitting = true
                        errorMessage = null
                        coroutineScope.launch {
                            val barberId = sessionManager.getUserId()
                            val batchItems = cartItems.map {
                                ProductSaleBatchItemDto(
                                    productId = it.product.id,
                                    quantity = it.quantity,
                                    redeemPointsDiscount = it.redeemPointsDiscount
                                )
                            }
                            val res = repository.sellProductsBatch(
                                items = batchItems,
                                barberId = if (barberId > 0) barberId else null,
                                customerId = selectedCustomer?.id,
                                customerName = if (selectedCustomer == null) customerQuery.ifBlank { null } else null,
                                customerPhone = if (selectedCustomer == null) customerPhone.ifBlank { null } else null,
                                collectedBy = "barber",
                                paymentMethod = paymentMethod
                            )
                            submitting = false
                            res.onSuccess { salesList ->
                                val pdfUri = SaleInvoicePdfUtils.generateBatchInvoicePdf(context, salesList, salonName)
                                completedBatchSales = salesList
                                completedPdfUri = pdfUri
                                cartItems = emptyList()
                                selectedCustomer = null
                                customerQuery = ""
                                customerPhone = ""
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Error al registrar venta"
                            }
                        }
                    }
                },
                enabled = !submitting && cartItems.isNotEmpty(),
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

    // PANTALLA COMPLETA DE SELECCIÓN DE PRODUCTOS CON BUSCADOR Y CUADRÍCULA
    if (showProductPicker) {
        var searchQuery by remember { mutableStateOf("") }
        val filteredProducts = remember(products, searchQuery) {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) products
            else products.filter {
                it.name.lowercase().contains(q) || (it.description?.lowercase()?.contains(q) == true)
            }
        }

        Dialog(
            onDismissRequest = { showProductPicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Seleccionar Productos", color = Slate50, fontWeight = FontWeight.Bold) },
                        navigationIcon = {
                            IconButton(onClick = { showProductPicker = false }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Volver", tint = Slate50)
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Slate900)
                    )
                },
                bottomBar = {
                    Surface(color = Slate900, shadowElevation = 8.dp) {
                        Button(
                            onClick = { showProductPicker = false },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                                .height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Amber500),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "Confirmar (${cartItems.sumOf { it.quantity }} prod. · ${formatPrice(totalSale)})",
                                color = Slate950,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                containerColor = Slate950
            ) { innerPad ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPad)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Buscar producto...", color = Slate400) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Amber500) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Limpiar", tint = Slate400)
                                }
                            }
                        },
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

                    Spacer(modifier = Modifier.height(10.dp))

                    if (filteredProducts.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No se encontraron productos.", color = Slate400)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredProducts, key = { it.id }) { p ->
                                val inCart = cartItems.find { it.product.id == p.id }
                                val outOfStock = p.stockQuantity <= 0
                                val fullImageUrl = p.imageUrl?.let { raw ->
                                    if (raw.startsWith("http")) raw
                                    else "${tenantUrl.trimEnd('/')}/${raw.trimStart('/')}"
                                }

                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !outOfStock) { toggleOrAddProduct(p) },
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (inCart != null) Amber500.copy(alpha = 0.14f) else Slate900
                                    ),
                                    border = if (inCart != null) BorderStroke(1.5.dp, Amber500) else BorderStroke(1.dp, Slate800),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(92.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Slate950),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (fullImageUrl != null) {
                                                    AsyncImage(
                                                        model = fullImageUrl,
                                                        contentDescription = p.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(
                                                        Icons.Default.Inventory2,
                                                        contentDescription = null,
                                                        tint = Slate400.copy(alpha = 0.5f),
                                                        modifier = Modifier.size(32.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = p.name,
                                                color = if (inCart != null) Amber400 else Slate50,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                minLines = 2
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = formatPrice(p.salePrice),
                                                    color = Amber400,
                                                    fontWeight = FontWeight.Bold,
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                                Text(
                                                    text = "Stk: ${p.stockQuantity}",
                                                    color = if (p.stockQuantity > 0) Emerald500 else Rose500,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            if (redemptionEnabled && p.discountPrice != null) {
                                                Text(
                                                    text = "Canje: ${formatPrice(p.discountPrice)}",
                                                    color = Cyan400,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }

                                        if (inCart != null) {
                                            Surface(
                                                color = Amber500,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                            ) {
                                                Text(
                                                    text = "x${inCart.quantity}",
                                                    color = Slate950,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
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
    }

    // DIÁLOGO POST-VENTA: FACTURA PDF ÚNICA Y WHATSAPP
    if (!completedBatchSales.isNullOrEmpty()) {
        val salesList = completedBatchSales!!
        val first = salesList.first()
        val grandTotal = salesList.sumOf { it.totalAmount }

        AlertDialog(
            onDismissRequest = { completedBatchSales = null },
            title = { Text("¡Venta Registrada!", color = Emerald500, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    salesList.forEach { s ->
                        Text(
                            text = "• ${s.productName ?: "Producto"} x${s.quantity} — ${formatPrice(s.totalAmount)}",
                            color = Slate50,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "Total: ${formatPrice(grandTotal)}",
                        color = Amber400,
                        fontWeight = FontWeight.Bold
                    )
                    if (!first.customerName.isNullOrBlank()) {
                        Text("Cliente: ${first.customerName}", color = Slate300, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        text = if (!first.customerPhone.isNullOrBlank() && first.customerPhone != "S/T") {
                            "Factura PDF lista para enviar al WhatsApp (${first.customerPhone})."
                        } else {
                            "Factura PDF generada. Al tocar WhatsApp podrás elegir el contacto."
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
                            val itemsMsg = salesList.joinToString("\n") { "• ${it.productName} x${it.quantity}" }
                            val msg = "Hola${first.customerName?.let { " $it" } ?: ""}! Tu comprobante de compra en $salonName:\n$itemsMsg\nTotal: ${formatPrice(grandTotal)}"
                            SaleInvoicePdfUtils.sharePdfViaWhatsApp(context, uri, first.customerPhone, msg)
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
                    TextButton(onClick = { completedBatchSales = null }) {
                        Text("Cerrar", color = Slate400)
                    }
                }
            },
            containerColor = Slate900,
            shape = RoundedCornerShape(16.dp)
        )
    }
}
