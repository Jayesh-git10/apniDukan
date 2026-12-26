package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.locale.LanguageRegistry
import com.example.data.local.UserRole
import com.example.data.remote.ShopPublicDto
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

enum class AuthMode { LOGIN, REGISTER }

/**
 * Two-step Role-Based Authentication flow:
 * 1) Role picker landing screen (visually distinct Shop Owner vs Customer cards).
 * 2) Dedicated Owner Login/Register OR Dedicated Customer Login/Register backed by FastAPI JWT endpoints.
 */
@Composable
fun AuthScreen(
    uiLanguageCode: String,
    backendBaseUrl: String,
    isLoading: Boolean,
    errorMessage: String?,
    availableShops: List<ShopPublicDto>,
    onClearError: () -> Unit,
    onChangeLanguageClick: () -> Unit,
    onSaveBackendUrl: (String) -> Unit,
    onRefreshShops: () -> Unit,
    onLoginOwner: (identifier: String, password: String) -> Unit,
    onLoginCustomer: (identifier: String, password: String) -> Unit,
    onRegisterOwner: (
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
    ) -> Unit,
    onRegisterCustomer: (
        identifier: String,
        password: String,
        confirmPassword: String,
        customerName: String,
        phoneNumber: String,
        targetShopId: Long?
    ) -> Unit
) {
    var selectedRole by remember { mutableStateOf<String?>(null) }
    var showServerDialog by remember { mutableStateOf(false) }
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_welcome_shop) else null
    val langSpec = LanguageRegistry.findByCode(uiLanguageCode)

    LaunchedEffect(selectedRole, backendBaseUrl) {
        if (selectedRole == UserRole.CUSTOMER) {
            onRefreshShops()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
            // Top bar: brand + server URL + language switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryText
                    )
                    Text(
                        text = stringResource(R.string.tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = SoftYellowTint,
                        modifier = Modifier
                            .clickable { showServerDialog = true }
                            .testTag("auth_server_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(15.dp), tint = PrimaryText)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.server_url_btn), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = SoftYellowTint,
                        modifier = Modifier
                            .clickable(onClick = onChangeLanguageClick)
                            .testTag("auth_lang_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(15.dp), tint = PrimaryText)
                            Spacer(Modifier.width(4.dp))
                            Text(langSpec.nativeName, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (selectedRole == null) {
                AsyncImage(
                    model = R.drawable.img_welcome_shop,
                    contentDescription = "ApniDukan kirana shop illustration",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(20.dp))
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.auth_pick_role_title),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryText
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.auth_pick_role_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SecondaryText
                )
                Spacer(Modifier.height(16.dp))

                // Shop Owner Entry Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SoftYellowTint,
                    border = BorderStroke(2.dp, PrimaryYellow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onClearError()
                            selectedRole = UserRole.SHOP_OWNER
                        }
                        .testTag("pick_role_owner")
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(PrimaryYellow),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Storefront, contentDescription = null, tint = PrimaryText, modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.role_shop_owner),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryText
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.role_shop_owner_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Customer Entry Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AppBackground,
                    border = BorderStroke(1.5.dp, SecondaryYellow),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onClearError()
                            selectedRole = UserRole.CUSTOMER
                        }
                        .testTag("pick_role_customer")
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(SoftYellowTint),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.ShoppingBag, contentDescription = null, tint = PrimaryText, modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.role_customer),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryText
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.role_customer_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Server: $backendBaseUrl",
                    style = MaterialTheme.typography.labelSmall,
                    color = SecondaryText
                )
            } else if (selectedRole == UserRole.SHOP_OWNER) {
                OwnerAuthForm(
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    onClearError = onClearError,
                    onBackToRoles = { onClearError(); selectedRole = null },
                    onLogin = onLoginOwner,
                    onRegister = onRegisterOwner
                )
            } else {
                CustomerAuthForm(
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    availableShops = availableShops,
                    onClearError = onClearError,
                    onRefreshShops = onRefreshShops,
                    onBackToRoles = { onClearError(); selectedRole = null },
                    onLogin = onLoginCustomer,
                    onRegister = onRegisterCustomer
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showServerDialog) {
        var urlDraft by remember(backendBaseUrl) { mutableStateOf(backendBaseUrl) }
        AlertDialog(
            onDismissRequest = { showServerDialog = false },
            containerColor = AppBackground,
            title = { Text(stringResource(R.string.server_url_dialog_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.server_url_dialog_hint), style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text(stringResource(R.string.backend_url_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                PrimaryYellowButton(
                    text = stringResource(R.string.btn_save),
                    onClick = {
                        onSaveBackendUrl(urlDraft.trim())
                        showServerDialog = false
                    },
                    modifier = Modifier.width(120.dp)
                )
            },
            dismissButton = {
                TextButton(onClick = { showServerDialog = false }) {
                    Text(stringResource(R.string.btn_cancel), color = SecondaryText)
                }
            }
        )
    }
}

@Composable
private fun OwnerAuthForm(
    isLoading: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onBackToRoles: () -> Unit,
    onLogin: (String, String) -> Unit,
    onRegister: (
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
    ) -> Unit
) {
    var mode by remember { mutableStateOf(AuthMode.LOGIN) }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var shopName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var village by remember { mutableStateOf("") }
    var pinCode by remember { mutableStateOf("") }
    var homeDelivery by remember { mutableStateOf(true) }
    var storePickup by remember { mutableStateOf(true) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBackToRoles) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.auth_switch_role))
        }
        Surface(shape = RoundedCornerShape(50), color = PrimaryYellow) {
            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Storefront, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimaryText)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.role_shop_owner), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = if (mode == AuthMode.LOGIN) stringResource(R.string.auth_owner_login_title) else stringResource(R.string.auth_owner_register_title),
        style = MaterialTheme.typography.headlineMedium,
        color = PrimaryText
    )
    Spacer(Modifier.height(10.dp))

    if (!errorMessage.isNullOrBlank()) {
        WarmCard(containerColor = ErrorContainer, borderColor = ErrorRed.copy(alpha = 0.3f), contentPadding = PaddingValues(12.dp)) {
            Text(errorMessage, color = ErrorRed, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(10.dp))
    }

    WarmCard(containerColor = SoftYellowTint, borderColor = PrimaryYellow) {
        OutlinedTextField(
            value = identifier,
            onValueChange = { identifier = it; onClearError() },
            label = { Text(stringResource(R.string.auth_email_or_phone)) },
            leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("owner_identifier_input")
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; onClearError() },
            label = { Text(stringResource(R.string.auth_password)) },
            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("owner_password_input")
        )
        if (mode == AuthMode.REGISTER) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it; onClearError() },
                label = { Text(stringResource(R.string.auth_confirm_password)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.shop_setup_title), style = MaterialTheme.typography.titleMedium, color = PrimaryText)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = shopName,
                onValueChange = { shopName = it },
                label = { Text(stringResource(R.string.shop_name)) },
                leadingIcon = { Icon(Icons.Rounded.Store, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("shop_name_input")
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = ownerName,
                onValueChange = { ownerName = it },
                label = { Text(stringResource(R.string.owner_name)) },
                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("owner_name_input")
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text(stringResource(R.string.phone_number)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text(stringResource(R.string.shop_address)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = village,
                    onValueChange = { village = it },
                    label = { Text(stringResource(R.string.village_town)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = pinCode,
                    onValueChange = { pinCode = it },
                    label = { Text(stringResource(R.string.pin_code)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.75f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.home_delivery), style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = homeDelivery,
                    onCheckedChange = { homeDelivery = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = PrimaryText, checkedTrackColor = PrimaryYellow)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.store_pickup), style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = storePickup,
                    onCheckedChange = { storePickup = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = PrimaryText, checkedTrackColor = PrimaryYellow)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        if (isLoading) {
            CircularProgressIndicator(color = PrimaryYellow, modifier = Modifier.align(Alignment.CenterHorizontally))
        } else {
            PrimaryYellowButton(
                text = if (mode == AuthMode.LOGIN) stringResource(R.string.auth_login_btn) else stringResource(R.string.auth_register_btn),
                onClick = {
                    if (mode == AuthMode.LOGIN) {
                        onLogin(identifier, password)
                    } else {
                        onRegister(identifier, password, confirmPassword, ownerName, shopName, phone, address, village, pinCode, homeDelivery, storePickup)
                    }
                },
                modifier = Modifier.testTag("owner_submit_button")
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onBackToRoles) {
            Text(stringResource(R.string.auth_switch_role), color = SecondaryText)
        }
        TextButton(onClick = { onClearError(); mode = if (mode == AuthMode.LOGIN) AuthMode.REGISTER else AuthMode.LOGIN }) {
            Text(
                text = if (mode == AuthMode.LOGIN) stringResource(R.string.auth_switch_to_register) else stringResource(R.string.auth_switch_to_login),
                color = PrimaryText,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CustomerAuthForm(
    isLoading: Boolean,
    errorMessage: String?,
    availableShops: List<ShopPublicDto>,
    onClearError: () -> Unit,
    onRefreshShops: () -> Unit,
    onBackToRoles: () -> Unit,
    onLogin: (String, String) -> Unit,
    onRegister: (
        identifier: String,
        password: String,
        confirmPassword: String,
        customerName: String,
        phoneNumber: String,
        targetShopId: Long?
    ) -> Unit
) {
    var mode by remember { mutableStateOf(AuthMode.LOGIN) }
    var selectedShopId by remember(availableShops) { mutableStateOf(availableShops.firstOrNull()?.id) }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var customerName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBackToRoles) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.auth_switch_role))
        }
        Surface(shape = RoundedCornerShape(50), color = SoftYellowTint, border = BorderStroke(1.dp, SecondaryYellow)) {
            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ShoppingBag, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimaryText)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.role_customer), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = if (mode == AuthMode.LOGIN) stringResource(R.string.auth_customer_login_title) else stringResource(R.string.auth_customer_register_title),
        style = MaterialTheme.typography.headlineMedium,
        color = PrimaryText
    )
    Spacer(Modifier.height(10.dp))

    if (!errorMessage.isNullOrBlank()) {
        WarmCard(containerColor = ErrorContainer, borderColor = ErrorRed.copy(alpha = 0.3f), contentPadding = PaddingValues(12.dp)) {
            Text(errorMessage, color = ErrorRed, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(10.dp))
    }

    WarmCard {
        OutlinedTextField(
            value = identifier,
            onValueChange = { identifier = it; onClearError() },
            label = { Text(stringResource(R.string.auth_email_or_phone)) },
            leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("customer_identifier_input")
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; onClearError() },
            label = { Text(stringResource(R.string.auth_password)) },
            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("customer_password_input")
        )

        if (mode == AuthMode.REGISTER) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it; onClearError() },
                label = { Text(stringResource(R.string.auth_confirm_password)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.customer_setup_title), style = MaterialTheme.typography.titleMedium, color = PrimaryText)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = customerName,
                onValueChange = { customerName = it },
                label = { Text(stringResource(R.string.customer_name_label)) },
                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("customer_name_input")
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text(stringResource(R.string.phone_number)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.select_shop_label), style = MaterialTheme.typography.labelLarge, color = PrimaryText)
                TextButton(onClick = onRefreshShops) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimaryText)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.btn_refresh), color = PrimaryText, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (availableShops.isEmpty()) {
                Text(
                    text = stringResource(R.string.auth_no_shops_yet),
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
            } else {
                availableShops.forEach { s ->
                    FilterChip(
                        selected = selectedShopId == s.id,
                        onClick = { selectedShopId = s.id },
                        label = {
                            Text(
                                if (s.village_or_town.isNotBlank()) "${s.shop_name} • ${s.village_or_town}" else s.shop_name
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PrimaryYellow),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        if (isLoading) {
            CircularProgressIndicator(color = PrimaryYellow, modifier = Modifier.align(Alignment.CenterHorizontally))
        } else {
            PrimaryYellowButton(
                text = if (mode == AuthMode.LOGIN) stringResource(R.string.auth_customer_login_btn) else stringResource(R.string.auth_customer_register_btn),
                enabled = mode == AuthMode.LOGIN || availableShops.isNotEmpty(),
                onClick = {
                    if (mode == AuthMode.LOGIN) {
                        onLogin(identifier, password)
                    } else {
                        onRegister(identifier, password, confirmPassword, customerName, phone, selectedShopId)
                    }
                },
                modifier = Modifier.testTag("customer_submit_button")
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onBackToRoles) {
            Text(stringResource(R.string.auth_switch_role), color = SecondaryText)
        }
        TextButton(onClick = { onClearError(); mode = if (mode == AuthMode.LOGIN) AuthMode.REGISTER else AuthMode.LOGIN }) {
            Text(
                text = if (mode == AuthMode.LOGIN) "New customer? Register" else "Already registered? Login",
                color = PrimaryText,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
