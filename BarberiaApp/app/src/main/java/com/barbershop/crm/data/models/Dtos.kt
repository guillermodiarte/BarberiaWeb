package com.barbershop.crm.data.models

import com.google.gson.annotations.SerializedName

data class LoginRequest(
    val email: String,
    val password: String
)

data class AccountDeletionRequestDto(
    val email: String,
    val password: String? = null,
    val reason: String? = null
)

data class GenericMessageResponse(
    val success: Boolean? = true,
    val message: String
)

data class TokenResponse(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("token_type") val tokenType: String,
    val user: UserDto
)

data class UserDto(
    val id: Int,
    val email: String,
    @SerializedName("full_name") val fullName: String,
    val phone: String?,
    val role: String, // superadmin, admin, barber
    @SerializedName("is_active") val isActive: Boolean,
    @SerializedName("payment_scheme") val paymentScheme: String?,
    @SerializedName("commission_percentage") val commissionPercentage: Double?,
    @SerializedName("fixed_rent_amount") val fixedRentAmount: Double?,
    @SerializedName("fixed_rent_period") val fixedRentPeriod: String?,
    @SerializedName("payout_frequency") val payoutFrequency: String?,
    @SerializedName("payout_weekday") val payoutWeekday: Int? = 6,
    @SerializedName("payout_month_day") val payoutMonthDay: Int? = 0
)

data class UserCreateDto(
    val email: String,
    @SerializedName("full_name") val fullName: String,
    val phone: String? = null,
    val role: String = "barber",
    @SerializedName("payment_scheme") val paymentScheme: String = "commission",
    @SerializedName("commission_percentage") val commissionPercentage: Double = 50.0,
    @SerializedName("fixed_rent_amount") val fixedRentAmount: Double = 0.0,
    @SerializedName("fixed_rent_period") val fixedRentPeriod: String = "monthly",
    @SerializedName("payout_frequency") val payoutFrequency: String = "daily",
    @SerializedName("payout_weekday") val payoutWeekday: Int? = 6,
    @SerializedName("payout_month_day") val payoutMonthDay: Int? = 0,
    val password: String
)

data class UserUpdateDto(
    val email: String? = null,
    @SerializedName("full_name") val fullName: String? = null,
    val phone: String? = null,
    val role: String? = null,
    @SerializedName("payment_scheme") val paymentScheme: String? = null,
    @SerializedName("commission_percentage") val commissionPercentage: Double? = null,
    @SerializedName("fixed_rent_amount") val fixedRentAmount: Double? = null,
    @SerializedName("fixed_rent_period") val fixedRentPeriod: String? = null,
    @SerializedName("payout_frequency") val payoutFrequency: String? = null,
    @SerializedName("payout_weekday") val payoutWeekday: Int? = null,
    @SerializedName("payout_month_day") val payoutMonthDay: Int? = null,
    val password: String? = null
)

data class ServiceDto(
    val id: Int,
    val name: String,
    val description: String?,
    @SerializedName("duration_minutes") val durationMinutes: Int,
    val price: Double,
    @SerializedName("is_combo") val isCombo: Boolean = false,
    @SerializedName("is_default") val isDefault: Boolean = false,
    @SerializedName("is_active") val isActive: Boolean = true
)

data class ServiceCreateDto(
    val name: String,
    val description: String? = null,
    @SerializedName("duration_minutes") val durationMinutes: Int = 30,
    val price: Double,
    @SerializedName("is_combo") val isCombo: Boolean = false,
    @SerializedName("is_default") val isDefault: Boolean = false
)

data class ServiceRecordDto(
    val id: Int,
    @SerializedName("service_id") val serviceId: Int,
    @SerializedName("barber_id") val barberId: Int,
    @SerializedName("customer_id") val customerId: Int?,
    val price: Double,
    @SerializedName("duration_minutes") val durationMinutes: Int,
    @SerializedName("collected_by") val collectedBy: String,
    @SerializedName("payment_method") val paymentMethod: String,
    @SerializedName("barber_payout_scheme") val barberPayoutScheme: String,
    @SerializedName("barber_rate") val barberRate: Double,
    @SerializedName("barber_earnings") val barberEarnings: Double,
    @SerializedName("shop_earnings") val shopEarnings: Double,
    @SerializedName("loyalty_points_awarded") val loyaltyPointsAwarded: Int,
    val notes: String?,
    @SerializedName("receipt_url") val receiptUrl: String? = null,
    @SerializedName("is_settled") val isSettled: Boolean,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("service_name") val serviceName: String?,
    @SerializedName("barber_name") val barberName: String?,
    @SerializedName("customer_name") val customerName: String?
)

