# DEV_NOTES.md — рабочие заметки по NedoCode

## О проекте

- **NedoCode** — Android-форк [Ras4.Code](https://github.com/ras4ek/Ras4-code) (Ras4 / ras4ek) вокруг opencode.
- Репозиторий: `https://github.com/username456555/NedoCode`, ветка `main`.
- Application ID: `com.nedscode.margyfork`. Namespace пока `com.ras4ek.ras4code` (чтобы не ломать импорты и Kotlin-пакеты).
- Версия: `1.1.7-nedo` (versionCode 37).
- minSdk 28, compile/target SDK 35, Kotlin 2.1.21 + Compose, Gradle 8.11.1, только arm64-v8a.
- Права и авторство: оригинал © 2026 Ras4 (ras4ek), MIT; форк сохраняет лицензию и attribution.

## Сборка

- `.github/workflows/build.yml` — сборка APK в GitHub Actions по push в `main`, тегу `v*` или вручную: `assembleRelease`, подпись `out/NedoCode.apk`, artifact `NedoCode-apk`, релиз на тегах.
- Ключ подписи генерируется один раз и кэшируется как `nedocode-signing-key-v1`; не удалять кэш, иначе обновления не встанут поверх.
- `.github/workflows/check.yml` — быстрая проверка компиляции Kotlin.
- Локально: `./build.sh` (JDK 17, Android SDK, `keys/nedocode.p12`).

## Структура

- `app/src/main/kotlin/com/ras4ek/ras4code/` — исходники приложения.
- `Brain.kt` — центральный ViewModel: чаты, стриминг, настройки, промпт, память, MCP, экспорт логов, обновления (`checkUpdate` смотрит релизы `username456555/NedoCode`).
- `engine/` — opencode, Alpine/proot, локальные модели, Claude Code.
- `phone/` — управление телефоном через AccessibilityService.
- `mcp/` — встроенный MCP-сервер и инструменты.
- `ui/` — Compose-экраны, темы, живые обои, просмотрщик, настройки.
- `app/src/main/assets/` — инструкции модели (`ras4code.md`, `android.md`, `linux.md`, `phone.md`).
- `app/src/main/res/drawable/ic_launcher_*.xml` — своя адаптивная иконка NedoCode (тёмно-синий градиент, N с бирюзовой диагональю и фиолетовым курсором).

## Текущее состояние

- Ребрендинг: название, applicationId, строки, ссылки, обновления и иконка.
- Собственная функция: переключатель «Высокая частота обновления» в настройках (`DisplayRefresh.kt`, `Prefs.highRefresh`) — держит лучший режим экрана по `Display.supportedModes` через `preferredDisplayModeId`/`preferredRefreshRate`.
- Только две темы — «Светлая» и «Тёмная» (старые значения theme нормализуются в `dark`), кастомный акцент (`Prefs.accent`, палитра + HEX в настройках, `normalizeAccent`/`accentColor` в `Theme.kt`).
- Резервная копия (`Brain.exportBackup`/`inspectBackup`/`restoreBackup`): JSON в `Downloads/NedoCode` с prefs, opencode.json, auth.json, AGENTS.md, памятью ИИ и обоями; импорт через системный выбор файла с подтверждением.
- 1.0.4: размер текста (Prefs.fontScale, масштаб через LocalDensity в MainActivity, слайдер 80–140%), «Не гасить экран» (Prefs.keepAwake + keepScreenOn в MainActivity), тема по расписанию (Prefs.autoTheme, 7–19 светлая / ночью AMOLED), свои быстрые промпты (Prefs.quickPrompts, кнопка ⚡ в Composer), свой цвет сообщений (Prefs.bubbleColor, customColor в Theme.kt), авторезервная копия раз в сутки (Prefs.autoBackup, Brain.maybeAutoBackup + NedoCode-auto-backup.json), пароль на копию (AES-GCM/PBKDF2, Brain.BackupLocked, диалоги пароля в Settings).
- 1.0.5: уведомления о фоновой работе агента. EngineService.setAppVisible из MainActivity.onStart/onStop; канал agent_alerts (IMPORTANCE_DEFAULT), отдельное уведомление ID 2: «Агент работает в фоне» при уходе из приложения/выключении экрана, обновляется на «Агент закончил работу» по завершении, отменяется при возврате в приложение.
- 1.0.6: запрос разрешения POST_NOTIFICATIONS на Android 13+ при первом запуске (SharedPreferences-флаг notif_asked, requestPermissions 1001 в MainActivity.onCreate).
- 1.0.7: удалены лишние темы (AMOLED, системная, «Новый год», «Неон», «Фирменная», «Изумруд») — остались только «Светлая» и «Тёмная» плюс живые обои; фон «Авто» убран (нормализуется в `none`). В `Theme.kt` убраны старые схемы, а при активных живых обоях альфы поверхностей подняты до 0.90–0.98, чтобы карточки, диалоги и нижние шторки не просвечивали.
- 1.0.8: автообновление и дельта-обновления. `update/UpdateInfo.kt` (модель релиза + WorkManager Data), `UpdateInstaller.kt` (скачивание, SHA-256, дельта через bsdiff с откатом на полный APK), `ApkDelta.kt` (BSDIF40 bspatch на Kotlin + commons-compress bzip2), `UpdateWorker.kt` (WorkManager на 02:00 с constr NetworkType.CONNECTED + уведомление канала updates), `ui/UpdateDialog.kt` (Material 3 окно с fade/scale и кнопками «Обновить сейчас», «Установить ночью», «Напомнить позже»). Brain: autoCheckUpdate с snooze/last_check, updateNow/updateTonight/checkUpdateManual; MainActivity: onResume авто-проверка и обработка EXTRA_INSTALL_APK. Workflow: bsdiff против предыдущего релиза, ассеты NedoCode.apk + update.json + NedoCode-delta.patch.
- 1.0.9: мини-обновление для проверки автообновления и дельта-патча от 1.0.8. В настройках под кнопкой «Проверить обновления» показывается установленная версия (`BuildConfig.VERSION_NAME`). Установка обновления переведена на PackageInstaller-сессию (`UpdateInstaller.install` + `UpdateInstallReceiver`, подтверждение Android через STATUS_PENDING_USER_ACTION) вместо ACTION_VIEW FileProvider; ошибки установки и статус теперь показываются в `updateStatus` в настройках и Toast. Release notes в workflow на русском.
- 1.0.10: проверочное мини-обновление от 1.0.9 (дельта bsdiff + установка через PackageInstaller). Подпись версии в настройках дополнена «мини-обновления и ночная установка».
- 1.1.0: обновлён HUD управления телефоном. Кнопка «Забрать управление» перенесена в верхнюю часть экрана по центру (под статус-бар/камеру). Внизу экрана появилась компактная полупрозрачная панель HUD со статусом агента, последними рассуждениями (с длительностью «Думал N с») и сообщением; панель не перехватывает касания, скрывается на скриншотах. Данные поставляет `phone/PhoneHud.kt` из `Brain.publishPhoneHud()` (обновляется на дельтах текста/рассуждений и смене busy). Экран разрешения (ConsentActivity) не менялся.
- 1.1.1: HUD стал светлым в светлой теме (адаптивные цвета панели/текста по `Prefs.theme` и autoTheme). Фоновая работа: `Brain` теперь один на процесс (`Ras4App.brain`), MainActivity берёт его оттуда — SSE-поток и обновления HUD продолжаются при уходе из приложения и пересоздании Activity; `EngineService` держит PARTIAL_WAKE_LOCK пока агент работает и поднимает Brain при старте сервиса. В манифест добавлен WAKE_LOCK.
- 1.1.2: HUD-панель стала компактнее и прозрачнее: ширина 78% экрана, меньше отступы и шрифты (заголовок 10sp, рассуждения 11sp в 1 строку, сообщение 12sp в 2 строки), фон светлой темы alpha 188 / тёмной 172, текст и обводка тоже полупрозрачные, меньше elevation и отступ снизу.\n- 1.1.3: В списке моделей слева от названия появился фирменный значок бренда (`ui/ModelIcons.kt` + векторные `res/drawable/ic_model_*.xml`): DeepSeek, OpenAI, Claude/Anthropic, Gemini/Google, Grok/xAI, Mistral, Qwen, Kimi, Z.ai/GLM, MiniMax, Meta/Llama, OpenRouter, Ollama, Groq, Perplexity, Copilot, LM Studio, Hugging Face, NVIDIA, Cohere, Baidu, Doubao, Hunyuan, StepFun, Yi, SiliconCloud, Cerebras, Together, Fireworks, Vertex AI, Bedrock, AWS, Azure, Volcengine. Определение идёт по id/названию модели (приоритет) и провайдеру; для неизвестных — цветной кружок с первой буквой. Иконки взяты из LobeHub Icons (MIT).\n- 1.1.4: Значки моделей: добавлен логотип OpenCode (`ic_model_opencode`) для провайдера OpenCode/Console — скрытые и бесплатные модели без своего бренда больше не показывают оранжевую «O». Для неизвестных провайдеров заглушка теперь берёт первую букву названия модели и цвет по имени модели, а не по провайдеру.\n- 1.1.5: Значки брендов заменены на готовые полноцветные логотипы из LobeHub Icons (PNG, MIT) на светлой плитке (`res/drawable/ic_brand_*.png`): DeepSeek, NVIDIA, Claude, Gemini, Qwen и остальные теперь выглядят как оригинальные логотипы, а не белые монохромные силуэты. OpenCode оставлен прежним (белый знак на тёмной плитке). Старые векторные `ic_model_*.xml` (кроме opencode) удалены.\n- 1.1.6: Закрепление чатов и сообщений. В шапке чата появилась кнопка-булавка для закрепления/открепления текущей сессии (закреплённые чаты уже поднимались наверх в меню по долгому нажатию). В диалоге можно закрепить сообщение: у сообщений пользователя через долгое нажатие → «Закрепить», у ответов агента — кнопка-булавка в ряду действий. Закреплённые хранятся в `Prefs.pinnedMessages` (session id → message ids), показываются полосой под шапкой с превью, переходом к сообщению по тапу и списком всех закреплённых при нескольких; при удалении чата закрепления чистятся.\n- 1.1.7: Убрана кнопка-булавка из верхней панели чата (по просьбе: значок вверху мешал). Закрепление чатов по-прежнему доступно долгим нажатием в меню сессий; закрепление сообщений и полоса закреплённых остались без изменений.\n- Следующие шаги: новые собственные функции форка по запросу.
