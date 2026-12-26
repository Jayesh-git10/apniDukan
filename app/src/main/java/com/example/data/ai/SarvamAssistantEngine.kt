package com.example.data.ai

import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.remote.AssistantProductDto
import com.example.data.remote.AssistantShopContextDto
import com.example.data.remote.AssistantTranscriptTurnDto
import com.example.data.remote.AssistantTurnRequest
import com.example.data.remote.RetrofitClient
import com.example.data.repository.ProposedOrderItem
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException

private const val DEFAULT_BACKEND_URL = "http://127.0.0.1:8000"
private const val TURN_TIMEOUT_MS = 40_000L

data class ProposedStockUpdate(
    val productId: Long,
    val productName: String,
    val action: String, // "ADD", "REMOVE", "SET"
    val quantity: Double,
    val unit: String,
    val isAmbiguous: Boolean,
    val note: String
)

data class ProposedOrderDraft(
    val customerName: String,
    val customerPhone: String,
    val isHomeDelivery: Boolean,
    val deliveryAddress: String,
    val pickupTime: String,
    val readyForConfirmation: Boolean,
    val items: List<ProposedOrderItem>
)

data class AiAssistantOutcome(
    val replyText: String,
    val detectedLanguageCode: String,
    val intent: String,
    val isCodeMixed: Boolean,
    val proposedStockUpdate: ProposedStockUpdate? = null,
    val proposedOrderDraft: ProposedOrderDraft? = null
)

/**
 * Sarvam AI (sarvam-105b-conversations / sarvam-105b) reasoning & structured tool-calling engine
 * routed through the ApniDukan FastAPI backend (so SARVAM_API_KEY stays strictly in backend/.env).
 */
class SarvamAssistantEngine {

    suspend fun processTurn(
        backendBaseUrl: String,
        jwtToken: String,
        userRole: String,
        mode: String, // "SHOPKEEPER" or "CUSTOMER"
        userMessage: String,
        preferredLanguageCode: String,
        shop: ShopEntity?,
        products: List<ProductEntity>,
        recentTranscript: List<Pair<String, String>>
    ): AiAssistantOutcome {
        val effectiveUrl = backendBaseUrl.trim().ifBlank { DEFAULT_BACKEND_URL }
        if (!effectiveUrl.startsWith("http://") && !effectiveUrl.startsWith("https://")) {
            throw IllegalStateException("Invalid Backend URL '$effectiveUrl'. Set a valid http:// or https:// URL in Settings → Backend Sync.")
        }

        val api = RetrofitClient.build(effectiveUrl) { jwtToken }
        val request = AssistantTurnRequest(
            mode = mode,
            user_role = userRole,
            user_message = userMessage,
            preferred_language_code = preferredLanguageCode,
            shop = shop?.let {
                AssistantShopContextDto(
                    shop_name = it.shopName,
                    village_or_town = it.villageOrTown,
                    opening_hour = it.openingHour,
                    closing_hour = it.closingHour,
                    home_delivery_available = it.homeDeliveryAvailable,
                    store_pickup_available = it.storePickupAvailable
                )
            },
            products = products.map {
                AssistantProductDto(
                    id = it.id,
                    name = it.name,
                    price = it.price,
                    unit = it.unit,
                    quantity = it.quantity,
                    verification_status = it.verificationStatus
                )
            },
            recent_transcript = recentTranscript.takeLast(6).map { (role, text) ->
                AssistantTranscriptTurnDto(role = role, text = text)
            }
        )

        val response = try {
            withTimeout(TURN_TIMEOUT_MS) {
                api.assistantTurn(request)
            }
        } catch (e: HttpException) {
            val detail = parseHttpErrorDetail(e)
            throw IllegalStateException(detail ?: "Sarvam backend returned HTTP ${e.code()}.")
        } catch (e: IOException) {
            throw IllegalStateException(
                "Cannot reach Sarvam backend at $effectiveUrl. Start uvicorn and run 'adb reverse tcp:8000 tcp:8000' (or check Settings → Backend Sync)."
            )
        }

        val proposedStock = response.proposed_stock_update?.let { s ->
            ProposedStockUpdate(
                productId = s.product_id,
                productName = s.product_name,
                action = s.action,
                quantity = s.quantity,
                unit = s.unit,
                isAmbiguous = s.is_ambiguous,
                note = s.note
            )
        }

        val proposedOrder = response.proposed_order_draft?.let { d ->
            ProposedOrderDraft(
                customerName = d.customer_name,
                customerPhone = d.customer_phone,
                isHomeDelivery = d.is_home_delivery,
                deliveryAddress = d.delivery_address,
                pickupTime = d.pickup_time,
                readyForConfirmation = d.ready_for_confirmation,
                items = d.items.map { item ->
                    ProposedOrderItem(
                        productId = item.product_id,
                        productName = item.product_name,
                        unit = item.unit,
                        quantity = item.quantity,
                        unitPrice = item.unit_price
                    )
                }
            )
        }

        return AiAssistantOutcome(
            replyText = response.reply_text,
            detectedLanguageCode = response.detected_language_code,
            intent = response.intent,
            isCodeMixed = response.is_code_mixed,
            proposedStockUpdate = proposedStock,
            proposedOrderDraft = proposedOrder
        )
    }

    private fun parseHttpErrorDetail(e: HttpException): String? {
        return try {
            val raw = e.response()?.errorBody()?.string().orEmpty()
            if (raw.isBlank()) null else JSONObject(raw).optString("detail").ifBlank { raw }
        } catch (_: Exception) {
            null
        }
    }
}
