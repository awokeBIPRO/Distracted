package com.distracted.app.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.distracted.app.data.model.ProtectionConfig
import com.distracted.app.domain.ProtectedMutation
import com.distracted.app.system.InstalledAppsProvider
import com.distracted.app.ui.theme.FocusIndigo
import com.distracted.app.ui.theme.ShieldRed
import com.distracted.app.ui.theme.SlateSurfaceElevated
import com.distracted.app.ui.theme.TextSecondary
import com.distracted.app.ui.theme.WarnAmber
import java.io.File

@Composable
fun AppIconBadge(
    packageName: String,
    appsProvider: InstalledAppsProvider,
    size: Dp = 40.dp
) {
    val imageBitmap = remember(packageName) {
        appsProvider.getAppIcon(packageName)?.let { drawable ->
            runCatching { drawable.toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = packageName,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(SlateSurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(size * 0.55f)
            )
        }
    }
}

@Composable
fun LocalPhotoPreview(
    filePath: String?,
    previewUri: Uri? = null,
    height: Dp = 150.dp
) {
    val context = LocalContext.current
    val bitmap = remember(filePath, previewUri) {
        when {
            previewUri != null -> runCatching {
                context.contentResolver.openInputStream(previewUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }.getOrNull()

            !filePath.isNullOrBlank() -> runCatching {
                val file = File(filePath)
                if (file.exists()) BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() else null
            }.getOrNull()

            else -> null
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "Block screen photo preview",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(14.dp))
        )
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        color = containerColor,
        shape = CircleShape
    ) {
        Text(
            text = text,
            color = contentColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun BlockScreenEditorDialog(
    currentMessage: String,
    currentPhotoPath: String?,
    partnerName: String,
    onSave: (message: String, pickedUri: Uri?, clearPhoto: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var message by remember { mutableStateOf(currentMessage) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var clearPhoto by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            pickedUri = uri
            clearPhoto = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Lock Screen Message & Photo",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Have $partnerName choose the message and photo shown every time a blocked app is opened. Once saved, you cannot alter it without authorization.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                val effectivePath = if (clearPhoto) null else currentPhotoPath
                if (pickedUri != null || !effectivePath.isNullOrBlank()) {
                    LocalPhotoPreview(
                        filePath = effectivePath,
                        previewUri = pickedUri,
                        height = 140.dp
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { imagePickerLauncher.launch("image/*") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(if (pickedUri != null || !effectivePath.isNullOrBlank()) "Change Photo" else "Choose Photo")
                    }
                    if (pickedUri != null || !effectivePath.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                pickedUri = null
                                clearPhoto = true
                            }
                        ) {
                            Text("Remove", color = ShieldRed)
                        }
                    }
                }

                OutlinedTextField(
                    value = message,
                    onValueChange = { if (it.length <= 240) message = it },
                    label = { Text("Block Screen Message") },
                    placeholder = { Text("e.g. Put the phone down. You asked me to lock this.") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(message, pickedUri, clearPhoto)
                    onDismiss()
                }
            ) {
                Text("Save & Lock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Friction modal displayed whenever the user attempts to weaken, disable, or delete
 * an active rule, protection setting, or partner-locked block screen.
 */
@Composable
fun ProtectionGateDialog(
    mutation: ProtectedMutation,
    config: ProtectionConfig,
    pinError: String?,
    onAuthorizeWithPin: (String) -> Unit,
    onQueueCooldown: () -> Unit,
    onDismiss: () -> Unit
) {
    var enteredPin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = ShieldRed
            )
        },
        title = {
            Text(
                text = "Protected Change",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "This action weakens or modifies locked protection:",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Surface(
                    color = SlateSurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = mutation.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (config.allowsPinUnlock()) {
                    Text(
                        text = "Approve immediately with ${config.partnerName}'s PIN:",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = enteredPin,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) enteredPin = it },
                        label = { Text("${config.partnerName}'s PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = pinError != null,
                        supportingText = pinError?.let { err -> { Text(err) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onAuthorizeWithPin(enteredPin) },
                        enabled = enteredPin.length >= 4,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Approve with Partner PIN")
                    }
                }

                if (config.allowsPinUnlock() && config.allowsCooldownRequest()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f))
                        Text("OR", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        HorizontalDivider(modifier = Modifier.weight(1f))
                    }
                }

                if (config.allowsCooldownRequest()) {
                    Text(
                        text = "Start a ${config.cooldownHours}-hour cooling-off period. The change won't apply until the timer finishes, and you can cancel it anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedButton(
                        onClick = onQueueCooldown,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = WarnAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Wait ${config.cooldownHours} Hours Instead")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel — Keep Rule")
            }
        }
    )
}

@Composable
fun SetupPartnerPinDialog(
    currentPartnerName: String,
    hasExistingPin: Boolean,
    onSave: (partnerName: String, pin: String) -> Unit,
    onDismiss: () -> Unit
) {
    var partnerName by remember { mutableStateOf(currentPartnerName) }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (hasExistingPin) "Change Partner PIN" else "Set Accountability Partner PIN",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Hand your phone to your accountability partner (e.g. your sister) so only they know this PIN.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = partnerName,
                    onValueChange = { partnerName = it },
                    label = { Text("Partner Label (e.g. Sister)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pin = it },
                    label = { Text("New PIN (4–8 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) confirmPin = it },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pin.length < 4 -> error = "PIN must be at least 4 digits."
                        pin != confirmPin -> error = "PINs do not match."
                        else -> {
                            onSave(partnerName, pin)
                            onDismiss()
                        }
                    }
                }
            ) {
                Text("Save PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun PartnerSessionUnlockDialog(
    partnerName: String,
    onUnlock: (pin: String, onError: (String?) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Partner Unlock (5 min)", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter $partnerName's PIN to temporarily unlock rule edits, block screen customization, and protected Android settings for 5 minutes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pin = it },
                    label = { Text("$partnerName's PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onUnlock(pin) { errMsg ->
                        if (errMsg == null) {
                            onDismiss()
                        } else {
                            error = errMsg
                        }
                    }
                },
                enabled = pin.length >= 4,
                colors = ButtonDefaults.buttonColors(containerColor = FocusIndigo)
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
