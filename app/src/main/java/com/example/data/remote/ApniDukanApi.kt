package com.example.data.remote

import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

const val DEFAULT_BACKEND_URL = "http://127.0.0.1:8000"

@JsonClass(generateAdapter = true)
data class HealthResponse(
    val status: String,
    val app: String? = null,
    val environment: String? = null,
    val integrations: Map<String, String> = emptyMap()
)

@JsonClass(generateAdapter = true)
data class LoginRequest(val identifier: String, val password: String)

@JsonClass(generateAdapter = true)
data class OwnerRegisterRequestDto(
    val identifier: String,
    val password: String,
    val owner_name: String,
    val shop_name: String,
    val phone_number: String = "",
    val address: String = "",
    val village_or_town: String = "",
    val pin_code: String = "",
    val ui_language: String = "hi-Latn",
    val home_delivery_available: Boolean = true,
    val store_pickup_available: Boolean = true
)

@JsonClass(generateAdapter = true)
data class CustomerRegisterRequestDto(
    val identifier: String,
    val password: String,
    val customer_name: String,
    val shop_id: Long? = null,
    val phone_number: String = "",
    val ui_language: String = "hi-Latn"
)

@JsonClass(generateAdapter = true)
data class TokenResponse(
    val access_token: String,
    val token_type: String = "bearer",
    val user_id: Long = 0L,
    val shop_id: Long = 0L,
    val role: String = "CUSTOMER",
    val owner_name: String = "",
    val phone: String = "",
    val identifier: String = "",
    val shop_name: String = ""
)

@JsonClass(generateAdapter = true)
data class UserMeDto(
    val id: Long,
    val identifier: String,
    val owner_name: String,
    val role: String,
    val phone: String,
    val shop_id: Long? = null,
    val shop_name: String = ""
)

@JsonClass(generateAdapter = true)
data class ShopPublicDto(
    val id: Long,
    val shop_name: String,
    val owner_name: String,
    val village_or_town: String = "",
    val home_delivery_available: Boolean = true,
    val store_pickup_available: Boolean = true
)

@JsonClass(generateAdapter = true)
data class ShopDetailDto(
    val id: Long,
    val shop_name: String,
    val owner_name: String,
    val phone_number: String,
    val address: String = "",
    val village_or_town: String = "",
    val pin_code: String = "",
    val home_delivery_available: Boolean = true,
    val store_pickup_available: Boolean = true,
    val conversation_language: String = "auto",
    val preferred_voice_gender: String = "default"
)

@JsonClass(generateAdapter = true)
data class ShopUpdateDto(
    val shop_name: String? = null,
    val address: String? = null,
    val village_or_town: String? = null,
    val pin_code: String? = null,
    val home_delivery_available: Boolean? = null,
    val store_pickup_available: Boolean? = null,
    val conversation_language: String? = null,
    val preferred_voice_gender: String? = null
)

@JsonClass(generateAdapter = true)
data class ProductDto(
    val id: Long,
    val shop_id: Long,
    val name: String,
    val category_name: String = "Grocery",
    val price: Double,
    val unit: String = "kg",
    val quantity: Double = 0.0,
    val low_stock_threshold: Double = 5.0,
    val verification_status: String = "ESTIMATED"
)

@JsonClass(generateAdapter = true)
data class ProductCreateDto(
    val name: String,
    val category_name: String = "Grocery",
    val price: Double,
    val unit: String = "kg",
    val quantity: Double,
    val low_stock_threshold: Double = 5.0,
    val verification_status: String = "ESTIMATED"
)

@JsonClass(generateAdapter = true)
data class ProductUpdateDto(
    val name: String? = null,
    val category_name: String? = null,
    val price: Double? = null,
    val unit: String? = null,
    val quantity: Double? = null,
    val low_stock_threshold: Double? = null,
    val verification_status: String? = null
)

@JsonClass(generateAdapter = true)
data class StockAdjustDto(
    val product_id: Long,
    val new_quantity: Double,
    val mark_verified: Boolean = false,
    val source: String = "MANUAL",
    val confirmed_by_user: Boolean = true,
    val note: String = ""
)

