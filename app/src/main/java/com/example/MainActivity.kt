package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.locale.ProvideLocalizedApp
import com.example.data.local.UserRole
import com.example.ui.ApniDukanViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CustomerShopScreen
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.LanguagePickerScreen
import com.example.ui.screens.OrdersScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceAssistantScreen
import com.example.ui.theme.ApniDukanTheme
import com.example.ui.theme.AppBackground
import com.example.ui.theme.CardBackground
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.PrimaryYellow
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SecondaryYellow

private enum class AppTab(val icon: ImageVector) {
    HOME(Icons.Rounded.Home),
    INVENTORY(Icons.Rounded.Inventory2),
    VOICE(Icons.Rounded.Mic),
    ORDERS(Icons.AutoMirrored.Rounded.ReceiptLong),
    CUSTOMERS(Icons.Rounded.People),
    REPORTS(Icons.Rounded.BarChart),
    SETTINGS(Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Strict light-mode edge-to-edge bars
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.White.toArgb(), Color.White.toArgb()),
            navigationBarStyle = SystemBarStyle.light(Color.White.toArgb(), Color.White.toArgb())
        )

        setContent {
            val vm: ApniDukanViewModel = viewModel()
            val dataState by vm.dataState.collectAsStateWithLifecycle()
            val prefs = dataState.prefs

            ProvideLocalizedApp(languageCode = prefs.shopkeeperUiLanguage) {
                ApniDukanTheme {
                    ApniDukanRoot(vm = vm, dataState = dataState)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApniDukanRoot(
    vm: ApniDukanViewModel,
    dataState: com.example.ui.ApniDukanDataState
) {
    val prefs = dataState.prefs
    val authError by vm.authError.collectAsStateWithLifecycle()
    val authLoading by vm.authLoading.collectAsStateWithLifecycle()
    val snackbarMsg by vm.snackbarMessage.collectAsStateWithLifecycle()
    val voiceState by vm.voiceState.collectAsStateWithLifecycle()
    val speechStatus by vm.speechStatus.collectAsStateWithLifecycle()
    val backendHealth by vm.backendHealth.collectAsStateWithLifecycle()
    val availableShops by vm.availableShops.collectAsStateWithLifecycle()
    val cartItems by vm.cartItems.collectAsStateWithLifecycle()

    var showLanguagePickerOverlay by remember { mutableStateOf(false) }
    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var openAddProductDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let {
            snackbarHostState.showSnackbar(it)
            vm.consumeSnackbar()
        }
    }

    // Gate 1: First-launch Language Picker (or manually opened from Auth/Dashboard)
    if (!prefs.hasPickedLanguage || showLanguagePickerOverlay) {
        BackHandler(enabled = showLanguagePickerOverlay && prefs.hasPickedLanguage) {
            showLanguagePickerOverlay = false
        }
        LanguagePickerScreen(
            selectedCode = prefs.shopkeeperUiLanguage,
            onSelectLanguage = { vm.selectUiLanguage(it, markPicked = false) },
            onContinue = {
                vm.selectUiLanguage(prefs.shopkeeperUiLanguage, markPicked = true)
                showLanguagePickerOverlay = false
            }
        )
        return
    }

    // Gate 2: Strict JWT Auth & Role-Specific Flows
    if (prefs.jwtToken.isBlank() || prefs.activeShopId <= 0L) {
        AuthScreen(
            uiLanguageCode = prefs.shopkeeperUiLanguage,
            backendBaseUrl = prefs.backendBaseUrl,
            isLoading = authLoading,
            errorMessage = authError,
            availableShops = availableShops,
            onClearError = vm::clearAuthError,
            onChangeLanguageClick = { showLanguagePickerOverlay = true },
            onSaveBackendUrl = vm::saveBackendUrl,
            onRefreshShops = vm::refreshPublicShops,
            onLoginOwner = vm::loginOwner,
            onLoginCustomer = vm::loginCustomer,
            onRegisterOwner = vm::registerOwner,
            onRegisterCustomer = vm::registerCustomer
        )
        return
    }

    val isShopOwner = prefs.userRole == UserRole.SHOP_OWNER
    val allowedTabs = remember(isShopOwner) {
        if (isShopOwner) AppTab.entries.toList()
        else listOf(AppTab.HOME, AppTab.VOICE, AppTab.ORDERS, AppTab.SETTINGS)
    }

    LaunchedEffect(isShopOwner, currentTab) {
        if (currentTab !in allowedTabs) {
            currentTab = AppTab.HOME
        }
        if (currentTab != AppTab.VOICE) {
            vm.speechManager.stopSpeaking()
            vm.speechManager.stopListening()
        }
    }

    // Back navigation returns to HOME from secondary tabs
    BackHandler(enabled = currentTab != AppTab.HOME) {
        currentTab = AppTab.HOME
    }

    val primaryTabs = if (isShopOwner) {
        listOf(AppTab.HOME, AppTab.INVENTORY, AppTab.VOICE, AppTab.ORDERS)
    } else {
        allowedTabs
    }
    val tabLabel: @Composable (AppTab) -> String = { tab ->
        when (tab) {
            AppTab.HOME -> if (isShopOwner) stringResource(R.string.nav_home) else stringResource(R.string.nav_shop)
            AppTab.INVENTORY -> stringResource(R.string.nav_inventory)
            AppTab.VOICE -> stringResource(R.string.nav_voice)
            AppTab.ORDERS -> if (isShopOwner) stringResource(R.string.nav_orders) else stringResource(R.string.nav_my_orders)
            AppTab.CUSTOMERS -> stringResource(R.string.nav_customers)
            AppTab.REPORTS -> stringResource(R.string.nav_reports)
            AppTab.SETTINGS -> stringResource(R.string.nav_settings)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        val isExpanded = maxWidth >= 600.dp

        Scaffold(
            containerColor = AppBackground,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                if (currentTab != AppTab.HOME) {
                    TopAppBar(
                        title = {
                            Text(
                                text = tabLabel(currentTab),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = AppBackground,
                            titleContentColor = PrimaryText
                        )
                    )
                }
            },
            bottomBar = {
                if (!isExpanded) {
                    NavigationBar(
                        containerColor = CardBackground,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        primaryTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = PrimaryText,
                                    selectedTextColor = PrimaryText,
                                    indicatorColor = if (tab == AppTab.VOICE) PrimaryYellow else SecondaryYellow,
                                    unselectedIconColor = SecondaryText,
                                    unselectedTextColor = SecondaryText
                                )
                            )
                        }
                        val isMoreActive = currentTab in listOf(AppTab.CUSTOMERS, AppTab.REPORTS, AppTab.SETTINGS)
                        if (isShopOwner) {
                            NavigationBarItem(
                                selected = isMoreActive,
                                onClick = { showMoreMenu = true },
                                icon = {
                                    Box {
                                        Icon(Icons.Rounded.MoreHoriz, contentDescription = stringResource(R.string.nav_more))
                                        DropdownMenu(
                                            expanded = showMoreMenu,
                                            onDismissRequest = { showMoreMenu = false },
                                            containerColor = AppBackground
                                        ) {
                                            listOf(AppTab.CUSTOMERS, AppTab.REPORTS, AppTab.SETTINGS).forEach { extra ->
                                                DropdownMenuItem(
                                                    text = { Text(tabLabel(extra)) },
                                                    leadingIcon = { Icon(extra.icon, contentDescription = null) },
                                                    onClick = {
                                                        currentTab = extra
                                                        showMoreMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                },
                                label = { Text(stringResource(R.string.nav_more), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = PrimaryText,
                                    selectedTextColor = PrimaryText,
                                    indicatorColor = SecondaryYellow,
                                    unselectedIconColor = SecondaryText,
                                    unselectedTextColor = SecondaryText
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = CardBackground,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        allowedTabs.forEach { tab ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tabLabel(tab)) },
                                label = { Text(tabLabel(tab), maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = PrimaryText,
                                    selectedTextColor = PrimaryText,
                                    indicatorColor = if (tab == AppTab.VOICE) PrimaryYellow else SecondaryYellow,
                                    unselectedIconColor = SecondaryText,
                                    unselectedTextColor = SecondaryText
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (currentTab) {
                        AppTab.HOME -> if (isShopOwner) {
                            DashboardScreen(
                                shop = dataState.shop,
                                uiLanguageCode = prefs.shopkeeperUiLanguage,
                                products = dataState.products,
                                orders = dataState.orders,
                                onQuickAddProduct = {
                                    openAddProductDialog = true
                                    currentTab = AppTab.INVENTORY
                                },
                                onQuickUpdateStock = { currentTab = AppTab.INVENTORY },
                                onQuickViewOrders = { currentTab = AppTab.ORDERS },
                                onQuickVoiceAssistant = { currentTab = AppTab.VOICE },
                                onOpenLanguagePicker = { showLanguagePickerOverlay = true }
                            )
                        } else {
                            CustomerShopScreen(
                                shop = dataState.shop,
                                customerName = prefs.userName,
                                customerPhone = prefs.userPhone,
                                uiLanguageCode = prefs.shopkeeperUiLanguage,
                                products = dataState.products,
                                cartItems = cartItems,
                                onAddToCart = vm::addToCart,
                                onDecrementCart = vm::decrementCart,
                                onPlaceCartOrder = vm::placeCartOrder,
                                onOrderViaVoice = { prefill ->
                                    currentTab = AppTab.VOICE
                                    if (!prefill.isNullOrBlank()) {
                                        vm.sendAssistantMessage(prefill)
                                    }
                                },
                                onOpenLanguagePicker = { showLanguagePickerOverlay = true }
                            )
                        }
                        AppTab.INVENTORY -> if (isShopOwner) {
                            InventoryScreen(
                                products = dataState.products,
                                transactions = dataState.transactions,
                                openAddDialogInitially = openAddProductDialog,
                                onAddDialogConsumed = { openAddProductDialog = false },
                                onAddProduct = vm::addProduct,
                                onUpdateProduct = vm::updateProductDetails,
                                onDeleteProduct = vm::deleteProduct,
                                onAdjustStock = vm::adjustStock
                            )
                        }
                        AppTab.VOICE -> VoiceAssistantScreen(
                            shop = dataState.shop,
                            products = dataState.products,
                            conversationLanguageCode = prefs.customerConversationLanguage,
                            voiceState = voiceState,
                            speechStatus = speechStatus,
                            isShopOwner = isShopOwner,
                            defaultCustomerName = if (isShopOwner) "" else prefs.userName,
                            defaultCustomerPhone = if (isShopOwner) "" else prefs.userPhone,
                            onModeChange = vm::setVoiceMode,
                            onSelectConversationLanguage = vm::selectConversationLanguage,
                            onStartListening = vm::startVoiceListening,
                            onStopListening = vm.speechManager::stopListening,
                            onStopSpeaking = vm.speechManager::stopSpeaking,
                            onSendMessage = vm::sendAssistantMessage,
                            onConfirmStockUpdate = vm::confirmPendingStockUpdate,
                            onDismissStockUpdate = vm::dismissPendingStockUpdate,
                            onConfirmOrder = vm::confirmPendingOrder,
                            onDismissOrder = vm::dismissPendingOrder
                        )
                        AppTab.ORDERS -> OrdersScreen(
                            orders = dataState.orders,
                            canManageOrders = isShopOwner,
                            onAccept = { id -> vm.updateOrderStatus(id, com.example.data.local.OrderStatus.ACCEPTED) },
                            onReject = { id -> vm.updateOrderStatus(id, com.example.data.local.OrderStatus.CANCELLED) },
                            onCancelCustomerOrder = vm::cancelOrder,
                            onAdvance = vm::advanceOrderStatus
                        )
                        AppTab.CUSTOMERS -> if (isShopOwner) {
                            CustomersScreen(
                                customers = dataState.customers,
                                orders = dataState.orders
                            )
                        }
                        AppTab.REPORTS -> if (isShopOwner) {
                            ReportsScreen(
                                products = dataState.products,
                                orders = dataState.orders
                            )
                        }
                        AppTab.SETTINGS -> SettingsScreen(
                            prefs = prefs,
                            shop = dataState.shop,
                            backendHealth = backendHealth,
                            isShopOwner = isShopOwner,
                            onSelectUiLanguage = { vm.selectUiLanguage(it, markPicked = true) },
                            onSelectConversationLanguage = vm::selectConversationLanguage,
                            onSelectVoiceGender = vm::selectVoiceGender,
                            onUpdateShopProfile = vm::updateShopProfile,
                            onSaveBackendConfig = vm::saveBackendConfig,
                            onTestConnection = vm::testBackendConnection,
                            onRefreshData = vm::refreshData,
                            onLogout = vm::logout
                        )
                    }
                }
            }
        }
    }
}
