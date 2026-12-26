package com.example.data.repository

import com.example.data.local.CustomerEntity
import com.example.data.local.InventoryTransactionEntity
import com.example.data.local.OrderEntity
import com.example.data.local.OrderItemEntity
import com.example.data.local.OrderWithItems
import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.local.UserRole
import com.example.data.remote.CustomerDto
import com.example.data.remote.CustomerRegisterRequestDto
import com.example.data.remote.DEFAULT_BACKEND_URL
import com.example.data.remote.HealthResponse
import com.example.data.remote.LoginRequest
import com.example.data.remote.OrderCancelDto
import com.example.data.remote.OrderCreateDto
import com.example.data.remote.OrderDto
import com.example.data.remote.OrderItemCreateDto
import com.example.data.remote.OrderStatusUpdateDto
import com.example.data.remote.OwnerRegisterRequestDto
import com.example.data.remote.ProductCreateDto
import com.example.data.remote.ProductDto
import com.example.data.remote.ProductUpdateDto
import com.example.data.remote.RetrofitClient
import com.example.data.remote.ShopDetailDto
import com.example.data.remote.ShopPublicDto
import com.example.data.remote.ShopUpdateDto
import com.example.data.remote.StockAdjustDto
import com.example.data.remote.TokenResponse
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class AuthSessionResult(
    val userId: Long,
    val shopId: Long,
    val role: String,
    val userName: String,
    val phone: String,
    val identifier: String,
    val shopName: String,
    val accessToken: String
)

data class ProposedOrderItem(
    val productId: Long,
    val productName: String,
    val unit: String,
    val quantity: Double,
    val unitPrice: Double
) {
    val lineTotal: Double get() = quantity * unitPrice
}

data class RemoteShopSnapshot(
    val shop: ShopEntity,
    val products: List<ProductEntity>,
    val orders: List<OrderWithItems>,
    val transactions: List<InventoryTransactionEntity>,
    val customers: List<CustomerEntity>
)

sealed interface RepoResult<out T> {
    data class Success<T>(val data: T) : RepoResult<T>
    data class Error(val message: String, val httpCode: Int? = null) : RepoResult<Nothing>
}

class ShopRepository {

    private fun effectiveUrl(baseUrl: String): String =
        baseUrl.trim().ifBlank { DEFAULT_BACKEND_URL }

    private fun mapException(baseUrl: String, e: Exception): RepoResult.Error {
        return when (e) {
            is HttpException -> {
                val raw = try {
                    e.response()?.errorBody()?.string().orEmpty()
                } catch (_: Exception) {
                    ""
                }
                val detail = try {
                    if (raw.isBlank()) "" else JSONObject(raw).optString("detail")
                } catch (_: Exception) {
                    raw
                }.ifBlank { "Request failed (HTTP ${e.code()})." }
                RepoResult.Error(detail, httpCode = e.code())
            }
            is IOException -> RepoResult.Error(
                "Cannot reach backend at ${effectiveUrl(baseUrl)}. Start uvicorn and run 'adb reverse tcp:8000 tcp:8000' (or update Server URL)."
            )
            else -> RepoResult.Error(e.localizedMessage ?: "Unexpected error.")
        }
    }

    private fun TokenResponse.toSession(): AuthSessionResult = AuthSessionResult(
        userId = user_id,
        shopId = shop_id,
        role = role,
        userName = owner_name,
        phone = phone.ifBlank { identifier },
        identifier = identifier,
        shopName = shop_name,
        accessToken = access_token
    )

    private fun ShopDetailDto.toEntity(): ShopEntity = ShopEntity(
        id = id,
        userId = 0L,
        shopName = shop_name,
        ownerName = owner_name,
        phoneNumber = phone_number,
        address = address,
        villageOrTown = village_or_town,
        pinCode = pin_code,
        openingHour = "08:00",
        closingHour = "21:30",
        homeDeliveryAvailable = home_delivery_available,
        storePickupAvailable = store_pickup_available
    )

    private fun ProductDto.toEntity(): ProductEntity = ProductEntity(
        id = id,
        shopId = shop_id,
        name = name,
        category = category_name,
        price = price,
        unit = unit,
        quantity = quantity,
        lowStockThreshold = low_stock_threshold,
        verificationStatus = verification_status
    )

