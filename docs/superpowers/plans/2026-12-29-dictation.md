# Dictation Screen Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Match the supplied phone mockup while keeping the dictation controls usable on small screens.

**Architecture:** Keep the current weighted layout and internal result scrolling. Use Android drawables and the existing
state transitions for the microphone, timer, waveform and progress indicator.

**Tech Stack:** Android XML, Kotlin, ViewBinding, Material Components.

**Spec:** [Approved design](../specs/2026-12-29-dictation-design.md)

## Global Constraints

Preserve offline recognition, IME handling, BE/RU/EN and day/night themes. Use #7052C7, #8C72DB, #EFEBF8, #FFFFFF,
#25212C and #898390, 16–20dp corners and 16–24dp spacing where space allows. CI builds the APK. No push.

## Review Focus

- Compact screens: the action tiles and microphone remain reachable.
- Long text and keyboard: the result scrolls internally and editing keeps actions visible.
- Settings: the offline pill has a localized accessible label and opens settings.
- State changes: stop, progress and retry return to the idle gradient correctly.
- Night mode and longer translations: text and controls remain legible.

### Task 1: Match the phone reference

**Files:** `app/src/main/java/by/tinyasr/dictation/MainActivity.kt`, `app/src/main/res/layout/activity_main.xml`,
`app/src/main/res/{drawable,values,values-night,values-h700dp,values-ru,values-en}/`.

**Interfaces:** Keep `showSettings()`, `updateEditingMode()` and `updateOutputTextMaxHeight()`.
Use `offlinePill` for settings and `clearCard` for clearing.

- [ ] Check the baseline XML and Kotlin against these assertions; the gear and overflow should fail initially:
  `assert 'settingsButton' not in layout and 'moreButton' not in layout`;
  `assert 'offlinePill.setOnClickListener { showSettings() }' in activity`.
- [ ] Add a purple gradient behind the status bar, white waveform and title, light pill, translucent waves and
  overlapping language card. Move the settings listener and remove the duplicate menu.
- [ ] Keep the document icon, result label and counts above the white card. Add a divider above edit, copy and share.
  Update lavender tiles, localized captions and Wi-Fi-off footer. Check the height budget for both dimension sets.
- [ ] Add two rings and a gradient mic. Show waveform on empty/recording screens, red stop with timer during recording,
  progress during processing and retry on error. Keep the populated idle screen free of extra status elements.
- [ ] Repeat assertions, parse XML, resolve resources and binding IDs, compare localized keys and check `git diff --check`.
  Expect zero missing references or whitespace errors. Review keyboard collapse and microphone transitions in Kotlin.
- [ ] After CI builds the APK, device checks cover 360×640dp and 412×915dp, both themes, all locales, long text,
  keyboard, settings, recording, processing, retry and clear. Report any checks pending at handoff.
- [ ] Stage only reviewed paths and commit locally with `git commit -m "Redesign the Android dictation screen"`.
