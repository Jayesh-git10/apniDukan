package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.locale.LanguageRegistry
import com.example.data.local.OrderStatus
import com.example.data.local.OrderWithItems
import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.repository.formatMoney
import com.example.data.repository.formatQty
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiTile
import com.example.ui.components.LowStockChip
import com.example.ui.components.OrderStatusPill
import com.example.ui.components.PrimaryYellowButton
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
import com.example.ui.theme.WarningAmber
import java.util.Calendar

@Composable
fun DashboardScreen(
    shop: ShopEntity?,
    uiLanguageCode: String,
    products: List<ProductEntity>,
    orders: List<OrderWithItems>,
    onQuickAddProduct: () -> Unit,
    onQuickUpdateStock: () -> Unit,
    onQuickViewOrders: () -> Unit,
    onQuickVoiceAssistant: () -> Unit,
    onOpenLanguagePicker: () -> Unit
) {
    val startOfDay = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val todaySales = orders
        .filter { it.order.createdAt >= startOfDay && it.order.status != OrderStatus.CANCELLED }
        .sumOf { it.order.totalAmount }
    val pendingOrders = orders.count {
        it.order.status == OrderStatus.NEW || it.order.status == OrderStatus.PENDING_APPROVAL || it.order.status == OrderStatus.ACCEPTED
    }
    val lowStockItems = products.filter { it.quantity <= it.lowStockThreshold }
    val langSpec = LanguageRegistry.findByCode(uiLanguageCode)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Warm Greeting Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(PrimaryYellow, SecondaryYellow)
                        )
                    )
                    .padding(18.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = shop?.shopName ?: stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                color = PrimaryText,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Namaste, ${shop?.ownerName ?: "Shopkeeper"} • ${stringResource(R.string.tagline)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = PrimaryText.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = AppBackground.copy(alpha = 0.9f),
                            modifier = Modifier
                                .clickable(onClick = onOpenLanguagePicker)
                                .testTag("dashboard_lang_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimaryText)
                                Spacer(Modifier.width(4.dp))
                                Text(langSpec.nativeName, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(shape = RoundedCornerShape(50), color = SuccessContainer) {
                            Text(
                                text = "• ${stringResource(R.string.shop_open_badge)}",
                                color = SuccessGreen,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        if (shop != null) {
                            Surface(shape = RoundedCornerShape(50), color = AppBackground.copy(alpha = 0.85f)) {
                                Text(
                                    text = "${shop.openingHour} - ${shop.closingHour}",
                                    color = PrimaryText,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Empty inventory state (strictly NO starter/demo products!)
        if (products.isEmpty()) {
            item {
                WarmCard(containerColor = SoftYellowTint, borderColor = PrimaryYellow) {
                    Text(
                        text = stringResource(R.string.empty_inventory_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.empty_inventory_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SecondaryText
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryYellowButton(
                        text = stringResource(R.string.qa_add_product),
                        icon = Icons.Rounded.AddBox,
                        onClick = onQuickAddProduct,
                        modifier = Modifier.testTag("empty_add_product_button")
                    )
                }
            }
        }

        // KPI Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile(
                        label = stringResource(R.string.kpi_todays_sales),
                        value = "₹${formatMoney(todaySales)}",
                        icon = Icons.Rounded.CurrencyRupee,
                        tint = SuccessGreen,
                        badgeBg = SuccessContainer,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        label = stringResource(R.string.kpi_total_orders),
                        value = orders.size.toString(),
                        icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                        tint = PrimaryText,
                        badgeBg = SoftYellowTint,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile(
                        label = stringResource(R.string.kpi_pending_orders),
                        value = pendingOrders.toString(),
                        icon = Icons.Rounded.PendingActions,
                        tint = WarningAmber,
                        badgeBg = SoftYellowTint,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        label = stringResource(R.string.kpi_in_stock),
                        value = products.size.toString(),
                        icon = Icons.Rounded.Inventory2,
                        tint = SuccessGreen,
                        badgeBg = SuccessContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
                KpiTile(
                    label = stringResource(R.string.kpi_low_stock),
                    value = lowStockItems.size.toString(),
                    icon = Icons.Rounded.Warning,
                    tint = ErrorRed,
                    badgeBg = ErrorContainer
                )
            }
        }

        // Quick Actions
        item {
            Text(
                text = stringResource(R.string.quick_actions),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickActionTile(
                    label = stringResource(R.string.qa_add_product),
                    icon = Icons.Rounded.AddBox,
                    onClick = onQuickAddProduct,
                    modifier = Modifier.weight(1f).testTag("qa_add_product")
                )
                QuickActionTile(
                    label = stringResource(R.string.qa_update_stock),
                    icon = Icons.Rounded.Tune,
                    onClick = onQuickUpdateStock,
                    modifier = Modifier.weight(1f).testTag("qa_update_stock")
                )
                QuickActionTile(
                    label = stringResource(R.string.qa_view_orders),
                    icon = Icons.Rounded.ShoppingBag,
                    onClick = onQuickViewOrders,
                    modifier = Modifier.weight(1f).testTag("qa_view_orders")
                )
                QuickActionTile(
                    label = stringResource(R.string.qa_voice_assistant),
                    icon = Icons.Rounded.Mic,
                    highlight = true,
                    onClick = onQuickVoiceAssistant,
                    modifier = Modifier.weight(1f).testTag("qa_voice_ai")
                )
            }
        }

        // Low-Stock Alerts
        if (lowStockItems.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.low_stock_alerts),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(lowStockItems.take(4), key = { "low_${it.id}" }) { p ->
                WarmCard(
                    modifier = Modifier.clickable(onClick = onQuickUpdateStock),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${formatQty(p.quantity)} ${p.unit} left • Alert at ${formatQty(p.lowStockThreshold)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText
                            )
                        }
                        LowStockChip(stringResource(R.string.kpi_low_stock))
                    }
                }
            }
        }

        // Recent Orders
        item {
            Text(
                text = stringResource(R.string.recent_orders),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        if (orders.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                    title = stringResource(R.string.empty_orders_title),
                    description = stringResource(R.string.empty_orders_desc),
                    actionText = stringResource(R.string.qa_voice_assistant),
                    onAction = onQuickVoiceAssistant
                )
            }
        } else {
            items(orders.take(5), key = { "ord_${it.order.id}" }) { ow ->
                WarmCard(
                    modifier = Modifier.clickable(onClick = onQuickViewOrders),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "#${ow.order.id} • ${ow.order.customerName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${ow.items.size} items • ₹${formatMoney(ow.order.totalAmount)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText
                            )
                        }
                        OrderStatusPill(
                            status = ow.order.status,
                            label = localizedOrderStatus(ow.order.status)
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    WarmCard(
        modifier = modifier.clickable(onClick = onClick),
        containerColor = if (highlight) PrimaryYellow else SoftYellowTint,
        borderColor = if (highlight) PrimaryYellow else SecondaryYellow,
        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 6.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(AppBackground.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = PrimaryText, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = PrimaryText,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun localizedOrderStatus(status: String): String = when (status) {
    OrderStatus.PENDING_CUSTOMER_CONFIRMATION -> stringResource(R.string.status_pending_confirmation)
    OrderStatus.NEW -> stringResource(R.string.status_new)
    OrderStatus.PENDING_APPROVAL -> stringResource(R.string.status_pending_approval)
    OrderStatus.ACCEPTED -> stringResource(R.string.status_accepted)
    OrderStatus.PREPARING -> stringResource(R.string.status_preparing)
    OrderStatus.READY_FOR_PICKUP -> stringResource(R.string.status_ready_for_pickup)
    OrderStatus.OUT_FOR_DELIVERY -> stringResource(R.string.status_out_for_delivery)
    OrderStatus.COMPLETED -> stringResource(R.string.status_completed)
    OrderStatus.CANCELLED -> stringResource(R.string.status_cancelled)
    else -> status
}
