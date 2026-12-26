package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.core.locale.LanguageRegistry
import com.example.data.ai.SpeechStatus
import com.example.data.local.ProductEntity
import com.example.data.local.ShopEntity
import com.example.data.repository.formatMoney
import com.example.data.repository.formatQty
import com.example.ui.VoiceUiState
import com.example.ui.components.PrimaryYellowButton
import com.example.ui.components.SecondaryWarmButton
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppBackground
import com.example.ui.theme.CardBackground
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
import com.example.ui.theme.WarningContainer

@Composable
fun VoiceAssistantScreen(
    shop: ShopEntity?,
    products: List<ProductEntity> = emptyList(),
    conversationLanguageCode: String,
    voiceState: VoiceUiState,
    speechStatus: SpeechStatus,
    isShopOwner: Boolean = true,
    defaultCustomerName: String = "",
    defaultCustomerPhone: String = "",
    onModeChange: (String) -> Unit,
    onSelectConversationLanguage: (String) -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onStopSpeaking: () -> Unit = {},
    onSendMessage: (String) -> Unit,
    onConfirmStockUpdate: () -> Unit,
    onDismissStockUpdate: () -> Unit,
    onConfirmOrder: (name: String, phone: String, isDelivery: Boolean, address: String, pickupTime: String) -> Unit,
    onDismissOrder: () -> Unit
) {
    val context = LocalContext.current
    var textInput by remember { mutableStateOf("") }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPermission = granted
        if (granted) onStartListening()
    }

    val infinite = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulseScale"
    )

    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_voice_banner) else null
    val selectedLangSpec = if (conversationLanguageCode == LanguageRegistry.AUTO_DETECT_CODE) null
    else LanguageRegistry.findByCode(conversationLanguageCode)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Mode Switcher & Banner (Customers are locked to CUSTOMER mode via RBAC)
            item {
                if (isShopOwner) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = voiceState.mode == "SHOPKEEPER",
                            onClick = { onModeChange("SHOPKEEPER") },
                            label = { Text(stringResource(R.string.mode_shopkeeper), fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PrimaryYellow,
                                selectedLabelColor = PrimaryText
                            ),
                            modifier = Modifier.testTag("voice_mode_shopkeeper")
                        )
                        FilterChip(
                            selected = voiceState.mode == "CUSTOMER",
                            onClick = { onModeChange("CUSTOMER") },
                            label = { Text(stringResource(R.string.mode_customer), fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PrimaryYellow,
                                selectedLabelColor = PrimaryText
                            ),
                            modifier = Modifier.testTag("voice_mode_customer")
                        )
                    }
                } else {
                    Surface(shape = RoundedCornerShape(50), color = SoftYellowTint) {
                        Text(
                            text = stringResource(R.string.mode_customer),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryText,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))

                // Independent Customer Conversation Language Strip
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp), tint = SecondaryText)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.conv_language_label), style = MaterialTheme.typography.labelMedium, color = SecondaryText)
                }
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = conversationLanguageCode == LanguageRegistry.AUTO_DETECT_CODE,
                            onClick = { onSelectConversationLanguage(LanguageRegistry.AUTO_DETECT_CODE) },
                            label = { Text(stringResource(R.string.auto_detect)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SecondaryYellow)
                        )
                    }
                    items(LanguageRegistry.supportedLanguages, key = { it.code }) { spec ->
                        FilterChip(
                            selected = conversationLanguageCode == spec.code,
                            onClick = { onSelectConversationLanguage(spec.code) },
                            label = { Text(spec.nativeName) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SecondaryYellow)
                        )
                    }
                }
            }

            // Honest Sarvam TTS unsupported warning for Assamese/Urdu
            if (selectedLangSpec != null && !selectedLangSpec.sarvamTtsSupported) {
                item {
                    WarmCard(containerColor = WarningContainer, borderColor = WarningAmber.copy(alpha = 0.35f), contentPadding = PaddingValues(12.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = selectedLangSpec.ttsFallbackNote ?: stringResource(R.string.tts_fallback_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = PrimaryText
                            )
                        }
                    }
                }
            }

            // Voice Hero & Quick Prompts when empty
            if (voiceState.messages.isEmpty()) {
                item {
                    AsyncImage(
                        model = R.drawable.img_voice_banner,
                        contentDescription = "Voice assistant sound waves",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 7f)
                            .clip(RoundedCornerShape(18.dp))
                    )
                    Spacer(Modifier.height(10.dp))
                    if (products.isEmpty()) {
                        WarmCard(containerColor = SoftYellowTint, borderColor = PrimaryYellow.copy(alpha = 0.5f), contentPadding = PaddingValues(12.dp)) {
                            Text(
                                text = if (isShopOwner) stringResource(R.string.voice_empty_inventory_hint)
                                else stringResource(R.string.customer_catalog_empty_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = PrimaryText
                            )
                        }
                    } else {
                        val firstProd = products.first()
                        val suggestions = if (voiceState.mode == "SHOPKEEPER") {
                            listOf(
                                "${firstProd.name} ka stock kitna hai?",
                                "5 ${firstProd.unit} ${firstProd.name} aaya hai"
                            )
                        } else {
                            listOf(
                                "${firstProd.name} ka kya rate hai?",
                                "Mujhe 1 ${firstProd.unit} ${firstProd.name} chahiye"
                            )
                        }
                        suggestions.forEach { sample ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = SoftYellowTint,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable { onSendMessage(sample) }
                            ) {
                                Text(
                                    text = "\"$sample\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PrimaryText,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Conversation Bubbles
            items(voiceState.messages, key = { it.id }) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (msg.isUser) PrimaryYellow else CardBackground,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth(0.86f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
                            if (!msg.isUser && !msg.detectedLanguage.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${LanguageRegistry.findByCode(msg.detectedLanguage).nativeName}${if (msg.isCodeMixed) " • Code-mix" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SecondaryText
                                )
                            }
                        }
                    }
                }
            }

            // Proposed Stock Update Confirmation Card (Shop Owner only)
            if (isShopOwner) voiceState.pendingStockUpdate?.let { pending ->
                item {
                    WarmCard(containerColor = SoftYellowTint, borderColor = PrimaryYellow) {
                        Text(stringResource(R.string.confirm_update_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${pending.productName}: ${pending.action} ${formatQty(pending.quantity)} ${pending.unit}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (pending.isAmbiguous) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Ambiguous command detected — please verify before saving.",
                                style = MaterialTheme.typography.bodySmall,
                                color = WarningAmber
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryWarmButton(
                                text = stringResource(R.string.btn_cancel),
                                onClick = onDismissStockUpdate,
                                modifier = Modifier.weight(1f)
                            )
                            PrimaryYellowButton(
                                text = stringResource(R.string.btn_confirm),
                                onClick = onConfirmStockUpdate,
                                modifier = Modifier.weight(1f).testTag("confirm_stock_update_btn")
                            )
                        }
                    }
                }
            }

            // Proposed Customer Order Confirmation Card (17-step explicit confirmation gate!)
            voiceState.pendingOrderDraft?.let { draft ->
                item {
                    OrderConfirmationCard(
                        shop = shop,
                        draft = draft,
                        defaultCustomerName = defaultCustomerName,
                        defaultCustomerPhone = defaultCustomerPhone,
                        onConfirm = onConfirmOrder,
                        onDismiss = onDismissOrder
                    )
                }
            }

            // WhatsApp confirmation prepared preview
            voiceState.lastWhatsAppPreview?.let { wa ->
                item {
                    WarmCard(containerColor = SuccessContainer, borderColor = SuccessGreen.copy(alpha = 0.35f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.whatsapp_ready), style = MaterialTheme.typography.titleSmall, color = SuccessGreen, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(wa, style = MaterialTheme.typography.bodySmall, color = PrimaryText)
                    }
                }
            }

            // Errors & Notices
            item {
                AnimatedVisibility(!voiceState.error.isNullOrBlank()) {
                    WarmCard(containerColor = ErrorContainer, borderColor = ErrorRed.copy(alpha = 0.35f), contentPadding = PaddingValues(12.dp)) {
                        Text(voiceState.error.orEmpty(), color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            speechStatus.sttError?.let { err ->
                item {
                    Text(err, color = WarningAmber, style = MaterialTheme.typography.bodySmall)
                }
            }
            speechStatus.ttsNotice?.let { notice ->
                item {
                    Text(notice, color = SecondaryText, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (voiceState.isProcessing) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = PrimaryYellow, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.thinking_label), style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    }
                }
            }
        }

        // Bottom Voice + Text Input Bar
        Surface(color = CardBackground, tonalElevation = 3.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (!hasMicPermission) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.mic_permission_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = WarningAmber,
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryWarmButton(
                            text = stringResource(R.string.grant_permission),
                            onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                        )
                    }
                }
                if (speechStatus.isSpeaking) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.assistant_speaking_barge_in),
                            style = MaterialTheme.typography.bodySmall,
                            color = SuccessGreen,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryWarmButton(
                            text = stringResource(R.string.stop_speaking_btn),
                            onClick = onStopSpeaking
                        )
                    }
                }
                if (speechStatus.isListening && speechStatus.partialText.isNotBlank()) {
                    Text(
                        text = speechStatus.partialText,
                        style = MaterialTheme.typography.bodySmall,
                        color = PrimaryText,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        placeholder = { Text(stringResource(R.string.type_command_hint), maxLines = 1) },
                        singleLine = true,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f).testTag("voice_text_input")
                    )
                    IconButton(
                        onClick = {
                            if (textInput.isNotBlank()) {
                                onSendMessage(textInput)
                                textInput = ""
                            }
                        },
                        modifier = Modifier.testTag("voice_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.send_btn), tint = PrimaryText)
                    }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .scale(if (speechStatus.isListening) pulseScale else 1f)
                            .clip(CircleShape)
                            .background(if (speechStatus.isListening) ErrorRed else PrimaryYellow)
                            .clickable {
                                if (speechStatus.isListening) {
                                    onStopListening()
                                } else {
                                    onStopSpeaking()
                                    if (hasMicPermission) {
                                        onStartListening()
                                    } else {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            }
                            .testTag("voice_mic_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (speechStatus.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (speechStatus.isListening) "Stop listening" else stringResource(R.string.tap_to_speak),
                            tint = if (speechStatus.isListening) AppBackground else PrimaryText,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderConfirmationCard(
    shop: ShopEntity?,
    draft: com.example.data.ai.ProposedOrderDraft,
    defaultCustomerName: String = "",
    defaultCustomerPhone: String = "",
    onConfirm: (name: String, phone: String, isDelivery: Boolean, address: String, pickupTime: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(draft) { mutableStateOf(draft.customerName.ifBlank { defaultCustomerName }) }
    var phone by remember(draft) { mutableStateOf(draft.customerPhone.ifBlank { defaultCustomerPhone }) }
    var isDelivery by remember(draft) { mutableStateOf(draft.isHomeDelivery && (shop?.homeDeliveryAvailable ?: true)) }
    var address by remember(draft) { mutableStateOf(draft.deliveryAddress) }
    var pickupTime by remember(draft) { mutableStateOf(draft.pickupTime.ifBlank { shop?.openingHour ?: "10:00" }) }
    val total = draft.items.sumOf { it.lineTotal }

    WarmCard(containerColor = SoftYellowTint, borderColor = PrimaryYellow) {
        Text(stringResource(R.string.confirm_order_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        draft.items.forEach { item ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${item.productName} (${formatQty(item.quantity)} ${item.unit})", style = MaterialTheme.typography.bodyMedium)
                Text("₹${formatMoney(item.lineTotal)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("₹${formatMoney(total)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = SuccessGreen)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Customer Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(stringResource(R.string.phone_number)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (shop?.homeDeliveryAvailable == true) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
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
        Spacer(Modifier.height(6.dp))
        if (isDelivery) {
            OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Delivery Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        } else {
            OutlinedTextField(value = pickupTime, onValueChange = { pickupTime = it }, label = { Text("Pickup Time (HH:MM, ${shop?.openingHour ?: "08:00"}-${shop?.closingHour ?: "21:30"})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryWarmButton(text = stringResource(R.string.btn_cancel), onClick = onDismiss, modifier = Modifier.weight(1f))
            PrimaryYellowButton(
                text = stringResource(R.string.btn_confirm),
                enabled = phone.isNotBlank(),
                onClick = { onConfirm(name, phone, isDelivery, address, pickupTime) },
                modifier = Modifier.weight(1f).testTag("confirm_customer_order_btn")
            )
        }
    }
}
