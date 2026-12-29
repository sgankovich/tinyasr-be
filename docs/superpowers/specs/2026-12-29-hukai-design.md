# Huk.ai / Гукай Rebranding & Interface Localization Spec

**Date:** 2026-12-29
**Scope:** Brand naming, stylized header, Belarusian/English-only UI localization, in-app interface language settings, localized error messages, and verification in `app/`.
**Out of Scope:** `applicationId` (`by.tinyasr.dictation`), app icon (`ic_launcher*`), purple visual design, offline TinyASR engine, JNI/Rust bridge, audio pipeline, and offline speech-recognition languages (`BE`, `RU`, `EN`).

---

## 1. Brand Identity & Copy

- **Launcher name (`app_name`):** `Гукай` (Belarusian default & `be`) / `Huk.ai` (English `en`).
- **Header wordmark (`app_header_prefix` + `app_header_suffix`):** `Гук.ai` (BE) / `Huk.ai` (EN). The base prefix (`Гук` / `Huk`) uses `@color/header_on_primary` (`#FFFFFFFF`); the `.ai` suffix uses a light lavender accent color `@color/header_brand_suffix` (`#DDD2FF` in light, `#D8CCFF` in night) applied via `SpannableString` in `MainActivity`.
- **Header subtitle (`app_subtitle`):** `Голас у тэкст` (BE) / `Speech to text` (EN).
- **Primary controls (unchanged values verified across both locales):**
  - Offline pill (`chip_offline`): `Афлайн` / `Offline`
  - Record CTA (`record`): `Пачаць запіс` / `Start recording`
- **About / engine credit:** Move `TinyASR · ARM64` out of the header into the Settings About section (`settings_about`), showing app version and `TinyASR · ARM64` offline engine details.
- **Unchanged assets & IDs:** Keep `applicationId = "by.tinyasr.dictation"`, existing launcher/header icons, and existing purple day/night palette. Make no claims about external domain availability.

---

## 2. Interface Localization Architecture (BE & EN Only)

- **Supported UI locales:** Belarusian (`be`, default) and English (`en`) only.
- **Remove Russian UI:** Delete `app/src/main/res/values-ru/strings.xml`. Preserve Russian offline speech recognition (`Language.RU`, `language_ru` string in BE/EN, `en-ru-uk.tzf` model) completely independent of the UI language.
- **Single-source Belarusian resources + explicit `be` matching:**
  - Keep `app/src/main/res/values/strings.xml` as the canonical Belarusian source (`tools:locale="be"`) so unsupported system locales (e.g., `ru`, `pl`, `de`, `uk`) automatically fall back to Belarusian.
  - Android resolves multilingual device lists such as `[be, en]` against explicit qualified resources before default `values/`; without `values-be`, `[be, en]` would pick `values-en`. To avoid hand-maintained duplicate XML, register a Gradle task in `app/build.gradle.kts` (`syncBelarusianStrings`, wired into `preBuild` / generated res sourceDir) that copies `app/src/main/res/values/strings.xml` to a generated `values-be/strings.xml` inside `build/generated/res/beStrings`, and declare `androidResources { localeFilters += listOf("be", "en") }` (AGP 8.7 equivalent of `resConfigs`/`resourceConfigurations`) so only `be` and `en` resources ship.
- **System per-app language & persistence:**
  - Add `app/src/main/res/xml/locales_config.xml` listing `be` and `en`, and reference it via `android:localeConfig="@xml/locales_config"` on `<application>` in `AndroidManifest.xml` (Android 13+ system per-app language support).
  - Add `AppLocalesMetadataHolderService` (`androidx.appcompat.app.AppLocalesMetadataHolderService`, `android:enabled="false"`, `android:exported="false"`, `autoStoreLocales=true`) in `AndroidManifest.xml` so AppCompat 1.7 automatically persists per-app locale selection on Android 8–12 (API 26–32).
  - Use `AppCompatDelegate.getApplicationLocales()` / `AppCompatDelegate.setApplicationLocales(...)` with a pure Kotlin helper `UiLocale` (`SYSTEM` -> empty `LocaleListCompat`, `BE` -> `"be"`, `EN` -> `"en"`).
  - Default mode is `SYSTEM` (automatic system language: English if resolved to `en`, Belarusian if `be` or any unsupported locale).

