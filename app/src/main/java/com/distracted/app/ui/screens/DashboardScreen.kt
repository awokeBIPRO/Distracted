package com.distracted.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.distracted.app.data.model.AppUsageInfo
import com.distracted.app.data.model.BlockDecision
import com.distracted.app.data.model.FailureLog
import com.distracted.app.data.model.PendingChangeStatus
import com.distracted.app.data.model.formatDurationShort
import com.distracted.app.system.InstalledAppsProvider
import com.distracted.app.system.PermissionChecker
import com.distracted.app.system.PermissionStatus
import com.distracted.app.ui.MainUiState
import com.distracted.app.ui.PendingChangeUi
import com.distracted.app.ui.components.AppIconBadge
import com.distracted.app.ui.components.StatusPill
import com.distracted.app.ui.theme.FocusIndigo
import com.distracted.app.ui.theme.FocusIndigoContainer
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardScreen(
    state: MainUiState,
    appsProvider: InstalledAppsProvider,
    permissionChecker: PermissionChecker,
    onRequestNotificationPermission: () -> Unit,
    onGoToRules: () -> Unit,
    onApplyPending: (Long) -> Unit,
    onCancelPending: (Long) -> Unit,
    onLockPartnerSessionNow: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ShieldHeroCard(
                state = state,
                onLockPartnerSessionNow = onLockPartnerSessionNow
            )
        }

        val needsAnySetup = !state.permissionStatus.allCoreGranted ||
            !state.permissionStatus.notificationsGranted ||
            !state.permissionStatus.deviceAdminActive ||
            !state.permissionStatus.batteryOptimizationIgnored

        if (needsAnySetup) {
            item {
                PermissionsSetupCard(
                    status = state.permissionStatus,
                    permissionChecker = permissionChecker,
                    onRequestNotificationPermission = onRequestNotificationPermission
                )
            }
        }

        if (state.pendingChanges.isNotEmpty()) {
            item {
                Text(
                    text = "Pending Rule Changes",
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

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Today's Tracked Apps",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onGoToRules) {
                    Text("Manage Rules")
                }
            }
        }

        if (state.trackedAppUsages.isEmpty()) {
            item {
                EmptyDashboardRulesCard(onGoToRules = onGoToRules)
            }
        } else {
            items(state.trackedAppUsages, key = { it.packageName }) { usage ->
                TrackedAppUsageCard(
                    usage = usage,
                    appsProvider = appsProvider
                )
            }
        }

        // Accountability / Failure Log Section
        item {
            Spacer(modifier = Modifier.height(4.dp))
            FailureLogSummaryHeader(todayCount = state.todayFailureCount)
        }

        if (state.recentFailures.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SlateSurface),
                    border = BorderStroke(1.dp, GuardEmerald.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = GuardEmerald
                        )
                        Text(
                            text = "No logged failures yet. Stay disciplined.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        } else {
            items(state.recentFailures.take(15), key = { it.id }) { log ->
                FailureLogRowCard(log = log, appsProvider = appsProvider)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShieldHeroCard(
    state: MainUiState,
    onLockPartnerSessionNow: () -> Unit
) {
    val armed = state.permissionStatus.allCoreGranted
    val activeRules = state.rules.count { it.enabled }
    val blockedNowCount = state.trackedAppUsages.count { it.blockDecision is BlockDecision.Blocked }

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(
            width = 1.dp,
            color = if (armed) GuardEmerald.copy(alpha = 0.5f) else WarnAmber.copy(alpha = 0.6f)
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (armed) Icons.Default.Shield else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (armed) GuardEmerald else WarnAmber,
                    modifier = Modifier.size(34.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (armed) "Shield Armed" else "Permissions Required",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (armed) {
                            "$activeRules active rule${if (activeRules == 1) "" else "s"} • $blockedNowCount app${if (blockedNowCount == 1) "" else "s"} blocked right now"
                        } else {
                            "${state.permissionStatus.grantedCoreCount}/3 core permissions enabled"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    text = state.protectionConfig.summaryLabel(),
                    containerColor = FocusIndigoContainer,
                    contentColor = Color(0xFFC7D2FE)
                )
                if (state.protectionConfig.effectiveTamperGuardEnabled) {
                    StatusPill(
                        text = "Tamper Guard ON",
                        containerColor = ShieldRedContainer,
                        contentColor = Color(0xFFFECACA)
                    )
                }
                StatusPill(
                    text = if (state.todayFailureCount == 0) {
                        "0 failures today"
                    } else {
                        "${state.todayFailureCount} failure${if (state.todayFailureCount == 1) "" else "s"} today"
                    },
                    containerColor = if (state.todayFailureCount == 0) GuardEmeraldContainer else ShieldRedContainer,
                    contentColor = if (state.todayFailureCount == 0) GuardEmerald else Color(0xFFFCA5A5)
                )
            }

            if (state.partnerSessionRemainingMillis > 0L) {
                Surface(
                    color = WarnAmberContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = null,
                                tint = WarnAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Partner unlock: ${formatDurationShort(state.partnerSessionRemainingMillis)} left",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFFDE68A),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(onClick = onLockPartnerSessionNow) {
                            Text("Lock Now", color = WarnAmber)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionsSetupCard(
    status: PermissionStatus,
    permissionChecker: PermissionChecker,
    onRequestNotificationPermission: () -> Unit
) {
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
            Text(
                text = "Finish Setup for Hard Enforcement",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Enable these permissions so Distracted tracks usage with minimal battery, survives reboots, and prevents Force Stop.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            PermissionRow(
                title = "Usage Access (Required)",
                subtitle = "Tracks exact foreground time spent in each app",
                granted = status.usageStatsGranted,
                onGrantClick = { permissionChecker.openUsageAccessSettings() }
            )
            PermissionRow(
                title = "Display Over Other Apps (Required)",
                subtitle = "Draws the un-dismissible full-screen lock overlay",
                granted = status.overlayGranted,
                onGrantClick = { permissionChecker.openOverlaySettings() }
            )
            PermissionRow(
                title = "Accessibility Service (Required)",
                subtitle = "Event-driven instant blocking (low battery) & Force-Stop Tamper Guard",
                granted = status.accessibilityEnabled,
                onGrantClick = { permissionChecker.openAccessibilitySettings() }
            )
            PermissionRow(
                title = "Force-Stop & Uninstall Shield (Device Admin)",
                subtitle = "Hardens Distracted against impulsive Force Stop & Uninstall in Settings",
                granted = status.deviceAdminActive,
                onGrantClick = { permissionChecker.openDeviceAdminSettings() }
            )
            PermissionRow(
                title = "Notifications",
                subtitle = "Keeps the enforcement service alive reliably",
                granted = status.notificationsGranted,
                onGrantClick = onRequestNotificationPermission
            )
            if (!status.batteryOptimizationIgnored) {
                PermissionRow(
                    title = "Unrestricted Battery",
                    subtitle = "Prevents Android from killing Distracted in the background",
                    granted = false,
                    onGrantClick = { permissionChecker.openBatteryOptimizationSettings() }
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onGrantClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = if (granted) GuardEmerald else WarnAmber,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
        if (granted) {
            StatusPill(
                text = "Granted",
                containerColor = GuardEmeraldContainer,
                contentColor = GuardEmerald
            )
        } else {
            Button(
                onClick = onGrantClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Enable", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun FailureLogSummaryHeader(todayCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Accountability Failure Log",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        StatusPill(
            text = if (todayCount == 0) "Clean Today" else "$todayCount Today",
            containerColor = if (todayCount == 0) GuardEmeraldContainer else ShieldRedContainer,
            contentColor = if (todayCount == 0) GuardEmerald else Color(0xFFFCA5A5)
        )
    }
}

@Composable
private fun FailureLogRowCard(
    log: FailureLog,
    appsProvider: InstalledAppsProvider
) {
    val formatter = remember {
        DateTimeFormatter.ofPattern("MMM d • h:mm a", Locale.US)
    }
    val timeText = remember(log.timestampMillis) {
        Instant.ofEpochMilli(log.timestampMillis)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(1.dp, ShieldRed.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIconBadge(
                packageName = log.packageName,
                appsProvider = appsProvider,
                size = 36.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = log.appLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Text(
                    text = "Accepted failure • ${log.ruleName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFCA5A5)
                )
            }
            Icon(
                imageVector = Icons.Default.Report,
                contentDescription = null,
                tint = ShieldRed,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun PendingChangeCard(
    item: PendingChangeUi,
    onApply: () -> Unit,
    onCancel: () -> Unit
) {
    val ready = item.status == PendingChangeStatus.READY_TO_APPLY
    val expired = item.status == PendingChangeStatus.EXPIRED

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurfaceElevated),
        border = BorderStroke(
            1.dp,
            when {
                ready -> GuardEmerald.copy(alpha = 0.6f)
                expired -> SlateOutline
                else -> WarnAmber.copy(alpha = 0.5f)
            }
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = if (ready) GuardEmerald else WarnAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = item.change.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = when (item.status) {
                    PendingChangeStatus.PENDING ->
                        "Waiting period active • Unlocks in ${formatDurationShort(item.remainingMillis)}"
                    PendingChangeStatus.READY_TO_APPLY ->
                        "Waiting period complete • Confirm within ${formatDurationShort(item.expiresInMillis)}"
                    PendingChangeStatus.EXPIRED ->
                        "Request expired without confirmation."
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (expired) "Dismiss" else "Cancel — Stay Strong")
                }
                if (ready) {
                    Button(
                        onClick = onApply,
                        colors = ButtonDefaults.buttonColors(containerColor = FocusIndigo),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Apply Change")
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackedAppUsageCard(
    usage: AppUsageInfo,
    appsProvider: InstalledAppsProvider
) {
    val isBlocked = usage.blockDecision is BlockDecision.Blocked
    val limitMillis = usage.strictestDailyLimitMillis
    val progress = if (limitMillis != null && limitMillis > 0L) {
        (usage.usedMillisToday.toFloat() / limitMillis.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(
            1.dp,
            if (isBlocked) ShieldRed.copy(alpha = 0.6f) else SlateOutline
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppIconBadge(
                    packageName = usage.packageName,
                    appsProvider = appsProvider,
                    size = 42.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = usage.label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when (val d = usage.blockDecision) {
                        is BlockDecision.Blocked -> d.unlockInfo
                        BlockDecision.Allowed -> {
                            if (limitMillis != null) {
                                val remaining = (limitMillis - usage.usedMillisToday).coerceAtLeast(0L)
                                "${formatDurationShort(usage.usedMillisToday)} used • ${formatDurationShort(remaining)} left"
                            } else {
                                "${formatDurationShort(usage.usedMillisToday)} used today (Schedule tracked)"
                            }
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                when (usage.blockDecision) {
                    is BlockDecision.Blocked -> StatusPill(
                        text = "BLOCKED",
                        containerColor = ShieldRedContainer,
                        contentColor = Color(0xFFFCA5A5)
                    )
                    BlockDecision.Allowed -> StatusPill(
                        text = formatDurationShort(usage.usedMillisToday),
                        containerColor = SlateSurfaceElevated,
                        contentColor = TextSecondary
                    )
                }
            }

            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = when {
                        isBlocked || progress >= 1f -> ShieldRed
                        progress >= 0.8f -> WarnAmber
                        else -> GuardEmerald
                    },
                    trackColor = SlateSurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
        }
    }
}

@Composable
private fun EmptyDashboardRulesCard(onGoToRules: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(1.dp, SlateOutline),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "No apps restricted yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Add a 30-minute daily cap for Instagram or schedule social blackouts after midnight and weekday mornings.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(onClick = onGoToRules) {
                Text("Create Your First Rule")
            }
        }
    }
}
