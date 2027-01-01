# Changelog

## 1.3.2

- Repeat countdowns at custom intervals in days, weeks, months or years and preview the next three dates. Backups containing custom intervals require 1.3.2 or later.
- See active and archived event counts at the top of Filters, even with a long list of tags.
- Search the archive from the list or calendar when a search across all active events finds only archived matches. Back returns to the original search.
- Find instructions in an empty archive and a shortcut to archived events when everything is archived.
- Fix a clipped Progress heading when editing a count-up with or without a time.
- Stop widget setup if the selected event was archived while the setup screen was open.
- Prevent a duplicate widget confirmation from overwriting a newer style choice.

## 1.3.1

- Reset timed count-ups to the current minute. Goals count 24 hours per day when a time is set and calendar days otherwise. Adding or removing a time preserves reset history.
- Import older backups as before. Restoring timed progress or timed history requires 1.3.1 or later.
- Restore the previous Home view when pressing Back after a search with no matches.
- Refresh Breeze, Ember and Pulse with layered waves, sunlit dunes and aurora ribbons in light and dark modes.
- Adjust background opacity on individual widgets. Days can also show just the number, without a sign or unit.
- Combine Home controls into one row on wide, shallow screens and improve the contrast of adjacent months in the calendar.
- Keep the selected date during search and show when matches are on other days or in other months.
- Respect the device’s 12/24-hour setting in the agenda, including times in the original time zone.
- Show the current filter and event counts. New events inherit the active named tag until you remove it.
- Preserve unconfirmed selections when canceling tag creation and indicate whether Notes is expanded.
- Allow long Upcoming titles to wrap when space permits, keeping the same number of events.
- Clarify what an import replaces and which private details are stored in unencrypted backups.
- Avoid repeated list scans on clock ticks and duplicate sorting at timed event boundaries.

## 1.3.0

- Switch between the event list and a monthly calendar. Tap the month to jump to another month or year.
- Organize events with colored tags, search by name or tag, and keep personal notes in the editor.
- Archive events to pause reminders and hide them from automatic widget selections. Restore them at any time.
- Add a widget from Home or choose an existing widget to edit. The event menu now focuses on the selected event.
- Show several countdowns in Upcoming. Choose Capsules, Agenda or Essential, filter by tag and adjust dates, spacing and the header.
- Manual and automatic JSON backups now include tags, colors, notes and archived events.

## 1.2.9

- Customize the counter, event name, and icon colors independently and choose a solid background, including pure black.
- Hide the event name, the icon, or both for a centered count-only widget. Preview changes before saving.
- Find events by name from the search button on Home.

## 1.2.8

- Set a day goal and enable reset recording when creating or editing a date-only count-up. Open Progress for the target date, remaining days, and up to 12 completed intervals.
- If resetting would move the goal outside the supported date range, confirm a reset without a goal or cancel. Undo restores the previous start date, goal, and history.
- Use CountAway in Simplified Chinese (光阴计) or Japanese (時かぞえ), with updated wordmarks in all five languages.
- Preserve typed minutes when confirming the native time picker.

## 1.2.7

- Add and preview widgets directly from an event on Home. Choose the original Days Card or a timed format: Days + hours, Only hours, or Full counter.
- Improve widget and configuration previews, including large-text layouts and separate date and time zone details where space allows.
- Open CountAway’s widget setup from Home to edit an existing widget in place.

## 1.2.6

- Reset eligible date-only count-up events to today from Home, with confirmation and Undo.
- Add optional, verified automatic event-only JSON backups to Downloads/CountAway on Android 10+ or a chosen folder (required on Android 8–9).
- Keep manual import/export, retain seven distinct verified copies when safe, and clarify backup status, destination changes, and errors.

## 1.2.5

- Make event times follow the device's 12/24-hour clock setting across editing, Home, widgets, sharing, and notifications.
- Clarify recurring-event previews and reminder descriptions as the next occurrence changes.
- Improve live-hours widget setup with localized style names, time-aware event ordering, and safer event selection.
- Support a compact 2×1 live-hours widget where the launcher permits it, without losing larger resizable layouts.

## 1.2.4

- Add optional times to countdown and count-up events, with live hours, minutes, and seconds on Home while leaving date-only events unchanged.
- Add a dedicated live-hours home-screen widget for timed events, separate from the classic day-count widgets.
- Adapt the new widget to different sizes, with days and a running clock for distant dates when space allows.
- Keep local backup imports and exports responsive with slow document providers, and keep other widgets updating if one fails.
- Improve widget setup and event actions with larger text, and safely handle unusually long historical event titles and identifiers.
- Strengthen release-signing output safety and localization checks.

## 1.2.3

- Share event cards directly from the Home-screen actions menu without opening the editor.
- Refine language selection around a shared catalog for English, Español, and Català.
- Update About links to the CountAway website and privacy policy.
- Add clearer translation contributor guidance and resource validation.

## 1.2.2

- Add count-up events for tracking days since a start date across the app, fixed widgets, sharing, and local backups.
- Keep **Next countdown** focused on upcoming count-down events while fixed widgets support both directions.
- Add an accessible language chooser for English, Español, and Català, with a return-to-System option.
- Make widget pinning more reliable across supported Android versions.
- Refine Home cards with more compact count tiles, more room for titles, clearer count-down/count-up grouping, and polished event actions.
- Give confirmations and pickers a consistent CountAway look, with clearer destructive actions in light and dark themes.
- Improve contextual-menu reliability and accessibility across supported Android versions.
- Improve large-text widget layouts and shared wording between count-up and count-down surfaces.
- Migrate existing local data automatically to storage schema 7; count-up events do not repeat or use reminders.

## 1.2.1

