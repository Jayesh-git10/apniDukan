package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.locale.LanguageRegistry
import com.example.core.locale.VoiceGender
import com.example.data.ai.ProposedOrderDraft
import com.example.data.ai.ProposedStockUpdate
import com.example.data.ai.SarvamAssistantEngine
import com.example.data.ai.SpeechStatus
import com.example.data.ai.VoiceSpeechManager
import com.example.data.local.AiLogEntity
import com.example.data.local.ApniDukanDatabase
import com.example.data.local.CustomerEntity
import com.example.data.local.InventorySource
import com.example.data.local.InventoryTransactionEntity
import com.example.data.local.OrderStatus
import com.example.data.local.OrderWithItems
import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.BackendMode
import com.example.data.prefs.UserPrefs
import com.example.data.repository.RepoResult
import com.example.data.repository.ShopRepository
import com.example.data.repository.formatQty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "ApniDukanVM"

data class ChatMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val detectedLanguage: String? = null,
    val isCodeMixed: Boolean = false
)

data class BackendHealthUi(
    val checking: Boolean = false,
    val message: String? = null,
    val isSuccess: Boolean = false,
    val integrations: Map<String, String> = emptyMap()
)

data class VoiceUiState(
    val mode: String = "SHOPKEEPER", // "SHOPKEEPER" or "CUSTOMER"
    val isProcessing: Boolean = false,
    val error: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val pendingStockUpdate: ProposedStockUpdate? = null,
    val pendingOrderDraft: ProposedOrderDraft? = null,
    val lastWhatsAppPreview: String? = null
)

