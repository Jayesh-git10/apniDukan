package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.locale.LanguageRegistry
import com.example.core.locale.VoiceGender
import com.example.data.local.CustomerEntity
import com.example.data.local.OrderStatus
import com.example.data.local.OrderWithItems
import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.local.StockVerification
import com.example.data.prefs.BackendMode
import com.example.data.prefs.UserPrefs
import com.example.data.repository.formatMoney
import com.example.data.repository.formatQty
import com.example.ui.BackendHealthUi
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiTile
import com.example.ui.components.PrimaryYellowButton
import com.example.ui.components.SecondaryWarmButton
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppBackground
import com.example.ui.theme.ErrorContainer
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.PrimaryYellow
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SecondaryYellow
import com.example.ui.theme.SoftYellowTint
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarmBorder
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CustomersScreen(
    customers: List<CustomerEntity>,
    orders: List<OrderWithItems>
) {
    var expandedId by remember { mutableStateOf<Long?>(null) }

    if (customers.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize().background(AppBackground).padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.Rounded.People,
                title = stringResource(R.string.empty_customers_title),
                description = stringResource(R.string.empty_customers_desc)
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AppBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(customers, key = { it.id }) { c ->
            val customerOrders = orders.filter { it.order.customerId == c.id }
            val dateStr = if (c.lastOrderAt > 0) {
                SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(c.lastOrderAt))
            } else "-"
            WarmCard(modifier = Modifier.clickable { expandedId = if (expandedId == c.id) null else c.id }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Phone, contentDescription = null, modifier = Modifier.size(13.dp), tint = SecondaryText)
                            Spacer(Modifier.width(4.dp))
                            Text(c.phone, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("₹${formatMoney(c.totalSpent)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = SuccessGreen)
                        Text("${c.orderCount} orders • $dateStr", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                }
                if (expandedId == c.id && customerOrders.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = WarmBorder)
                    Spacer(Modifier.height(8.dp))
                    customerOrders.take(5).forEach { ow ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Order #${ow.order.id} (${ow.items.size} items)", style = MaterialTheme.typography.bodySmall)
                            Text("₹${formatMoney(ow.order.totalAmount)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReportsScreen(
    products: List<ProductEntity>,
    orders: List<OrderWithItems>
) {
    var periodDays by remember { mutableStateOf(7) }
    val cutoff = System.currentTimeMillis() - periodDays * 86_400_000L
    val validOrders = remember(orders, cutoff) {
        orders.filter { it.order.createdAt >= cutoff && it.order.status != OrderStatus.CANCELLED }
    }
    val totalRevenue = validOrders.sumOf { it.order.totalAmount }
    val bestSellers = remember(validOrders) {
        validOrders.flatMap { it.items }
            .groupBy { it.productName }
            .mapValues { (_, list) -> list.sumOf { it.lineTotal } }
            .entries.sortedByDescending { it.value }
            .take(5)
    }
    val verifiedCount = products.count { it.verificationStatus == StockVerification.VERIFIED }
    val estimatedCount = products.size - verifiedCount
    val lowStockCount = products.count { it.quantity <= it.lowStockThreshold }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AppBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1 to R.string.period_daily, 7 to R.string.period_weekly, 30 to R.string.period_monthly).forEach { (days, res) ->
                    FilterChip(
                        selected = periodDays == days,
                        onClick = { periodDays = days },
                        label = { Text(stringResource(res)) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PrimaryYellow)
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiTile(
                    label = stringResource(R.string.kpi_todays_sales),
                    value = "₹${formatMoney(totalRevenue)}",
                    icon = Icons.Rounded.BarChart,
                    tint = SuccessGreen,
                    badgeBg = SuccessContainer,
                    modifier = Modifier.weight(1f)
                )
                KpiTile(
                    label = stringResource(R.string.kpi_total_orders),
                    value = validOrders.size.toString(),
                    icon = Icons.Rounded.CheckCircle,
                    tint = PrimaryText,
                    badgeBg = SoftYellowTint,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Revenue Bar Chart (native Compose Canvas in yellow & green)
        item {
            WarmCard {
                Text(stringResource(R.string.revenue_chart_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                if (validOrders.isEmpty()) {
                    Text(stringResource(R.string.no_sales_yet), style = MaterialTheme.typography.bodyMedium, color = SecondaryText)
                } else {
                    val bars = remember(validOrders, periodDays) {
                        val bucketCount = if (periodDays == 1) 4 else 6
                        val now = System.currentTimeMillis()
                        val span = (periodDays * 86_400_000L) / bucketCount
                        List(bucketCount) { i ->
                            val start = now - (bucketCount - i) * span
                            val end = start + span
                            validOrders.filter { it.order.createdAt in start..end }.sumOf { it.order.totalAmount }
                        }
                    }
                    val maxVal = (bars.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .padding(top = 8.dp)
                    ) {
                        val barWidth = (size.width / (bars.size * 1.6f))
                        val gap = (size.width - barWidth * bars.size) / (bars.size + 1)
                        bars.forEachIndexed { idx, value ->
                            val ratio = (value / maxVal).toFloat().coerceIn(0.06f, 1f)
                            val barHeight = size.height * ratio
                            val left = gap + idx * (barWidth + gap)
                            drawRoundRect(
                                color = if (idx == bars.lastIndex) SuccessGreen else PrimaryYellow,
                                topLeft = Offset(left, size.height - barHeight),
                                size = Size(barWidth, barHeight),
                                cornerRadius = CornerRadius(12f, 12f)
                            )
                        }
                    }
                }
            }
        }

        // Best Sellers
        item {
            WarmCard {
                Text(stringResource(R.string.best_sellers_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                if (bestSellers.isEmpty()) {
                    Text(stringResource(R.string.no_sales_yet), style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                } else {
                    bestSellers.forEachIndexed { idx, (name, amount) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${idx + 1}. $name", style = MaterialTheme.typography.bodyMedium)
                            Text("₹${formatMoney(amount)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = SuccessGreen)
                        }
                    }
                }
            }
        }

        // Inventory Insights
        item {
            WarmCard {
                Text(stringResource(R.string.inventory_insights_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Physically Verified Products: $verifiedCount / ${products.size}", style = MaterialTheme.typography.bodyMedium)
                Text("Estimated (Needs Check): $estimatedCount", style = MaterialTheme.typography.bodyMedium, color = WarningAmber)
                Text("Low-Stock Alerts: $lowStockCount", style = MaterialTheme.typography.bodyMedium, color = if (lowStockCount > 0) ErrorRed else SuccessGreen)
                val stockValue = products.sumOf { it.price * it.quantity }
                Spacer(Modifier.height(4.dp))
                Text("Estimated Inventory Value: ₹${formatMoney(stockValue)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun SettingsScreen(
    prefs: UserPrefs,
    shop: ShopEntity?,
    backendHealth: BackendHealthUi,
    isShopOwner: Boolean = true,
    onSelectUiLanguage: (String) -> Unit,
    onSelectConversationLanguage: (String) -> Unit,
    onSelectVoiceGender: (VoiceGender) -> Unit,
    onUpdateShopProfile: (ShopEntity) -> Unit,
    onSaveBackendConfig: (BackendMode, String) -> Unit,
    onTestConnection: (String) -> Unit,
    onRefreshData: () -> Unit = {},
    onLogout: () -> Unit
) {
    var backendUrl by remember(prefs.backendBaseUrl) { mutableStateOf(prefs.backendBaseUrl) }
    var homeDelivery by remember(shop?.homeDeliveryAvailable) { mutableStateOf(shop?.homeDeliveryAvailable ?: true) }
    var storePickup by remember(shop?.storePickupAvailable) { mutableStateOf(shop?.storePickupAvailable ?: true) }
    var openingHour by remember(shop?.openingHour) { mutableStateOf(shop?.openingHour ?: "08:00") }
    var closingHour by remember(shop?.closingHour) { mutableStateOf(shop?.closingHour ?: "21:30") }

    val uiSpec = LanguageRegistry.findByCode(prefs.shopkeeperUiLanguage)
    val convSpec = if (prefs.customerConversationLanguage == LanguageRegistry.AUTO_DETECT_CODE) null
    else LanguageRegistry.findByCode(prefs.customerConversationLanguage)

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AppBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0. Authenticated Account Summary (visible to both roles)
        item {
            WarmCard(containerColor = SoftYellowTint, borderColor = PrimaryYellow) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = PrimaryText)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.account_info_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${prefs.userName.ifBlank { prefs.userIdentifier }} • ${if (isShopOwner) stringResource(R.string.role_shop_owner) else stringResource(R.string.role_customer)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (prefs.userPhone.isNotBlank()) {
                    Text(prefs.userPhone, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
                if (shop != null) {
                    Text("${stringResource(R.string.linked_shop_label)}: ${shop.shopName}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
                Spacer(Modifier.height(8.dp))
                SecondaryWarmButton(
                    text = stringResource(R.string.btn_refresh),
                    icon = Icons.Rounded.Refresh,
                    onClick = onRefreshData,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        // 1. Shopkeeper UI Language
        item {
            WarmCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Translate, contentDescription = null, tint = PrimaryText)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_ui_language), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                Text("${uiSpec.nativeName} (${uiSpec.englishName})", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(LanguageRegistry.supportedLanguages, key = { "ui_${it.code}" }) { spec ->
                        FilterChip(
                            selected = prefs.shopkeeperUiLanguage == spec.code,
                            onClick = { onSelectUiLanguage(spec.code) },
                            label = { Text(spec.nativeName) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PrimaryYellow)
                        )
                    }
                }
            }
        }

        // 2. Customer Conversation Language (Separate!) + Voice Gender
        item {
            WarmCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = PrimaryText)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_conv_language), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = prefs.customerConversationLanguage == LanguageRegistry.AUTO_DETECT_CODE,
                            onClick = { onSelectConversationLanguage(LanguageRegistry.AUTO_DETECT_CODE) },
                            label = { Text(stringResource(R.string.auto_detect)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SecondaryYellow)
                        )
                    }
                    items(LanguageRegistry.supportedLanguages, key = { "conv_${it.code}" }) { spec ->
                        FilterChip(
                            selected = prefs.customerConversationLanguage == spec.code,
                            onClick = { onSelectConversationLanguage(spec.code) },
                            label = { Text(spec.nativeName) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SecondaryYellow)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (convSpec != null) "${LanguageRegistry.sttSupportSummary(convSpec)} • ${LanguageRegistry.ttsSupportSummary(convSpec)}"
                    else "Auto-detects customer language across all 14 supported languages.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.settings_voice_pref), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        VoiceGender.DEFAULT to R.string.voice_default,
                        VoiceGender.MALE to R.string.voice_male,
                        VoiceGender.FEMALE to R.string.voice_female
                    ).forEach { (g, labelRes) ->
                        FilterChip(
                            selected = prefs.voiceGender == g,
                            onClick = { onSelectVoiceGender(g) },
                            label = { Text(stringResource(labelRes)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PrimaryYellow)
                        )
                    }
                }
            }
        }

        // 3. Shop Profile Controls (Shop Owner only)
        if (isShopOwner && shop != null) {
            item {
                WarmCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Store, contentDescription = null, tint = PrimaryText)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.shop_profile_section), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("${shop.shopName} • ${shop.ownerName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("${shop.address}, ${shop.villageOrTown} ${shop.pinCode}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = openingHour, onValueChange = { openingHour = it }, label = { Text(stringResource(R.string.opening_hour)) }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = closingHour, onValueChange = { closingHour = it }, label = { Text(stringResource(R.string.closing_hour)) }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.home_delivery), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = homeDelivery, onCheckedChange = { homeDelivery = it }, colors = SwitchDefaults.colors(checkedThumbColor = PrimaryText, checkedTrackColor = PrimaryYellow))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.store_pickup), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = storePickup, onCheckedChange = { storePickup = it }, colors = SwitchDefaults.colors(checkedThumbColor = PrimaryText, checkedTrackColor = PrimaryYellow))
                    }
                    Spacer(Modifier.height(8.dp))
                    SecondaryWarmButton(
                        text = stringResource(R.string.btn_save),
                        onClick = {
                            onUpdateShopProfile(
                                shop.copy(
                                    openingHour = openingHour,
                                    closingHour = closingHour,
                                    homeDeliveryAvailable = homeDelivery,
                                    storePickupAvailable = storePickup
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 4. Python FastAPI Backend Sync Configuration (Shop Owner only)
        if (isShopOwner) item {
            WarmCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = PrimaryText)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_backend_sync), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.backend_live_mode), style = MaterialTheme.typography.bodySmall, color = SuccessGreen, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = backendUrl,
                    onValueChange = { backendUrl = it },
                    label = { Text(stringResource(R.string.backend_url_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryWarmButton(
                        text = stringResource(R.string.test_connection),
                        onClick = { onTestConnection(backendUrl) },
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryYellowButton(
                        text = stringResource(R.string.btn_save),
                        onClick = {
                            onSaveBackendConfig(BackendMode.LIVE, backendUrl)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (backendHealth.checking) {
                    Spacer(Modifier.height(6.dp))
                    CircularProgressIndicator(color = PrimaryYellow, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else if (!backendHealth.message.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = backendHealth.message,
                        color = if (backendHealth.isSuccess) SuccessGreen else ErrorRed,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // 5. External Integrations Status (Honest Reporting! Shop Owner only)
        if (isShopOwner) item {
            WarmCard {
                Text(stringResource(R.string.settings_integrations), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                IntegrationRow(
                    "Sarvam 105B LLM",
                    backendHealth.integrations["sarvam"] ?: stringResource(R.string.ready_via_sarvam),
                    backendHealth.integrations["sarvam"] == "configured"
                )
                IntegrationRow("On-Device Speech / TTS", "Active (Android)", true)
                IntegrationRow("Sarvam Saaras STT (13 langs)", backendHealth.integrations["sarvam"] ?: stringResource(R.string.awaiting_config), backendHealth.integrations["sarvam"] == "configured")
                IntegrationRow("Sarvam Bulbul TTS (11 langs)", backendHealth.integrations["sarvam"] ?: stringResource(R.string.awaiting_config), backendHealth.integrations["sarvam"] == "configured")
                IntegrationRow("Exotel Phone Webhooks", backendHealth.integrations["exotel"] ?: stringResource(R.string.awaiting_config), backendHealth.integrations["exotel"] == "configured")
                IntegrationRow("Twilio WhatsApp", backendHealth.integrations["whatsapp"] ?: stringResource(R.string.awaiting_config), backendHealth.integrations["whatsapp"] == "configured")
                IntegrationRow("Firebase Cloud Messaging", backendHealth.integrations["fcm"] ?: stringResource(R.string.awaiting_config), backendHealth.integrations["fcm"] == "configured")
            }
        }

        // 6. Logout
        item {
            SecondaryWarmButton(
                text = stringResource(R.string.btn_logout),
                icon = Icons.AutoMirrored.Rounded.Logout,
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth().testTag("settings_logout_button")
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun IntegrationRow(name: String, status: String, active: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(name, style = MaterialTheme.typography.bodySmall, color = PrimaryText, modifier = Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(50), color = if (active) SuccessContainer else WarningContainer) {
            Text(
                text = status,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) SuccessGreen else WarningAmber,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}
