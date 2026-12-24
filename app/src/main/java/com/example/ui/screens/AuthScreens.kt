package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import com.example.ui.components.PrimaryYellowButton
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppBackground
import com.example.ui.theme.ErrorContainer
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.PrimaryYellow
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SoftYellowTint
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen

enum class AuthMode { LOGIN, REGISTER, FORGOT }

@Composable
fun AuthScreen(
    uiLanguageCode: String,
    isLoading: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onChangeLanguageClick: () -> Unit,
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
        openingHour: String,
        closingHour: String,
        homeDelivery: Boolean,
        storePickup: Boolean
    ) -> Unit
) {
    var mode by remember { mutableStateOf(AuthMode.REGISTER) }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var shopName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var village by remember { mutableStateOf("") }
    var pinCode by remember { mutableStateOf("") }
    var openHour by remember { mutableStateOf("08:00") }
    var closeHour by remember { mutableStateOf("21:30") }
    var homeDelivery by remember { mutableStateOf(true) }
    var storePickup by remember { mutableStateOf(true) }
    var resetSent by remember { mutableStateOf(false) }

    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_welcome_shop) else null
    val langSpec = LanguageRegistry.findByCode(uiLanguageCode)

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
            // Top Brand + Language Switcher Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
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
                Surface(
                    shape = RoundedCornerShape(50),
                    color = SoftYellowTint,
                    modifier = Modifier
                        .clickable(onClick = onChangeLanguageClick)
                        .testTag("auth_lang_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimaryText)
                        Spacer(Modifier.width(6.dp))
                        Text(langSpec.nativeName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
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

            Spacer(Modifier.height(18.dp))
            Text(
                text = when (mode) {
                    AuthMode.LOGIN -> stringResource(R.string.auth_login_title)
                    AuthMode.REGISTER -> stringResource(R.string.auth_register_title)
                    AuthMode.FORGOT -> stringResource(R.string.auth_forgot_title)
                },
                style = MaterialTheme.typography.headlineMedium,
                color = PrimaryText
            )
            Spacer(Modifier.height(12.dp))

            if (!errorMessage.isNullOrBlank()) {
                WarmCard(
                    containerColor = ErrorContainer,
                    borderColor = ErrorRed.copy(alpha = 0.3f),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text(errorMessage, color = ErrorRed, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(10.dp))
            }

            if (resetSent && mode == AuthMode.FORGOT) {
                WarmCard(
                    containerColor = SuccessContainer,
                    borderColor = SuccessGreen.copy(alpha = 0.3f),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text(stringResource(R.string.auth_reset_sent), color = SuccessGreen, style = MaterialTheme.typography.bodyMedium)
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
                    modifier = Modifier.fillMaxWidth().testTag("auth_identifier_input")
                )

                if (mode != AuthMode.FORGOT) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; onClearError() },
                        label = { Text(stringResource(R.string.auth_password)) },
                        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                    )
                }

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

                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.shop_setup_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText
                    )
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
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = openHour,
                            onValueChange = { openHour = it },
                            label = { Text(stringResource(R.string.opening_hour)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = closeHour,
                            onValueChange = { closeHour = it },
                            label = { Text(stringResource(R.string.closing_hour)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.home_delivery), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = homeDelivery,
                            onCheckedChange = { homeDelivery = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = PrimaryText, checkedTrackColor = PrimaryYellow)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
                    CircularProgressIndicator(
                        color = PrimaryYellow,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                } else {
                    when (mode) {
                        AuthMode.LOGIN -> PrimaryYellowButton(
                            text = stringResource(R.string.auth_login_btn),
                            onClick = { onLogin(identifier, password) },
                            modifier = Modifier.testTag("login_submit_button")
                        )
                        AuthMode.REGISTER -> PrimaryYellowButton(
                            text = stringResource(R.string.auth_register_btn),
                            onClick = {
                                onRegister(
                                    identifier, password, confirmPassword,
                                    ownerName, shopName, phone, address,
                                    village, pinCode, openHour, closeHour,
                                    homeDelivery, storePickup
                                )
                            },
                            modifier = Modifier.testTag("register_submit_button")
                        )
                        AuthMode.FORGOT -> PrimaryYellowButton(
                            text = stringResource(R.string.auth_reset_btn),
                            onClick = { resetSent = true }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (mode == AuthMode.LOGIN) {
                    TextButton(onClick = { mode = AuthMode.FORGOT; resetSent = false }) {
                        Text(stringResource(R.string.auth_forgot_link), color = SecondaryText)
                    }
                    TextButton(onClick = { mode = AuthMode.REGISTER; onClearError() }) {
                        Text(stringResource(R.string.auth_switch_to_register), color = PrimaryText, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(onClick = { mode = AuthMode.LOGIN; onClearError() }) {
                        Text(stringResource(R.string.auth_switch_to_login), color = PrimaryText, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
