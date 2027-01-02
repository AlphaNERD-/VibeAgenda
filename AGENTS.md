# VibeAgenda

These instructions apply throughout the repository. Keep this guide in English. Use German for user-facing copy and follow the user's language in conversation.

## Product scope

VibeAgenda is an Android home-screen agenda widget with a Flutter companion Activity. It displays ongoing and upcoming events from calendars the user selects on the device. Calendar apps handle event creation and editing. Keep the existing Android application ID and configuration keys stable so upgrades preserve installed widgets and settings.

- Read Android Calendar Provider data with `READ_CALENDAR`. Keep calendar access read-only. Do not introduce a separate calendar database, account system, sync service or in-app editor.
- Tapping an event opens Android's app chooser with `ACTION_VIEW`. Include the event ID and occurrence start and end times so recurring events open at the selected occurrence.
- Show a bottom-right add button in both agenda views only when at least one **selected** calendar allows creating events. Use the Android chooser with `ACTION_INSERT`. Keep read-only events openable.
- Tapping a date heading in the widget opens the agenda for that widget. Keep the widget free of a title bar.

## Settings and portability

- Store the standalone Activity configuration and each widget configuration independently. Configure a widget when it is added. Saving an edit must refresh that instance immediately.
- Every setting must be added for the Widget and the activity unless otherwise specified.
- Require at least one calendar. Offer an integer slider from 1 to 365 days, including today, with single-day minus and plus buttons. Default to 7 days.
- Keep brightness (`system`, `light`, `dark`) independent of Material You. Follow system brightness by default. Use the supplied blue palette unless Material You is enabled and available on Android 12 or later. Fixed brightness choices must survive system theme changes.
- Import and export configuration via Android's document picker. Preserve version 1 JSON compatibility, including `days`, `ids`, `calendars`, `theme` and `materialYou`. Older files without appearance fields default to system brightness and Material You off.
- Calendar IDs are device-local. Match imported calendars by display name and account, using the ID to disambiguate matching candidates. Flag missing or ambiguous matches for review. Explain that files contain account and calendar names. Never export events or log calendar contents.

## Agenda behavior

- Use one continuous, vertically scrollable list in chronological order, grouped by local date. Omit empty days. Avoid pagination, navigation arrows and a separate “Demnächst” preview.
- Query calendar instances so recurring occurrences are included. Exclude ended, canceled and declined events. Treat all-day dates as calendar dates and end times as exclusive. Use local calendar-day arithmetic across daylight-saving changes.
- Give multi-day events a “Mehrtägig” group with their original date range. In the Activity, pin the active group while scrolling through its dates. Update it when overlapping events start or end. Release it after the last applicable date.
- Android launcher `RemoteViews` do not expose a reliable scroll position. In the widget, show each multi-day occurrence once on its first visible day, including today for ongoing events. Preserve continuous scrolling. Do not infer the visible row from `getViewAt()`, which can be called for prefetched or recycled rows.
- Refresh every installed widget at the local day boundary. Keep recovery for delayed alarms, reboot, time changes, time-zone changes and app updates. Track freshness per widget. Android may defer inexact alarms.

## Visual conventions

- Follow Material 3 Expressive and the [Material list guidance](https://m3.material.io/components/lists/overview). Group adjacent entries with narrow gaps, large outer corners and small inner corners. Use the same visual hierarchy in both views.
- Show the start time or “Ganztägig” above the title. Put a multi-day range below it. The calendar color should look like a matching rounded layer peeking out about 5 dp on the left. Keep text insets compact.
- Align date labels with the outer left edge of the cards. Use rounded pills for dates and “Mehrtägig”. **Only the widget's “Heute” heading is unpilled.** Keep event date ranges as plain supporting text.
- Use bundled Nunito Sans in the Activity, with weight 900 for app-bar titles. Match status-bar icon contrast to the effective Activity brightness. Keep the blur behind the toolbar and pinned group, fading to clear below them. Keep foreground content sharp and avoid an opaque rectangular backing behind pinned events.
- Clip the widget list to its rounded outline. On Android 12 and later, keep the list flush at the top and bottom. Preserve protective insets on older Android versions. Keep the add button equally inset from the right and bottom edges and the final rows readable.

## Implementation and platform constraints

- `lib/main.dart` contains the Flutter views, configuration and calls over the `agenda` platform channel. `lib/agenda_colors.dart` defines the app palettes. Keep the channel contract consistent with `MainActivity.kt`.
- Native sources live under `android/app/src/main/kotlin/com/example/ai_agenda_widget/`. `AgendaWidget.kt` handles calendar queries, widget updates and launcher interactions. `AgendaSections.kt` contains the pure Kotlin grouping and date logic. `WidgetTheme.kt` and `WidgetText.kt` handle widget appearance. Android layouts and drawables live in `android/app/src/main/res/`.
- Use the application context for widget updates and service connections. Keep calendar queries and text rendering off the UI thread. Preserve per-instance adapter identity and explicitly reset optional fields when binding recycled rows.
- Launchers can ignore custom fonts and truncate large widget payloads. The current widget renders Nunito Sans for short lists and switches the entire list to native text above 40 **rows**, including headings. This threshold is an implementation safeguard, never a limit on the requested events. Keep both rendering paths aligned, accessible and consistent when resizing or scrolling.
- Preserve the supplied icon artwork in `assets/branding/`, adaptive Android icon and legacy PNGs. Keep the bundled font license with the font.

## Verification

Run the checks relevant to the change. For app or widget changes, use `flutter analyze`, `flutter test` and `flutter build apk --debug`. The debug APK is at `build/app/outputs/flutter-apk/app-debug.apk`.

The standalone Kotlin checks are separate from `flutter test`. With a Kotlin compiler and Java available, run them from the repository root.

```sh
kotlinc android/app/src/main/kotlin/com/example/ai_agenda_widget/AgendaSections.kt \
  test/AgendaSectionsTest.kt -include-runtime -d /tmp/vibeagenda-tests.jar
java -jar /tmp/vibeagenda-tests.jar
```

For launcher changes, verify on Android when available. Check multiple independently configured widgets, resizing, returning to the home screen, long scrolling through the final expected event, row recycling, day rollover and appearance changes. Exercise both short and long lists. Report what was actually tested and distinguish successful builds or grouping tests from observed launcher behavior.
