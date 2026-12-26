package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class OrderWithItems(
    @Embedded val order: OrderEntity,
    @Relation(parentColumn = "id", entityColumn = "orderId")
    val items: List<OrderItemEntity>
)

@Dao
interface ApniDukanDao {
    // Users & Shops
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: UserEntity): Long

    @Query("SELECT * FROM users WHERE identifier = :identifier LIMIT 1")
    suspend fun getUserByIdentifier(identifier: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getUserById(id: Long): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShop(shop: ShopEntity): Long

    @Update
    suspend fun updateShop(shop: ShopEntity)

    @Query("SELECT * FROM shops WHERE id = :shopId LIMIT 1")
    fun observeShop(shopId: Long): Flow<ShopEntity?>

    @Query("SELECT * FROM shops WHERE userId = :userId LIMIT 1")
    suspend fun getShopByUserId(userId: Long): ShopEntity?

    @Query("SELECT * FROM shops WHERE id = :shopId LIMIT 1")
    suspend fun getShopById(shopId: Long): ShopEntity?

    @Query("SELECT * FROM shops ORDER BY id ASC LIMIT 1")
    suspend fun getFirstShop(): ShopEntity?

    @Query("SELECT * FROM shops ORDER BY id ASC")
    fun observeAllShops(): Flow<List<ShopEntity>>

    // Products
    @Query("SELECT * FROM products WHERE shopId = :shopId ORDER BY name ASC")
    fun observeProducts(shopId: Long): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE shopId = :shopId ORDER BY name ASC")
    suspend fun getProductsSnapshot(shopId: Long): List<ProductEntity>

    @Query("SELECT * FROM products WHERE id = :productId AND shopId = :shopId LIMIT 1")
    suspend fun getProductById(shopId: Long, productId: Long): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: ProductEntity): Long

    @Update
    suspend fun updateProduct(product: ProductEntity)

    @Delete
    suspend fun deleteProduct(product: ProductEntity)

    // Inventory audit log
    @Insert
    suspend fun insertInventoryTransaction(tx: InventoryTransactionEntity): Long

    @Query("SELECT * FROM inventory_transactions WHERE shopId = :shopId ORDER BY createdAt DESC LIMIT 100")
    fun observeInventoryTransactions(shopId: Long): Flow<List<InventoryTransactionEntity>>

    // Customers
    @Query("SELECT * FROM customers WHERE shopId = :shopId ORDER BY lastOrderAt DESC")
    fun observeCustomers(shopId: Long): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE shopId = :shopId AND phone = :phone LIMIT 1")
    suspend fun getCustomerByPhone(shopId: Long, phone: String): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomer(customer: CustomerEntity): Long

    @Update
    suspend fun updateCustomer(customer: CustomerEntity)

    // Orders
    @Transaction
    @Query("SELECT * FROM orders WHERE shopId = :shopId ORDER BY createdAt DESC")
    fun observeOrdersWithItems(shopId: Long): Flow<List<OrderWithItems>>

    @Query("SELECT * FROM orders WHERE id = :orderId AND shopId = :shopId LIMIT 1")
    suspend fun getOrderById(shopId: Long, orderId: Long): OrderEntity?

    @Insert
    suspend fun insertOrder(order: OrderEntity): Long

    @Insert
    suspend fun insertOrderItems(items: List<OrderItemEntity>)

    @Update
    suspend fun updateOrder(order: OrderEntity)

    // AI Conversation Logs
    @Insert
    suspend fun insertAiLog(log: AiLogEntity): Long

    @Query("SELECT * FROM ai_logs WHERE shopId = :shopId ORDER BY createdAt DESC LIMIT 40")
    fun observeAiLogs(shopId: Long): Flow<List<AiLogEntity>>

    @Transaction
    suspend fun adjustStockAtomically(
        shopId: Long,
        productId: Long,
        newQuantity: Double,
        markVerified: Boolean,
        source: String,
        note: String
    ): ProductEntity? {
        val current = getProductById(shopId, productId) ?: return null
        val safeQty = newQuantity.coerceAtLeast(0.0)
        val delta = safeQty - current.quantity
        val updated = current.copy(
            quantity = safeQty,
            verificationStatus = if (markVerified) StockVerification.VERIFIED else current.verificationStatus,
            updatedAt = System.currentTimeMillis()
        )
        updateProduct(updated)
        insertInventoryTransaction(
            InventoryTransactionEntity(
                shopId = shopId,
                productId = current.id,
                productName = current.name,
                deltaQuantity = delta,
                previousQuantity = current.quantity,
                newQuantity = safeQty,
                source = source,
                note = note
            )
        )
        return updated
    }

    @Transaction
    suspend fun createOrderAtomically(
        shopId: Long,
        customerName: String,
        customerPhone: String,
        items: List<OrderItemEntity>,
        isHomeDelivery: Boolean,
        deliveryAddress: String,
        pickupTime: String,
        requiresApproval: Boolean,
        stockWarning: String,
        whatsappText: String,
        languageCode: String
    ): Long {
        val now = System.currentTimeMillis()
        val total = items.sumOf { it.lineTotal }
        val normalizedPhone = customerPhone.trim()
        val existingCustomer = getCustomerByPhone(shopId, normalizedPhone)
        val customerId = if (existingCustomer != null) {
            updateCustomer(
                existingCustomer.copy(
                    name = customerName.ifBlank { existingCustomer.name },
                    totalSpent = existingCustomer.totalSpent + total,
                    orderCount = existingCustomer.orderCount + 1,
                    lastOrderAt = now
                )
            )
            existingCustomer.id
        } else {
            insertCustomer(
                CustomerEntity(
                    shopId = shopId,
                    name = customerName.ifBlank { "Customer" },
                    phone = normalizedPhone,
                    totalSpent = total,
                    orderCount = 1,
                    lastOrderAt = now
                )
            )
        }

        val initialStatus = if (requiresApproval) OrderStatus.PENDING_APPROVAL else OrderStatus.NEW
        val orderId = insertOrder(
            OrderEntity(
                shopId = shopId,
                customerId = customerId,
                customerName = customerName.ifBlank { "Customer" },
                customerPhone = normalizedPhone,
                status = initialStatus,
                isHomeDelivery = isHomeDelivery,
                deliveryAddress = deliveryAddress,
                pickupTime = pickupTime,
                totalAmount = total,
                requiresApproval = requiresApproval,
                stockWarning = stockWarning,
                whatsappConfirmationText = whatsappText,
                languageCode = languageCode,
                createdAt = now,
                updatedAt = now
            )
        )
        insertOrderItems(items.map { it.copy(orderId = orderId) })

        // Deduct estimated stock and write audit entries atomically
        items.forEach { item ->
            val prod = getProductById(shopId, item.productId)
            if (prod != null) {
                val newQty = (prod.quantity - item.quantity).coerceAtLeast(0.0)
                updateProduct(prod.copy(quantity = newQty, updatedAt = now))
                insertInventoryTransaction(
                    InventoryTransactionEntity(
                        shopId = shopId,
                        productId = prod.id,
                        productName = prod.name,
                        deltaQuantity = -item.quantity,
                        previousQuantity = prod.quantity,
                        newQuantity = newQty,
                        source = InventorySource.ORDER,
                        note = "Order #$orderId (${customerName.ifBlank { normalizedPhone }})"
                    )
                )
            }
        }
        return orderId
    }
}
