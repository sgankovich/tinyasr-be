# Dictation Screen UI Redesign Spec

**Date:** 2026-12-29  
**Scope:** Main dictation screen (`activity_main.xml`, `MainActivity.kt`, Android XML resources, and lightweight UI helpers/tests).  
**Out of Scope:** Offline TinyASR engine, JNI/Rust bridge, audio recording/decoding pipeline, model assets, and language storage logic remain unchanged.

---

## 1. Goals & Constraints

- **Framework:** Stay on existing Android XML (`activity_main.xml`, ViewBinding, Material 3 `Theme.Material3.DayNight.NoActionBar`) and `MainActivity.kt`; do not introduce Compose or extra third-party UI libraries.
- **Layout Model:** Keep a single non-scrolling root layout that fits the viewport without outer scrolling. Recognized text scrolls internally inside the result card, and IME visibility continues to collapse surrounding controls (`languageCard`, `fileCardRow`, `micSection`) so the editor stays usable.
- **Localization & Theme:** Full support for Belarusian (`values/`, default), Russian (`values-ru/`), English (`values-en/`), and light/dark (`values-night/`) palettes.
- **Responsive Sizing:** Support compact screens (`values/dimens.xml`) and tall screens (`values-h700dp/dimens.xml`). Cards use `16dp–20dp` corner radius; section gaps use `16dp–24dp` where vertical space allows (scaling down cleanly on compact heights so no control clips).
- **Accessibility:** Interactive controls meet 48dp minimum touch targets (or touch-target padding), preserve TalkBack labels and `accessibilityLiveRegion="polite"` for status updates, and keep light status-bar icons over the dark purple header (`isAppearanceLightStatusBars = false`).

---

## 2. Color Palette & Night Theme

| Role | Light Value | Night Value | Notes |
| --- | --- | --- | --- |
| Primary / Gradient Start | `#7052C7` | `#4E3796` (header) / `#B49AEF` (accent) | Brand purple |
| Primary Light / Gradient End | `#8C72DB` | `#694EB8` (header) / `#9D82E8` (accent) | Header & mic gradient stop |
| Lavender Surface / Tiles | `#EFEBF8` | `#2B2734` | Secondary action tiles & processing mic surface |
| Card / Elevated Surface | `#FFFFFF` | `#211E28` | Language card & result card |
| Screen Background | `#F7F6FA` | `#15131A` | Neutral tinted backdrop |
| Primary Text (`onSurface`) | `#25212C` | `#F5F2FA` | High-contrast ink |
| Secondary Text (`onSurfaceVariant`) | `#898390` | `#AAA3B5` | Subtitles, counters, captions |
| Error / Recording Stop | `#D94A5A` | `#E5484D` | Red stop button & error state |
| Header Translucent Waves | `#26FFFFFF` / `#18FFFFFF` | `#1FFFFFFF` / `#12FFFFFF` | Layered decorative wave paths |

---

## 3. Screen Structure (Top to Bottom)

### 3.1 Purple Gradient Header with Translucent Waves
- Full-bleed top banner spanning edge-to-edge behind the status bar (top system-bar inset applied as header top padding so the gradient fills behind status icons; status bar uses light icons on both light and dark themes).
- Background: vertical/diagonal purple gradient `#7052C7` → `#8C72DB` (night-adjusted deeper purple) with translucent white layered wave vector overlay at the lower edge.
- Left: translucent rounded badge containing the white waveform mark (`ic_logo`), followed by white app title (`@string/app_name`) and translucent white subtitle (`@string/app_subtitle`).
- Right: interactive **Offline pill** (`offlinePill`) with status dot and `@string/chip_offline` label, styled for contrast on purple.
  - **Settings entry point:** Remove the separate gear button (`settingsButton`). Tapping `offlinePill` opens the existing Settings/About dialog (`showSettings()`).
  - Accessibility: `offlinePill` has at least `48dp` effective touch target (via outer touch container or minimum height/padding), `clickable="true"`, `focusable="true"`, button semantics, and content description combining offline status and settings action (e.g., `"Афлайн · Налады"` / `"Офлайн · Настройки"` / `"Offline · Settings"`).

### 3.2 Overlapping White Language Card
- White `MaterialCardView` (`#FFFFFF` light / `#211E28` night, `16dp–20dp` radius, subtle elevation) overlapping the bottom wave edge of the purple header via a negative top margin.
- Displays globe icon, `@string/language_prompt`, selected `@id/languageValue`, and dropdown chevron. Tapping opens the existing `language_sheet.xml` bottom sheet.
- Remains disabled (`alpha = 0.5f`) during active recording or processing states.

