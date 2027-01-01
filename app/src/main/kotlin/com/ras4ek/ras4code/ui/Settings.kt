package com.ras4ek.ras4code.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.BuildConfig
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Choice(val value: String, val label: String, val note: String)

private data class PendingRestore(val uri: Uri, val summary: String, val password: String?)

@Composable
fun SettingsScreen(brain: Brain, back: () -> Unit) {
    var rules by remember { mutableStateOf<String?>(null) }
    var memory by remember { mutableStateOf("") }
    var wipeOpen by remember { mutableStateOf(false) }
    var exportingLogs by remember { mutableStateOf(false) }
    var logStatus by remember { mutableStateOf<String?>(null) }
    var updateBusy by remember { mutableStateOf(false) }
    var updateOffer by remember { mutableStateOf<Brain.UpdateOffer?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var folderPicker by remember { mutableStateOf(false) }
    var backupBusy by remember { mutableStateOf(false) }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var pendingBackup by remember { mutableStateOf<PendingRestore?>(null) }
    var exportDialog by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var lockedBackup by remember { mutableStateOf<Uri?>(null) }
    var backupPassword by remember { mutableStateOf("") }
    var backupPasswordError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    val maxHz = remember(context) { DisplayRefresh.label(DisplayRefresh.maxRate(context)) }
    var accentText by remember(brain.prefs.accent) { mutableStateOf(brain.prefs.accent) }
    var bubbleText by remember(brain.prefs.bubbleColor) { mutableStateOf(brain.prefs.bubbleColor) }
    var quickDraft by remember { mutableStateOf(brain.prefs.quickPrompts) }

    LaunchedEffect(Unit) {
        rules = withContext(Dispatchers.IO) {
            brain.rulesFile.takeIf { it.exists() }?.readText().orEmpty()
        }
        memory = withContext(Dispatchers.IO) { brain.memoryText() }
    }

    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) scope.launch { brain.setWallpaper(picked) }
    }

    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            scope.launch {
                backupBusy = true
                backupStatus = null
                runCatching { brain.inspectBackup(picked) }.fold(
                    onSuccess = { pendingBackup = PendingRestore(picked, it, null) },
                    onFailure = { err ->
                        if (err is Brain.BackupLocked) {
                            lockedBackup = picked
                            backupPassword = ""
                            backupPasswordError = null
                        } else {
                            backupStatus = tr(
                                "Не удалось прочитать резервную копию: ${err.message ?: "ошибка"}",
                                "Couldn't read the backup: ${err.message ?: "error"}",
                            )
                        }
                    },
                )
                backupBusy = false
            }
        }
    }

    fun pickWallpaper() {
        wallpaperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Page(tr("Настройки", "Settings"), back) { mod ->
        Column(mod.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding()) {
            // ---- appearance ---------------------------------------------------

            Section(tr("Оформление", "Look"))
            val themes = listOf(
                Choice("amoled", "AMOLED", tr("Чёрный фон, экономит батарею", "True black, saves battery")),
                Choice("dark", tr("Тёмная", "Dark"), tr("Глубокий графит и мятный акцент", "Deep graphite and mint accent")),
                Choice("light", tr("Светлая", "Light"), tr("Светлый фон и бирюзовый акцент", "Light background and teal accent")),
                Choice("system", tr("Как в системе", "As the system"), tr("Следует настройке телефона", "Follows the phone's setting")),
                Choice("newyear", tr("Новый год", "New Year"), tr("Сапфировая ночь, золото и огни", "Sapphire night, gold and lights")),
                Choice("neon", tr("Неон", "Neon"), tr("Розовый и бирюзовый киберпанк", "Pink and cyan cyberpunk")),
                Choice("signature", tr("Фирменная", "Signature"), tr("Тёмно-синий, бирюза и фиолет — как иконка", "Deep navy, cyan and violet — like the icon")),
                Choice("emerald", tr("Изумруд", "Emerald"), tr("Лесная зелень, золото и прохладный неон", "Forest green, gold and cool neon")),
            )
            ChoiceGrid(themes) { choice ->
                ChoiceCard(
                    label = choice.label,
                    sub = choice.note,
                    swatch = swatchForTheme(choice.value),
                    selected = brain.prefs.theme == choice.value,
                ) { brain.update { it.copy(theme = choice.value) } }
            }

            if (Build.VERSION.SDK_INT >= 31) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { brain.update { it.copy(dynamic = !it.dynamic) } }
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Цвета обоев", "Wallpaper colours"))
                        Text(
                            tr(
                                "Акцент из обоев (кроме AMOLED, «Новый год» и «Неон»)",
                                "Accent from wallpaper (except AMOLED, New Year and Neon)",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(brain.prefs.dynamic, { on -> brain.update { it.copy(dynamic = on) } })
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { brain.update { it.copy(autoTheme = !it.autoTheme) } }
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Тема по расписанию", "Scheduled theme"))
                    Text(
                        tr(
                            "Светлая с 7:00 до 19:00, тёмная ночью — вместо выбранной темы",
                            "Light from 7:00 to 19:00, dark at night — instead of the chosen theme",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(brain.prefs.autoTheme, { on -> brain.update { it.copy(autoTheme = on) } })
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr("Размер текста", "Text size"), Modifier.weight(1f))
                Text(
                    "${(brain.prefs.fontScale * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = brain.prefs.fontScale,
                onValueChange = { value -> brain.update { it.copy(fontScale = (value * 20).roundToInt() / 20f) } },
                valueRange = 0.8f..1.4f,
                steps = 5,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            if (brain.prefs.fontScale != 1f) {
                TextButton(
                    { brain.update { it.copy(fontScale = 1f) } },
                    Modifier.padding(start = 12.dp),
                ) { Text(tr("Обычный размер (100%)", "Default size (100%)")) }
            }

            // ---- custom accent -------------------------------------------------

            Section(tr("Свой акцент", "Custom accent"))
            Text(
                tr(
                    "Цвет кнопок, переключателей и выделений. Выберите готовый или введите свой HEX-цвет.",
                    "Colour of buttons, switches and highlights. Pick a preset or enter your own HEX colour.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
            )
            val accents = listOf(
                "#5EEAD4" to tr("Мята", "Mint"),
                "#22D3EE" to tr("Бирюза", "Cyan"),
                "#A78BFA" to tr("Фиолет", "Violet"),
                "#F472B6" to tr("Розовый", "Pink"),
                "#FBBF24" to tr("Янтарь", "Amber"),
                "#FB7185" to tr("Коралл", "Coral"),
                "#A3E635" to tr("Лайм", "Lime"),
                "#60A5FA" to tr("Синий", "Blue"),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for ((hex, label) in accents) {
                    val picked = brain.prefs.accent.equals(hex, ignoreCase = true)
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(android.graphics.Color.parseColor(hex)))
                            .border(
                                if (picked) 3.dp else 1.dp,
                                if (picked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            )
                            .semantics { contentDescription = label }
                            .clickable { brain.update { current -> current.copy(accent = if (picked) "" else hex) } },
                    )
                }
            }
            val accentDraft = normalizeAccent(accentText)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    accentText,
                    { accentText = it.take(9) },
                    singleLine = true,
                    label = { Text(tr("Свой HEX", "Custom HEX")) },
                    placeholder = { Text("#22D3EE") },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        if (accentDraft != null) brain.update { current -> current.copy(accent = accentDraft) }
                    },
                    enabled = accentDraft != null,
                ) { Text(tr("Применить", "Apply")) }
            }
            Text(
                if (brain.prefs.accent.isBlank()) {
                    tr("Сейчас используется цвет выбранной темы.", "Currently using the selected theme's colour.")
                } else {
                    tr("Сейчас выбран свой акцент: ${brain.prefs.accent}", "Custom accent is on: ${brain.prefs.accent}")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
            )
            if (brain.prefs.accent.isNotBlank()) {
                TextButton(
                    { brain.update { current -> current.copy(accent = "") } },
                    Modifier.padding(start = 12.dp),
                ) { Text(tr("Вернуть цвет темы", "Use theme colour")) }
            }

            // ---- refresh rate -------------------------------------------------

            Section(tr("Частота обновления", "Refresh rate"))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { brain.update { it.copy(highRefresh = !it.highRefresh) } }
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Высокая частота обновления", "High refresh rate"))
                    Text(
                        if (brain.prefs.highRefresh) {
                            tr("Включено · максимум $maxHz Гц", "On · up to $maxHz Hz")
                        } else {
                            tr("Выключено · экран до $maxHz Гц", "Off · display up to $maxHz Hz")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    brain.prefs.highRefresh,
                    { on -> brain.update { it.copy(highRefresh = on) } },
                )
            }
            Text(
                tr(
                    "Держит максимальную частоту экрана, пока открыт NedoCode. Если телефон всё равно ограничивает частоту, проверьте настройки экрана.",
                    "Keeps the display at its highest refresh rate while NedoCode is open. If the phone still limits it, check the display settings.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { brain.update { it.copy(keepAwake = !it.keepAwake) } }
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Не гасить экран", "Keep screen on"))
                    Text(
                        tr("Пока ИИ отвечает, экран не выключается", "The screen stays on while the AI is answering"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(brain.prefs.keepAwake, { on -> brain.update { it.copy(keepAwake = on) } })
            }

            // ---- message colour ------------------------------------------------

            Section(tr("Цвет сообщений", "Message colour"))
            Text(
                tr(
                    "Цвет ваших сообщений в чате. Выберите готовый или введите свой HEX-цвет.",
                    "Colour of your chat messages. Pick a preset or enter your own HEX colour.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
            )
            val bubbles = listOf(
                "#1E3A5F" to tr("Синий", "Blue"),
                "#14532D" to tr("Зелёный", "Green"),
                "#4C1D95" to tr("Фиолет", "Violet"),
                "#7F1D1D" to tr("Бордо", "Bordeaux"),
                "#374151" to tr("Графит", "Graphite"),
                "#831843" to tr("Малина", "Raspberry"),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for ((hex, label) in bubbles) {
                    val picked = brain.prefs.bubbleColor.equals(hex, ignoreCase = true)
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(android.graphics.Color.parseColor(hex)))
                            .border(
                                if (picked) 3.dp else 1.dp,
                                if (picked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            )
                            .semantics { contentDescription = label }
                            .clickable { brain.update { current -> current.copy(bubbleColor = if (picked) "" else hex) } },
                    )
                }
            }
            val bubbleDraft = normalizeAccent(bubbleText)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    bubbleText,
                    { bubbleText = it.take(9) },
                    singleLine = true,
                    label = { Text(tr("Свой HEX", "Custom HEX")) },
                    placeholder = { Text("#1E3A5F") },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        if (bubbleDraft != null) brain.update { current -> current.copy(bubbleColor = bubbleDraft) }
                    },
                    enabled = bubbleDraft != null,
                ) { Text(tr("Применить", "Apply")) }
            }
            Text(
                if (brain.prefs.bubbleColor.isBlank()) {
                    tr("Сейчас используется цвет выбранной темы.", "Currently using the selected theme's colour.")
                } else {
                    tr("Сейчас выбран свой цвет сообщений: ${brain.prefs.bubbleColor}", "Custom message colour is on: ${brain.prefs.bubbleColor}")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
            )
            if (brain.prefs.bubbleColor.isNotBlank()) {
                TextButton(
                    { brain.update { current -> current.copy(bubbleColor = "") } },
                    Modifier.padding(start = 12.dp),
                ) { Text(tr("Вернуть цвет темы", "Use theme colour")) }
            }

            // ---- own wallpaper ------------------------------------------------

            Section(tr("Свои живые обои", "Your live wallpaper"))
            Text(
                tr(
                    "Сохраните картинку из Pinterest или другого приложения в галерею и выберите её здесь — NedoCode оживит её плавным движением и эффектом поверх. Картинка хранится внутри приложения и работает без интернета.",
                    "Save a picture from Pinterest or another app to your gallery and pick it here — NedoCode brings it to life with slow motion and an effect on top. The picture stays inside the app and works offline.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr("Идеи и картинки:", "Ideas and pictures:"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton({ uri.openUri("https://www.pinterest.com/") }) { Text("Pinterest") }
            }

            val ownWallpaper = customWallpaper(brain.prefs)
            if (ownWallpaper != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumb(ownWallpaper, 92, Modifier.clip(RoundedCornerShape(16.dp)))
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(start = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            tr("Обои включены", "Wallpaper is on"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            tr("Двигается сама и использует эффект ниже", "It moves on its own and uses the effect below"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton({ pickWallpaper() }) { Text(tr("Сменить", "Change")) }
                            TextButton({ brain.clearWallpaper() }) { Text(tr("Убрать", "Remove")) }
                        }
                    }
                }

                Text(
                    tr("Эффект поверх фото", "Effect over the photo"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
                val effects = listOf(
                    Choice("auto", tr("Авто", "Auto"), tr("Искры в тёмной теме, боке в светлой", "Sparkles in dark, bokeh in light")),
                    Choice("sparkles", tr("Искры", "Sparkles"), tr("Золотистые звёздочки", "Golden sparkles")),
                    Choice("bokeh", tr("Боке", "Bokeh"), tr("Цветные мягкие круги", "Soft coloured circles")),
                    Choice("snow", tr("Снег", "Snow"), tr("Медленно падающие снежинки", "Slow falling snow")),
                    Choice("stars", tr("Звёзды", "Stars"), tr("Звёздная пыль и падающая звезда", "Stardust and a shooting star")),
                    Choice("rain", tr("Дождь", "Rain"), tr("Косые струи дождя", "Slanting rain streaks")),
                    Choice("petals", tr("Лепестки", "Petals"), tr("Розовые лепестки сакуры", "Pink sakura petals")),
                    Choice("fireflies", tr("Светлячки", "Fireflies"), tr("Тёплые светящиеся точки", "Warm glowing dots")),
                    Choice("none", tr("Без частиц", "No particles"), tr("Только плавное движение фото", "Only the slow photo motion")),
                )
                ChoiceGrid(effects) { choice ->
                    ChoiceCard(
                        label = choice.label,
                        sub = choice.note,
                        swatch = swatchForEffect(choice.value),
                        selected = brain.prefs.wallpaperEffect == choice.value,
                    ) { brain.update { it.copy(wallpaperEffect = choice.value) } }
                }
            } else {
                OutlinedButton(
                    { pickWallpaper() },
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) { Text(tr("Выбрать фото из галереи", "Pick a photo from the gallery")) }
            }

            // ---- built-in backgrounds -----------------------------------------

            Section(tr("Встроенные живые обои", "Built-in live backgrounds"))
            Text(
                tr(
                    "Рисуются прямо на телефоне, без интернета. Если телефон греется, выберите «Без обоев».",
                    "Drawn right on the phone, no internet needed. If the phone gets hot, pick “No background”.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
            )
            val backgrounds = listOf(
                Choice("auto", tr("Авто", "Auto"), tr("По теме: у «Новый год» и «Неон» свои", "Follows the theme: New Year and Neon bring their own")),
                Choice("none", tr("Без обоев", "No background"), tr("Спокойный однотонный фон", "Calm solid background")),
                Choice("aurora", tr("Аврора", "Aurora"), tr("Плавные волны света", "Slow waves of light")),
                Choice("sunset", tr("Закат", "Sunset"), tr("Тёплое небо, облака и вода", "Warm sky, clouds and water")),
                Choice("ocean", tr("Океан", "Ocean"), tr("Луна, волны и блики", "Moon, waves and glints")),
                Choice("sakura", tr("Сакура", "Sakura"), tr("Розовое небо и лепестки", "Pink sky and petals")),
                Choice("fireflies", tr("Светлячки", "Fireflies"), tr("Лес в сумерках и огоньки", "Twilight forest and glowing dots")),
                Choice("neon", tr("Неоновая сетка", "Neon grid"), tr("Синтвейв-горизонт", "Synthwave horizon")),
                Choice("newyear", tr("Новый год", "New Year"), tr("Снег, гирлянда и салют", "Snow, garland and fireworks")),
                Choice("stars", tr("Звёзды", "Stars"), tr("Звёздное небо и падающая звезда", "Starry sky and a shooting star")),
            )
            ChoiceGrid(backgrounds) { choice ->
                ChoiceCard(
                    label = choice.label,
                    sub = choice.note,
                    swatch = swatchForBackground(choice.value),
                    selected = ownWallpaper == null && brain.prefs.background == choice.value,
                ) { brain.setBackground(choice.value) }
            }
            if (ownWallpaper != null) {
                Text(
                    tr(
                        "Сейчас включены свои обои из галереи. Выбор встроенных заменит их.",
                        "Your gallery wallpaper is on now. Picking a built-in one will replace it.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }

            // ---- model rules ---------------------------------------------------

            Section(tr("Правила для модели", "Rules for the model"))
            Text(
                tr(
                    "Общий AGENTS.md opencode: что модель должна помнить в каждом чате.",
                    "opencode's global AGENTS.md: what the model keeps in mind in every chat.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            rules?.let { current ->
                OutlinedTextField(
                    current,
                    { rules = it },
                    minLines = 3,
                    maxLines = 12,
                    placeholder = { Text(tr("Например: отвечай кратко и по-русски", "For example: answer briefly")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                )
                TextButton(
                    { scope.launch { runCatching { brain.saveRules(current) } } },
                    Modifier.padding(start = 12.dp),
                ) { Text(tr("Сохранить правила", "Save the rules")) }
            }

            // ---- quick prompts -------------------------------------------------

            Section(tr("Быстрые промпты", "Quick prompts"))
            Text(
                tr(
                    "По одному промпту на строку. В чате рядом со скрепкой появится кнопка ⚡, чтобы вставить промпт в один тап.",
                    "One prompt per line. In the chat a ⚡ button next to the paperclip will insert a prompt in one tap.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            OutlinedTextField(
                quickDraft,
                { value ->
                    quickDraft = value
                    brain.update { it.copy(quickPrompts = value) }
                },
                minLines = 2,
                maxLines = 8,
                placeholder = { Text(tr("Например: Сделай краткое резюме этого файла", "For example: Summarize this file briefly")) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            )

            // ---- AI memory -----------------------------------------------------

            Section(tr("Память ИИ", "AI memory"))
            Text(
                tr(
                    "Важные факты, которые ИИ запомнил сам через chat_memory_save и учитывает в новых чатах.",
                    "Important facts the AI saved itself with chat_memory_save and keeps in mind in new chats.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            Text(
                memory.ifEmpty { tr("Пока пусто — попроси ИИ запомнить что-нибудь важное.", "Empty so far — ask the AI to remember something important.") },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            if (memory.isNotEmpty()) {
                TextButton(
                    {
                        brain.clearMemory()
                        memory = ""
                    },
                    Modifier.padding(start = 12.dp),
                ) { Text(tr("Очистить память", "Clear memory")) }
            }

            // ---- files ---------------------------------------------------------

            Section(tr("Файлы", "Files"))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { folderPicker = true }
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Папка для новых чатов", "Folder for new chats"))
                    Text(
                        brain.folderLabel(brain.folder().absolutePath),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (folderPicker) FolderDialog(brain) { folderPicker = false }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { brain.screens.add("linux") }
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Linux для модели", "Linux for the model"))
                    Text(
                        when {
                            !brain.linux.installed ->
                                tr("Не установлен: команды идут в оболочку Android", "Not installed: commands go to Android's shell")
                            brain.prefs.linux -> "Alpine ${brain.linux.version.orEmpty()}"
                            else -> tr("Установлен, выключен", "Installed, off")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ---- phone control -------------------------------------------------

            Section(tr("Управление телефоном", "Control of the phone"))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { brain.setPhoneControl(!brain.prefs.phoneControl) }
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Разрешить агенту управлять телефоном", "Let the agent control the phone"))
                    Text(
                        when {
                            !brain.prefs.phoneControl ->
                                tr("Выключено: инструментов phone_* нет", "Off: no phone_* tools")
                            !brain.phoneConnected ->
                                tr("Включено, но служба специальных возможностей выключена", "On, but the accessibility service is off")
                            else ->
                                tr(
                                    "Служба подключена: первый вызов спросит разрешение на 30 минут",
                                    "Service connected: the first call asks for 30 minutes",
                                )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(brain.prefs.phoneControl, { on -> brain.setPhoneControl(on) })
            }
            if (brain.prefs.phoneControl) {
                Text(
                    tr(
                        "Включите NedoCode в специальных возможностях. Если система не даёт: «О приложении» → три точки → «Разрешить ограниченные настройки».",
                        "Turn on NedoCode in Accessibility. If the system won't allow it: App info → three dots → \"Allow restricted settings\".",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton({
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }) { Text(tr("Специальные возможности", "Accessibility")) }
                    OutlinedButton({
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }) { Text(tr("Доступ к уведомлениям", "Notification access")) }
                    if (brain.phoneConnected) {
                        OutlinedButton({ brain.revokePhoneControl() }) {
                            Text(tr("Забрать управление", "Take control back"))
                        }
                    }
                }
            }

            // ---- data ----------------------------------------------------------

            Section(tr("Данные", "Data"))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { brain.update { it.copy(autoBackup = !it.autoBackup) } }
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Авторезервная копия", "Automatic backup"))
                    Text(
                        tr(
                            "Раз в сутки при запуске сохраняет NedoCode-auto-backup.json в Downloads/NedoCode (без пароля)",
                            "Once a day on launch saves NedoCode-auto-backup.json to Downloads/NedoCode (no password)",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(brain.prefs.autoBackup, { on -> brain.update { it.copy(autoBackup = on) } })
            }
            Column(
                Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton({ brain.screens.add("config") }) {
                    Text(tr("Настройки opencode (opencode.json)", "opencode settings (opencode.json)"))
                }
                OutlinedButton({ brain.restart() }) { Text(tr("Перезапустить opencode", "Restart opencode")) }
                OutlinedButton(
                    onClick = {
                        if (!exportingLogs) {
                            exportingLogs = true
                            logStatus = null
                            scope.launch {
                                val result = runCatching { brain.exportLogs() }
                                logStatus = result.fold(
                                    { tr("Логи сохранены: $it", "Logs saved: $it") },
                                    { tr("Не удалось сохранить логи: ${it.message ?: "ошибка"}", "Couldn't save logs: ${it.message ?: "error"}") },
                                )
                                exportingLogs = false
                            }
                        }
                    },
                    enabled = !exportingLogs,
                ) {
                    Text(
                        if (exportingLogs) tr("Собираю логи…", "Collecting logs…")
                        else tr("Экспортировать логи", "Export logs"),
                    )
                }
                logStatus?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (!backupBusy) {
                            exportPassword = ""
                            exportDialog = true
                        }
                    },
                    enabled = !backupBusy,
                ) {
                    Text(tr("Сохранить резервную копию", "Save backup"))
                }
                OutlinedButton(
                    onClick = { if (!backupBusy) backupPicker.launch(arrayOf("*/*")) },
                    enabled = !backupBusy,
                ) { Text(tr("Восстановить из копии", "Restore from backup")) }
                Text(
                    tr(
                        "Копия содержит настройки, темы, акцент, провайдеров и ключи, правила, память ИИ и обои. В файле есть секреты — защитите его паролем или храните в надёжном месте.",
                        "The backup holds settings, themes, accent, providers and keys, rules, AI memory and wallpaper. It contains secrets — protect it with a password or keep it safe.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                backupStatus?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (!updateBusy) {
                            updateBusy = true
                            updateStatus = null
                            scope.launch {
                                runCatching { brain.checkUpdate() }.fold(
                                    onSuccess = { offer ->
                                        if (offer == null) {
                                            updateStatus = tr("Установлена последняя версия.", "You have the latest version.")
                                        } else {
                                            updateOffer = offer
                                        }
                                    },
                                    onFailure = {
                                        updateStatus = tr(
                                            "Не удалось проверить обновления: ${it.message ?: "ошибка"}",
                                            "Couldn't check for updates: ${it.message ?: "error"}",
                                        )
                                    },
                                )
                                updateBusy = false
                            }
                        }
                    },
                    enabled = !updateBusy,
                ) {
                    Text(
                        if (updateBusy && updateOffer == null) tr("Проверяю обновления…", "Checking for updates…")
                        else tr("Проверить обновления", "Check for updates"),
                    )
                }
                updateStatus?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                OutlinedButton({ wipeOpen = true }, enabled = brain.sessions.isNotEmpty()) {
                    Text(tr("Удалить все чаты", "Delete every chat"))
                }
            }

            // ---- about ---------------------------------------------------------

            Section(tr("О приложении", "About"))
            Column(
                Modifier.padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(44)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(
                            "NedoCode ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            tr("Форк NedoCode · на основе Ras4.Code (ras4ek)", "NedoCode fork · based on Ras4.Code (ras4ek)"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    tr(
                        "Внутри работает настоящий opencode 2.2.5 (MIT), собранный под Android на официальном Bun. Ключи и чаты хранятся только на телефоне.",
                        "Inside runs real opencode 2.2.5 (MIT), built for Android on the official Bun. Keys and chats stay on the phone.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    tr(
                        "Шрифт Rubik (OFL) · Исходники: github.com/username456555/NedoCode",
                        "Rubik font (OFL) · Sources: github.com/username456555/NedoCode",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ uri.openUri("https://github.com/username456555/NedoCode") }) { Text("GitHub") }
                    TextButton({
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "NedoCode — клиент opencode для Android: https://github.com/username456555/NedoCode",
                            )
                        }
                        context.startActivity(Intent.createChooser(send, null))
                    }) { Text(tr("Поделиться", "Share")) }
                    TextButton({ uri.openUri("https://opencode.ai") }) { Text("opencode.ai") }
                    TextButton({ uri.openUri("https://models.dev") }) { Text("models.dev") }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    updateOffer?.let { offer ->
        AlertDialog(
            onDismissRequest = { if (!updateBusy) updateOffer = null },
            title = { Text(tr("Доступна версия ${offer.version}", "Version ${offer.version} is available")) },
            text = {
                Column {
                    Text(tr("Сейчас установлена ${BuildConfig.VERSION_NAME}.", "You have ${BuildConfig.VERSION_NAME}."))
                    if (offer.notes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(offer.notes)
                    }
                    if (updateBusy) {
                        Spacer(Modifier.height(8.dp))
                        Text(tr("Скачиваю APK…", "Downloading APK…"))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !updateBusy,
                    onClick = {
                        updateBusy = true
                        scope.launch {
                            runCatching { brain.downloadUpdate(offer) }.fold(
                                onSuccess = { path ->
                                    updateOffer = null
                                    updateStatus = tr("APK скачан, открываю установщик…", "APK downloaded, opening the installer…")
                                    brain.installUpdate(path)
                                },
                                onFailure = {
                                    updateStatus = tr(
                                        "Не удалось скачать: ${it.message ?: "ошибка"}",
                                        "Couldn't download: ${it.message ?: "error"}",
                                    )
                                },
                            )
                            updateBusy = false
                        }
                    },
                ) { Text(tr("Скачать и установить", "Download and install")) }
            },
            dismissButton = {
                TextButton({ if (!updateBusy) updateOffer = null }) { Text(tr("Позже", "Later")) }
            },
        )
    }

    if (exportDialog) {
        AlertDialog(
            onDismissRequest = { if (!backupBusy) { exportDialog = false; exportPassword = "" } },
            title = { Text(tr("Сохранить копию", "Save backup")) },
            text = {
                Column {
                    Text(
                        tr(
                            "Можно защитить файл паролем — тогда без него копию не открыть.",
                            "You can protect the file with a password — then it can't be opened without it.",
                        ),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        exportPassword,
                        { exportPassword = it },
                        singleLine = true,
                        label = { Text(tr("Пароль (необязательно)", "Password (optional)")) },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !backupBusy,
                    onClick = {
                        backupBusy = true
                        backupStatus = null
                        val pwd = exportPassword
                        scope.launch {
                            runCatching { brain.exportBackup(pwd) }.fold(
                                onSuccess = { backupStatus = tr("Копия сохранена: $it", "Backup saved: $it") },
                                onFailure = {
                                    backupStatus = tr(
                                        "Не удалось сохранить копию: ${it.message ?: "ошибка"}",
                                        "Couldn't save the backup: ${it.message ?: "error"}",
                                    )
                                },
                            )
                            exportDialog = false
                            exportPassword = ""
                            backupBusy = false
                        }
                    },
                ) { Text(if (backupBusy) tr("Сохраняю…", "Saving…") else tr("Сохранить", "Save")) }
            },
            dismissButton = {
                TextButton({ if (!backupBusy) { exportDialog = false; exportPassword = "" } }) {
                    Text(tr("Отмена", "Cancel"))
                }
            },
        )
    }

    lockedBackup?.let { uriLocked ->
        AlertDialog(
            onDismissRequest = {
                if (!backupBusy) {
                    lockedBackup = null
                    backupPassword = ""
                    backupPasswordError = null
                }
            },
            title = { Text(tr("Копия защищена паролем", "Backup is password-protected")) },
            text = {
                Column {
                    Text(tr("Введите пароль, который задали при сохранении копии.", "Enter the password you set when saving the backup."))
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        backupPassword,
                        { backupPassword = it; backupPasswordError = null },
                        singleLine = true,
                        label = { Text(tr("Пароль", "Password")) },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    backupPasswordError?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !backupBusy && backupPassword.isNotEmpty(),
                    onClick = {
                        backupBusy = true
                        backupPasswordError = null
                        val pwd = backupPassword
                        scope.launch {
                            runCatching { brain.inspectBackup(uriLocked, pwd) }.fold(
                                onSuccess = { summary ->
                                    pendingBackup = PendingRestore(uriLocked, summary, pwd)
                                    lockedBackup = null
                                    backupPassword = ""
                                },
                                onFailure = { err ->
                                    backupPasswordError = err.message ?: tr("Не удалось открыть копию", "Couldn't open the backup")
                                },
                            )
                            backupBusy = false
                        }
                    },
                ) { Text(if (backupBusy) tr("Проверяю…", "Checking…") else tr("Открыть", "Open")) }
            },
            dismissButton = {
                TextButton({
                    if (!backupBusy) {
                        lockedBackup = null
                        backupPassword = ""
                        backupPasswordError = null
                    }
                }) { Text(tr("Отмена", "Cancel")) }
            },
        )
    }

    pendingBackup?.let { request ->
        val backupUri = request.uri
        val summary = request.summary
        val restorePassword = request.password
        AlertDialog(
            onDismissRequest = { if (!backupBusy) pendingBackup = null },
            title = { Text(tr("Восстановить настройки?", "Restore settings?")) },
            text = {
                Column {
                    Text(summary)
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Текущие настройки, темы и провайдеры будут заменены.", "Current settings, themes and providers will be replaced."))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !backupBusy,
                    onClick = {
                        backupBusy = true
                        scope.launch {
                            runCatching { brain.restoreBackup(backupUri, restorePassword) }.fold(
                                onSuccess = { backupStatus = it },
                                onFailure = {
                                    backupStatus = tr(
                                        "Не удалось восстановить: ${it.message ?: "ошибка"}",
                                        "Couldn't restore: ${it.message ?: "error"}",
                                    )
                                },
                            )
                            pendingBackup = null
                            backupBusy = false
                        }
                    },
                ) { Text(tr("Восстановить", "Restore")) }
            },
            dismissButton = {
                TextButton({ if (!backupBusy) pendingBackup = null }) { Text(tr("Отмена", "Cancel")) }
            },
        )
    }

    if (wipeOpen) {
        AlertDialog(
            onDismissRequest = { wipeOpen = false },
            title = { Text(tr("Удалить все чаты?", "Delete every chat?")) },
            text = { Text(tr("Вернуть их будет нельзя.", "They can't be brought back.")) },
            confirmButton = {
                TextButton({
                    brain.sessions.toList().forEach { brain.delete(it) }
                    wipeOpen = false
                }) { Text(tr("Удалить", "Delete")) }
            },
            dismissButton = { TextButton({ wipeOpen = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

@Composable
private fun ChoiceGrid(items: List<Choice>, card: @Composable (Choice) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (row in items.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (item in row) Box(Modifier.weight(1f)) { card(item) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChoiceCard(label: String, sub: String, swatch: List<Color>, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = if (selected) scheme.primaryContainer.copy(alpha = 0.55f) else scheme.surfaceContainerLow,
        shape = shape,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.5f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(8.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(swatch)),
            )
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                modifier = Modifier.padding(top = 7.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                sub,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun swatchForTheme(v: String): List<Color> = when (v) {
    "amoled" -> listOf(Color(0xFF000000), Color(0xFF11302C), Color(0xFF5EEAD4))
    "dark" -> listOf(Color(0xFF0B0F0E), Color(0xFF202725), Color(0xFF5EEAD4))
    "light" -> listOf(Color(0xFFF7FAF9), Color(0xFFDFE5E3), Color(0xFF0F766E))
    "system" -> listOf(Color(0xFF0B0F0E), Color(0xFF6B7280), Color(0xFFF7FAF9))
    "newyear" -> listOf(Color(0xFF070A18), Color(0xFF5A1A2E), Color(0xFFFFD166))
    "neon" -> listOf(Color(0xFF08020F), Color(0xFF4A0B45), Color(0xFF00F0FF))
    "signature" -> listOf(Color(0xFF050814), Color(0xFF22D3EE), Color(0xFFA78BFA))
    "emerald" -> listOf(Color(0xFF04120D), Color(0xFF34D399), Color(0xFFFBBF24))
    else -> listOf(Color.Gray, Color.DarkGray, Color.White)
}

private fun swatchForBackground(v: String): List<Color> = when (v) {
    "auto" -> listOf(Color(0xFF070A18), Color(0xFFFFD166), Color(0xFF00F0FF))
    "none" -> listOf(Color(0xFF0B0F0E), Color(0xFF202725), Color(0xFF3F4946))
    "aurora" -> listOf(Color(0xFF04121A), Color(0xFF34D399), Color(0xFF8B5CF6))
    "sunset" -> listOf(Color(0xFF2B1647), Color(0xFFFF8A5B), Color(0xFFFFD28A))
    "ocean" -> listOf(Color(0xFF021C2E), Color(0xFF0E7490), Color(0xFF7DD3FC))
    "sakura" -> listOf(Color(0xFF22101F), Color(0xFFFF9EBB), Color(0xFFFFE1E8))
    "fireflies" -> listOf(Color(0xFF04130F), Color(0xFF34D399), Color(0xFFB9FF9E))
    "neon" -> listOf(Color(0xFF0B0220), Color(0xFFFF2D95), Color(0xFF00F0FF))
    "newyear" -> listOf(Color(0xFF070A18), Color(0xFFFF3D5A), Color(0xFFFFD166))
    "stars" -> listOf(Color(0xFF03050C), Color(0xFF3B82F6), Color(0xFFE0E7FF))
    else -> listOf(Color.Gray, Color.DarkGray, Color.White)
}

private fun swatchForEffect(v: String): List<Color> = when (v) {
    "auto" -> listOf(Color(0xFF1E1B4B), Color(0xFFFFD166), Color(0xFF8B5CF6))
    "sparkles" -> listOf(Color(0xFF1A1625), Color(0xFFFFE7A3), Color(0xFFFFF7D6))
    "bokeh" -> listOf(Color(0xFF14213D), Color(0xFFFF8FA3), Color(0xFF7CFFCB))
    "snow" -> listOf(Color(0xFF0B1F3A), Color(0xFFBFE3FF), Color(0xFFFFFFFF))
    "stars" -> listOf(Color(0xFF050816), Color(0xFF818CF8), Color(0xFFE0E7FF))
    "rain" -> listOf(Color(0xFF0E1A2B), Color(0xFF60A5FA), Color(0xFFCFE8FF))
    "petals" -> listOf(Color(0xFF3B1728), Color(0xFFFF9EBB), Color(0xFFFFDCE8))
    "fireflies" -> listOf(Color(0xFF071A14), Color(0xFFB9FF9E), Color(0xFFFFE08A))
    "none" -> listOf(Color(0xFF1F2937), Color(0xFF6B7280), Color(0xFF9CA3AF))
    else -> listOf(Color.Gray, Color.DarkGray, Color.White)
}