data class ApniDukanDataState(
    val prefs: UserPrefs = UserPrefs(),
    val shop: ShopEntity? = null,
    val products: List<ProductEntity> = emptyList(),
    val transactions: List<InventoryTransactionEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val orders: List<OrderWithItems> = emptyList(),
    val aiLogs: List<AiLogEntity> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class ApniDukanViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsStore = AppPreferences(application)
    private val db = ApniDukanDatabase.getInstance(application)
    private val repo = ShopRepository(db.dao())
    private val sarvamAssistant = SarvamAssistantEngine()
    val speechManager = VoiceSpeechManager(application)

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _authLoading = MutableStateFlow(false)
    val authLoading: StateFlow<Boolean> = _authLoading.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _voiceState = MutableStateFlow(VoiceUiState())
    val voiceState: StateFlow<VoiceUiState> = _voiceState.asStateFlow()

    private val _backendHealth = MutableStateFlow(BackendHealthUi())
    val backendHealth: StateFlow<BackendHealthUi> = _backendHealth.asStateFlow()

    val speechStatus: StateFlow<SpeechStatus> = speechManager.status

    private val prefsFlow = prefsStore.prefsFlow

    val dataState: StateFlow<ApniDukanDataState> = prefsFlow.flatMapLatest { prefs ->
        val shopId = prefs.activeShopId
        if (shopId <= 0L) {
            flowOf(ApniDukanDataState(prefs = prefs))
        } else {
            combine(
                combine(
                    repo.observeShop(shopId),
                    repo.observeProducts(shopId),
                    repo.observeTransactions(shopId)
                ) { shop, products, txs -> Triple(shop, products, txs) },
                combine(
                    repo.observeCustomers(shopId),
                    repo.observeOrders(shopId),
                    repo.observeAiLogs(shopId)
                ) { customers, orders, logs -> Triple(customers, orders, logs) }
            ) { first, second ->
                ApniDukanDataState(
                    prefs = prefs,
                    shop = first.first,
                    products = first.second,
                    transactions = first.third,
                    customers = second.first,
                    orders = second.second,
                    aiLogs = second.third
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ApniDukanDataState()
    )

    private var messageCounter = 1L

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    // --- Language & Voice Preferences ---
    fun selectUiLanguage(code: String, markPicked: Boolean = true) {
        viewModelScope.launch {
            prefsStore.setUiLanguage(code, markPicked)
        }
    }

    fun selectConversationLanguage(code: String) {
        viewModelScope.launch {
            prefsStore.setConversationLanguage(code)
            speechManager.clearNotices()
        }
    }

    fun selectVoiceGender(gender: VoiceGender) {
        viewModelScope.launch {
            prefsStore.setVoiceGender(gender)
        }
    }

    // --- Auth & Shop Profile ---
    fun login(identifier: String, password: String) {
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            when (val res = repo.login(identifier, password)) {
                is RepoResult.Success -> prefsStore.setSession(res.data.userId, res.data.shopId)
                is RepoResult.Error -> _authError.value = res.message
            }
            _authLoading.value = false
        }
    }

    fun register(
        identifier: String,
        password: String,
        confirmPassword: String,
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
    ) {
        if (password != confirmPassword) {
            _authError.value = "Passwords do not match."
            return
        }
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            when (
                val res = repo.registerShopkeeperAndShop(
                    identifier = identifier,
                    password = password,
                    ownerName = ownerName,
                    shopName = shopName,
                    phoneNumber = phoneNumber,
                    address = address,
                    villageOrTown = villageOrTown,
                    pinCode = pinCode,
                    openingHour = openingHour,
                    closingHour = closingHour,
                    homeDelivery = homeDelivery,
                    storePickup = storePickup
                )
            ) {
                is RepoResult.Success -> prefsStore.setSession(res.data.userId, res.data.shopId)
                is RepoResult.Error -> _authError.value = res.message
            }
            _authLoading.value = false
        }
    }

    fun logout() {
        viewModelScope.launch {
            speechManager.stopListening()
            speechManager.stopSpeaking()
            _voiceState.value = VoiceUiState()
            prefsStore.clearSession()
        }
    }

    fun updateShopProfile(shop: ShopEntity) {
        viewModelScope.launch {
            repo.updateShopProfile(shop)
            showMessage("Shop profile updated.")
        }
    }

    // --- Inventory & Starter Catalog ---
    fun addStarterCatalog() {
        val shopId = dataState.value.prefs.activeShopId
        if (shopId <= 0L) return
        viewModelScope.launch {
            val count = repo.seedKiranaStarterCatalog(shopId)
            showMessage(if (count > 0) "$count kirana essentials added!" else "Catalog already has products.")
        }
    }

    fun addProduct(
        name: String,
        category: String,
        price: Double,
        unit: String,
        quantity: Double,
        lowStockThreshold: Double,
        verified: Boolean
    ) {
        val shopId = dataState.value.prefs.activeShopId
        if (shopId <= 0L || name.isBlank()) return
        viewModelScope.launch {
            repo.addProduct(shopId, name, category, price, unit, quantity, lowStockThreshold, verified)
            showMessage("$name added.")
        }
    }

    fun updateProductDetails(product: ProductEntity) {
        viewModelScope.launch {
            repo.updateProduct(product)
            showMessage("${product.name} updated.")
        }
    }

    fun deleteProduct(product: ProductEntity) {
        viewModelScope.launch {
            repo.deleteProduct(product)
            showMessage("${product.name} removed.")
        }
    }

    fun adjustStock(
        productId: Long,
        newQuantity: Double,
        markVerified: Boolean,
        source: String = InventorySource.MANUAL,
        note: String = "Manual stock adjustment"
    ) {
        val shopId = dataState.value.prefs.activeShopId
        if (shopId <= 0L) return
        viewModelScope.launch {
            repo.adjustStock(shopId, productId, newQuantity, markVerified, source, note)
        }
    }

    // --- Orders ---
    fun updateOrderStatus(orderId: Long, status: String) {
        val shopId = dataState.value.prefs.activeShopId
        if (shopId <= 0L) return
        viewModelScope.launch {
            repo.updateOrderStatus(shopId, orderId, status)
            showMessage("Order #$orderId -> ${status.replace('_', ' ')}")
        }
    }

    fun advanceOrderStatus(order: OrderWithItems) {
        val next = OrderStatus.nextStatus(order.order.status, order.order.isHomeDelivery) ?: return
        updateOrderStatus(order.order.id, next)
    }

    // --- Voice AI Assistant ---
    fun setVoiceMode(mode: String) {
        _voiceState.value = _voiceState.value.copy(
            mode = mode,
            pendingStockUpdate = null,
            pendingOrderDraft = null,
            error = null
        )
    }

    fun startVoiceListening() {
        val convLang = dataState.value.prefs.customerConversationLanguage
        val listenLang = if (convLang == LanguageRegistry.AUTO_DETECT_CODE) {
            dataState.value.prefs.shopkeeperUiLanguage
        } else convLang

        speechManager.startListening(listenLang) { transcript ->
            sendAssistantMessage(transcript)
        }
    }

    fun sendAssistantMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        val currentState = dataState.value
        val shopId = currentState.prefs.activeShopId
        if (shopId <= 0L) return

        val userMsg = ChatMessage(id = messageCounter++, isUser = true, text = text)
        _voiceState.value = _voiceState.value.copy(
            messages = _voiceState.value.messages + userMsg,
            isProcessing = true,
            error = null,
            lastWhatsAppPreview = null
        )

        viewModelScope.launch {
            try {
                val historyPairs = _voiceState.value.messages.map {
                    (if (it.isUser) "USER" else "ASSISTANT") to it.text
                }
                val mode = _voiceState.value.mode
                val prefLang = if (mode == "SHOPKEEPER" && currentState.prefs.customerConversationLanguage == LanguageRegistry.AUTO_DETECT_CODE) {
                    currentState.prefs.shopkeeperUiLanguage
                } else {
                    currentState.prefs.customerConversationLanguage
                }

                val outcome = sarvamAssistant.processTurn(
                    backendBaseUrl = currentState.prefs.backendBaseUrl,
                    jwtToken = currentState.prefs.jwtToken,
                    mode = mode,
                    userMessage = text,
                    preferredLanguageCode = prefLang,
                    shop = currentState.shop,
                    products = currentState.products,
                    recentTranscript = historyPairs
                )

                val aiMsg = ChatMessage(
                    id = messageCounter++,
                    isUser = false,
                    text = outcome.replyText,
                    detectedLanguage = outcome.detectedLanguageCode,
                    isCodeMixed = outcome.isCodeMixed
                )
                _voiceState.value = _voiceState.value.copy(
                    messages = _voiceState.value.messages + aiMsg,
                    isProcessing = false,
                    pendingStockUpdate = outcome.proposedStockUpdate,
                    pendingOrderDraft = outcome.proposedOrderDraft
                )
                repo.logAiTurn(shopId, mode, outcome.detectedLanguageCode, text, outcome.replyText)
                speechManager.speak(
                    text = outcome.replyText,
                    languageCode = outcome.detectedLanguageCode,
                    gender = currentState.prefs.voiceGender
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Sarvam request timed out", e)
                _voiceState.value = _voiceState.value.copy(
                    isProcessing = false,
                    error = "Sarvam AI response timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Sarvam assistant failed", e)
                _voiceState.value = _voiceState.value.copy(
                    isProcessing = false,
                    error = e.localizedMessage ?: "Sarvam AI error. Check Backend Sync URL and SARVAM_API_KEY in backend/.env."
                )
            }
        }
    }

    fun confirmPendingStockUpdate() {
        val pending = _voiceState.value.pendingStockUpdate ?: return
        val shopId = dataState.value.prefs.activeShopId
        viewModelScope.launch {
            val product = dataState.value.products.firstOrNull { it.id == pending.productId }
            if (product != null) {
                val newQty = when (pending.action) {
                    "ADD" -> product.quantity + pending.quantity
                    "REMOVE" -> (product.quantity - pending.quantity).coerceAtLeast(0.0)
                    else -> pending.quantity
                }
                repo.adjustStock(
                    shopId = shopId,
                    productId = product.id,
                    newQuantity = newQty,
                    markVerified = false,
                    source = InventorySource.VOICE,
                    note = "Voice update: ${pending.note}"
                )
                showMessage("${product.name}: ${formatQty(newQty)} ${product.unit}")
            }
            _voiceState.value = _voiceState.value.copy(pendingStockUpdate = null)
        }
    }

    fun dismissPendingStockUpdate() {
        _voiceState.value = _voiceState.value.copy(pendingStockUpdate = null)
    }

    fun confirmPendingOrder(
        customerName: String,
        customerPhone: String,
        isHomeDelivery: Boolean,
        deliveryAddress: String,
        pickupTime: String
    ) {
        val draft = _voiceState.value.pendingOrderDraft ?: return
        val shop = dataState.value.shop ?: return
        val lang = _voiceState.value.messages.lastOrNull { !it.isUser }?.detectedLanguage
            ?: dataState.value.prefs.customerConversationLanguage
        viewModelScope.launch {
            when (
                val res = repo.confirmAndCreateOrder(
                    shop = shop,
                    customerName = customerName,
                    customerPhone = customerPhone,
                    proposedItems = draft.items,
                    isHomeDelivery = isHomeDelivery,
                    deliveryAddress = deliveryAddress,
                    pickupTime = pickupTime,
                    languageCode = lang
                )
            ) {
                is RepoResult.Success -> {
                    val createdOrder = dataState.value.orders.firstOrNull { it.order.id == res.data }
                    val waPreview = createdOrder?.order?.whatsappConfirmationText
                        ?: "Order #${res.data} confirmed for $customerName."
                    _voiceState.value = _voiceState.value.copy(
                        pendingOrderDraft = null,
                        lastWhatsAppPreview = waPreview
                    )
                    showMessage("Order #${res.data} created!")
                }
                is RepoResult.Error -> {
                    _voiceState.value = _voiceState.value.copy(error = res.message)
                }
            }
        }
    }

    fun dismissPendingOrder() {
        _voiceState.value = _voiceState.value.copy(pendingOrderDraft = null)
    }

    // --- Backend Sync Config ---
    fun saveBackendConfig(mode: BackendMode, url: String) {
        viewModelScope.launch {
            prefsStore.setBackendConfig(mode, url)
            showMessage("Sync mode saved: ${mode.key}")
        }
    }

    fun testBackendConnection(url: String) {
        viewModelScope.launch {
            _backendHealth.value = BackendHealthUi(checking = true)
            when (val res = repo.checkBackendHealth(url)) {
                is RepoResult.Success -> _backendHealth.value = BackendHealthUi(
                    checking = false,
                    isSuccess = true,
                    message = "Connected to ${res.data.app ?: "ApniDukan API"} (${res.data.status})",
                    integrations = res.data.integrations
                )
                is RepoResult.Error -> _backendHealth.value = BackendHealthUi(
                    checking = false,
                    isSuccess = false,
                    message = res.message
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        speechManager.release()
    }
}
