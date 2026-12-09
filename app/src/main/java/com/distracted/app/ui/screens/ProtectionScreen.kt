package com.distracted.app.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.distracted.app.data.model.ProtectionMode
import com.distracted.app.system.PermissionChecker
import com.distracted.app.ui.MainUiState
import com.distracted.app.ui.components.BlockScreenEditorDialog
import com.distracted.app.ui.components.LocalPhotoPreview
import com.distracted.app.ui.components.PartnerSessionUnlockDialog
import com.distracted.app.ui.components.SetupPartnerPinDialog
import com.distracted.app.ui.components.StatusPill
import com.distracted.app.ui.theme.FocusIndigo
import com.distracted.app.ui.theme.GuardEmerald
import com.distracted.app.ui.theme.GuardEmeraldContainer
import com.distracted.app.ui.theme.ShieldRed
import com.distracted.app.ui.theme.ShieldRedContainer
import com.distracted.app.ui.theme.SlateOutline
import com.distracted.app.ui.theme.SlateSurface
import com.distracted.app.ui.theme.SlateSurfaceElevated
import com.distracted.app.ui.theme.TextSecondary
import com.distracted.app.ui.theme.WarnAmber
import com.distracted.app.ui.theme.WarnAmberContainer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProtectionScreen(
    state: MainUiState,
    permissionChecker: PermissionChecker,
    onToggleStrictMode: (Boolean) -> Unit,
    onUpdateBlockScreen: (message: String, pickedUri: Uri?, clearPhoto: Boolean) -> Unit,
    onSelectMode: (ProtectionMode) -> Unit,
    onSelectCooldownHours: (Int) -> Unit,
    onSetPartnerPin: (partnerName: String, pin: String) -> Unit,
    onToggleTamperGuard: (Boolean) -> Unit,
    onUnlockPartnerSession: (pin: String, onError: (String?) -> Unit) -> Unit,
    onLockPartnerSessionNow: () -> Unit,
    onApplyPending: (Long) -> Unit,
    onCancelPending: (Long) -> Unit
) {
    var showSetupPinDialog by remember { mutableStateOf(false) }
    var showPartnerUnlockDialog by remember { mutableStateOf(false) }
    var showBlockScreenEditor by remember { mutableStateOf(false) }
    val config = state.protectionConfig

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Self-Protection Vault",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Make changing rules hard on purpose. Tightening protection applies instantly; weakening protection is locked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Strict Mode Card (Survives reboots + locks Force-Stop Tamper Guard ON)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                border = BorderStroke(
                    1.dp,
                    if (config.strictModeEnabled) ShieldRed.copy(alpha = 0.7f) else SlateOutline
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.GppGood,
                        contentDescription = null,
                        tint = if (config.strictModeEnabled) ShieldRed else TextSecondary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Strict Mode",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (config.strictModeEnabled) {
                                StatusPill(
                                    text = "ARMED",
                                    containerColor = ShieldRedContainer,
                                    contentColor = Color(0xFFFCA5A5)
                                )
                            }
                        }
                        Text(
                            text = "Survives reboots and app kills, keeps Force-Stop Tamper Guard locked ON, and persists today's usage floor to disk. Disabling requires authorization.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = config.strictModeEnabled,
                        onCheckedChange = onToggleStrictMode
                    )
                }
            }
        }

        // Partner-Locked Block Screen Customization (Photo + Message)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                border = BorderStroke(1.dp, SlateOutline),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, tint = FocusIndigo)
                            Text(
                                text = "Lock Screen Message & Photo",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        StatusPill(
                            text = if (config.hasCustomBlockScreen) "LOCKED" else "DEFAULT",
                            containerColor = if (config.hasCustomBlockScreen) ShieldRedContainer else WarnAmberContainer,
                            contentColor = if (config.hasCustomBlockScreen) Color(0xFFFCA5A5) else WarnAmber
                        )
                    }

                    Text(
                        text = "Shown full-screen whenever a blocked app is opened, with only an \"I accept I failed today\" button. Once set by ${config.partnerName}, changing it requires authorization.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    if (!config.customBlockPhotoPath.isNullOrBlank()) {
                        LocalPhotoPreview(
                            filePath = config.customBlockPhotoPath,
                            height = 140.dp
                        )
                    }

                    Surface(
                        color = SlateSurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = config.customBlockMessage.ifBlank {
                                "\"Past-you set this lock while clear-headed. Put the phone down.\""
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    Button(
                        onClick = { showBlockScreenEditor = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (config.hasCustomBlockScreen) "Edit Message & Photo (Protected)"
                            else "Set Partner Message & Photo"
                        )
                    }
                }
            }
        }

        // Protection Mode Selector
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                border = BorderStroke(1.dp, SlateOutline),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = ShieldRed)
                        Text(
                            text = "Rule Change Lock Mode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    ModeOptionRow(
                        title = "24-Hour Waiting Period",
                        subtitle = "Any rule weakening must wait out the cooling-off timer before applying.",
                        selected = config.mode == ProtectionMode.COOLDOWN,
                        onClick = { onSelectMode(ProtectionMode.COOLDOWN) }
                    )
                    ModeOptionRow(
                        title = "Partner PIN or Waiting Period",
                        subtitle = "${config.partnerName} can approve immediately with PIN, or you can wait ${config.cooldownHours}h.",
                        selected = config.mode == ProtectionMode.PIN_OR_COOLDOWN,
                        onClick = { onSelectMode(ProtectionMode.PIN_OR_COOLDOWN) }
                    )
                    ModeOptionRow(
                        title = "Strict: Partner PIN Only",
                        subtitle = "No timer bypass. Only ${config.partnerName}'s PIN can weaken or delete rules.",
                        selected = config.mode == ProtectionMode.STRICT_PIN,
                        onClick = { onSelectMode(ProtectionMode.STRICT_PIN) }
                    )
                    ModeOptionRow(
                        title = "Unlocked (No Friction)",
                        subtitle = "Rules can be changed immediately. Not recommended if willpower fades at night.",
                        selected = config.mode == ProtectionMode.NONE,
                        onClick = { onSelectMode(ProtectionMode.NONE) }
                    )
                }
            }
        }

        // Waiting Period Duration
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                border = BorderStroke(1.dp, SlateOutline),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Waiting Period Length",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Uses both monotonic device uptime and wall clock so changing phone time can't skip the wait.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(12, 24, 48, 72).forEach { hours ->
                            FilterChip(
                                selected = config.cooldownHours == hours,
                                onClick = { onSelectCooldownHours(hours) },
                                label = { Text("${hours}h") }
                            )
                        }
                    }
                }
            }
        }

        // Accountability Partner PIN
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                border = BorderStroke(1.dp, SlateOutline),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, tint = FocusIndigo)
                            Text(
                                text = "Accountability Partner PIN",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        StatusPill(
                            text = if (config.hasPartnerPin) "SET" else "NOT SET",
                            containerColor = if (config.hasPartnerPin) GuardEmeraldContainer else WarnAmberContainer,
                            contentColor = if (config.hasPartnerPin) GuardEmerald else WarnAmber
                        )
                    }

                    Text(
                        text = if (config.hasPartnerPin) {
                            "PIN is securely hashed (PBKDF2-SHA256) for ${config.partnerName}. 5 wrong attempts trigger a 5-minute lockout."
                        } else {
                            "Ask your sister or a trusted friend to enter a secret PIN so future-you can't disable limits at 1 AM."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { showSetupPinDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (config.hasPartnerPin) "Change PIN" else "Set Partner PIN")
                        }
                        if (config.hasPartnerPin) {
                            OutlinedButton(
                                onClick = {
                                    if (state.partnerSessionRemainingMillis > 0L) {
                                        onLockPartnerSessionNow()
                                    } else {
                                        showPartnerUnlockDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    if (state.partnerSessionRemainingMillis > 0L) "Re-lock Now" else "Partner Unlock"
                                )
                            }
                        }
                    }
                }
            }
        }

        // Anti-Tamper Defenses
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                border = BorderStroke(1.dp, SlateOutline),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = ShieldRed)
                        Text(
                            text = "Anti-Tamper Defenses",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Force-Stop & Settings Tamper Guard",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Immediately ejects you out of Distracted's App Info (Force Stop / Uninstall), Accessibility toggle, and Android Date & Time settings while locked.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = config.effectiveTamperGuardEnabled,
                            onCheckedChange = onToggleTamperGuard
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.AdminPanelSettings,
                            contentDescription = null,
                            tint = if (state.permissionStatus.deviceAdminActive) GuardEmerald else TextSecondary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Uninstall & Force-Stop Shield (Device Admin)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Hardens Distracted against impulsive uninstall and Force Stop directly in Android OS settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        if (state.permissionStatus.deviceAdminActive) {
                            StatusPill(
                                text = "ACTIVE",
                                containerColor = ShieldRedContainer,
                                contentColor = Color(0xFFFCA5A5)
                            )
                        } else {
                            OutlinedButton(onClick = { permissionChecker.openDeviceAdminSettings() }) {
                                Text("Enable")
                            }
                        }
                    }
                }
            }
        }

        if (state.pendingChanges.isNotEmpty()) {
            item {
                Text(
                    text = "Cooling-Off Queue (${state.pendingChanges.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(state.pendingChanges, key = { it.change.id }) { item ->
                PendingChangeCard(
                    item = item,
                    onApply = { onApplyPending(item.change.id) },
                    onCancel = { onCancelPending(item.change.id) }
                )
            }
        }
    }

    if (showBlockScreenEditor) {
        BlockScreenEditorDialog(
            currentMessage = config.customBlockMessage,
            currentPhotoPath = config.customBlockPhotoPath,
            partnerName = config.partnerName,
            onSave = onUpdateBlockScreen,
            onDismiss = { showBlockScreenEditor = false }
        )
    }

    if (showSetupPinDialog) {
        SetupPartnerPinDialog(
            currentPartnerName = config.partnerName,
            hasExistingPin = config.hasPartnerPin,
            onSave = onSetPartnerPin,
            onDismiss = { showSetupPinDialog = false }
        )
    }

    if (showPartnerUnlockDialog) {
        PartnerSessionUnlockDialog(
            partnerName = config.partnerName,
            onUnlock = onUnlockPartnerSession,
            onDismiss = { showPartnerUnlockDialog = false }
        )
    }
}

@Composable
private fun ModeOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.padding(start = 6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}