data class ServiceRecordCreateDto(
    @SerializedName("service_id") val serviceId: Int,
    @SerializedName("barber_id") val barberId: Int?,
    @SerializedName("customer_id") val customerId: Int?,
    @SerializedName("customer_name") val customerName: String?,
    @SerializedName("customer_phone") val customerPhone: String?,
    @SerializedName("collected_by") val collectedBy: String,
    @SerializedName("payment_method") val paymentMethod: String,
    val notes: String?,
    @SerializedName("receipt_url") val receiptUrl: String? = null,
    @SerializedName("reassign_phone") val reassignPhone: Boolean = false
)

data class UploadReceiptResponse(
    val success: Boolean,
    val url: String
)

data class CustomerDto(
    val id: Int,
    @SerializedName("full_name") val fullName: String,
    val phone: String,
    val dni: String?,
    val email: String?,
    val notes: String?,
    @SerializedName("loyalty_points") val loyaltyPoints: Int,
    @SerializedName("cuts_count") val cutsCount: Int? = 0
)

data class CustomerCreateDto(
    @SerializedName("full_name") val fullName: String,
    val phone: String,
    val dni: String? = null,
    val email: String? = null,
    val notes: String? = null,
    @SerializedName("reassign_phone") val reassignPhone: Boolean = false
)

data class ProductDto(
    val id: Int,
    val name: String,
    val description: String?,
    val category: String,
    @SerializedName("sale_price") val salePrice: Double,
    @SerializedName("discount_price") val discountPrice: Double? = null,
    @SerializedName("image_url") val imageUrl: String? = null,
    @SerializedName("cost_price") val costPrice: Double,
    @SerializedName("stock_quantity") val stockQuantity: Int,
    @SerializedName("min_stock_alert") val minStockAlert: Int,
    @SerializedName("is_active") val isActive: Boolean
)

data class ProductCreateDto(
    val name: String,
    val description: String? = null,
    val category: String = "resale",
    @SerializedName("sale_price") val salePrice: Double,
    @SerializedName("discount_price") val discountPrice: Double? = null,
    @SerializedName("image_url") val imageUrl: String? = null,
    @SerializedName("cost_price") val costPrice: Double = 0.0,
    @SerializedName("stock_quantity") val stockQuantity: Int,
    @SerializedName("min_stock_alert") val minStockAlert: Int = 5
)

data class ProductSaleCreateDto(
    @SerializedName("product_id") val productId: Int,
    @SerializedName("barber_id") val barberId: Int?,
    @SerializedName("customer_id") val customerId: Int? = null,
    @SerializedName("customer_name") val customerName: String? = null,
    @SerializedName("customer_phone") val customerPhone: String? = null,
    val quantity: Int,
    @SerializedName("collected_by") val collectedBy: String,
    @SerializedName("payment_method") val paymentMethod: String,
    @SerializedName("redeem_points_discount") val redeemPointsDiscount: Boolean = false,
    val notes: String? = null
)

data class ProductSaleBatchItemDto(
    @SerializedName("product_id") val productId: Int,
    val quantity: Int,
    @SerializedName("redeem_points_discount") val redeemPointsDiscount: Boolean = false
)

data class ProductSaleBatchCreateDto(
    val items: List<ProductSaleBatchItemDto>,
    @SerializedName("barber_id") val barberId: Int?,
    @SerializedName("customer_id") val customerId: Int? = null,
    @SerializedName("customer_name") val customerName: String? = null,
    @SerializedName("customer_phone") val customerPhone: String? = null,
    @SerializedName("collected_by") val collectedBy: String,
    @SerializedName("payment_method") val paymentMethod: String,
    val notes: String? = null,
    @SerializedName("reassign_phone") val reassignPhone: Boolean = false
)