@JsonClass(generateAdapter = true)
data class AuditLogDto(
    val id: Long,
    val product_id: Long,
    val delta_quantity: Double,
    val previous_quantity: Double,
    val new_quantity: Double,
    val source: String,
    val confirmed_by_user: Boolean = true,
    val note: String = "",
    val created_at: String = ""
)

@JsonClass(generateAdapter = true)
data class CustomerDto(
    val id: Long,
    val name: String,
    val phone: String,
    val total_spent: Double = 0.0,
    val order_count: Int = 0,
    val last_order_at: String? = null
)

@JsonClass(generateAdapter = true)
data class OrderItemCreateDto(
    val product_id: Long,
    val quantity: Double
)

@JsonClass(generateAdapter = true)
data class OrderCreateDto(
    val customer_name: String,
    val customer_phone: String,
    val is_home_delivery: Boolean = false,
    val delivery_address: String = "",
    val pickup_time: String = "",
    val language_code: String = "hi-Latn",
    val items: List<OrderItemCreateDto>
)

@JsonClass(generateAdapter = true)
data class OrderItemDto(
    val id: Long,
    val product_id: Long,
    val product_name: String,
    val unit: String,
    val quantity: Double,
    val unit_price: Double,
    val line_total: Double
)

@JsonClass(generateAdapter = true)
data class OrderDto(
    val id: Long,
    val shop_id: Long,
    val customer_id: Long,
    val customer_name: String = "",
    val customer_phone: String = "",
    val status: String,
    val is_home_delivery: Boolean = false,
    val delivery_address: String = "",
    val pickup_time: String = "",
    val total_amount: Double = 0.0,
    val requires_approval: Boolean = false,
    val stock_warning: String = "",
    val whatsapp_status: String = "pending",
    val confirmation_call_status: String = "not_requested",
    val created_at: String = "",
    val items: List<OrderItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OrderStatusUpdateDto(val status: String)

@JsonClass(generateAdapter = true)
data class OrderCancelDto(val reason: String = "")

@JsonClass(generateAdapter = true)
data class AssistantRequest(
    val shop_id: Long,
    val mode: String,
    val message: String,
    val preferred_language: String,
    val voice_gender: String
)

@JsonClass(generateAdapter = true)
data class AssistantResponse(
    val reply_text: String,
    val detected_language: String,
    val intent: String,
    val requires_confirmation: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AssistantShopContextDto(
    val shop_name: String,
    val village_or_town: String,
    val opening_hour: String,
    val closing_hour: String,
    val home_delivery_available: Boolean,
    val store_pickup_available: Boolean
)

@JsonClass(generateAdapter = true)
data class AssistantProductDto(
    val id: Long,
    val name: String,
    val price: Double,
    val unit: String,
    val quantity: Double,
    val verification_status: String
)

@JsonClass(generateAdapter = true)
data class AssistantTranscriptTurnDto(
    val role: String,
    val text: String
)

@JsonClass(generateAdapter = true)
data class AssistantTurnRequest(
    val mode: String,
    val user_role: String = "CUSTOMER",
    val user_message: String,
    val preferred_language_code: String,
    val shop: AssistantShopContextDto? = null,
    val products: List<AssistantProductDto> = emptyList(),
    val recent_transcript: List<AssistantTranscriptTurnDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ProposedStockUpdateDto(
    val product_id: Long,
    val product_name: String,
    val action: String,
    val quantity: Double,
    val unit: String,
    val is_ambiguous: Boolean,
    val note: String
)

@JsonClass(generateAdapter = true)
data class ProposedOrderItemDto(
    val product_id: Long,
    val product_name: String,
    val unit: String,
    val quantity: Double,
    val unit_price: Double
)

@JsonClass(generateAdapter = true)
data class ProposedOrderDraftDto(
    val customer_name: String = "",
    val customer_phone: String = "",
    val is_home_delivery: Boolean = false,
    val delivery_address: String = "",
    val pickup_time: String = "",
    val ready_for_confirmation: Boolean = false,
    val items: List<ProposedOrderItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AssistantTurnResponse(
    val reply_text: String,
    val detected_language_code: String,
    val intent: String,
    val is_code_mixed: Boolean = false,
    val proposed_stock_update: ProposedStockUpdateDto? = null,
    val proposed_order_draft: ProposedOrderDraftDto? = null
)

interface ApniDukanApi {
    @GET("api/v1/health")
    suspend fun checkHealth(): HealthResponse

    @POST("api/v1/auth/owner/register")
    suspend fun registerOwner(@Body body: OwnerRegisterRequestDto): TokenResponse

    @POST("api/v1/auth/owner/login")
    suspend fun loginOwner(@Body body: LoginRequest): TokenResponse

    @POST("api/v1/auth/customer/register")
    suspend fun registerCustomer(@Body body: CustomerRegisterRequestDto): TokenResponse

    @POST("api/v1/auth/customer/login")
    suspend fun loginCustomer(@Body body: LoginRequest): TokenResponse

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): TokenResponse

    @GET("api/v1/auth/me")
    suspend fun getMe(): UserMeDto

    @GET("api/v1/shops")
    suspend fun listPublicShops(): List<ShopPublicDto>

    @GET("api/v1/shops/me")
    suspend fun getMyShop(): ShopDetailDto

    @PATCH("api/v1/shops/me")
    suspend fun updateMyShop(@Body body: ShopUpdateDto): ShopDetailDto

    @GET("api/v1/products")
    suspend fun listProducts(@Query("q") query: String = ""): List<ProductDto>

    @POST("api/v1/products")
    suspend fun createProduct(@Body body: ProductCreateDto): ProductDto

    @PATCH("api/v1/products/{productId}")
    suspend fun updateProduct(@Path("productId") productId: Long, @Body body: ProductUpdateDto): ProductDto

    @DELETE("api/v1/products/{productId}")
    suspend fun deleteProduct(@Path("productId") productId: Long): Response<Unit>

    @POST("api/v1/inventory/adjust")
    suspend fun adjustStock(@Body body: StockAdjustDto): Map<String, Any>

    @GET("api/v1/inventory/audit-log")
    suspend fun getAuditLog(): List<AuditLogDto>

    @GET("api/v1/customers")
    suspend fun listCustomers(): List<CustomerDto>

    @GET("api/v1/orders")
    suspend fun listOrders(): List<OrderDto>

    @GET("api/v1/orders/{orderId}")
    suspend fun getOrder(@Path("orderId") orderId: Long): OrderDto

    @POST("api/v1/orders")
    suspend fun createOrder(@Body body: OrderCreateDto): OrderDto

    @POST("api/v1/orders/{orderId}/cancel")
    suspend fun cancelOrder(@Path("orderId") orderId: Long, @Body body: OrderCancelDto = OrderCancelDto()): OrderDto

    @PATCH("api/v1/orders/{orderId}/status")
    suspend fun updateOrderStatus(@Path("orderId") orderId: Long, @Body body: OrderStatusUpdateDto): OrderDto

    @POST("api/v1/assistant/chat")
    suspend fun assistantChat(@Body body: AssistantRequest): AssistantResponse

    @POST("api/v1/assistant/turn")
    suspend fun assistantTurn(@Body body: AssistantTurnRequest): AssistantTurnResponse

    @GET("api/v1/languages")
    suspend fun getLanguages(@Query("include_voices") includeVoices: Boolean = true): List<Map<String, Any>>
}

object RetrofitClient {
    fun build(baseUrl: String, tokenProvider: () -> String): ApniDukanApi {
        val raw = baseUrl.trim().ifBlank { DEFAULT_BACKEND_URL }
        val normalized = if (raw.endsWith("/")) raw else "$raw/"
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val token = tokenProvider()
                val reqBuilder = chain.request().newBuilder()
                if (token.isNotBlank()) {
                    reqBuilder.addHeader("Authorization", "Bearer $token")
                }
                chain.proceed(reqBuilder.build())
            }
            .addInterceptor(logging)
            .build()

        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(ApniDukanApi::class.java)
    }
}