    private fun OrderDto.toOrderWithItems(): OrderWithItems {
        val createdMs = parseIsoTimestampMs(created_at)
        val orderEntity = OrderEntity(
            id = id,
            shopId = shop_id,
            customerId = customer_id,
            customerName = customer_name.ifBlank { "Customer" },
            customerPhone = customer_phone,
            status = status,
            isHomeDelivery = is_home_delivery,
            deliveryAddress = delivery_address,
            pickupTime = pickup_time,
            totalAmount = total_amount,
            requiresApproval = requires_approval,
            stockWarning = stock_warning,
            whatsappConfirmationText = if (whatsapp_status != "pending") "WhatsApp status: $whatsapp_status" else "",
            createdAt = createdMs,
            updatedAt = createdMs
        )
        val itemEntities = items.map { item ->
            OrderItemEntity(
                id = item.id,
                orderId = id,
                productId = item.product_id,
                productName = item.product_name,
                unit = item.unit,
                quantity = item.quantity,
                unitPrice = item.unit_price,
                lineTotal = item.line_total
            )
        }
        return OrderWithItems(order = orderEntity, items = itemEntities)
    }

    private fun CustomerDto.toEntity(shopId: Long): CustomerEntity = CustomerEntity(
        id = id,
        shopId = shopId,
        name = name,
        phone = phone,
        totalSpent = total_spent,
        orderCount = order_count,
        lastOrderAt = last_order_at?.let { parseIsoTimestampMs(it) } ?: 0L
    )