### 3.3 Result Card (Visible When Text Exists, Focused, or IME Open)
- Sits in the flexible middle area (`layout_weight="1"`), swapping with `emptySpacer` when hidden so the tile row and mic area remain anchored cleanly.
- Header row (`outputHeader`) inside or aligned directly above the card content: document icon (`ic_document`), `@string/output_label`, and right-aligned word/character count (`counterText`).
- Large readable text area (`outputText`, `EditText`, internal vertical scroll, dynamically bounded by `updateOutputTextMaxHeight()`).
- Subtle horizontal divider separating the text body from the bottom action bar (`outputActions`).
- Action bar contains exactly **three** actions: **Edit** (`editButton`), **Copy** (`copyIconButton`), and **Share** (`shareIconButton`).
  - **No overflow menu:** Remove `moreButton` and `showOverflowMenu()`. Clearing text is handled exclusively by the lavender Clear tile below.

### 3.4 Lavender Action Tile Row
- Two equal-width lavender (`#EFEBF8` light / `#2B2734` night, `16dp–20dp` radius) cards side-by-side (`fileCardRow`):
  1. **Audio file tile** (`audioFileCard`): audio file icon, title (`Аўдыяфайл` / `Аудиофайл` / `Audio file`), subtitle (`Распазнаць файл` / `Распознать файл` / `Recognize file`).
  2. **Clear tile** (`clearCard`): delete/clear icon, title (`Ачысціць` / `Очистить` / `Clear`) and subtitle (`Новы тэкст` / `Новый текст` / `New text`), capturing `Ачысціць (Новы тэкст)` concisely in BE/RU/EN. Disabled (`alpha = 0.5f`) when no text is present or during busy states.

### 3.5 Microphone Controls & States
- Centered below the tile row (`micSection`), with horizontal spacing and `16dp–24dp` vertical rhythm where height permits (tightened on `<h700dp`).
- **Visual Stack (`micFrame`):**
  - Two soft concentric outer rings around the main button (visible as static subtle rings in idle and animated pulsing rings during recording).
  - Main circular mic control (`micFab` / gradient button surface):
    - **Idle:** `#7052C7` → `#8C72DB` purple gradient circle with white mic icon, two calm outer rings, and a decorative static **idle waveform** indicator (`waveformView`) directly below/above the label.
    - **Recording:** Red (`#D94A5A` / `#E5484D`) circular stop button (`ic_stop`), pulsing dual rings, visible `MM:SS` tabular timer (`timerText`), and animated **live recording waveform** (`waveformView`) driven by recording state.
    - **Processing (`PREPARING`, `DECODING`, `RECOGNIZING`):** Lavender container (`#EFEBF8` / `#2B2734`) with indeterminate `ProgressBar` (`micProgress`), disabled tap, waveform hidden/paused, localized processing label.
    - **Error:** Red/error circular button with warning/retry cue, localized retry label (`@string/retry`), error status text (`md_error`), tappable to retry recording.
- **Status & Primary Label:** `micLabel` and `statusText` preserve `accessibilityLiveRegion="polite"`.

### 3.6 Footer
- Bottom caption (`localCaption`) anchored above navigation bar inset:
  - Leading **WiFi-off** icon (`ic_wifi_off`) replacing `ic_shield_check`.
  - Localized text:
    - BE (`values/strings.xml`): `Лакальнае распазнаванне · Без інтэрнэту`
    - RU (`values-ru/strings.xml`): `Локальное распознавание · Без интернета`
    - EN (`values-en/strings.xml`): `Local recognition · No internet`

---

## 4. Behavioral & Verification Criteria

- **Zero regressions to dictation flow:** Recording, stopping, audio file import, language switching, editing with IME, copying, sharing, clearing, and settings dialog all work identically to before (with Settings triggered from `offlinePill` and Clear exclusively from `clearCard`).
- **Visual & Layout Checks:** Verify before/after screenshots or layout renders on both compact (`<h700dp`, e.g., 360×640dp) and tall (`>=h700dp`, e.g., 412×915dp) viewports in light and night modes, across empty, populated, recording, processing, error, and IME-open states without outer scrolling or clipped text.
- **Automated Checks:** Unit tests cover pure UI helper logic (e.g., timer formatting, word/char counting, waveform bar level scaling) plus existing `LanguageTest` and `PcmFileConverterTest`, alongside `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` (or `:app:compileDebugKotlin` / `:app:lintDebug` when NDK/models are absent locally — documented explicitly in the implementation plan).
