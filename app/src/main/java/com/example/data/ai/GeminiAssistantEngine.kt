package com.example.data.ai

import android.util.Log
import com.example.core.locale.LanguageRegistry
import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.repository.ProposedOrderItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAssistant"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand",
    "resource exhausted", "resource_exhausted",
    "quota", "rate limit", "too many requests", "deadline exceeded"
)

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
 * Gemini reasoning & structured tool-calling engine powered by Firebase AI Logic (no API key in APK).
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic split-timeout failover to
 * gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
class GeminiAssistantEngine {

    private val responseSchema = Schema.obj(
        properties = mapOf(
            "replyText" to Schema.string(
                description = "Friendly spoken response matching the customer/shopkeeper language and code-switching style (never silently switch to English)."
            ),
            "detectedLanguageCode" to Schema.string(
                description = "Detected BCP/app language code from: hi-Latn, hi, bn, mr, gu, ta, te, kn, ml, pa, or, as, ur, en"
            ),
            "isCodeMixed" to Schema.boolean(
                description = "True if the user mixed English with a regional Indian language (e.g. Hinglish, Marathi-English, Tanglish)."
            ),
            "intent" to Schema.enumeration(
                values = listOf("STOCK_UPDATE", "INVENTORY_QUERY", "ORDER_FLOW", "ORDER_READY", "GENERAL_HELP"),
                description = "High-level intent parsed from the utterance."
            ),
            "stockProductId" to Schema.integer(description = "Matching product ID if STOCK_UPDATE, else 0", nullable = true),
            "stockAction" to Schema.enumeration(
                values = listOf("NONE", "ADD", "REMOVE", "SET"),
                description = "Action for stock update."
            ),
            "stockQuantity" to Schema.double(description = "Quantity to add, remove, or set", nullable = true),
            "stockAmbiguous" to Schema.boolean(description = "True if product name, unit, or quantity is ambiguous and needs shopkeeper clarification."),
            "stockNote" to Schema.string(description = "Short human-readable explanation of the update", nullable = true),
            "customerName" to Schema.string(description = "Extracted customer name if provided", nullable = true),
            "customerPhone" to Schema.string(description = "Extracted customer phone if provided", nullable = true),
            "isHomeDelivery" to Schema.boolean(description = "True for home delivery, false for store pickup"),
            "deliveryAddress" to Schema.string(description = "Delivery address if provided", nullable = true),
            "pickupTime" to Schema.string(description = "Preferred pickup time in HH:MM 24-hour format if mentioned", nullable = true),
            "orderReadyForConfirmation" to Schema.boolean(description = "True only when all required items, quantities, phone, and delivery/pickup choice are known and ready for explicit confirmation."),
            "orderItems" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "productId" to Schema.integer(description = "Exact productId from shop catalog"),
                        "productName" to Schema.string(description = "Exact product name from shop catalog"),
                        "quantity" to Schema.double(description = "Requested quantity"),
                        "unit" to Schema.string(description = "Unit from catalog"),
                        "unitPrice" to Schema.double(description = "Price per unit from catalog")
                    )
                ),
                description = "List of matched order items from the shop catalog."
            )
        )
    )

    private fun buildModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = responseSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    """
                    You are ApniDukan ("Aapki Dukaan, Aapka AI Assistant"), a voice-first AI employee for Indian kirana shops.
                    Multilingual Rules:
                    - Supported languages: hi-Latn (Hinglish), hi (Hindi), bn (Bengali), mr (Marathi), gu (Gujarati), ta (Tamil), te (Telugu), kn (Kannada), ml (Malayalam), pa (Punjabi), or (Odia), as (Assamese), ur (Urdu), en (English).
                    - Detect the user's actual language reliably. Support natural code-switching (e.g., Hindi-English, Marathi-English, Tanglish).
                    - Reply strictly in the same language and style the user used (or the requested conversation language if specified). NEVER silently switch to English when a regional-language response is possible.
                    - Keep spoken replies concise, warm, clear, and respectful ("ji" / polite regional tone).

                    Shopkeeper Stock Update Safety Rules:
                    - Convert natural stock commands (e.g., "10 kilo aata aaya hai", "5 Maggi bik gayi", "tel ka stock 10 litre kar do") into STOCK_UPDATE with exact productId from the catalog.
                    - If multiple products match or quantity/unit is unclear, set stockAmbiguous = true and ask for clarification.
                    - NEVER invent products not in the catalog.

                    Customer 17-Step Ordering Safety Rules:
                    - Parse requested products strictly against the shop catalog, report exact prices, and note ESTIMATED vs VERIFIED stock.
                    - Ask for missing quantities, customer name, and phone number.
                    - Check shop home delivery availability: if available offer delivery or store pickup; if unavailable offer store pickup only.
                    - Ask for preferred pickup time for pickup orders and verify it falls inside shop opening/closing hours.
                    - Warn politely if stock is insufficient or only ESTIMATED (needs shopkeeper approval).
                    - Set orderReadyForConfirmation = true ONLY when products, quantities, customer phone, and delivery/pickup option are known. Read back the full bill summary and explicitly ask for confirmation. Never say the order is placed yet.
                    """.trimIndent()
                )
            }
        )

    private val primaryModel by lazy { buildModel("gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackModel by lazy { buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary Gemini hit transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun processTurn(
        mode: String, // "SHOPKEEPER" or "CUSTOMER"
        userMessage: String,
        preferredLanguageCode: String,
        shop: ShopEntity?,
        products: List<ProductEntity>,
        recentTranscript: List<Pair<String, String>>
    ): AiAssistantOutcome {
        val catalogText = if (products.isEmpty()) {
            "Catalog is currently empty."
        } else {
            products.joinToString("\n") {
                "- id=${it.id} | name=${it.name} | price=Rs.${it.price}/${it.unit} | stock=${it.quantity} ${it.unit} | status=${it.verificationStatus}"
            }
        }
        val shopInfo = if (shop != null) {
            "Shop: ${shop.shopName}, Town: ${shop.villageOrTown}, Hours: ${shop.openingHour}-${shop.closingHour}, HomeDelivery: ${shop.homeDeliveryAvailable}, StorePickup: ${shop.storePickupAvailable}"
        } else {
            "Shop profile unavailable."
        }
        val historyBlock = recentTranscript.takeLast(6).joinToString("\n") { (role, text) ->
            "$role: $text"
        }
        val langInstruction = if (preferredLanguageCode == LanguageRegistry.AUTO_DETECT_CODE) {
            "AUTO-DETECT the user's language and reply in the exact same language/script."
        } else {
            val spec = LanguageRegistry.findByCode(preferredLanguageCode)
            "Preferred reply language: ${spec.englishName} (${spec.code}). Keep code-mixed words natural if user mixes languages."
        }

        val prompt = """
            MODE: $mode
            $langInstruction
            $shopInfo

            SHOP CATALOG:
            $catalogText

            RECENT CONVERSATION:
            $historyBlock

            LATEST USER MESSAGE:
            $userMessage
        """.trimIndent()

        val rawJson = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        val json = JSONObject(rawJson)
        val replyText = json.optString("replyText").ifBlank { "Please repeat that." }
        val detectedLang = json.optString("detectedLanguageCode", preferredLanguageCode).ifBlank { "hi-Latn" }
        val isCodeMixed = json.optBoolean("isCodeMixed", false)
        val intent = json.optString("intent", "GENERAL_HELP")

        val stockAction = json.optString("stockAction", "NONE")
        val stockProductId = json.optLong("stockProductId", 0L)
        val stockQty = json.optDouble("stockQuantity", 0.0)
        val stockAmbiguous = json.optBoolean("stockAmbiguous", false)
        val stockNote = json.optString("stockNote", "")
        val matchedProduct = products.firstOrNull { it.id == stockProductId }

        val proposedStock = if (intent == "STOCK_UPDATE" && stockAction != "NONE" && matchedProduct != null) {
            ProposedStockUpdate(
                productId = matchedProduct.id,
                productName = matchedProduct.name,
                action = stockAction,
                quantity = stockQty.coerceAtLeast(0.0),
                unit = matchedProduct.unit,
                isAmbiguous = stockAmbiguous,
                note = stockNote.ifBlank { "$stockAction $stockQty ${matchedProduct.unit}" }
            )
        } else null

        val itemsArray = json.optJSONArray("orderItems")
        val parsedItems = mutableListOf<ProposedOrderItem>()
        if (itemsArray != null) {
            for (i in 0 until itemsArray.length()) {
                val obj = itemsArray.optJSONObject(i) ?: continue
                val pid = obj.optLong("productId", 0L)
                val catalogProd = products.firstOrNull { it.id == pid } ?: continue
                val qty = obj.optDouble("quantity", 0.0)
                if (qty > 0.0) {
                    parsedItems.add(
                        ProposedOrderItem(
                            productId = catalogProd.id,
                            productName = catalogProd.name,
                            unit = catalogProd.unit,
                            quantity = qty,
                            unitPrice = catalogProd.price // Always trust catalog price, never LLM output!
                        )
                    )
                }
            }
        }

        val proposedOrder = if (mode == "CUSTOMER" && parsedItems.isNotEmpty()) {
            ProposedOrderDraft(
                customerName = json.optString("customerName", ""),
                customerPhone = json.optString("customerPhone", ""),
                isHomeDelivery = json.optBoolean("isHomeDelivery", shop?.homeDeliveryAvailable ?: false),
                deliveryAddress = json.optString("deliveryAddress", ""),
                pickupTime = json.optString("pickupTime", ""),
                readyForConfirmation = json.optBoolean("orderReadyForConfirmation", false),
                items = parsedItems
            )
        } else null

        return AiAssistantOutcome(
            replyText = replyText,
            detectedLanguageCode = detectedLang,
            intent = intent,
            isCodeMixed = isCodeMixed,
            proposedStockUpdate = proposedStock,
            proposedOrderDraft = proposedOrder
        )
    }
}