- Restore wrapped titles and event icons in narrow, tall widgets when space permits.
- Prevent long counts from clipping in minimum-size widgets with enlarged text.
- Keep enlarged titles inside wide, short widgets instead of clipping their second line.
- Use the available height consistently in widgets and configuration previews while protecting count legibility.
- Add rendered regression checks for title, emoji, icon and count together, including enlarged text.
- Update release upgrade and APK-size checks to use the published 1.2.0 baseline.
- No new features, permissions, dependencies or data-format changes.

## 1.2.0

- Set up widgets with a long press, a live preview, nine styles, and direct Home-screen pinning.
- Repeat countdowns weekly, monthly, or yearly, including shorter months and recurring reminders.
- Share a Ridge-style image card in the selected language, with better handling of long titles, emoji, and line breaks.
- Keep edits and backup steps on track when the screen rotates or you leave and return.
- Make widgets easier to configure, scroll, and read with larger text; keep previews and daily counts up to date.
- Improve reminder timing, tidy up Help, and keep all three languages available offline.
- Keep existing data and backups compatible. Still local, lightweight, and account-free.

## 1.1.8

- Add optional yearly recurrence across the app, widgets, sharing, backups, and reminders, including February 29 fallback behavior.
- Harden local persistence and restore handling with AtomicFile recovery, strict schema/UTF-8/date validation, historical self-backup compatibility, and exact import snapshots.
- Prevent stale editors from silently overwriting or resurrecting countdowns changed elsewhere.
- Keep reminders coherent across date/time/timezone changes, bound failed delivery retries, and reconcile already-visible notifications after edits, deletes, and restores.
- Improve countdown UX with next-occurrence/reminder summaries, unsaved-draft protection, safer external intents, stronger contrast, and better large-font/IME behavior.
- Make widgets more resilient with responsive Compact/Short/Standard/Large layouts, true System-theme following, safe host-ID restore, batched data resolution, and direct pinning from a saved countdown.
- Improve functional locale fallback while preserving the existing English, Spanish, and Catalan product variants.
- Strengthen release validation with exact-SHA candidate binding, retained test/lint evidence, independent rebuild comparison, final-APK permission/runtime/native-code checks, public-asset immutability, and an explicit F-Droid publication gate.
- Keep the release lightweight and local-only: no new runtime dependencies, Internet permission, accounts, analytics, cloud sync, exact alarms, foreground services, or permanent services.

## 1.1.7

- Show elapsed days after a countdown date has passed, including fixed widgets and native sharing.
- Keep compact past-event widgets visually distinct from upcoming countdowns.
- Limit reminder choices to schedules that can still happen, while preserving unchanged historical reminder settings.
- Add regression coverage for elapsed countdowns and dynamic reminder availability.

## 1.1.6

- Add System appearance alongside Light and Dark, matching the widget's existing theme options.
- Add native countdown sharing without accounts, links, or new permissions.
- Improve accessibility for selected controls and countdown milestone states.
- Prevent different countdowns from accidentally sharing the same Android notification identity.
- Refresh F-Droid documentation to match the current inclusion workflow instead of documenting one soon-to-be-old version forever.

## 1.1.5

- Improve reminder delivery checks for notification permission, app-level blocking, and notification-channel availability, while preserving configured reminders when Android notification settings block delivery.
- Reject newly created or changed reminder configurations whose scheduled date is already in the past, while keeping existing historical reminders editable, preserving same-day recovery, and avoiding late catch-up notifications.
- Preserve unsaved editor and widget-configuration state across Activity recreation.
- Make the widget configuration preview render the selected countdown's actual title, icon, and countdown state, including Next countdown and refreshed event edits.
- Polish About with direct countdown creation, supported-launcher widget pinning, compact backup controls, and a clearer three-step layout; add a calendar cue to the empty state.
- Harden local storage and backup handling with bounded reads and encoded output, duplicate/blank validation, future-schema detection, compatibility-safe field limits, and safer overwrite behavior.
- Preserve pending backup-import confirmation across Activity recreation and revalidate the selected backup before replacing local data.
- Keep widgets and editor state available when local data cannot be read safely or writes fail, with localized recovery messages.
- Add regression coverage for storage validation, future schemas, reminder scheduling and editor behavior, widget preview content, and data-size limits.

## 1.1.2

- Add a complete 512×512 Fastlane/F-Droid store icon.
- Refresh the public CountAway branding asset used by the README.
- No functional changes.

## 1.1.1

- Improve distribution metadata and screenshot compatibility.
- No functional changes.

## 1.1.0

- Add configurable local reminders for the event day or 1, 3, or 7 days before.
- Add nine selectable widget backgrounds with automatic light and dark variants and a live configuration preview.
- Keep explicit Light and Dark widget appearances independent of the phone's system theme.
- Add a dynamic Next countdown widget mode that automatically follows the nearest upcoming event.
- Add local JSON backup export and validated restore without storage or network permissions.
- Harden local storage handling so corrupt or unsupported data is not silently overwritten.
- Keep existing 1×1 and resizable widgets, local-only storage, battery-minded refreshes, themes, and translations.

## 1.0.0

- Add local countdown creation, editing, deletion, sorting, presets, and custom event icons.
- Add localized names and UI for English, Spanish, and Catalan.
- Add resizable home-screen widgets, including a compact 1×1 layout, with independent event selection and System, Light, or Dark appearance.
- Add subtle 3 · 2 · 1 · 0 arrival states in the app and widgets.
- Add an optional one-time local notification when an event day arrives.
- Add a one-tap Light/Dark app appearance control.
- Keep countdown data and notifications local to the device with no accounts, ads, analytics, cloud synchronization, or Internet permission.
- Keep battery-minded widget and notification scheduling without exact alarms or foreground services.
- Enable R8 code optimization and resource shrinking for release builds.
