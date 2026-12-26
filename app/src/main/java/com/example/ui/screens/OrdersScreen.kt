package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.OrderStatus
import com.example.data.local.OrderWithItems
import com.example.data.repository.formatMoney
import com.example.data.repository.formatQty
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.OrderStatusPill
import com.example.ui.components.PrimaryYellowButton
import com.example.ui.components.SecondaryWarmButton
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppBackground
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SecondaryYellow
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarmBorder
import com.example.ui.theme.WarningAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OrdersScreen(
    orders: List<OrderWithItems>,
    canManageOrders: Boolean = true,
    onAccept: (Long) -> Unit,
    onReject: (Long) -> Unit,
    onCancelCustomerOrder: (Long) -> Unit = {},
    onAdvance: (OrderWithItems) -> Unit
) {
    var selectedStatus by remember { mutableStateOf("ALL") }
    val filtered = remember(orders, selectedStatus) {
        if (selectedStatus == "ALL") orders else orders.filter { it.order.status == selectedStatus }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedStatus == "ALL",
                    onClick = { selectedStatus = "ALL" },
                    label = { Text(stringResource(R.string.all_categories)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SecondaryYellow)
                )
            }
            items(OrderStatus.all) { status ->
                FilterChip(
                    selected = selectedStatus == status,
                    onClick = { selectedStatus = status },
                    label = { Text(localizedOrderStatus(status)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SecondaryYellow)
                )
            }
        }

        if (filtered.isEmpty()) {
            Column(modifier = Modifier.padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                    title = stringResource(R.string.empty_orders_title),
                    description = stringResource(R.string.empty_orders_desc)
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.order.id }) { ow ->
                    val o = ow.order
                    val dateStr = remember(o.createdAt) {
                        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(o.createdAt))
                    }
                    WarmCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Order #${o.id} • ${o.customerName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${o.customerPhone} • $dateStr", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                            }
                            OrderStatusPill(status = o.status, label = localizedOrderStatus(o.status))
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (o.isHomeDelivery) Icons.Rounded.LocalShipping else Icons.Rounded.Storefront,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = SecondaryText
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (o.isHomeDelivery) {
                                    "${stringResource(R.string.delivery_label)}${if (o.deliveryAddress.isNotBlank()) " • ${o.deliveryAddress}" else ""}"
                                } else {
                                    "${stringResource(R.string.pickup_label)}${if (o.pickupTime.isNotBlank()) " • ${o.pickupTime}" else ""}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = PrimaryText
                            )
                        }

                        if (o.stockWarning.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(o.stockWarning, style = MaterialTheme.typography.bodySmall, color = WarningAmber)
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = WarmBorder)
                        Spacer(Modifier.height(8.dp))
                        ow.items.forEach { item ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${item.productName} (${formatQty(item.quantity)} ${item.unit})", style = MaterialTheme.typography.bodyMedium)
                                Text("₹${formatMoney(item.lineTotal)}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total Bill", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("₹${formatMoney(o.totalAmount)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = SuccessGreen)
                        }

                        if (canManageOrders) {
                            if (o.status == OrderStatus.PENDING_CUSTOMER_CONFIRMATION) {
                                Spacer(Modifier.height(10.dp))
                                SecondaryWarmButton(
                                    text = stringResource(R.string.btn_cancel_order),
                                    onClick = { onReject(o.id) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else if (o.status == OrderStatus.NEW || o.status == OrderStatus.PENDING_APPROVAL) {
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SecondaryWarmButton(
                                        text = stringResource(R.string.btn_reject),
                                        onClick = { onReject(o.id) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    PrimaryYellowButton(
                                        text = stringResource(R.string.btn_accept),
                                        onClick = { onAccept(o.id) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            } else if (OrderStatus.nextStatus(o.status, o.isHomeDelivery) != null) {
                                Spacer(Modifier.height(10.dp))
                                PrimaryYellowButton(
                                    text = "${stringResource(R.string.advance_status)}: ${localizedOrderStatus(OrderStatus.nextStatus(o.status, o.isHomeDelivery)!!)}",
                                    onClick = { onAdvance(ow) }
                                )
                            }
                        } else if (o.status in OrderStatus.customerCancellable) {
                            Spacer(Modifier.height(10.dp))
                            SecondaryWarmButton(
                                text = stringResource(R.string.btn_cancel_order),
                                onClick = { onCancelCustomerOrder(o.id) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (o.status == OrderStatus.CANCELLED) {
                            Spacer(Modifier.height(4.dp))
                            Text(stringResource(R.string.status_cancelled), color = ErrorRed, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
