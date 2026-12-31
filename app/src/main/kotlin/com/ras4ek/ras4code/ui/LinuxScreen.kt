package com.ras4ek.ras4code.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Alpine Linux inside NedoCode: install, switch on or off, and a tiny console for your own commands. */
@Composable
fun LinuxScreen(brain: Brain, back: () -> Unit) {
    val linux = brain.linux
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(linux.installed) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var command by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    fun runShell(text: String) {
        if (text.isBlank() || busy) return
        busy = true
        transcript += "$ $text\n"
        scope.launch {
            val output = runCatching { linux.run(text, brain.claude.dns()) }.getOrElse { it.message ?: it.toString() }
            transcript = (transcript + output + "\n\n").takeLast(20_000)
            busy = false
        }
    }

    Page("Linux", back) { mod ->
        Column(
            mod.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                tr(
                    "Alpine Linux внутри приложения, как в Termux. Модель запускает в нём свои команды и сама ставит что нужно через apk: python, node, git, компиляторы. Ваши папки видны по тем же путям.",
                    "Alpine Linux inside the app, as in Termux. The model runs its commands there and installs what it needs with apk: python, node, git, compilers. Your folders keep the same paths.",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!installed) {
                val p = progress
                if (p != null) {
                    LinearProgressIndicator({ p }, Modifier.fillMaxWidth())
                    Text(
                        if (p < 1f) tr("Скачиваю Alpine: ${(p * 100).toInt()}%", "Downloading Alpine: ${(p * 100).toInt()}%")
                        else tr("Распаковываю…", "Unpacking…"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Button({
                        progress = 0f
                        problem = null
                        scope.launch {
                            runCatching {
                                linux.install { done, total ->
                                    if (total > 0) scope.launch(Dispatchers.Main) { progress = done.toFloat() / total }
                                }
                            }.onSuccess {
                                installed = true
                                brain.restart()
                            }.onFailure { problem = it.message ?: it.toString() }
                            progress = null
                        }
                    }) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                        Text(tr("Установить Alpine Linux (около 4 МБ)", "Install Alpine Linux (about 4 MB)"), Modifier.padding(start = 8.dp))
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().clickable {
                        brain.update { it.copy(linux = !it.linux) }
                        brain.restart()
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Команды модели в Linux", "Model's commands in Linux"))
                        Text(
                            "Alpine ${linux.version.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(brain.prefs.linux, { v ->
                        brain.update { it.copy(linux = v) }
                        brain.restart()
                    })
                }

                Section(tr("Консоль", "Console"))
                Text(
                    tr(
                        "Каждая команда запускается отдельно в папке приложения. Например: apk add python3",
                        "Each command runs on its own in the app folder. For example: apk add python3",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (transcript.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SelectionContainer {
                            Text(
                                transcript.trimEnd(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(12.dp).horizontalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
                OutlinedTextField(
                    command, { command = it }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    placeholder = { Text("apk add python3") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { runShell(command); command = "" }),
                    trailingIcon = {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else IconButton({ runShell(command); command = "" }) { Icon(Icons.AutoMirrored.Outlined.Send, null) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ runShell("cat /etc/alpine-release; uname -m; apk --version") }, enabled = !busy) {
                        Text(tr("Проверить", "Check"))
                    }
                    TextButton({ confirmRemove = true }) { Text(tr("Удалить Linux", "Remove Linux")) }
                }
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(tr("Удалить Linux?", "Remove Linux?")) },
            text = {
                Text(
                    tr(
                        "Удалится всё, что установлено внутри (пакеты, /root). Ваши папки на телефоне не тронутся.",
                        "Everything installed inside goes (packages, /root). Your folders on the phone stay.",
                    ),
                )
            },
            confirmButton = {
                TextButton({
                    confirmRemove = false
                    scope.launch(Dispatchers.IO) {
                        linux.remove()
                        launch(Dispatchers.Main) {
                            installed = false
                            transcript = ""
                            brain.restart()
                        }
                    }
                }) { Text(tr("Удалить", "Remove")) }
            },
            dismissButton = { TextButton({ confirmRemove = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}
