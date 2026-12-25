package com.example.data.remote

import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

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
data class TokenResponse(val access_token: String, val token_type: String = "bearer", val shop_id: Long? = null)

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

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): TokenResponse

    @POST("api/v1/assistant/chat")
    suspend fun assistantChat(@Body body: AssistantRequest): AssistantResponse

    @POST("api/v1/assistant/turn")
    suspend fun assistantTurn(@Body body: AssistantTurnRequest): AssistantTurnResponse

    @GET("api/v1/languages")
    suspend fun getLanguages(@Query("include_voices") includeVoices: Boolean = true): List<Map<String, Any>>
}

object RetrofitClient {
    fun build(baseUrl: String, tokenProvider: () -> String): ApniDukanApi {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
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