data class ProductSaleDto(
    val id: Int,
    @SerializedName("product_name") val productName: String?,
    @SerializedName("barber_name") val barberName: String?,
    @SerializedName("customer_name") val customerName: String? = null,
    @SerializedName("customer_phone") val customerPhone: String? = null,
    val quantity: Int,
    @SerializedName("unit_price") val unitPrice: Double,
    @SerializedName("total_amount") val totalAmount: Double,
    @SerializedName("collected_by") val collectedBy: String,
    @SerializedName("payment_method") val paymentMethod: String,
    @SerializedName("barber_commission_amount") val barberCommissionAmount: Double = 0.0,
    @SerializedName("shop_earnings") val shopEarnings: Double = 0.0,
    @SerializedName("loyalty_points_awarded") val loyaltyPointsAwarded: Int = 0,
    @SerializedName("used_points_discount") val usedPointsDiscount: Boolean = false,
    @SerializedName("points_redeemed") val pointsRedeemed: Int = 0,
    @SerializedName("created_at") val createdAt: String
)

data class ExpenseDto(
    val id: Int,
    val title: String,
    val category: String, // fixed, variable
    val amount: Double,
    val description: String?,
    @SerializedName("expense_date") val expenseDate: String,
    @SerializedName("created_at") val createdAt: String
)

data class ExpenseCreateDto(
    val title: String,
    val category: String = "variable",
    val amount: Double,
    val description: String? = null,
    @SerializedName("expense_date") val expenseDate: String
)

data class BookingDto(
    val id: Int,
    @SerializedName("customer_name") val customerName: String,
    @SerializedName("customer_phone") val customerPhone: String,
    @SerializedName("customer_email") val customerEmail: String?,
    @SerializedName("service_name") val serviceName: String?,
    @SerializedName("barber_name") val barberName: String?,
    @SerializedName("booking_date") val bookingDate: String,
    @SerializedName("start_time") val startTime: String,
    val status: String, // pending, confirmed, completed, cancelled
    @SerializedName("deposit_amount") val depositAmount: Double,
    @SerializedName("payment_status") val paymentStatus: String,
    val notes: String?
)

data class DashboardStatsDto(
    @SerializedName("today_revenue") val todayRevenue: Double,
    @SerializedName("today_services_count") val todayServicesCount: Int,
    @SerializedName("today_barber_earnings") val todayBarberEarnings: Double,
    @SerializedName("today_shop_earnings") val todayShopEarnings: Double,
    @SerializedName("month_revenue") val monthRevenue: Double,
    @SerializedName("month_services_count") val monthServicesCount: Int
)

data class CashClosingPreviewDto(
    @SerializedName("total_income") val totalIncome: Double = 0.0,
    @SerializedName("total_cash_drawer") val totalCashDrawer: Double = 0.0,
    @SerializedName("total_digital_shop") val totalDigitalShop: Double = 0.0,
    @SerializedName("total_gross_revenue") val totalGrossRevenue: Double = 0.0,
    @SerializedName("total_barber_payouts") val totalBarberPayouts: Double = 0.0,
    @SerializedName("net_admin_profit") val netAdminProfit: Double = 0.0
)

data class BarberStatusDto(
    @SerializedName("barber_id") val barberId: Int,
    @SerializedName("barber_name") val barberName: String,
    @SerializedName("scheme") val scheme: String,
    @SerializedName("services_count") val servicesCount: Int,
    @SerializedName("total_billed") val totalBilled: Int,
    @SerializedName("earnings") val earnings: Double,
    @SerializedName("collected_cash") val collectedCash: Double,
    @SerializedName("net_balance") val netBalance: Double
)

data class CashClosingHistoryDto(
    val id: Int,
    @SerializedName("closing_type") val closingType: String = "global",
    @SerializedName("barber_name") val barberName: String? = null,
    @SerializedName("period_type") val periodType: String,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("total_gross_revenue") val totalGrossRevenue: Double,
    @SerializedName("total_barber_payouts") val totalBarberPayouts: Double = 0.0,
    @SerializedName("net_admin_profit") val netAdminProfit: Double,
    @SerializedName("closed_by_name") val closedByName: String?,
    val notes: String? = null
)

