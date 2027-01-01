package com.ras4ek.ras4code.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.BuildConfig
import com.ras4ek.ras4code.tr
import java.util.Locale

/** Material 3 update prompt with a smooth scale/fade entrance and three choices. */
@Composable
fun UpdateDialog(brain: Brain) {
    val offer = brain.updateOffer ?: return
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(offer.version) { shown = true }
    Dialog(
        onDismissRequest = { if (!brain.updateBusy) brain.dismissUpdate() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = !brain.updateBusy,
            dismissOnBackPress = !brain.updateBusy,
        ),
    ) {
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(220)) + scaleIn(
                initialScale = 0.92f,
                animationSpec = tween(220, easing = FastOutSlowInEasing),
            ),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.96f, animationSpec = tween(140)),
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            ) {
                Column(Modifier.padding(24.dp)) {
                    Text(
                        tr("Доступно обновление", "Update available"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "NedoCode ${offer.version}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        tr(
                            "Сейчас установлена ${BuildConfig.VERSION_NAME}.",
                            "You have ${BuildConfig.VERSION_NAME} installed.",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (offer.notes.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            offer.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    val deltaReady = offer.patchUrl != null && offer.fromVersionCode == BuildConfig.VERSION_CODE
                    Text(
                        if (deltaReady) {
                            tr(
                                "Мини-обновление: ~${formatSize(offer.patchSize)} вместо ${formatSize(offer.apkSize)}",
                                "Mini update: ~${formatSize(offer.patchSize)} instead of ${formatSize(offer.apkSize)}",
                            )
                        } else {
                            tr("Размер: ${formatSize(offer.apkSize)}", "Size: ${formatSize(offer.apkSize)}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (brain.updateBusy) {
                        Spacer(Modifier.height(14.dp))
                        val progress = brain.updateProgress
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr(
                                "Скачиваю и готовлю обновление… ${((progress ?: 0f) * 100).toInt()}%",
                                "Downloading and preparing the update… ${((progress ?: 0f) * 100).toInt()}%",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    brain.updateStatus?.takeIf { !brain.updateBusy }?.let { status ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { brain.updateNow() },
                        enabled = !brain.updateBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(tr("Обновить сейчас", "Update now")) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { brain.updateTonight() },
                        enabled = !brain.updateBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(tr("Установить ночью (нужен интернет)", "Install at night (internet needed)")) }
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = { brain.dismissUpdate() },
                        enabled = !brain.updateBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(tr("Напомнить позже", "Remind me later")) }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> "?"
    bytes >= 1024L * 1024 * 1024 -> "%.2f %s".format(Locale.US, bytes / 1073741824.0, tr("ГБ", "GB"))
    bytes >= 1024L * 1024 -> "%.1f %s".format(Locale.US, bytes / 1048576.0, tr("МБ", "MB"))
    bytes >= 1024L -> "%.0f %s".format(Locale.US, bytes / 1024.0, tr("КБ", "KB"))
    else -> "$bytes ${tr("Б", "B")}"
}