    suspend fun fetchPublicShops(baseUrl: String): RepoResult<List<ShopPublicDto>> {
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { "" }
            RepoResult.Success(api.listPublicShops())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun registerOwner(
        baseUrl: String,
        identifier: String,
        password: String,
        ownerName: String,
        shopName: String,
        phoneNumber: String,
        address: String,
        villageOrTown: String,
        pinCode: String,
        uiLanguage: String,
        homeDelivery: Boolean,
        storePickup: Boolean
    ): RepoResult<AuthSessionResult> {
        val normId = identifier.trim().lowercase(Locale.ROOT)
        if (normId.isBlank() || password.length < 6 || shopName.isBlank() || ownerName.isBlank()) {
            return RepoResult.Error("Please fill shop name, owner name, phone/email, and a 6+ character password.")
        }
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { "" }
            val resp = api.registerOwner(
                OwnerRegisterRequestDto(
                    identifier = normId,
                    password = password,
                    owner_name = ownerName.trim(),
                    shop_name = shopName.trim(),
                    phone_number = phoneNumber.trim().ifBlank { normId },
                    address = address.trim(),
                    village_or_town = villageOrTown.trim(),
                    pin_code = pinCode.trim(),
                    ui_language = uiLanguage,
                    home_delivery_available = homeDelivery,
                    store_pickup_available = storePickup
                )
            )
            RepoResult.Success(resp.toSession())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun loginOwner(
        baseUrl: String,
        identifier: String,
        password: String
    ): RepoResult<AuthSessionResult> {
        val normId = identifier.trim().lowercase(Locale.ROOT)
        if (normId.isBlank() || password.isBlank()) {
            return RepoResult.Error("Enter your phone/email and password.")
        }
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { "" }
            val resp = api.loginOwner(LoginRequest(normId, password))
            RepoResult.Success(resp.toSession())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun registerCustomer(
        baseUrl: String,
        identifier: String,
        password: String,
        customerName: String,
        phoneNumber: String,
        targetShopId: Long?,
        uiLanguage: String
    ): RepoResult<AuthSessionResult> {
        val normId = identifier.trim().lowercase(Locale.ROOT)
        if (normId.isBlank() || password.length < 6 || customerName.isBlank()) {
            return RepoResult.Error("Please fill your name, phone/email, and a 6+ character password.")
        }
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { "" }
            val resp = api.registerCustomer(
                CustomerRegisterRequestDto(
                    identifier = normId,
                    password = password,
                    customer_name = customerName.trim(),
                    phone_number = phoneNumber.trim().ifBlank { normId },
                    shop_id = targetShopId?.takeIf { it > 0L },
                    ui_language = uiLanguage
                )
            )
            RepoResult.Success(resp.toSession())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun loginCustomer(
        baseUrl: String,
        identifier: String,
        password: String
    ): RepoResult<AuthSessionResult> {
        val normId = identifier.trim().lowercase(Locale.ROOT)
        if (normId.isBlank() || password.isBlank()) {
            return RepoResult.Error("Enter your phone/email and password.")
        }
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { "" }
            val resp = api.loginCustomer(LoginRequest(normId, password))
            RepoResult.Success(resp.toSession())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun fetchShopSnapshot(
        baseUrl: String,
        jwtToken: String,
        role: String
    ): RepoResult<RemoteShopSnapshot> {
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { jwtToken }
            val shopDto = api.getMyShop()
            val shopEntity = shopDto.toEntity()
            val products = api.listProducts().map { it.toEntity() }
            val productNames = products.associateBy({ it.id }, { it.name })
            val orders = api.listOrders().map { it.toOrderWithItems() }
            val isOwner = role == UserRole.SHOP_OWNER
            val transactions = if (isOwner) {
                api.getAuditLog().map { tx ->
                    InventoryTransactionEntity(
                        id = tx.id,
                        shopId = shopEntity.id,
                        productId = tx.product_id,
                        productName = productNames[tx.product_id] ?: "Product #${tx.product_id}",
                        deltaQuantity = tx.delta_quantity,
                        previousQuantity = tx.previous_quantity,
                        newQuantity = tx.new_quantity,
                        source = tx.source,
                        note = tx.note,
                        createdAt = parseIsoTimestampMs(tx.created_at)
                    )
                }
            } else emptyList()
            val customers = if (isOwner) {
                api.listCustomers().map { it.toEntity(shopEntity.id) }
            } else emptyList()

            RepoResult.Success(
                RemoteShopSnapshot(
                    shop = shopEntity,
                    products = products,
                    orders = orders,
                    transactions = transactions,
                    customers = customers
                )
            )
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun updateShopProfile(
        baseUrl: String,
        jwtToken: String,
        shop: ShopEntity
    ): RepoResult<ShopEntity> {
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { jwtToken }
            val updated = api.updateMyShop(
                ShopUpdateDto(
                    shop_name = shop.shopName,
                    address = shop.address,
                    village_or_town = shop.villageOrTown,
                    pin_code = shop.pinCode,
                    home_delivery_available = shop.homeDeliveryAvailable,
                    store_pickup_available = shop.storePickupAvailable
                )
            )
            RepoResult.Success(updated.toEntity())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun createProduct(
        baseUrl: String,
        jwtToken: String,
        name: String,
        category: String,
        price: Double,
        unit: String,
        quantity: Double,
        lowStockThreshold: Double,
        verified: Boolean
    ): RepoResult<ProductEntity> {
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { jwtToken }
            val created = api.createProduct(
                ProductCreateDto(
                    name = name.trim(),
                    category_name = category.trim().ifBlank { "Grocery" },
                    price = price.coerceAtLeast(0.0),
                    unit = unit.trim().ifBlank { "pcs" },
                    quantity = quantity.coerceAtLeast(0.0),
                    low_stock_threshold = lowStockThreshold.coerceAtLeast(0.0),
                    verification_status = if (verified) "VERIFIED" else "ESTIMATED"
                )
            )
            RepoResult.Success(created.toEntity())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun updateProduct(
        baseUrl: String,
        jwtToken: String,
        product: ProductEntity
    ): RepoResult<ProductEntity> {
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { jwtToken }
            val updated = api.updateProduct(
                productId = product.id,
                body = ProductUpdateDto(
                    name = product.name.trim(),
                    category_name = product.category.trim().ifBlank { "Grocery" },
                    price = product.price.coerceAtLeast(0.0),
                    unit = product.unit.trim().ifBlank { "pcs" },
                    quantity = product.quantity.coerceAtLeast(0.0),
                    low_stock_threshold = product.lowStockThreshold.coerceAtLeast(0.0),
                    verification_status = product.verificationStatus
                )
            )
            RepoResult.Success(updated.toEntity())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun deleteProduct(
        baseUrl: String,
        jwtToken: String,
        productId: Long
    ): RepoResult<Unit> {
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { jwtToken }
            val resp = api.deleteProduct(productId)
            if (resp.isSuccessful) {
                RepoResult.Success(Unit)
            } else {
                val raw = try { resp.errorBody()?.string().orEmpty() } catch (_: Exception) { "" }
                val detail = try { if (raw.isBlank()) "" else JSONObject(raw).optString("detail") } catch (_: Exception) { raw }
                RepoResult.Error(detail.ifBlank { "Failed to delete product (HTTP ${resp.code()})." }, httpCode = resp.code())
            }
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun adjustStock(
        baseUrl: String,
        jwtToken: String,
        productId: Long,
        newQuantity: Double,
        markVerified: Boolean,
        source: String,
        note: String
    ): RepoResult<Unit> {
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { jwtToken }
            api.adjustStock(
                StockAdjustDto(
                    product_id = productId,
                    new_quantity = newQuantity.coerceAtLeast(0.0),
                    mark_verified = markVerified,
                    source = source,
                    confirmed_by_user = true,
                    note = note
                )
            )
            RepoResult.Success(Unit)
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun createOrder(
        baseUrl: String,
        jwtToken: String,
        customerName: String,
        customerPhone: String,
        items: List<ProposedOrderItem>,
        isHomeDelivery: Boolean,
        deliveryAddress: String,
        pickupTime: String,
        languageCode: String
    ): RepoResult<OrderWithItems> {
        if (items.isEmpty()) return RepoResult.Error("Order has no valid products.")
        if (customerPhone.isBlank()) return RepoResult.Error("Customer phone number is required.")
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { jwtToken }
            val created = api.createOrder(
                OrderCreateDto(
                    customer_name = customerName.trim(),
                    customer_phone = customerPhone.trim(),
                    is_home_delivery = isHomeDelivery,
                    delivery_address = deliveryAddress.trim(),
                    pickup_time = pickupTime.trim(),
                    language_code = if (languageCode == "auto") "hi-Latn" else languageCode,
                    items = items.map { OrderItemCreateDto(product_id = it.productId, quantity = it.quantity) }
                )
            )
            RepoResult.Success(created.toOrderWithItems())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun cancelOrder(
        baseUrl: String,
        jwtToken: String,
        orderId: Long,
        reason: String = "Cancelled from app"
    ): RepoResult<OrderWithItems> {
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { jwtToken }
            val updated = api.cancelOrder(orderId, OrderCancelDto(reason = reason))
            RepoResult.Success(updated.toOrderWithItems())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun updateOrderStatus(
        baseUrl: String,
        jwtToken: String,
        orderId: Long,
        newStatus: String
    ): RepoResult<OrderWithItems> {
        val url = effectiveUrl(baseUrl)
        return try {
            val api = RetrofitClient.build(url) { jwtToken }
            val updated = api.updateOrderStatus(orderId, OrderStatusUpdateDto(status = newStatus))
            RepoResult.Success(updated.toOrderWithItems())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }

    suspend fun checkBackendHealth(baseUrl: String): RepoResult<HealthResponse> {
        val url = effectiveUrl(baseUrl)
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return RepoResult.Error("Enter a valid URL starting with http:// or https://")
        }
        return try {
            val api = RetrofitClient.build(url) { "" }
            RepoResult.Success(api.checkHealth())
        } catch (e: Exception) {
            mapException(url, e)
        }
    }
}

private fun parseIsoTimestampMs(raw: String): Long {
    if (raw.isBlank()) return System.currentTimeMillis()
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSS",
        "yyyy-MM-dd'T'HH:mm:ss"
    )
    for (pattern in patterns) {
        try {
            val fmt = SimpleDateFormat(pattern, Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            val parsed = fmt.parse(raw)
            if (parsed != null) return parsed.time
        } catch (_: Exception) {
        }
    }
    return System.currentTimeMillis()
}

fun formatQty(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

fun formatMoney(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.2f", value)