data class ClosingBarberSummaryDto(
    @SerializedName("barber_id") val barberId: Int,
    @SerializedName("barber_name") val barberName: String,
    @SerializedName("barber_phone") val barberPhone: String? = null,
    @SerializedName("cuts_count") val cutsCount: Int = 0,
    @SerializedName("cuts_gross") val cutsGross: Double = 0.0,
    @SerializedName("cuts_barber_earnings") val cutsBarberEarnings: Double = 0.0,
    @SerializedName("cuts_shop_earnings") val cutsShopEarnings: Double = 0.0,
    @SerializedName("sales_count") val salesCount: Int = 0,
    @SerializedName("sales_gross") val salesGross: Double = 0.0,
    @SerializedName("sales_barber_commission") val salesBarberCommission: Double = 0.0,
    @SerializedName("sales_shop_earnings") val salesShopEarnings: Double = 0.0,
    @SerializedName("money_held_by_barber") val moneyHeldByBarber: Double = 0.0,
    @SerializedName("total_barber_earnings") val totalBarberEarnings: Double = 0.0,
    @SerializedName("net_debt_amount") val netDebtAmount: Double = 0.0,
    val debtor: String = "even",
    @SerializedName("summary_text") val summaryText: String = ""
)

data class ClosingServiceItemDto(
    val id: Int,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("barber_id") val barberId: Int,
    @SerializedName("barber_name") val barberName: String,
    @SerializedName("service_name") val serviceName: String,
    @SerializedName("customer_name") val customerName: String? = null,
    @SerializedName("payment_method") val paymentMethod: String,
    val price: Double,
    @SerializedName("barber_earnings") val barberEarnings: Double,
    @SerializedName("shop_earnings") val shopEarnings: Double
)

data class ClosingSaleItemDto(
    val id: Int,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("barber_id") val barberId: Int? = null,
    @SerializedName("barber_name") val barberName: String,
    @SerializedName("product_name") val productName: String,
    val quantity: Int = 1,
    @SerializedName("total_amount") val totalAmount: Double,
    @SerializedName("barber_commission_amount") val barberCommissionAmount: Double,
    @SerializedName("shop_earnings") val shopEarnings: Double
)

data class CashClosingReportDto(
    val id: Int,
    @SerializedName("closing_type") val closingType: String,
    @SerializedName("barber_id") val barberId: Int? = null,
    @SerializedName("barber_name") val barberName: String? = null,
    @SerializedName("closed_by_name") val closedByName: String? = null,
    @SerializedName("period_type") val periodType: String,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("total_cash_drawer") val totalCashDrawer: Double = 0.0,
    @SerializedName("total_digital_shop") val totalDigitalShop: Double = 0.0,
    @SerializedName("total_gross_revenue") val totalGrossRevenue: Double = 0.0,
    @SerializedName("total_barber_payouts") val totalBarberPayouts: Double = 0.0,
    @SerializedName("net_admin_profit") val netAdminProfit: Double = 0.0,
    val notes: String? = null,
    @SerializedName("barber_summaries") val barberSummaries: List<ClosingBarberSummaryDto> = emptyList(),
    val services: List<ClosingServiceItemDto> = emptyList(),
    val sales: List<ClosingSaleItemDto> = emptyList()
)

data class SettingDto(
    val key: String,
    val value: String?,
    val description: String?
)

data class BackupItemDto(
    val filename: String,
    @SerializedName("size_bytes") val sizeBytes: Long,
    @SerializedName("created_at") val createdAt: String,
    val kind: String // "auto" | "manual"
)

data class BackupListResponseDto(
    @SerializedName("auto_backup_enabled") val autoBackupEnabled: Boolean,
    @SerializedName("retention_days") val retentionDays: Int,
    @SerializedName("db_backups") val dbBackups: List<BackupItemDto>,
    @SerializedName("media_backups") val mediaBackups: List<BackupItemDto>
)

data class BackupCreateResponseDto(
    val message: String,
    val filename: String,
    @SerializedName("size_bytes") val sizeBytes: Long,
    @SerializedName("files_count") val filesCount: Int? = null
)

data class SalonAssetDto(
    val id: Int,
    val name: String,
    val category: String = "Equipamiento",
    val quantity: Int = 1,
    @SerializedName("serial_number") val serialNumber: String? = null,
    @SerializedName("photo_url") val photoUrl: String? = null,
    val notes: String? = null,
    @SerializedName("created_at") val createdAt: String
)

data class SalonAssetCreateDto(
    val name: String,
    val category: String = "Equipamiento",
    val quantity: Int = 1,
    @SerializedName("serial_number") val serialNumber: String? = null,
    @SerializedName("photo_url") val photoUrl: String? = null,
    val notes: String? = null
)
