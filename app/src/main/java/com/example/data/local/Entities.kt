package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object UserRole {
    const val SHOP_OWNER = "SHOP_OWNER"
    const val CUSTOMER = "CUSTOMER"
}

object StockVerification {
    const val ESTIMATED = "ESTIMATED"
    const val VERIFIED = "VERIFIED"
}

object OrderStatus {
    const val PENDING_CUSTOMER_CONFIRMATION = "PENDING_CUSTOMER_CONFIRMATION"
    const val NEW = "NEW"
    const val PENDING_APPROVAL = "PENDING_APPROVAL"
    const val ACCEPTED = "ACCEPTED"
    const val PREPARING = "PREPARING"
    const val READY_FOR_PICKUP = "READY_FOR_PICKUP"
    const val OUT_FOR_DELIVERY = "OUT_FOR_DELIVERY"
    const val COMPLETED = "COMPLETED"
    const val CANCELLED = "CANCELLED"

    val all: List<String> = listOf(
        PENDING_CUSTOMER_CONFIRMATION,
        NEW,
        PENDING_APPROVAL,
        ACCEPTED,
        PREPARING,
        READY_FOR_PICKUP,
        OUT_FOR_DELIVERY,
        COMPLETED,
        CANCELLED
    )

    val customerCancellable: Set<String> = setOf(
        NEW,
        PENDING_APPROVAL,
        PENDING_CUSTOMER_CONFIRMATION
    )

    fun nextStatus(current: String, isDelivery: Boolean): String? = when (current) {
        NEW -> ACCEPTED
        PENDING_APPROVAL -> ACCEPTED
        ACCEPTED -> PREPARING
        PREPARING -> if (isDelivery) OUT_FOR_DELIVERY else READY_FOR_PICKUP
        READY_FOR_PICKUP -> COMPLETED
        OUT_FOR_DELIVERY -> COMPLETED
        else -> null
    }
}

object InventorySource {
    const val MANUAL = "MANUAL"
    const val VOICE = "VOICE"
    const val ORDER = "ORDER"
    const val RESTOCK = "RESTOCK"
    const val AUDIT = "AUDIT"
}

@Entity(
    tableName = "users",
    indices = [Index(value = ["identifier"], unique = true)]
)
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val identifier: String, // phone or email normalized
    val ownerName: String,
    val passwordHash: String,
    val role: String = UserRole.SHOP_OWNER,
    val phone: String = "",
    val linkedShopId: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "shops",
    foreignKeys = [ForeignKey(entity = UserEntity::class, parentColumns = ["id"], childColumns = ["userId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["userId"])]
)
data class ShopEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val shopName: String,
    val ownerName: String,
    val phoneNumber: String,
    val address: String,
    val villageOrTown: String,
    val pinCode: String,
    val openingHour: String = "08:00",
    val closingHour: String = "21:30",
    val homeDeliveryAvailable: Boolean = true,
    val storePickupAvailable: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "products",
    foreignKeys = [ForeignKey(entity = ShopEntity::class, parentColumns = ["id"], childColumns = ["shopId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["shopId"]), Index(value = ["shopId", "name"])]
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val shopId: Long,
    val name: String,
    val category: String,
    val price: Double,
    val unit: String,
    val quantity: Double,
    val lowStockThreshold: Double = 5.0,
    val verificationStatus: String = StockVerification.ESTIMATED,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "inventory_transactions",
    foreignKeys = [
        ForeignKey(entity = ShopEntity::class, parentColumns = ["id"], childColumns = ["shopId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["productId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index(value = ["shopId"]), Index(value = ["productId"])]
)
data class InventoryTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val shopId: Long,
    val productId: Long,
    val productName: String,
    val deltaQuantity: Double,
    val previousQuantity: Double,
    val newQuantity: Double,
    val source: String,
    val note: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "customers",
    foreignKeys = [ForeignKey(entity = ShopEntity::class, parentColumns = ["id"], childColumns = ["shopId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["shopId"]), Index(value = ["shopId", "phone"], unique = true)]
)
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val shopId: Long,
    val name: String,
    val phone: String,
    val totalSpent: Double = 0.0,
    val orderCount: Int = 0,
    val lastOrderAt: Long = 0L
)

@Entity(
    tableName = "orders",
    foreignKeys = [ForeignKey(entity = ShopEntity::class, parentColumns = ["id"], childColumns = ["shopId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["shopId"]), Index(value = ["shopId", "status"])]
)
data class OrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val shopId: Long,
    val customerId: Long,
    val customerName: String,
    val customerPhone: String,
    val status: String,
    val isHomeDelivery: Boolean,
    val deliveryAddress: String = "",
    val pickupTime: String = "",
    val totalAmount: Double,
    val requiresApproval: Boolean = false,
    val stockWarning: String = "",
    val whatsappConfirmationText: String = "",
    val languageCode: String = "hi-Latn",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "order_items",
    foreignKeys = [ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["orderId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["orderId"])]
)
data class OrderItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orderId: Long,
    val productId: Long,
    val productName: String,
    val unit: String,
    val quantity: Double,
    val unitPrice: Double,
    val lineTotal: Double
)

@Entity(
    tableName = "ai_logs",
    foreignKeys = [ForeignKey(entity = ShopEntity::class, parentColumns = ["id"], childColumns = ["shopId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["shopId"])]
)
data class AiLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val shopId: Long,
    val mode: String, // "SHOPKEEPER" or "CUSTOMER"
    val detectedLanguage: String,
    val userText: String,
    val assistantReply: String,
    val createdAt: Long = System.currentTimeMillis()
)
