# DEV_NOTES.md — рабочие заметки по NedoCode

## О проекте

- **NedoCode** — Android-форк [Ras4.Code](https://github.com/ras4ek/Ras4-code) (Ras4 / ras4ek) вокруг opencode.
- Репозиторий: `https://github.com/username456555/NedoCode`, ветка `main`.
- Application ID: `com.nedscode.margyfork`. Namespace пока `com.ras4ek.ras4code` (чтобы не ломать импорты и Kotlin-пакеты).
- Версия: `1.0.2-nedo` (versionCode 21).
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
- Следующие шаги: новые собственные функции форка по запросу.
