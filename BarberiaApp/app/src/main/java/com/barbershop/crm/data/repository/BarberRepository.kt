package com.barbershop.crm.data.repository

import android.content.Context
import androidx.work.*
import com.barbershop.crm.core.database.AppDatabase
import com.barbershop.crm.core.database.entities.*
import com.barbershop.crm.core.network.NetworkClient
import com.barbershop.crm.core.session.SessionManager
import com.barbershop.crm.core.sync.SyncWorker
import com.barbershop.crm.core.utils.ReceiptImageUtils
import com.barbershop.crm.data.models.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

class BarberRepository(private val context: Context) {

    private val db = AppDatabase.getInstance(context)
    private val networkClient = NetworkClient(context)
    private val sessionManager = SessionManager(context)

    companion object {
        val recordsSyncMutex = Mutex()
        val pendingUploadMutex = Mutex()
    }

    fun getLocalRecords(): Flow<List<ServiceRecordEntity>> = db.serviceRecordDao().getAllRecords()
    fun getActiveShiftRecords(): Flow<List<ServiceRecordEntity>> = db.serviceRecordDao().getUnsettledRecords()
    fun getLocalServices(): Flow<List<ServiceEntity>> = db.serviceDao().getActiveServices()
    fun getLocalCustomers(): Flow<List<CustomerEntity>> = db.customerDao().getAllCustomers()
    fun getLocalProducts(): Flow<List<ProductEntity>> = db.productDao().getActiveProducts()
    fun getLocalBarbers(): Flow<List<BarberEntity>> = db.barberDao().getAllBarbers()
    fun getLocalExpenses(): Flow<List<ExpenseEntity>> = db.expenseDao().getAllExpenses()
    fun getLocalBookings(): Flow<List<BookingEntity>> = db.bookingDao().getAllBookings()

    // Búsqueda rápida local de clientes
    suspend fun searchCustomersLocal(query: String): List<CustomerEntity> {
        return db.customerDao().searchCustomers(query.trim())
    }

    // -------------------------------------------------------------------------
    // REFRESH EN TIEMPO REAL (SINCRONIZACIÓN DIRECTA API -> ROOM)
    // -------------------------------------------------------------------------

