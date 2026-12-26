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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.locale.LanguageRegistry
import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.repository.formatMoney
import com.example.data.repository.formatQty
import com.example.ui.components.EmptyStateCard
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

/**
 * Customer-facing store home, live catalog browser, and cart checkout (strict RBAC: read-only catalog, no owner controls).
 */
@Composable
fun CustomerShopScreen(
    shop: ShopEntity?,
    customerName: String,
    customerPhone: String,
    uiLanguageCode: String,
    products: List<ProductEntity>,
    cartItems: Map<Long, Double>,
    onAddToCart: (ProductEntity) -> Unit,
    onDecrementCart: (Long) -> Unit,
    onPlaceCartOrder: (name: String, phone: String, isHomeDelivery: Boolean, address: String, pickupTime: String) -> Unit,
    onOrderViaVoice: (String?) -> Unit,
    onOpenLanguagePicker: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("ALL") }
    var showCheckoutDialog by remember { mutableStateOf(false) }

    val categories = remember(products) {
        listOf("ALL") + products.map { it.category }.distinct().sorted()
    }
    val filtered = remember(products, searchQuery, selectedCategory) {
        products.filter { p ->
            (selectedCategory == "ALL" || p.category == selectedCategory) &&
                (searchQuery.isBlank() || p.name.contains(searchQuery, ignoreCase = true))
        }
    }
    val cartLines = remember(products, cartItems) {
        cartItems.mapNotNull { (pid, qty) ->
            val p = products.firstOrNull { it.id == pid } ?: return@mapNotNull null
            if (qty > 0.0) p to qty else null
        }
    }
    val cartTotal = cartLines.sumOf { (p, q) -> p.price * q }
    val cartCount = cartLines.size
    val langSpec = LanguageRegistry.findByCode(uiLanguageCode)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(colors = listOf(PrimaryYellow, SecondaryYellow)))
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
                                    text = "Namaste, ${customerName.ifBlank { "Customer" }} • ${stringResource(R.string.role_customer)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PrimaryText.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = AppBackground.copy(alpha = 0.9f),
                                modifier = Modifier.clickable(onClick = onOpenLanguagePicker)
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
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (shop != null) {
                                Surface(shape = RoundedCornerShape(50), color = AppBackground.copy(alpha = 0.85f)) {
                                    Text(
                                        text = "${shop.openingHour} - ${shop.closingHour}",
                                        color = PrimaryText,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                                if (shop.homeDeliveryAvailable) {
                                    Surface(shape = RoundedCornerShape(50), color = SuccessContainer) {
                                        Text(
                                            text = stringResource(R.string.home_delivery),
                                            color = SuccessGreen,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                                if (shop.storePickupAvailable) {
                                    Surface(shape = RoundedCornerShape(50), color = SuccessContainer) {
                                        Text(
                                            text = stringResource(R.string.store_pickup),
                                            color = SuccessGreen,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        PrimaryYellowButton(
                            text = stringResource(R.string.customer_voice_order_cta),
                            icon = Icons.Rounded.Mic,
                            onClick = { onOrderViaVoice(null) },
                            modifier = Modifier.testTag("customer_voice_order_btn")
                        )
                    }
                }
            }

            if (products.isNotEmpty()) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.search_products)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (categories.size > 1) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(categories) { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(if (cat == "ALL") stringResource(R.string.all_categories) else cat) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SecondaryYellow)
                                )
                            }
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Inventory2,
                        title = stringResource(R.string.customer_catalog_empty_title),
                        description = stringResource(R.string.customer_catalog_empty_desc)
                    )
                }
            } else {
                items(filtered, key = { it.id }) { p ->
                    val inStock = p.quantity > 0.0
                    val qtyInCart = cartItems[p.id] ?: 0.0
                    WarmCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${p.category} • ₹${formatMoney(p.price)} / ${p.unit}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SecondaryText
                                )
                                Spacer(Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (inStock) SuccessContainer else ErrorContainer
                                ) {
                                    Text(
                                        text = if (inStock) "${stringResource(R.string.in_stock_label)} (${formatQty(p.quantity)} ${p.unit})"
                                        else stringResource(R.string.out_of_stock_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (inStock) SuccessGreen else ErrorRed,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (inStock) {
                                if (qtyInCart <= 0.0) {
                                    SecondaryWarmButton(
                                        text = stringResource(R.string.cart_add_btn),
                                        icon = Icons.Rounded.Add,
                                        onClick = { onAddToCart(p) }
                                    )
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { onDecrementCart(p.id) }) {
                                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease quantity")
                                        }
                                        Text(
                                            text = formatQty(qtyInCart),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        IconButton(
                                            onClick = { onAddToCart(p) },
                                            enabled = qtyInCart < p.quantity
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = "Increase quantity")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky Cart Checkout Bar (only visible when cart has items!)
        if (cartLines.isNotEmpty()) {
            Surface(
                color = SoftYellowTint,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.ShoppingCart, contentDescription = null, tint = PrimaryText)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "$cartCount item${if (cartCount == 1) "" else "s"} • ₹${formatMoney(cartTotal)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryText
                            )
                            Text(
                                text = stringResource(R.string.cart_title),
                                style = MaterialTheme.typography.labelSmall,
                                color = SecondaryText
                            )
                        }
                    }
                    PrimaryYellowButton(
                        text = stringResource(R.string.cart_checkout_btn),
                        onClick = { showCheckoutDialog = true },
                        modifier = Modifier.width(180.dp).testTag("cart_checkout_button")
                    )
                }
            }
        }
    }

    if (showCheckoutDialog && cartLines.isNotEmpty()) {
        CustomerCheckoutDialog(
            shop = shop,
            cartLines = cartLines,
            total = cartTotal,
            initialName = customerName,
            initialPhone = customerPhone,
            onDismiss = { showCheckoutDialog = false },
            onConfirm = { name, phone, isDelivery, address, pickupTime ->
                onPlaceCartOrder(name, phone, isDelivery, address, pickupTime)
                showCheckoutDialog = false
            }
        )
    }
}