---

## 3. Settings Entry & Recording-Safe Switching

- **Entry point:** Existing `offlinePill` opens Settings (`showSettings()`), retaining its 48dp touch target, button accessibility role, and localized content description (`Афлайн · Налады` / `Offline · Settings`).
- **Settings UI:** Bottom sheet or dialog with:
  1. **Interface language selector** (`settings_ui_language`): three single-choice options — `Сістэмная` / `System`, `Беларуская` (autonym), `English` (autonym) — reflecting the active `UiLocale`.
  2. **About section** (`settings_about_title` / `settings_about`): `TinyASR · ARM64`, app version (`versionName`), and offline privacy statement.
  3. **System app settings** (`settings_open_system`) and **Close** (`settings_close`) actions.
- **Non-interruption during active dictation:** Disable `offlinePill` (and guard `showSettings()` / locale application) while `state` is `PREPARING`, `RECORDING`, `DECODING`, or `RECOGNIZING`, or `dictationJob?.isActive == true`, so changing UI language can never interrupt recording or transcription.
- **State preservation across locale switch:**
  - `MainActivity` saves and restores `outputText` (and preserves `selectedLanguage` in `SharedPreferences`), so switching UI locale recreates the activity without losing recognized/edited text or the chosen speech-recognition language.
  - Refresh word/char counters (`updateCounter()`), `languageValue`, header wordmark span, and button states after restoration.

---

## 4. Localized Errors, Plurals & Accessibility

- **No raw exception text in UI:** Replace all `R.string.status_error` raw `error.localizedMessage ?: error.javaClass.simpleName` formatting in `MainActivity` with a pure Kotlin error mapper (`ErrorMapper.messageRes(throwable: Throwable, stage: ErrorStage): Int`) returning dedicated localized strings in `values/strings.xml` and `values-en/strings.xml`:
  - `SecurityException` -> `status_permission_denied`
  - `UnsupportedAudioException` -> `status_audio_unsupported`
  - Model preparation failure (`ErrorStage.PREPARING`) -> `status_error_models`
  - Recording / `AudioRecord` / stop failure (`ErrorStage.RECORDING`) -> `status_error_recording`
  - Audio file decode failure (`ErrorStage.DECODING`) -> `status_error_audio_decode`
  - Recognition / JNI failure (`ErrorStage.RECOGNIZING`) -> `status_error_recognition`
  - Generic fallback -> `status_error_generic`
  - Fix existing Belarusian typo `Роспазнаванне на прыладзе…` -> `Распазнаванне на прыладзе…` and unify `аўдыя`/`аўдыё` where present.
- **Plurals:** Keep Belarusian `one`/`few`/`many`/`other` and English `one`/`other` quantity rules for `word_count` and `char_count`; verify counts update in the new locale after switching.
- **Accessibility & layout resilience:**
  - `appTitle` keeps `contentDescription` / full text readable as `Гук.ai` / `Huk.ai` without breaking TalkBack wordmark reading; keep `maxLines="1"` or uniform auto-size so `.ai` never wraps alone on compact widths or 1.3x–2.0x font scale.
  - Keep `offlinePill` 48dp touch target, `Button` role, and localized description; keep `accessibilityLiveRegion="polite"` on `statusText`.
  - Verify light and dark themes (`values/colors.xml`, `values-night/colors.xml`), compact screens, and large font scaling keep header, cards, and mic unobstructed.

---

## 5. Verification Criteria

- Unit tests (`./gradlew :app:testDebugUnitTest`): `UiLocale` mapping/fallback, `ErrorMapper` localized mapping, `LanguageTest` (including `RU` recognition preserved), resource parity (BE vs EN keys, `values-ru` absent, generated `values-be` matches `values`, `locales_config.xml` has `be` and `en`, no raw `status_error` leak).
- Build check: `./gradlew :app:assembleDebug` (or full CI APK build when models/NDK are available; report environment constraints explicitly if local NDK/models are absent).
- Manual / device checks: launcher label, stylized `Гук.ai`/`Huk.ai` header in light & dark themes, system default on BE / EN / `[be, en]` / unsupported (e.g., RU) devices, persistent in-app switch across cold restart, retained result text and recognition language (`BE`/`RU`/`EN`) across switch, disabled switch during recording, compact viewport + large font scale.