    suspend fun refreshServices(): Result<Unit> {
        return try {
            val resp = networkClient.getApiService().getServices(includeInactive = false)
            if (resp.isSuccessful && resp.body() != null) {
                val entities = resp.body()!!.map {
                    ServiceEntity(
                        id = it.id,
                        name = it.name,
                        description = it.description,
                        durationMinutes = it.durationMinutes,
                        price = it.price,
                        isCombo = it.isCombo,
                        isDefault = it.isDefault,
                        isActive = it.isActive
                    )
                }
                db.serviceDao().clearAll()
                db.serviceDao().insertAll(entities)
                Result.success(Unit)
            } else {
                Result.failure(Exception("Error al obtener servicios (${resp.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setDefaultService(serviceId: Int): Result<Unit> {
        return try {
            val resp = networkClient.getApiService().setDefaultService(serviceId)
            if (resp.isSuccessful) {
                refreshServices()
                Result.success(Unit)
            } else {
                Result.failure(Exception("No se pudo marcar por defecto (${resp.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshCustomers(): Result<Unit> {
        return try {
            val resp = networkClient.getApiService().getCustomers()
            if (resp.isSuccessful && resp.body() != null) {
                val customerEntities = resp.body()!!.map {
                    CustomerEntity(
                        id = it.id,
                        fullName = it.fullName,
                        phone = it.phone,
                        dni = it.dni,
                        email = it.email,
                        notes = it.notes,
                        loyaltyPoints = it.loyaltyPoints,
                        cutsCount = it.cutsCount ?: 0
                    )
                }
                db.customerDao().clearAll()
                db.customerDao().insertAll(customerEntities)
                Result.success(Unit)
            } else {
                Result.failure(Exception("Error al obtener clientes (${resp.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshProducts(): Result<Unit> {
        return try {
            val resp = networkClient.getApiService().getProducts(includeInactive = false)
            if (resp.isSuccessful && resp.body() != null) {
                val pEntities = resp.body()!!.map {
                    ProductEntity(
                        id = it.id,
                        name = it.name,
                        description = it.description,
                        category = it.category,
                        salePrice = it.salePrice,
                        discountPrice = it.discountPrice,
                        imageUrl = it.imageUrl,
                        costPrice = it.costPrice,
                        stockQuantity = it.stockQuantity,
                        minStockAlert = it.minStockAlert,
                        isActive = it.isActive
                    )
                }
                db.productDao().clearAll()
                db.productDao().insertAll(pEntities)
                Result.success(Unit)
            } else {
                Result.failure(Exception("Error al obtener productos"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshSettings(): Result<Unit> {
        return try {
            val resp = networkClient.getApiService().getPublicSettings()
            if (resp.isSuccessful && resp.body() != null) {
                val settings = resp.body()!!
                val isBookingEnabled = settings["online_booking_enabled"] != "false"
                sessionManager.setBookingEnabled(isBookingEnabled)
                val salonName = settings["barbershop_name"]
                if (!salonName.isNullOrBlank()) {
                    sessionManager.setSalonName(salonName)
                }
                val loyaltyMaster = settings["loyalty_program_enabled"] != "false"
                val prodRedeem = loyaltyMaster && settings["product_points_redemption_enabled"] == "true"
                val prodPointsCost = settings["points_for_product_discount"]?.toIntOrNull() ?: 50
                val prodCommType = settings["product_commission_type"] ?: "percentage"
                val prodCommVal = settings["product_commission_value"]?.toDoubleOrNull() ?: 10.0
                sessionManager.setProductSalesConfig(prodRedeem, prodPointsCost, prodCommType, prodCommVal)
                if (!isBookingEnabled) {
                    db.bookingDao().clearAll()
                }
                Result.success(Unit)
            } else {
                Result.failure(Exception("Error al consultar configuraciones"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshBookings(): Result<Unit> {
        val isEnabled = sessionManager.isBookingEnabled()
        if (!isEnabled) {
            db.bookingDao().clearAll()
            return Result.success(Unit)
        }
        return try {
            val resp = networkClient.getApiService().getBookings()
            if (resp.isSuccessful && resp.body() != null) {
                val bEntities = resp.body()!!.map {
                    BookingEntity(
                        id = it.id,
                        customerName = it.customerName,
                        customerPhone = it.customerPhone,
                        serviceName = it.serviceName,
                        barberName = it.barberName,
                        bookingDate = it.bookingDate,
                        startTime = it.startTime,
                        status = it.status,
                        depositAmount = it.depositAmount,
                        notes = it.notes
                    )
                }
                db.bookingDao().clearAll()
                db.bookingDao().insertAll(bEntities)
                Result.success(Unit)
            } else {
                Result.failure(Exception("Error al obtener reservas"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshExpenses(): Result<Unit> {
        return try {
            val resp = networkClient.getApiService().getExpenses()
            if (resp.isSuccessful && resp.body() != null) {
                val eEntities = resp.body()!!.map {
                    ExpenseEntity(
                        id = it.id,
                        title = it.title,
                        category = it.category,
                        amount = it.amount,
                        description = it.description,
                        expenseDate = it.expenseDate,
                        createdAt = it.createdAt
                    )
                }
                db.expenseDao().clearAll()
                db.expenseDao().insertAll(eEntities)
                Result.success(Unit)
            } else {
                Result.failure(Exception("Error al obtener gastos"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncPendingNow() = pendingUploadMutex.withLock {
        try {
            val api = networkClient.getApiService()
            val pending = db.serviceRecordDao().getPendingCreationRecords()
            var uploadedAny = false
            for (record in pending) {
                var uploadedReceiptUrl: String? = record.receiptUrl
                if (uploadedReceiptUrl == null && !record.localReceiptPath.isNullOrBlank()) {
                    val f = File(record.localReceiptPath)
                    if (f.exists()) {
                        val upResp = api.uploadCutReceipt(ReceiptImageUtils.fileToMultipart(f))
                        if (upResp.isSuccessful && upResp.body() != null) {
                            uploadedReceiptUrl = upResp.body()!!.url
                        }
                    }
                }
                val normalizedCollectedBy = if (record.paymentMethod == "transfer_barber") "barber" else "admin"
                val createDto = ServiceRecordCreateDto(
                    serviceId = record.serviceId,
                    barberId = record.barberId,
                    customerId = record.customerId,
                    customerName = record.customerName,
                    customerPhone = record.customerPhone,
                    collectedBy = normalizedCollectedBy,
                    paymentMethod = record.paymentMethod,
                    notes = record.notes,
                    receiptUrl = uploadedReceiptUrl,
                    reassignPhone = record.reassignPhone
                )
                val response = api.createServiceRecord(createDto)
                if (response.isSuccessful && response.body() != null) {
                    val remote = response.body()!!
                    db.serviceRecordDao().updateRecord(
                        record.copy(
                            remoteId = remote.id,
                            receiptUrl = remote.receiptUrl ?: uploadedReceiptUrl,
                            localReceiptPath = null,
                            barberEarnings = remote.barberEarnings,
                            shopEarnings = remote.shopEarnings,
                            syncStatus = SyncStatus.SYNCED
                        )
                    )
                    uploadedAny = true
                }
            }

            val pendingReceipts = db.serviceRecordDao().getPendingReceiptUploadRecords()
            for (rec in pendingReceipts) {
                val f = rec.localReceiptPath?.let { File(it) }
                if (rec.remoteId != null && f != null && f.exists()) {
                    val upResp = api.attachCutReceipt(rec.remoteId, ReceiptImageUtils.fileToMultipart(f))
                    if (upResp.isSuccessful && upResp.body() != null) {
                        db.serviceRecordDao().updateRecord(
                            rec.copy(receiptUrl = upResp.body()!!.receiptUrl, localReceiptPath = null)
                        )
                    } else if (upResp.code() == 403) {
                        db.serviceRecordDao().updateRecord(rec.copy(localReceiptPath = null))
                    }
                }
            }

            if (uploadedAny) {
                refreshCustomers()
            }
        } catch (_: Exception) { }
    }

    suspend fun refreshRecords(): Result<Unit> = recordsSyncMutex.withLock {
        syncPendingNow()
        return try {
            val resp = networkClient.getApiService().getServiceRecords(limit = 100)
            if (resp.isSuccessful && resp.body() != null) {
                val entities = resp.body()!!.distinctBy { it.id }.map {
                    ServiceRecordEntity(
                        remoteId = it.id,
                        serviceId = it.serviceId,
                        serviceName = it.serviceName ?: "Servicio",
                        barberId = it.barberId,
                        barberName = it.barberName ?: "Barbero",
                        customerId = it.customerId,
                        customerName = it.customerName,
                        customerPhone = null,
                        price = it.price,
                        collectedBy = it.collectedBy,
                        paymentMethod = it.paymentMethod,
                        notes = it.notes,
                        receiptUrl = it.receiptUrl,
                        createdAt = it.createdAt,
                        isSettled = it.isSettled,
                        barberEarnings = it.barberEarnings,
                        shopEarnings = it.shopEarnings,
                        syncStatus = SyncStatus.SYNCED
                    )
                }
                db.serviceRecordDao().replaceSyncedRecords(entities)
                Result.success(Unit)
            } else {
                Result.failure(Exception("Error al obtener cortes"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteServiceRecord(record: ServiceRecordEntity): Result<Unit> {
        return try {
            if (record.remoteId != null) {
                val resp = networkClient.getApiService().deleteServiceRecord(record.remoteId)
                if (!resp.isSuccessful) {
                    val errMsg = resp.errorBody()?.string()?.let { raw ->
                        try { org.json.JSONObject(raw).optString("detail", "") } catch (_: Exception) { "" }
                    }.orEmpty().ifBlank { "No se pudo eliminar el registro (${resp.code()})" }
                    return Result.failure(Exception(errMsg))
                }
            }
            db.serviceRecordDao().deleteRecord(record)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshMe() {
        try {
            val resp = networkClient.getApiService().getMe()
            if (resp.isSuccessful && resp.body() != null) {
                val u = resp.body()!!
                sessionManager.setCommissionInfo(u.paymentScheme, u.commissionPercentage)
            }
        } catch (_: Exception) { }
    }

    suspend fun refreshAll(): Result<Unit> {
        val role = sessionManager.getRole()
        val isAdmin = role == "admin" || role == "superadmin"

        refreshMe()
        refreshSettings()
        refreshServices()
        refreshCustomers()
        refreshProducts()
        refreshBookings()
        refreshRecords()
        if (isAdmin) {
            refreshExpenses()
        }
        return Result.success(Unit)
    }

    // -------------------------------------------------------------------------
    // AUTH & OPERACIONES
    // -------------------------------------------------------------------------

    suspend fun login(email: String, pass: String): Result<UserDto> {
        return try {
            val api = networkClient.getApiService()
            val resp = api.login(LoginRequest(email.trim().lowercase(), pass))
            if (resp.isSuccessful && resp.body() != null) {
                val tokenData = resp.body()!!
                val user = tokenData.user

                if (!user.isActive) {
                    return Result.failure(Exception("La cuenta se encuentra suspendida."))
                }

                // Limpiar cache local del usuario/barbería anterior antes de sincronizar
                clearLocalCache()

                sessionManager.saveSession(
                    token = tokenData.accessToken,
                    userId = user.id,
                    fullName = user.fullName,
                    email = user.email,
                    role = user.role,
                    paymentScheme = user.paymentScheme,
                    commissionPercentage = user.commissionPercentage
                )

                // Carga inicial inmediata de datos
                refreshAll()

                Result.success(user)
            } else {
                val errorMsg = if (resp.code() == 401) "Credenciales incorrectas" else "Error al iniciar sesión (${resp.code()})"
                Result.failure(Exception(errorMsg))
            }
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo conectar al servidor: ${e.localizedMessage}"))
        }
    }

    suspend fun createServiceRecord(
        service: ServiceEntity,
        barberId: Int,
        barberName: String,
        customerId: Int?,
        customerName: String?,
        customerPhone: String?,
        collectedBy: String,
        paymentMethod: String,
        notes: String?,
        localReceiptPath: String? = null,
        reassignPhone: Boolean = false
    ): Long {
        val nowFormatted = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val role = sessionManager.getRole()
        val scheme = sessionManager.getPaymentScheme()
        val rate = sessionManager.getCommissionPercentage()
        val isAdminUser = role == "admin" || role == "superadmin"
        val barberEarnings = when {
            isAdminUser -> 0.0
            scheme == "commission" -> service.price * (rate / 100.0)
            else -> service.price
        }
        val shopEarnings = service.price - barberEarnings

        val record = ServiceRecordEntity(
            serviceId = service.id,
            serviceName = service.name,
            barberId = barberId,
            barberName = barberName,
            customerId = customerId,
            customerName = customerName,
            customerPhone = customerPhone,
            price = service.price,
            collectedBy = collectedBy,
            paymentMethod = paymentMethod,
            notes = notes,
            localReceiptPath = localReceiptPath,
            createdAt = nowFormatted,
            barberEarnings = barberEarnings,
            shopEarnings = shopEarnings,
            reassignPhone = reassignPhone,
            syncStatus = SyncStatus.PENDING_CREATION
        )

        val localId = db.serviceRecordDao().insertRecord(record)
        syncPendingNow()
        triggerSync()
        return localId
    }

    suspend fun attachReceiptToRecord(record: ServiceRecordEntity, imageFile: File): Result<Unit> {
        if (record.remoteId == null) {
            db.serviceRecordDao().updateRecord(record.copy(localReceiptPath = imageFile.absolutePath))
            triggerSync()
            return Result.success(Unit)
        }
        return try {
            val part = ReceiptImageUtils.fileToMultipart(imageFile)
            val resp = networkClient.getApiService().attachCutReceipt(record.remoteId, part)
            if (resp.isSuccessful && resp.body() != null) {
                val remote = resp.body()!!
                db.serviceRecordDao().updateRecord(
                    record.copy(receiptUrl = remote.receiptUrl, localReceiptPath = null)
                )
                Result.success(Unit)
            } else if (resp.code() == 403) {
                Result.failure(Exception("Este corte ya tiene un comprobante. Solo un administrador puede modificarlo."))
            } else {
                db.serviceRecordDao().updateRecord(record.copy(localReceiptPath = imageFile.absolutePath))
                triggerSync()
                Result.success(Unit)
            }
        } catch (e: Exception) {
            db.serviceRecordDao().updateRecord(record.copy(localReceiptPath = imageFile.absolutePath))
            triggerSync()
            Result.success(Unit)
        }
    }

    // Clientes
    suspend fun findLocalCustomerByPhone(phone: String, excludeCustomerId: Int? = null): CustomerEntity? {
        val clean = phone.filter { it.isDigit() }
        if (clean.length < 6) return null
        val norm = if (clean.length > 10) clean.takeLast(10) else clean
        val all = db.customerDao().getAllCustomersList()
        return all.firstOrNull { c ->
            if (excludeCustomerId != null && c.id == excludeCustomerId) return@firstOrNull false
            val cDigits = c.phone.filter { it.isDigit() }
            if (cDigits.length < 6) return@firstOrNull false
            val cNorm = if (cDigits.length > 10) cDigits.takeLast(10) else cDigits
            cNorm == norm || (cNorm.length == 10 && norm.length >= 7 && cNorm.endsWith(norm)) || (norm.length == 10 && cNorm.length >= 7 && norm.endsWith(cNorm))
        }
    }

    suspend fun clearCustomerPhoneLocally(customerId: Int) {
        db.customerDao().updateCustomerPhone(customerId, "S/T")
    }

    suspend fun createCustomer(name: String, phone: String, email: String?, notes: String?, reassignPhone: Boolean = false): Result<CustomerDto> {
        return try {
            val resp = networkClient.getApiService().createCustomer(CustomerCreateDto(name, phone, null, email, notes, reassignPhone))
            if (resp.isSuccessful && resp.body() != null) {
                val c = resp.body()!!
                db.customerDao().insertCustomer(
                    CustomerEntity(c.id, c.fullName, c.phone, c.dni, c.email, c.notes, c.loyaltyPoints, c.cutsCount ?: 0)
                )
                Result.success(c)
            } else {
                Result.failure(Exception("Error al crear cliente"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Servicios & Combos
    suspend fun createService(name: String, description: String?, price: Double, durationMinutes: Int, isCombo: Boolean): Result<ServiceDto> {
        return try {
            val resp = networkClient.getApiService().createService(
                ServiceCreateDto(name, description, durationMinutes, price, isCombo)
            )
            if (resp.isSuccessful && resp.body() != null) {
                refreshServices()
                Result.success(resp.body()!!)
            } else {
                Result.failure(Exception("Error al crear servicio"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Ventas de Productos
    suspend fun sellProduct(
        productId: Int,
        barberId: Int?,
        customerId: Int?,
        customerName: String? = null,
        customerPhone: String? = null,
        quantity: Int,
        collectedBy: String,
        paymentMethod: String,
        redeemPointsDiscount: Boolean = false
    ): Result<ProductSaleDto> {
        return try {
            val resp = networkClient.getApiService().createProductSale(
                ProductSaleCreateDto(
                    productId = productId,
                    barberId = barberId,
                    customerId = customerId,
                    customerName = customerName,
                    customerPhone = customerPhone,
                    quantity = quantity,
                    collectedBy = collectedBy,
                    paymentMethod = paymentMethod,
                    redeemPointsDiscount = redeemPointsDiscount
                )
            )
            if (resp.isSuccessful && resp.body() != null) {
                refreshProducts()
                refreshCustomers()
                Result.success(resp.body()!!)
            } else {
                Result.failure(Exception("Error al registrar venta (${resp.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sellProductsBatch(
        items: List<ProductSaleBatchItemDto>,
        barberId: Int?,
        customerId: Int?,
        customerName: String? = null,
        customerPhone: String? = null,
        collectedBy: String,
        paymentMethod: String
    ): Result<List<ProductSaleDto>> {
        return try {
            val resp = networkClient.getApiService().createProductSaleBatch(
                ProductSaleBatchCreateDto(
                    items = items,
                    barberId = barberId,
                    customerId = customerId,
                    customerName = customerName,
                    customerPhone = customerPhone,
                    collectedBy = collectedBy,
                    paymentMethod = paymentMethod
                )
            )
            if (resp.isSuccessful && resp.body() != null) {
                refreshProducts()
                refreshCustomers()
                Result.success(resp.body()!!)
            } else {
                Result.failure(Exception("Error al registrar venta (${resp.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Gastos
    suspend fun createExpense(title: String, category: String, amount: Double, description: String?): Result<ExpenseDto> {
        return try {
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
            val resp = networkClient.getApiService().createExpense(
                ExpenseCreateDto(title, category, amount, description, todayStr)
            )
            if (resp.isSuccessful && resp.body() != null) {
                refreshExpenses()
                Result.success(resp.body()!!)
            } else {
                Result.failure(Exception("Error al registrar gasto"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Reservas
    suspend fun updateBookingStatus(id: Int, newStatus: String): Result<BookingDto> {
        return try {
            val resp = networkClient.getApiService().updateBookingStatus(id, newStatus)
            if (resp.isSuccessful && resp.body() != null) {
                refreshBookings()
                Result.success(resp.body()!!)
            } else {
                Result.failure(Exception("Error al actualizar turno"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Cierre de caja
    suspend fun closeCash(periodType: String = "daily", notes: String? = null): Result<Unit> {
        return try {
            val resp = networkClient.getApiService().executeCashClosing(periodType, notes)
            if (resp.isSuccessful) {
                refreshAll()
                Result.success(Unit)
            } else {
                Result.failure(Exception("Error al cerrar caja"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun triggerSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val syncRequest = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "OneTimeSync",
            ExistingWorkPolicy.REPLACE,
            syncRequest
        )
    }

    suspend fun clearLocalCache() {
        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }
    }

    suspend fun logout() {
        clearLocalCache()
        sessionManager.clearSession()
    }

    suspend fun deleteOwnAccount(): Result<String> {
        return try {
            val response = networkClient.getApiService().deleteOwnAccount()
            if (response.isSuccessful) {
                sessionManager.clearSession()
                Result.success(response.body()?.message ?: "Cuenta eliminada exitosamente")
            } else {
                Result.failure(Exception("Error al eliminar cuenta (${response.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun requestAccountDeletion(email: String, password: String? = null, reason: String? = null): Result<String> {
        return try {
            val response = networkClient.getApiService().requestAccountDeletion(AccountDeletionRequestDto(email, password, reason))
            if (response.isSuccessful) {
                sessionManager.clearSession()
                Result.success(response.body()?.message ?: "Solicitud de eliminación procesada")
            } else {
                Result.failure(Exception("No se pudo procesar la eliminación (${response.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