@Composable
private fun CustomerCheckoutDialog(
    shop: ShopEntity?,
    cartLines: List<Pair<ProductEntity, Double>>,
    total: Double,
    initialName: String,
    initialPhone: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, phone: String, isDelivery: Boolean, address: String, pickupTime: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }
    val deliveryAllowed = shop?.homeDeliveryAvailable ?: false
    var isDelivery by remember { mutableStateOf(deliveryAllowed && !(shop?.storePickupAvailable ?: true)) }
    var address by remember { mutableStateOf("") }
    var pickupTime by remember { mutableStateOf("18:00") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBackground,
        title = { Text(stringResource(R.string.cart_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cartLines.forEach { (product, qty) ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${product.name} (${formatQty(qty)} ${product.unit})", style = MaterialTheme.typography.bodyMedium)
                        Text("₹${formatMoney(product.price * qty)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                HorizontalDivider(color = WarmBorder)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.cart_total_label), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("₹${formatMoney(total)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = SuccessGreen)
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.customer_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(stringResource(R.string.phone_number)) },
                    singleLine = true,
                    enabled = false,
                    modifier = Modifier.fillMaxWidth()
                )
                if (deliveryAllowed && (shop?.storePickupAvailable ?: true)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.delivery_label), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = isDelivery,
                            onCheckedChange = { isDelivery = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = PrimaryText, checkedTrackColor = PrimaryYellow)
                        )
                    }
                }
                if (isDelivery) {
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text(stringResource(R.string.delivery_address_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = pickupTime,
                        onValueChange = { pickupTime = it },
                        label = { Text(stringResource(R.string.pickup_time_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            PrimaryYellowButton(
                text = stringResource(R.string.cart_confirm_order_btn),
                enabled = phone.isNotBlank() && (!isDelivery || address.isNotBlank()),
                onClick = { onConfirm(name, phone, isDelivery, address, pickupTime) },
                modifier = Modifier.width(200.dp)
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel), color = SecondaryText)
            }
        }
    )
}
