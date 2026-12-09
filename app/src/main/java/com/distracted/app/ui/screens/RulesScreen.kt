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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.RuleType
import com.distracted.app.data.model.formatActiveDays
import com.distracted.app.data.model.formatMinuteOfDay
import com.distracted.app.system.InstalledAppsProvider
import com.distracted.app.ui.MainUiState
import com.distracted.app.ui.QuickPreset
import com.distracted.app.ui.components.AppIconBadge
import com.distracted.app.ui.components.StatusPill
import com.distracted.app.ui.theme.FocusIndigoContainer
import com.distracted.app.ui.theme.GuardEmerald
import com.distracted.app.ui.theme.ShieldRed
import com.distracted.app.ui.theme.ShieldRedContainer
import com.distracted.app.ui.theme.SlateOutline
import com.distracted.app.ui.theme.SlateSurface
import com.distracted.app.ui.theme.SlateSurfaceElevated
import com.distracted.app.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RulesScreen(
    state: MainUiState,
    appsProvider: InstalledAppsProvider,
    onSaveRule: (BlockRule) -> Unit,
    onToggleRule: (BlockRule) -> Unit,
    onDeleteRule: (BlockRule) -> Unit,
    onAddPreset: (QuickPreset) -> Unit
) {
    var editingRule by remember { mutableStateOf<BlockRule?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New Rule") },
                containerColor = ShieldRed,
                contentColor = Color.White
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "Quick Presets",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = { onAddPreset(QuickPreset.INSTAGRAM_30M) },
                        leadingIcon = {
                            Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text("Instagram 30m/day") }
                    )
                    AssistChip(
                        onClick = { onAddPreset(QuickPreset.NO_SOCIAL_AFTER_MIDNIGHT) },
                        leadingIcon = {
                            Icon(Icons.Default.Nightlight, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text("No Social 12 AM – 6 AM") }
                    )
                    AssistChip(
                        onClick = { onAddPreset(QuickPreset.WEEKDAY_MORNING_NO_SOCIAL) },
                        leadingIcon = {
                            Icon(Icons.Default.WbSunny, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text("No Social Before Noon (Mon–Fri)") }
                    )
                }
            }

            item {
                Text(
                    text = "Your Rules (${state.rules.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Adding or tightening rules takes effect immediately. Weakening, disabling, or deleting an active rule requires ${state.protectionConfig.summaryLabel()}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            if (state.rules.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SlateSurface),
                        border = BorderStroke(1.dp, SlateOutline),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Tap a preset above or \"New Rule\" to set a daily usage limit or scheduled blackout.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(state.rules, key = { it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        appsProvider = appsProvider,
                        onToggle = { onToggleRule(rule) },
                        onEdit = { editingRule = rule },
                        onDelete = { onDeleteRule(rule) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        RuleEditorDialog(
            initialRule = null,
            installedApps = state.installedApps,
            appsProvider = appsProvider,
            onSave = {
                onSaveRule(it)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    editingRule?.let { ruleToEdit ->
        RuleEditorDialog(
            initialRule = ruleToEdit,
            installedApps = state.installedApps,
            appsProvider = appsProvider,
            onSave = {
                onSaveRule(it)
                editingRule = null
            },
            onDismiss = { editingRule = null }
        )
    }
}

@Composable
private fun RuleCard(
    rule: BlockRule,
    appsProvider: InstalledAppsProvider,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(1.dp, if (rule.enabled) SlateOutline else SlateSurfaceElevated),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            text = if (rule.ruleType == RuleType.DAILY_LIMIT) "DAILY LIMIT" else "SCHEDULE",
                            containerColor = if (rule.ruleType == RuleType.DAILY_LIMIT) ShieldRedContainer else FocusIndigoContainer,
                            contentColor = if (rule.ruleType == RuleType.DAILY_LIMIT) Color(0xFFFCA5A5) else Color(0xFFC7D2FE)
                        )
                        if (rule.enabled) {
                            Icon(
                                imageVector = if (rule.ruleType == RuleType.DAILY_LIMIT) Icons.Default.Timer else Icons.Default.Schedule,
                                contentDescription = null,
                                tint = GuardEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = rule.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = { onToggle() }
                )
            }

            val detailText = when (rule.ruleType) {
                RuleType.DAILY_LIMIT ->
                    "${rule.dailyLimitMinutes} min / day • ${formatActiveDays(rule.activeDayValues)}"
                RuleType.SCHEDULE -> {
                    val window = if (rule.startMinuteOfDay == rule.endMinuteOfDay) {
                        "All day"
                    } else {
                        "${formatMinuteOfDay(rule.startMinuteOfDay)} – ${formatMinuteOfDay(rule.endMinuteOfDay)}"
                    }
                    "Blocked $window • ${formatActiveDays(rule.activeDayValues)}"
                }
            }
            Text(
                text = detailText,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rule.packages.take(5).forEach { pkg ->
                        AppIconBadge(
                            packageName = pkg,
                            appsProvider = appsProvider,
                            size = 28.dp
                        )
                    }
                    if (rule.packages.size > 5) {
                        Text(
                            text = "+${rule.packages.size - 5}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    } else if (rule.packages.size == 1) {
                        Text(
                            text = appsProvider.getAppLabel(rule.packages.first()),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }

                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit rule", tint = TextSecondary)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete rule", tint = ShieldRed)
                    }
                }
            }
        }
    }
}
