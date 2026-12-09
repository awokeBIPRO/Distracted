package com.distracted.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.InstalledApp
import com.distracted.app.data.model.RuleType
import com.distracted.app.data.model.formatMinuteOfDay
import com.distracted.app.system.InstalledAppsProvider
import com.distracted.app.ui.components.AppPickerDialog
import com.distracted.app.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuleEditorDialog(
    initialRule: BlockRule?,
    installedApps: List<InstalledApp>,
    appsProvider: InstalledAppsProvider,
    onSave: (BlockRule) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialRule?.name ?: "") }
    var ruleType by remember { mutableStateOf(initialRule?.ruleType ?: RuleType.DAILY_LIMIT) }
    var selectedPackages by remember {
        mutableStateOf(initialRule?.packages ?: emptyList())
    }
    var dailyLimitText by remember {
        mutableStateOf((initialRule?.dailyLimitMinutes ?: 30).toString())
    }
    var startMinute by remember { mutableIntStateOf(initialRule?.startMinuteOfDay ?: 0) }
    var endMinute by remember { mutableIntStateOf(initialRule?.endMinuteOfDay ?: 720) }
    var activeDays by remember {
        mutableStateOf(initialRule?.activeDayValues ?: BlockRule.ALL_DAYS)
    }
    var showAppPicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialRule == null) "Create Rule" else "Edit Rule",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Rule Name") },
                    placeholder = { Text("e.g. Instagram 30m Cap") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Rule Type",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = ruleType == RuleType.DAILY_LIMIT,
                        onClick = { ruleType = RuleType.DAILY_LIMIT },
                        label = { Text("Daily Usage Limit") }
                    )
                    FilterChip(
                        selected = ruleType == RuleType.SCHEDULE,
                        onClick = { ruleType = RuleType.SCHEDULE },
                        label = { Text("Schedule Block") }
                    )
                }

                Text(
                    text = "Apps (${selectedPackages.size} selected)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedButton(
                    onClick = { showAppPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val label = if (selectedPackages.isEmpty()) {
                        "Choose Apps to Restrict"
                    } else {
                        selectedPackages.take(2).joinToString(", ") { appsProvider.getAppLabel(it) } +
                            if (selectedPackages.size > 2) " +${selectedPackages.size - 2} more" else ""
                    }
                    Text(label)
                }

                if (ruleType == RuleType.DAILY_LIMIT) {
                    Text(
                        text = "Daily Limit (minutes)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = dailyLimitText,
                        onValueChange = { input ->
                            if (input.length <= 4 && input.all(Char::isDigit)) dailyLimitText = input
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(10, 15, 30, 45, 60).forEach { mins ->
                            AssistChip(
                                onClick = { dailyLimitText = mins.toString() },
                                label = { Text("${mins}m") }
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Blocked Time Window",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Supports overnight ranges (e.g., 11:00 PM → 7:00 AM).",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    TimeStepperRow(
                        label = "Start",
                        minuteOfDay = startMinute,
                        onChange = { startMinute = it }
                    )
                    TimeStepperRow(
                        label = "End",
                        minuteOfDay = endMinute,
                        onChange = { endMinute = it }
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(
                            onClick = { startMinute = 0; endMinute = 360 },
                            label = { Text("12 AM – 6 AM") }
                        )
                        AssistChip(
                            onClick = { startMinute = 0; endMinute = 720 },
                            label = { Text("12 AM – 12 PM") }
                        )
                        AssistChip(
                            onClick = { startMinute = 23 * 60; endMinute = 7 * 60 },
                            label = { Text("11 PM – 7 AM") }
                        )
                    }
                }

                Text(
                    text = "Active Days",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(onClick = { activeDays = BlockRule.ALL_DAYS }, label = { Text("Every day") })
                    AssistChip(onClick = { activeDays = BlockRule.WEEKDAYS }, label = { Text("Weekdays") })
                    AssistChip(onClick = { activeDays = BlockRule.WEEKENDS }, label = { Text("Weekends") })
                }
                val dayLabels = listOf(1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S", 7 to "S")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    dayLabels.forEach { (dayInt, short) ->
                        val selected = dayInt in activeDays
                        FilterChip(
                            selected = selected,
                            onClick = {
                                activeDays = if (selected) activeDays - dayInt else activeDays + dayInt
                            },
                            label = { Text(short) }
                        )
                    }
                }

                validationError?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val limitMins = dailyLimitText.toIntOrNull() ?: 0
                    when {
                        selectedPackages.isEmpty() ->
                            validationError = "Select at least one app."
                        activeDays.isEmpty() ->
                            validationError = "Select at least one day of the week."
                        ruleType == RuleType.DAILY_LIMIT && limitMins !in 1..1439 ->
                            validationError = "Daily limit must be between 1 and 1439 minutes."
                        else -> {
                            val defaultName = if (ruleType == RuleType.DAILY_LIMIT) {
                                "${appsProvider.getAppLabel(selectedPackages.first())} ${limitMins}m/day"
                            } else {
                                "Schedule ${formatMinuteOfDay(startMinute)} – ${formatMinuteOfDay(endMinute)}"
                            }
                            val finalRule = BlockRule(
                                id = initialRule?.id ?: 0L,
                                name = name.trim().ifBlank { defaultName },
                                packages = selectedPackages,
                                ruleType = ruleType,
                                dailyLimitMinutes = if (ruleType == RuleType.DAILY_LIMIT) limitMins else 30,
                                startMinuteOfDay = startMinute,
                                endMinuteOfDay = endMinute,
                                activeDayValues = activeDays,
                                enabled = initialRule?.enabled ?: true,
                                createdAtMillis = initialRule?.createdAtMillis ?: System.currentTimeMillis()
                            )
                            onSave(finalRule)
                        }
                    }
                }
            ) {
                Text(if (initialRule == null) "Create Rule" else "Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showAppPicker) {
        AppPickerDialog(
            installedApps = installedApps,
            initiallySelected = selectedPackages.toSet(),
            appsProvider = appsProvider,
            onConfirm = { picked ->
                selectedPackages = picked
                showAppPicker = false
            },
            onDismiss = { showAppPicker = false }
        )
    }
}

@Composable
private fun TimeStepperRow(
    label: String,
    minuteOfDay: Int,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = "$label: ${formatMinuteOfDay(minuteOfDay)}", fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick = { onChange((minuteOfDay - 30 + 1440) % 1440) }) {
                Text("-30m")
            }
            OutlinedButton(onClick = { onChange((minuteOfDay + 30) % 1440) }) {
                Text("+30m")
            }
        }
    }
}
