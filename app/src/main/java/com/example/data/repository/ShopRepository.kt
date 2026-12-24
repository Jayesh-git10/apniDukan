package com.example.data.repository

import com.example.core.security.PasswordHasher
import com.example.data.local.AiLogEntity
import com.example.data.local.ApniDukanDao
import com.example.data.local.CustomerEntity
import com.example.data.local.InventorySource
import com.example.data.local.InventoryTransactionEntity
import com.example.data.local.OrderEntity
import com.example.data.local.OrderItemEntity
import com.example.data.local.OrderStatus
import com.example.data.local.OrderWithItems
import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.local.StockVerification
import com.example.data.local.UserEntity
import com.example.data.remote.HealthResponse
import com.example.data.remote.RetrofitClient
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ShopRegistrationResult(
    val userId: Long,
    val shopId: Long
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

sealed interface RepoResult<out T> {
    data class Success<T>(val data: T) : RepoResult<T>
    data class Error(val message: String) : RepoResult<Nothing>
}

class ShopRepository(private val dao: ApniDukanDao) {

    fun observeShop(shopId: Long): Flow<ShopEntity?> = dao.observeShop(shopId)
    fun observeProducts(shopId: Long): Flow<List<ProductEntity>> = dao.observeProducts(shopId)
    fun observeTransactions(shopId: Long): Flow<List<InventoryTransactionEntity>> = dao.observeInventoryTransactions(shopId)
    fun observeCustomers(shopId: Long): Flow<List<CustomerEntity>> = dao.observeCustomers(shopId)
    fun observeOrders(shopId: Long): Flow<List<OrderWithItems>> = dao.observeOrdersWithItems(shopId)
    fun observeAiLogs(shopId: Long): Flow<List<AiLogEntity>> = dao.observeAiLogs(shopId)

    suspend fun getProductsSnapshot(shopId: Long): List<ProductEntity> = dao.getProductsSnapshot(shopId)
    suspend fun getShopSnapshot(shopId: Long): ShopEntity? = dao.getShopById(shopId)

    suspend fun registerShopkeeperAndShop(
        identifier: String,
        password: String,
        ownerName: String,
        shopName: String,
        phoneNumber: String,
        address: String,
        villageOrTown: String,
        pinCode: String,
        openingHour: String,
        closingHour: String,
        homeDelivery: Boolean,
        storePickup: Boolean
    ): RepoResult<ShopRegistrationResult> {
        val normId = identifier.trim().lowercase(Locale.ROOT)
        if (normId.isBlank() || password.length < 4 || shopName.isBlank() || ownerName.isBlank()) {
            return RepoResult.Error("Please fill shop name, owner name, phone/email, and a 4+ character password.")
        }
        if (dao.getUserByIdentifier(normId) != null) {
            return RepoResult.Error("An account with this phone/email already exists. Please login.")
        }
        return try {
            val userId = dao.insertUser(
                UserEntity(
                    identifier = normId,
                    ownerName = ownerName.trim(),
                    passwordHash = PasswordHasher.hash(password)
                )
            )
            val shopId = dao.insertShop(
                ShopEntity(
                    userId = userId,
                    shopName = shopName.trim(),
                    ownerName = ownerName.trim(),
                    phoneNumber = phoneNumber.trim().ifBlank { normId },
                    address = address.trim(),
                    villageOrTown = villageOrTown.trim(),
                    pinCode = pinCode.trim(),
                    openingHour = openingHour.trim().ifBlank { "08:00" },
                    closingHour = closingHour.trim().ifBlank { "21:30" },
                    homeDeliveryAvailable = homeDelivery,
                    storePickupAvailable = storePickup
                )
            )
            RepoResult.Success(ShopRegistrationResult(userId, shopId))
        } catch (e: Exception) {
            RepoResult.Error(e.localizedMessage ?: "Failed to create account.")
        }
    }

    suspend fun login(identifier: String, password: String): RepoResult<ShopRegistrationResult> {
        val normId = identifier.trim().lowercase(Locale.ROOT)
        val user = dao.getUserByIdentifier(normId)
            ?: return RepoResult.Error("Account not found for this phone/email.")
        if (!PasswordHasher.verify(password, user.passwordHash)) {
            return RepoResult.Error("Incorrect password.")
        }
        val shop = dao.getShopByUserId(user.id)
            ?: return RepoResult.Error("No shop profile linked to this account.")
        return RepoResult.Success(ShopRegistrationResult(user.id, shop.id))
    }

    suspend fun updateShopProfile(shop: ShopEntity) {
        dao.updateShop(shop)
    }

    suspend fun addProduct(
        shopId: Long,
        name: String,
        category: String,
        price: Double,
        unit: String,
        quantity: Double,
        lowStockThreshold: Double,
        verified: Boolean
    ): Long {
        val productId = dao.insertProduct(
            ProductEntity(
                shopId = shopId,
                name = name.trim(),
                category = category.trim().ifBlank { "Grocery" },
                price = price.coerceAtLeast(0.0),
                unit = unit.trim().ifBlank { "pcs" },
                quantity = quantity.coerceAtLeast(0.0),
                lowStockThreshold = lowStockThreshold.coerceAtLeast(0.0),
                verificationStatus = if (verified) StockVerification.VERIFIED else StockVerification.ESTIMATED
            )
        )
        dao.insertInventoryTransaction(
            InventoryTransactionEntity(
                shopId = shopId,
                productId = productId,
                productName = name.trim(),
                deltaQuantity = quantity.coerceAtLeast(0.0),
                previousQuantity = 0.0,
                newQuantity = quantity.coerceAtLeast(0.0),
                source = InventorySource.MANUAL,
                note = "Initial stock added (${if (verified) "Verified" else "Estimated"})"
            )
        )
        return productId
    }

    suspend fun updateProduct(product: ProductEntity) {
        dao.updateProduct(product.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteProduct(product: ProductEntity) {
        dao.deleteProduct(product)
    }

    suspend fun adjustStock(
        shopId: Long,
        productId: Long,
        newQuantity: Double,
        markVerified: Boolean,
        source: String,
        note: String
    ): ProductEntity? = dao.adjustStockAtomically(
        shopId = shopId,
        productId = productId,
        newQuantity = newQuantity,
        markVerified = markVerified,
        source = source,
        note = note
    )

    /**
     * Optional one-tap Kirana starter catalog for newly registered empty shops.
     */
    suspend fun seedKiranaStarterCatalog(shopId: Long): Int {
        val existing = dao.getProductsSnapshot(shopId)
        if (existing.isNotEmpty()) return 0
        val starter = listOf(
            StarterItem("Aashirvaad Aata", "Atta & Grains", 46.0, "kg", 25.0, 8.0, StockVerification.VERIFIED),
            StarterItem("Fortune Mustard Oil", "Oil & Ghee", 165.0, "L", 12.0, 4.0, StockVerification.VERIFIED),
            StarterItem("Toor Dal", "Pulses & Dal", 148.0, "kg", 15.0, 5.0, StockVerification.ESTIMATED),
            StarterItem("Basmati Rice", "Atta & Grains", 92.0, "kg", 20.0, 6.0, StockVerification.VERIFIED),
            StarterItem("Maggi Noodles", "Snacks & Instant", 14.0, "pkt", 40.0, 10.0, StockVerification.VERIFIED),
            StarterItem("Parle-G Biscuit", "Snacks & Instant", 10.0, "pkt", 35.0, 10.0, StockVerification.VERIFIED),
            StarterItem("Tata Salt", "Spices & Salt", 28.0, "kg", 18.0, 5.0, StockVerification.VERIFIED),
            StarterItem("Sugar (Cheeni)", "Essentials", 44.0, "kg", 14.0, 5.0, StockVerification.ESTIMATED),
            StarterItem("Tata Tea Gold", "Beverages", 140.0, "pkt", 4.0, 5.0, StockVerification.ESTIMATED),
            StarterItem("Amul Milk", "Dairy", 34.0, "pkt", 10.0, 4.0, StockVerification.VERIFIED),
            StarterItem("Lifebuoy Soap", "Household", 36.0, "pcs", 16.0, 5.0, StockVerification.VERIFIED),
            StarterItem("Haldi Powder", "Spices & Salt", 42.0, "pkt", 3.0, 5.0, StockVerification.ESTIMATED)
        )
        starter.forEach { item ->
            val id = dao.insertProduct(
                ProductEntity(
                    shopId = shopId,
                    name = item.name,
                    category = item.category,
                    price = item.price,
                    unit = item.unit,
                    quantity = item.qty,
                    lowStockThreshold = item.threshold,
                    verificationStatus = item.status
                )
            )
            dao.insertInventoryTransaction(
                InventoryTransactionEntity(
                    shopId = shopId,
                    productId = id,
                    productName = item.name,
                    deltaQuantity = item.qty,
                    previousQuantity = 0.0,
                    newQuantity = item.qty,
                    source = InventorySource.STARTER,
                    note = "Added via Kirana Starter Catalog"
                )
            )
        }
        return starter.size
    }

    suspend fun confirmAndCreateOrder(
        shop: ShopEntity,
        customerName: String,
        customerPhone: String,
        proposedItems: List<ProposedOrderItem>,
        isHomeDelivery: Boolean,
        deliveryAddress: String,
        pickupTime: String,
        languageCode: String
    ): RepoResult<Long> {
        if (proposedItems.isEmpty()) return RepoResult.Error("Order has no valid products.")
        if (customerPhone.isBlank()) return RepoResult.Error("Customer phone number is required.")
        if (isHomeDelivery && !shop.homeDeliveryAvailable) {
            return RepoResult.Error("Home delivery is currently disabled for this shop. Please choose store pickup.")
        }
        if (!isHomeDelivery && pickupTime.isNotBlank() && !isWithinOperatingHours(pickupTime, shop.openingHour, shop.closingHour)) {
            return RepoResult.Error("Pickup time ($pickupTime) is outside shop hours (${shop.openingHour} - ${shop.closingHour}).")
        }

        val currentProducts = dao.getProductsSnapshot(shop.id).associateBy { it.id }
        val warnings = mutableListOf<String>()
        var requiresApproval = false
        proposedItems.forEach { req ->
            val p = currentProducts[req.productId]
            if (p == null) {
                requiresApproval = true
                warnings.add("${req.productName}: unavailable")
            } else {
                if (p.quantity < req.quantity) {
                    requiresApproval = true
                    warnings.add("${p.name}: requested ${formatQty(req.quantity)} ${p.unit}, only ${formatQty(p.quantity)} ${p.unit} in stock")
                }
                if (p.verificationStatus != StockVerification.VERIFIED) {
                    requiresApproval = true
                    warnings.add("${p.name}: stock is estimated (needs physical check)")
                }
            }
        }

        val orderItems = proposedItems.map {
            OrderItemEntity(
                orderId = 0L,
                productId = it.productId,
                productName = it.productName,
                unit = it.unit,
                quantity = it.quantity,
                unitPrice = it.unitPrice,
                lineTotal = it.lineTotal
            )
        }
        val total = orderItems.sumOf { it.lineTotal }
        val waText = buildWhatsAppConfirmation(
            shopName = shop.shopName,
            customerName = customerName,
            items = proposedItems,
            total = total,
            isHomeDelivery = isHomeDelivery,
            pickupTime = pickupTime,
            deliveryAddress = deliveryAddress,
            requiresApproval = requiresApproval
        )

        val orderId = dao.createOrderAtomically(
            shopId = shop.id,
            customerName = customerName,
            customerPhone = customerPhone,
            items = orderItems,
            isHomeDelivery = isHomeDelivery,
            deliveryAddress = deliveryAddress,
            pickupTime = pickupTime,
            requiresApproval = requiresApproval,
            stockWarning = warnings.joinToString("; "),
            whatsappText = waText,
            languageCode = languageCode
        )
        return RepoResult.Success(orderId)
    }

    suspend fun updateOrderStatus(shopId: Long, orderId: Long, newStatus: String) {
        val current = dao.getOrderById(shopId, orderId) ?: return
        dao.updateOrder(
            current.copy(
                status = newStatus,
                requiresApproval = if (newStatus == OrderStatus.ACCEPTED || newStatus == OrderStatus.CANCELLED) false else current.requiresApproval,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun logAiTurn(shopId: Long, mode: String, detectedLanguage: String, userText: String, reply: String) {
        dao.insertAiLog(
            AiLogEntity(
                shopId = shopId,
                mode = mode,
                detectedLanguage = detectedLanguage,
                userText = userText,
                assistantReply = reply
            )
        )
    }

    suspend fun checkBackendHealth(baseUrl: String): RepoResult<HealthResponse> {
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            return RepoResult.Error("Enter a valid URL starting with http:// or https://")
        }
        return try {
            val api = RetrofitClient.build(baseUrl) { "" }
            val resp = api.checkHealth()
            RepoResult.Success(resp)
        } catch (e: Exception) {
            RepoResult.Error(e.localizedMessage ?: "Cannot reach FastAPI server.")
        }
    }

    fun isWithinOperatingHours(timeStr: String, openStr: String, closeStr: String): Boolean {
        val target = parseMinutes(timeStr) ?: return true
        val open = parseMinutes(openStr) ?: 480
        val close = parseMinutes(closeStr) ?: 1290
        return target in open..close
    }

    private fun parseMinutes(raw: String): Int? {
        val match = Regex("(\\d{1,2}):(\\d{2})").find(raw) ?: return null
        val h = match.groupValues[1].toIntOrNull() ?: return null
        val m = match.groupValues[2].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    private fun buildWhatsAppConfirmation(
        shopName: String,
        customerName: String,
        items: List<ProposedOrderItem>,
        total: Double,
        isHomeDelivery: Boolean,
        pickupTime: String,
        deliveryAddress: String,
        requiresApproval: Boolean
    ): String {
        val lines = items.joinToString("\n") {
            "• ${it.productName} (${formatQty(it.quantity)} ${it.unit}) - ₹${formatMoney(it.lineTotal)}"
        }
        val modeLine = if (isHomeDelivery) {
            "Delivery: Home Delivery${if (deliveryAddress.isNotBlank()) " ($deliveryAddress)" else ""}"
        } else {
            "Pickup: Store Pickup${if (pickupTime.isNotBlank()) " at $pickupTime" else ""}"
        }
        val statusNote = if (requiresApproval) {
            "Status: Pending shopkeeper stock verification."
        } else {
            "Status: Confirmed and sent to $shopName."
        }
        val stamp = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date())
        return "Namaste ${customerName.ifBlank { "Customer" }}!\n\n$shopName - Order Summary ($stamp):\n$lines\n\nTotal: ₹${formatMoney(total)}\n$modeLine\n$statusNote"
    }

    private data class StarterItem(
        val name: String,
        val category: String,
        val price: Double,
        val unit: String,
        val qty: Double,
        val threshold: Double,
        val status: String
    )
}

fun formatQty(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

fun formatMoney(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.2f", value)
