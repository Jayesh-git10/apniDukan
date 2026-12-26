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
import com.example.data.local.CustomerEntity
import com.example.data.local.InventorySource
import com.example.data.local.InventoryTransactionEntity
import com.example.data.local.OrderStatus
import com.example.data.local.OrderWithItems
import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.local.UserRole
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.BackendMode
import com.example.data.prefs.UserPrefs
import com.example.data.remote.ShopPublicDto
import com.example.data.repository.AuthSessionResult
import com.example.data.repository.ProposedOrderItem
import com.example.data.repository.RepoResult
import com.example.data.repository.ShopRepository
import com.example.data.repository.formatQty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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

private data class LiveShopCache(
    val shop: ShopEntity? = null,
    val products: List<ProductEntity> = emptyList(),
    val transactions: List<InventoryTransactionEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val orders: List<OrderWithItems> = emptyList(),
    val aiLogs: List<AiLogEntity> = emptyList()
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

class ApniDukanViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsStore = AppPreferences(application)
    private val repo = ShopRepository()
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

    private val _availableShops = MutableStateFlow<List<ShopPublicDto>>(emptyList())
    val availableShops: StateFlow<List<ShopPublicDto>> = _availableShops.asStateFlow()

    private val _cartItems = MutableStateFlow<Map<Long, Double>>(emptyMap())
    val cartItems: StateFlow<Map<Long, Double>> = _cartItems.asStateFlow()

    private val _liveCache = MutableStateFlow(LiveShopCache())

    val speechStatus: StateFlow<SpeechStatus> = speechManager.status

    val dataState: StateFlow<ApniDukanDataState> = combine(
        prefsStore.prefsFlow,
        _liveCache
    ) { prefs, cache ->
        ApniDukanDataState(
            prefs = prefs,
            shop = cache.shop,
            products = cache.products,
            transactions = cache.transactions,
            customers = cache.customers,
            orders = cache.orders,
            aiLogs = cache.aiLogs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ApniDukanDataState()
    )

    private var messageCounter = 1L

    init {
        // Automatically sync live backend state whenever a valid JWT session is loaded or restored.
        viewModelScope.launch {
            prefsStore.prefsFlow
                .map { Triple(it.backendBaseUrl, it.jwtToken, it.userRole) }
                .distinctUntilChanged()
                .collect { (url, token, role) ->
                    if (token.isNotBlank()) {
                        if (role == UserRole.CUSTOMER && _voiceState.value.mode != "CUSTOMER") {
                            _voiceState.value = _voiceState.value.copy(mode = "CUSTOMER", pendingStockUpdate = null)
                        }
                        syncFromBackend(url, token, role)
                    } else {
                        _liveCache.value = LiveShopCache()
                        _cartItems.value = emptyMap()
                    }
                }
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    private fun handleAuthOrPermissionFailure(err: RepoResult.Error, fallbackToast: Boolean = true) {
        if (err.httpCode == 401) {
            viewModelScope.launch {
                prefsStore.clearSession()
                _liveCache.value = LiveShopCache()
                _cartItems.value = emptyMap()
            }
            showMessage("Session expired. Please log in again.")
        } else if (fallbackToast) {
            showMessage(err.message)
        }
    }

    // --- Backend Sync ---
    fun refreshPublicShops() {
        val url = dataState.value.prefs.backendBaseUrl
        viewModelScope.launch {
            when (val res = repo.fetchPublicShops(url)) {
                is RepoResult.Success -> _availableShops.value = res.data
                is RepoResult.Error -> _authError.value = res.message
            }
        }
    }

    fun refreshData() {
        val prefs = dataState.value.prefs
        if (prefs.jwtToken.isBlank()) return
        viewModelScope.launch {
            syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole, announce = true)
        }
    }

    private suspend fun syncFromBackend(
        baseUrl: String,
        jwtToken: String,
        role: String,
        announce: Boolean = false
    ) {
        when (val res = repo.fetchShopSnapshot(baseUrl, jwtToken, role)) {
            is RepoResult.Success -> {
                val snap = res.data
                _liveCache.value = _liveCache.value.copy(
                    shop = snap.shop,
                    products = snap.products,
                    orders = snap.orders,
                    transactions = snap.transactions,
                    customers = snap.customers
                )
                if (announce) showMessage("Synced latest data from server.")
            }
            is RepoResult.Error -> {
                handleAuthOrPermissionFailure(res, fallbackToast = announce)
            }
        }
    }

    // --- Language & Voice Preferences ---
    fun selectUiLanguage(code: String, markPicked: Boolean = true) {
        viewModelScope.launch { prefsStore.setUiLanguage(code, markPicked) }
    }

    fun selectConversationLanguage(code: String) {
        viewModelScope.launch {
            prefsStore.setConversationLanguage(code)
            speechManager.clearNotices()
        }
    }

    fun selectVoiceGender(gender: VoiceGender) {
        viewModelScope.launch { prefsStore.setVoiceGender(gender) }
    }

    private fun isShopOwner(): Boolean = dataState.value.prefs.userRole == UserRole.SHOP_OWNER

    // --- Separate Backend JWT Auth Flows ---
    private suspend fun applySession(session: AuthSessionResult) {
        _liveCache.value = LiveShopCache()
        _cartItems.value = emptyMap()
        _voiceState.value = VoiceUiState(
            mode = if (session.role == UserRole.SHOP_OWNER) "SHOPKEEPER" else "CUSTOMER"
        )
        prefsStore.setSession(
            userId = session.userId,
            shopId = session.shopId,
            role = session.role,
            userName = session.userName,
            userPhone = session.phone,
            identifier = session.identifier,
            jwtToken = session.accessToken
        )
        syncFromBackend(dataState.value.prefs.backendBaseUrl, session.accessToken, session.role)
    }

    fun loginOwner(identifier: String, password: String) {
        val url = dataState.value.prefs.backendBaseUrl
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            when (val res = repo.loginOwner(url, identifier, password)) {
                is RepoResult.Success -> applySession(res.data)
                is RepoResult.Error -> _authError.value = res.message
            }
            _authLoading.value = false
        }
    }

    fun registerOwner(
        identifier: String,
        password: String,
        confirmPassword: String,
        ownerName: String,
        shopName: String,
        phoneNumber: String,
        address: String,
        villageOrTown: String,
        pinCode: String,
        homeDelivery: Boolean,
        storePickup: Boolean
    ) {
        if (password != confirmPassword) {
            _authError.value = "Passwords do not match."
            return
        }
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            when (
                val res = repo.registerOwner(
                    baseUrl = prefs.backendBaseUrl,
                    identifier = identifier,
                    password = password,
                    ownerName = ownerName,
                    shopName = shopName,
                    phoneNumber = phoneNumber,
                    address = address,
                    villageOrTown = villageOrTown,
                    pinCode = pinCode,
                    uiLanguage = prefs.shopkeeperUiLanguage,
                    homeDelivery = homeDelivery,
                    storePickup = storePickup
                )
            ) {
                is RepoResult.Success -> applySession(res.data)
                is RepoResult.Error -> _authError.value = res.message
            }
            _authLoading.value = false
        }
    }

    fun loginCustomer(identifier: String, password: String) {
        val url = dataState.value.prefs.backendBaseUrl
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            when (val res = repo.loginCustomer(url, identifier, password)) {
                is RepoResult.Success -> applySession(res.data)
                is RepoResult.Error -> _authError.value = res.message
            }
            _authLoading.value = false
        }
    }

    fun registerCustomer(
        identifier: String,
        password: String,
        confirmPassword: String,
        customerName: String,
        phoneNumber: String,
        targetShopId: Long?
    ) {
        if (password != confirmPassword) {
            _authError.value = "Passwords do not match."
            return
        }
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            when (
                val res = repo.registerCustomer(
                    baseUrl = prefs.backendBaseUrl,
                    identifier = identifier,
                    password = password,
                    customerName = customerName,
                    phoneNumber = phoneNumber,
                    targetShopId = targetShopId,
                    uiLanguage = prefs.shopkeeperUiLanguage
                )
            ) {
                is RepoResult.Success -> applySession(res.data)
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
            _liveCache.value = LiveShopCache()
            _cartItems.value = emptyMap()
            prefsStore.clearSession()
        }
    }

    fun updateShopProfile(shop: ShopEntity) {
        if (!isShopOwner()) {
            showMessage("Only Shop Owners can update the shop profile.")
            return
        }
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            when (val res = repo.updateShopProfile(prefs.backendBaseUrl, prefs.jwtToken, shop)) {
                is RepoResult.Success -> {
                    _liveCache.value = _liveCache.value.copy(shop = res.data)
                    showMessage("Shop profile updated.")
                }
                is RepoResult.Error -> handleAuthOrPermissionFailure(res)
            }
        }
    }

    // --- Owner Inventory CRUD ---
    fun addProduct(
        name: String,
        category: String,
        price: Double,
        unit: String,
        quantity: Double,
        lowStockThreshold: Double,
        verified: Boolean
    ) {
        if (!isShopOwner()) {
            showMessage("Only Shop Owners can add products.")
            return
        }
        if (name.isBlank()) return
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            when (
                val res = repo.createProduct(
                    baseUrl = prefs.backendBaseUrl,
                    jwtToken = prefs.jwtToken,
                    name = name,
                    category = category,
                    price = price,
                    unit = unit,
                    quantity = quantity,
                    lowStockThreshold = lowStockThreshold,
                    verified = verified
                )
            ) {
                is RepoResult.Success -> {
                    syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole)
                    showMessage("${res.data.name} added.")
                }
                is RepoResult.Error -> handleAuthOrPermissionFailure(res)
            }
        }
    }

    fun updateProductDetails(product: ProductEntity) {
        if (!isShopOwner()) {
            showMessage("Only Shop Owners can edit products.")
            return
        }
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            when (val res = repo.updateProduct(prefs.backendBaseUrl, prefs.jwtToken, product)) {
                is RepoResult.Success -> {
                    syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole)
                    showMessage("${res.data.name} updated.")
                }
                is RepoResult.Error -> handleAuthOrPermissionFailure(res)
            }
        }
    }

    fun deleteProduct(product: ProductEntity) {
        if (!isShopOwner()) {
            showMessage("Only Shop Owners can delete products.")
            return
        }
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            when (val res = repo.deleteProduct(prefs.backendBaseUrl, prefs.jwtToken, product.id)) {
                is RepoResult.Success -> {
                    syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole)
                    showMessage("${product.name} removed.")
                }
                is RepoResult.Error -> handleAuthOrPermissionFailure(res)
            }
        }
    }

    fun adjustStock(
        productId: Long,
        newQuantity: Double,
        markVerified: Boolean,
        source: String = InventorySource.MANUAL,
        note: String = "Manual stock adjustment"
    ) {
        if (!isShopOwner()) {
            showMessage("Only Shop Owners can adjust stock.")
            return
        }
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            when (
                val res = repo.adjustStock(
                    baseUrl = prefs.backendBaseUrl,
                    jwtToken = prefs.jwtToken,
                    productId = productId,
                    newQuantity = newQuantity,
                    markVerified = markVerified,
                    source = source,
                    note = note
                )
            ) {
                is RepoResult.Success -> syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole)
                is RepoResult.Error -> handleAuthOrPermissionFailure(res)
            }
        }
    }

    // --- Customer Cart & Orders ---
    fun addToCart(product: ProductEntity) {
        if (product.quantity <= 0.0) return
        val current = _cartItems.value[product.id] ?: 0.0
        val next = (current + 1.0).coerceAtMost(product.quantity)
        _cartItems.value = _cartItems.value + (product.id to next)
    }

    fun decrementCart(productId: Long) {
        val current = _cartItems.value[productId] ?: return
        val next = current - 1.0
        _cartItems.value = if (next <= 0.0) _cartItems.value - productId else _cartItems.value + (productId to next)
    }

    fun placeCartOrder(
        customerName: String,
        customerPhone: String,
        isHomeDelivery: Boolean,
        deliveryAddress: String,
        pickupTime: String
    ) {
        val state = dataState.value
        val prefs = state.prefs
        val items = _cartItems.value.mapNotNull { (pid, qty) ->
            val p = state.products.firstOrNull { it.id == pid } ?: return@mapNotNull null
            if (qty <= 0.0 || p.quantity <= 0.0) return@mapNotNull null
            ProposedOrderItem(
                productId = p.id,
                productName = p.name,
                unit = p.unit,
                quantity = qty.coerceAtMost(p.quantity),
                unitPrice = p.price
            )
        }
        if (items.isEmpty()) {
            showMessage("Your cart is empty.")
            return
        }
        viewModelScope.launch {
            when (
                val res = repo.createOrder(
                    baseUrl = prefs.backendBaseUrl,
                    jwtToken = prefs.jwtToken,
                    customerName = customerName.ifBlank { prefs.userName },
                    customerPhone = customerPhone.ifBlank { prefs.userPhone },
                    items = items,
                    isHomeDelivery = isHomeDelivery,
                    deliveryAddress = deliveryAddress,
                    pickupTime = pickupTime,
                    languageCode = prefs.customerConversationLanguage
                )
            ) {
                is RepoResult.Success -> {
                    _cartItems.value = emptyMap()
                    syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole)
                    showMessage("Order #${res.data.order.id} created! Confirmation call queued.")
                }
                is RepoResult.Error -> handleAuthOrPermissionFailure(res)
            }
        }
    }

    fun cancelOrder(orderId: Long) {
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            when (val res = repo.cancelOrder(prefs.backendBaseUrl, prefs.jwtToken, orderId)) {
                is RepoResult.Success -> {
                    syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole)
                    showMessage("Order #${res.data.order.id} cancelled.")
                }
                is RepoResult.Error -> handleAuthOrPermissionFailure(res)
            }
        }
    }

    // --- Owner Order Management ---
    fun updateOrderStatus(orderId: Long, status: String) {
        if (!isShopOwner()) {
            showMessage("Only Shop Owners can change order status.")
            return
        }
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            when (val res = repo.updateOrderStatus(prefs.backendBaseUrl, prefs.jwtToken, orderId, status)) {
                is RepoResult.Success -> {
                    syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole)
                    showMessage("Order #$orderId -> ${status.replace('_', ' ')}")
                }
                is RepoResult.Error -> handleAuthOrPermissionFailure(res)
            }
        }
    }

    fun advanceOrderStatus(order: OrderWithItems) {
        if (!isShopOwner()) return
        val next = OrderStatus.nextStatus(order.order.status, order.order.isHomeDelivery) ?: return
        updateOrderStatus(order.order.id, next)
    }

    // --- Voice AI Assistant ---
    fun setVoiceMode(mode: String) {
        val effectiveMode = if (isShopOwner()) mode else "CUSTOMER"
        speechManager.stopSpeaking()
        _voiceState.value = _voiceState.value.copy(
            mode = effectiveMode,
            pendingStockUpdate = null,
            pendingOrderDraft = null,
            error = null
        )
    }

    fun startVoiceListening() {
        speechManager.stopSpeaking()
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
        val prefs = currentState.prefs
        if (prefs.jwtToken.isBlank()) return

        speechManager.stopSpeaking()
        val effectiveRole = prefs.userRole
        val effectiveMode = if (effectiveRole == UserRole.SHOP_OWNER) _voiceState.value.mode else "CUSTOMER"

        val userMsg = ChatMessage(id = messageCounter++, isUser = true, text = text)
        _voiceState.value = _voiceState.value.copy(
            mode = effectiveMode,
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
                val prefLang = if (effectiveMode == "SHOPKEEPER" && prefs.customerConversationLanguage == LanguageRegistry.AUTO_DETECT_CODE) {
                    prefs.shopkeeperUiLanguage
                } else {
                    prefs.customerConversationLanguage
                }

                val outcome = sarvamAssistant.processTurn(
                    backendBaseUrl = prefs.backendBaseUrl,
                    jwtToken = prefs.jwtToken,
                    userRole = effectiveRole,
                    mode = effectiveMode,
                    userMessage = text,
                    preferredLanguageCode = prefLang,
                    shop = currentState.shop,
                    products = currentState.products,
                    recentTranscript = historyPairs
                )

                val safeStockUpdate = if (effectiveRole == UserRole.SHOP_OWNER) outcome.proposedStockUpdate else null
                val safeOrderDraft = if (currentState.products.isEmpty()) null else outcome.proposedOrderDraft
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
                    pendingStockUpdate = safeStockUpdate,
                    pendingOrderDraft = safeOrderDraft
                )
                speechManager.speak(
                    text = outcome.replyText,
                    languageCode = outcome.detectedLanguageCode,
                    gender = prefs.voiceGender,
                    onBargeIn = { startVoiceListening() }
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
        if (!isShopOwner()) {
            _voiceState.value = _voiceState.value.copy(pendingStockUpdate = null)
            showMessage("Only Shop Owners can update stock.")
            return
        }
        val pending = _voiceState.value.pendingStockUpdate ?: return
        val prefs = dataState.value.prefs
        viewModelScope.launch {
            val product = dataState.value.products.firstOrNull { it.id == pending.productId }
            if (product != null) {
                val newQty = when (pending.action) {
                    "ADD" -> product.quantity + pending.quantity
                    "REMOVE" -> (product.quantity - pending.quantity).coerceAtLeast(0.0)
                    else -> pending.quantity
                }
                when (
                    val res = repo.adjustStock(
                        baseUrl = prefs.backendBaseUrl,
                        jwtToken = prefs.jwtToken,
                        productId = product.id,
                        newQuantity = newQty,
                        markVerified = false,
                        source = InventorySource.VOICE,
                        note = "Voice update: ${pending.note}"
                    )
                ) {
                    is RepoResult.Success -> {
                        syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole)
                        showMessage("${product.name}: ${formatQty(newQty)} ${product.unit}")
                    }
                    is RepoResult.Error -> handleAuthOrPermissionFailure(res)
                }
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
        val prefs = dataState.value.prefs
        val resolvedName = customerName.ifBlank { prefs.userName }
        val resolvedPhone = if (prefs.userRole == UserRole.CUSTOMER) {
            prefs.userPhone.ifBlank { prefs.userIdentifier }
        } else {
            customerPhone.ifBlank { prefs.userPhone.ifBlank { prefs.userIdentifier } }
        }
        val lang = _voiceState.value.messages.lastOrNull { !it.isUser }?.detectedLanguage
            ?: prefs.customerConversationLanguage
        viewModelScope.launch {
            when (
                val res = repo.createOrder(
                    baseUrl = prefs.backendBaseUrl,
                    jwtToken = prefs.jwtToken,
                    customerName = resolvedName,
                    customerPhone = resolvedPhone,
                    items = draft.items,
                    isHomeDelivery = isHomeDelivery,
                    deliveryAddress = deliveryAddress,
                    pickupTime = pickupTime,
                    languageCode = lang
                )
            ) {
                is RepoResult.Success -> {
                    syncFromBackend(prefs.backendBaseUrl, prefs.jwtToken, prefs.userRole)
                    _voiceState.value = _voiceState.value.copy(
                        pendingOrderDraft = null,
                        lastWhatsAppPreview = "Order #${res.data.order.id} created (awaiting voice confirmation call)."
                    )
                    showMessage("Order #${res.data.order.id} created!")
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

    // --- Backend Config ---
    fun saveBackendUrl(url: String) {
        viewModelScope.launch {
            prefsStore.setBackendConfig(BackendMode.LIVE, url)
            showMessage("Server URL saved.")
        }
    }

    fun saveBackendConfig(mode: BackendMode, url: String) {
        viewModelScope.launch {
            prefsStore.setBackendConfig(BackendMode.LIVE, url)
            showMessage("Backend URL saved.")
        }
    }

    fun testBackendConnection(url: String) {
        if (!isShopOwner()) return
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
