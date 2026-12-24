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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.InventorySource
import com.example.data.local.InventoryTransactionEntity
import com.example.data.local.ProductEntity
import com.example.data.local.StockVerification
import com.example.data.repository.formatMoney
import com.example.data.repository.formatQty
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LowStockChip
import com.example.ui.components.PrimaryYellowButton
import com.example.ui.components.VerificationBadge
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppBackground
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.PrimaryYellow
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SecondaryYellow
import com.example.ui.theme.SoftYellowTint
import com.example.ui.theme.SuccessGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InventoryScreen(
    products: List<ProductEntity>,
    transactions: List<InventoryTransactionEntity>,
    openAddDialogInitially: Boolean = false,
    onAddDialogConsumed: () -> Unit = {},
    onAddStarterCatalog: () -> Unit,
    onAddProduct: (name: String, category: String, price: Double, unit: String, qty: Double, threshold: Double, verified: Boolean) -> Unit,
    onUpdateProduct: (ProductEntity) -> Unit,
    onDeleteProduct: (ProductEntity) -> Unit,
    onAdjustStock: (productId: Long, newQty: Double, markVerified: Boolean, source: String, note: String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("ALL") }
    var showAddDialog by remember(openAddDialogInitially) { mutableStateOf(openAddDialogInitially) }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }

    val categories = remember(products) {
        listOf("ALL") + products.map { it.category }.distinct().sorted()
    }
    val filtered = remember(products, searchQuery, selectedCategory) {
        products.filter { p ->
            val matchQuery = searchQuery.isBlank() || p.name.contains(searchQuery, true) || p.category.contains(searchQuery, true)
            val matchCat = selectedCategory == "ALL" || p.category == selectedCategory
            matchQuery && matchCat
        }
    }

    Scaffold(
        containerColor = AppBackground,
        floatingActionButton = {
            if (selectedTab == 0) {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    containerColor = PrimaryYellow,
                    contentColor = PrimaryText,
                    modifier = Modifier.testTag("add_product_fab")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add_product_title))
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(AppBackground)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = AppBackground,
                contentColor = PrimaryText
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.inventory_title), fontWeight = FontWeight.SemiBold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    text = { Text(stringResource(R.string.audit_log_title), fontWeight = FontWeight.SemiBold) }
                )
            }

            if (selectedTab == 0) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.search_products)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("inventory_search_input")
                    )
                    if (categories.size > 1) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(categories) { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(if (cat == "ALL") stringResource(R.string.all_categories) else cat) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SecondaryYellow,
                                        selectedLabelColor = PrimaryText
                                    )
                                )
                            }
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Inventory2,
                            title = stringResource(R.string.empty_inventory_title),
                            description = stringResource(R.string.empty_inventory_desc),
                            actionText = if (products.isEmpty()) stringResource(R.string.starter_catalog_btn) else null,
                            onAction = if (products.isEmpty()) onAddStarterCatalog else null
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered, key = { it.id }) { p ->
                            ProductCard(
                                product = p,
                                onEdit = { editingProduct = p },
                                onDelete = { onDeleteProduct(p) },
                                onDecrement = {
                                    onAdjustStock(
                                        p.id,
                                        (p.quantity - 1.0).coerceAtLeast(0.0),
                                        false,
                                        InventorySource.MANUAL,
                                        "Quick -1 adjustment"
                                    )
                                },
                                onIncrement = {
                                    onAdjustStock(
                                        p.id,
                                        p.quantity + 1.0,
                                        false,
                                        InventorySource.RESTOCK,
                                        "Quick +1 restock"
                                    )
                                },
                                onMarkVerified = {
                                    onAdjustStock(
                                        p.id,
                                        p.quantity,
                                        true,
                                        InventorySource.AUDIT,
                                        "Physically verified by shopkeeper"
                                    )
                                }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (transactions.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.History,
                                title = stringResource(R.string.audit_log_title),
                                description = stringResource(R.string.empty_inventory_desc)
                            )
                        }
                    } else {
                        items(transactions, key = { it.id }) { tx ->
                            val timeStr = remember(tx.createdAt) {
                                SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(tx.createdAt))
                            }
                            WarmCard(contentPadding = PaddingValues(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tx.productName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("${tx.source} • ${tx.note}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                                        Text(timeStr, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        val isPositive = tx.deltaQuantity >= 0
                                        Text(
                                            text = "${if (isPositive) "+" else ""}${formatQty(tx.deltaQuantity)}",
                                            color = if (isPositive) SuccessGreen else ErrorRed,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "${formatQty(tx.previousQuantity)} → ${formatQty(tx.newQuantity)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SecondaryText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        ProductEditorDialog(
            initial = null,
            onDismiss = {
                showAddDialog = false
                onAddDialogConsumed()
            },
            onSave = { name, cat, price, unit, qty, threshold, verified ->
                onAddProduct(name, cat, price, unit, qty, threshold, verified)
                showAddDialog = false
                onAddDialogConsumed()
            }
        )
    }

    editingProduct?.let { target ->
        ProductEditorDialog(
            initial = target,
            onDismiss = { editingProduct = null },
            onSave = { name, cat, price, unit, qty, threshold, verified ->
                onUpdateProduct(
                    target.copy(
                        name = name,
                        category = cat,
                        price = price,
                        unit = unit,
                        quantity = qty,
                        lowStockThreshold = threshold,
                        verificationStatus = if (verified) StockVerification.VERIFIED else StockVerification.ESTIMATED
                    )
                )
                editingProduct = null
            }
        )
    }
}

@Composable
private fun ProductCard(
    product: ProductEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onMarkVerified: () -> Unit
) {
    val isLow = product.quantity <= product.lowStockThreshold
    WarmCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(product.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${product.category} • ₹${formatMoney(product.price)} / ${product.unit}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    VerificationBadge(
                        status = product.verificationStatus,
                        verifiedLabel = stringResource(R.string.stock_verified),
                        estimatedLabel = stringResource(R.string.stock_estimated)
                    )
                    if (isLow) LowStockChip(stringResource(R.string.kpi_low_stock))
                }
            }
            Row {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.btn_edit), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.btn_delete), tint = ErrorRed, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDecrement) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease stock")
                }
                Text(
                    text = "${formatQty(product.quantity)} ${product.unit}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                IconButton(onClick = onIncrement) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase stock")
                }
            }
            if (product.verificationStatus != StockVerification.VERIFIED) {
                TextButton(onClick = onMarkVerified) {
                    Icon(Icons.Rounded.Verified, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.mark_verified), color = SuccessGreen, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun ProductEditorDialog(
    initial: ProductEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, category: String, price: Double, unit: String, qty: Double, threshold: Double, verified: Boolean) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "Atta & Grains") }
    var price by remember { mutableStateOf(initial?.price?.let { formatMoney(it) } ?: "") }
    var unit by remember { mutableStateOf(initial?.unit ?: "kg") }
    var qty by remember { mutableStateOf(initial?.quantity?.let { formatQty(it) } ?: "10") }
    var threshold by remember { mutableStateOf(initial?.lowStockThreshold?.let { formatQty(it) } ?: "5") }
    var verified by remember { mutableStateOf(initial?.verificationStatus == StockVerification.VERIFIED) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBackground,
        title = {
            Text(
                text = if (initial == null) stringResource(R.string.add_product_title) else stringResource(R.string.edit_product_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.product_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("product_name_input")
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text(stringResource(R.string.product_category)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = price,
                        onValueChange = { price = it },
                        label = { Text(stringResource(R.string.product_price)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text(stringResource(R.string.product_unit)) },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qty,
                        onValueChange = { qty = it },
                        label = { Text(stringResource(R.string.product_quantity)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = threshold,
                        onValueChange = { threshold = it },
                        label = { Text(stringResource(R.string.low_stock_threshold)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.mark_verified), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = verified,
                        onCheckedChange = { verified = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = PrimaryText, checkedTrackColor = PrimaryYellow)
                    )
                }
            }
        },
        confirmButton = {
            PrimaryYellowButton(
                text = stringResource(R.string.btn_save),
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        name.trim(),
                        category.trim(),
                        price.toDoubleOrNull() ?: 0.0,
                        unit.trim(),
                        qty.toDoubleOrNull() ?: 0.0,
                        threshold.toDoubleOrNull() ?: 5.0,
                        verified
                    )
                },
                modifier = Modifier.width(140.dp)
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel), color = SecondaryText)
            }
        }
    )
}
