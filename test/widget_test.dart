import 'dart:convert';

import 'package:ai_agenda_widget/main.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

void main() {
  testWidgets(
    'Nur ausgewählte beschreibbare Kalender erlauben das Hinzufügen',
    (tester) async {
      final messenger = tester.binding.defaultBinaryMessenger;
      var writable = false;
      var requests = 0;
      Object? opened;
      final day = DateTime.now().toIso8601String().substring(0, 10);
      final selected = {'id': '1', 'account': 'A', 'name': 'Privat'};
      messenger.setMockMethodCallHandler(platform, (call) async {
        switch (call.method) {
          case 'init':
            return {
              'configure': false,
              'widget': true,
              'allowed': true,
              'config': jsonEncode({
                'days': 7,
                'version': 1,
                'ids': ['1'],
                'calendars': [selected],
              }),
            };
          case 'calendars':
            return [
              {...selected, 'writable': writable},
              {'id': '2', 'account': 'B', 'name': 'Arbeit', 'writable': true},
            ];
          case 'events':
            return [
              {
                'title': 'Besprechung',
                'from': day,
                'to': day,
                'color': 0xff007766,
                'time': '09:00',
                'eventId': 42,
                'begin': 1800000000000,
                'end': 1800003600000,
              },
            ];
          case 'openEvent':
            opened = call.arguments;
            return null;
          case 'addEvent':
            requests++;
            return null;
          default:
            throw StateError(call.method);
        }
      });
      addTearDown(() => messenger.setMockMethodCallHandler(platform, null));
      await tester.pumpWidget(const AgendaApp());
      await tester.pumpAndSettle();
      final titleStyle = tester
          .widget<AppBar>(find.byType(AppBar))
          .titleTextStyle!;
      expect(titleStyle.fontFamily, 'Nunito Sans');
      expect(titleStyle.fontWeight, FontWeight.w900);
      expect(
        Theme.of(tester.element(find.text('Besprechung')))
            .textTheme
            .bodyLarge
            ?.fontFamily,
        'Nunito Sans',
      );
      final add = find.byTooltip('Termin hinzufügen');
      expect(add, findsNothing);
      final time = tester.getRect(find.text('09:00'));
      final title = tester.getRect(find.text('Besprechung'));
      expect(time.bottom, lessThanOrEqualTo(title.top));
      expect(time.left, title.left);
      await tester.tap(find.text('Besprechung'));
      await tester.pumpAndSettle();
      expect(opened, {
        'eventId': 42,
        'begin': 1800000000000,
        'end': 1800003600000,
      });
      writable = true;
      await tester.tap(find.byTooltip('Aktualisieren'));
      await tester.pumpAndSettle();
      expect(add, findsOneWidget);
      await tester.tap(add);
      await tester.pumpAndSettle();
      expect(requests, 1);
      writable = false;
      await tester.tap(find.byTooltip('Aktualisieren'));
      await tester.pumpAndSettle();
      expect(add, findsNothing);
    },
  );

  testWidgets(
    'Import ordnet Kalender nach Konto und Name zu und exportiert die lokale ID',
    (tester) async {
      final messenger = tester.binding.defaultBinaryMessenger;
      String? exported;
      messenger.setMockMethodCallHandler(platform, (call) async {
        switch (call.method) {
          case 'init':
            return {
              'configure': true,
              'widget': true,
              'allowed': true,
              'palette': {
                for (final family in [
                  'accent1',
                  'accent2',
                  'accent3',
                  'neutral1',
                  'neutral2',
                ])
                  for (final tone in [
                    0,
                    10,
                    50,
                    100,
                    200,
                    400,
                    500,
                    600,
                    700,
                    800,
                    900,
                    1000,
                  ])
                    '${family}_$tone': 0xff000000 + tone,
              },
            };
          case 'calendars':
            return [
              for (final id in ['1', '2'])
                {
                  'id': id,
                  'account': 'Konto $id',
                  'name': 'Arbeit',
                  'color': 0xff007766,
                },
            ];
          case 'import':
            return jsonEncode({
              'version': 1,
              'days': 14,
              'theme': 'dark',
              'materialYou': true,
              'calendars': [
                {'id': '1', 'account': 'Konto 2', 'name': 'Arbeit'},
              ],
            });
          case 'export':
            exported = call.arguments as String;
            return true;
          default:
            throw StateError(call.method);
        }
      });
      addTearDown(() => messenger.setMockMethodCallHandler(platform, null));
      await tester.pumpWidget(const AgendaApp());
      await tester.pumpAndSettle();
      ThemeMode mode() =>
          tester.widget<MaterialApp>(find.byType(MaterialApp)).themeMode!;
      MaterialApp app() => tester.widget<MaterialApp>(find.byType(MaterialApp));
      Brightness? icons() => tester
          .widget<AppBar>(find.byType(AppBar))
          .systemOverlayStyle
          ?.statusBarIconBrightness;
      final dispatcher = tester.platformDispatcher;
      addTearDown(dispatcher.clearPlatformBrightnessTestValue);
      expect(mode(), ThemeMode.system);
      dispatcher.platformBrightnessTestValue = Brightness.light;
      await tester.pumpAndSettle();
      expect(icons(), Brightness.dark);
      dispatcher.platformBrightnessTestValue = Brightness.dark;
      await tester.pumpAndSettle();
      expect(icons(), Brightness.light);
      expect(app().theme!.colorScheme.primary, const Color(0xff38608f));
      expect(app().darkTheme!.colorScheme.primary, const Color(0xffa2c9fe));
      await tester.tap(find.text('Material You'));
      await tester.pumpAndSettle();
      expect(mode(), ThemeMode.system);
      expect(app().theme!.colorScheme.primary, const Color(0xff000000 + 600));
      await tester.tap(find.text('Material You'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Hell'));
      await tester.pumpAndSettle();
      expect(mode(), ThemeMode.light);
      expect(icons(), Brightness.dark);
      dispatcher.platformBrightnessTestValue = Brightness.light;
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(find.text('Importieren'), 180);
      await tester.tap(find.text('Importieren'));
      await tester.pumpAndSettle();
      expect(mode(), ThemeMode.dark);
      expect(icons(), Brightness.light);
      expect(
        app().darkTheme!.colorScheme.primary,
        const Color(0xff000000 + 200),
      );
      await tester.scrollUntilVisible(find.byType(Slider), -150);
      expect(tester.widget<Slider>(find.byType(Slider)).value, 14);
      await tester.tap(find.byTooltip('Einen Tag mehr'));
      await tester.pumpAndSettle();
      expect(tester.widget<Slider>(find.byType(Slider)).value, 15);
      await tester.scrollUntilVisible(find.text('Exportieren'), 150);
      await tester.tap(find.text('Exportieren'));
      await tester.pumpAndSettle();
      expect(jsonDecode(exported!)['ids'], ['2']);
      expect(jsonDecode(exported!)['days'], 15);
      expect(jsonDecode(exported!)['theme'], 'dark');
      expect(jsonDecode(exported!)['materialYou'], true);
    },
  );

  testWidgets('Mehrtägiger Termin bleibt bis zum Ende der Gruppe sichtbar', (
    tester,
  ) async {
    Map event(String name, int day, int end) => {
      'title': name,
      'from': '2026-12-0$day',
      'to': '2026-12-0$end',
      'time': '12:00',
      'color': 0xff008877,
    };
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: AgendaList(
            today: DateTime(2026, 12, 1),
            toolbarInset: 80,
            days: 4,
            events: [
              event('Vorher', 1, 1),
              event('Reise', 2, 3),
              for (int i = 0; i < 20; i++)
                event('Termin $i', 2 + i ~/ 10, 2 + i ~/ 10),
              for (int i = 0; i < 20; i++) event('Danach $i', 4, 4),
              event('Außerhalb', 5, 5),
            ],
          ),
        ),
      ),
    );
    final scroll = tester
        .state<ScrollableState>(find.byType(Scrollable))
        .position;
    expect(find.text('Heute · Di, 1.12.'), findsOneWidget);
    final blur = find.byKey(const ValueKey('pinnedBlur'));
    expect(blur, findsNothing);
    scroll.jumpTo(250);
    await tester.pumpAndSettle();
    expect(tester.getTopLeft(find.text('Mehrtägig')).dy, 92);
    expect(tester.getTopLeft(blur).dy, 80);
    expect(
      find.descendant(of: blur, matching: find.byType(BackdropFilter)),
      findsNWidgets(2),
    );
    expect(
      tester.getBottomLeft(blur).dy,
      greaterThan(tester.getBottomLeft(find.text('Reise')).dy),
    );
    scroll.jumpTo(750);
    await tester.pumpAndSettle();
    expect(tester.getTopLeft(find.text('Mehrtägig')).dy, 92);
    await tester.scrollUntilVisible(find.text('Danach 19'), 400);
    await tester.pumpAndSettle();
    expect(find.text('Reise').hitTestable(), findsNothing);
    if (blur.evaluate().isNotEmpty) {
      expect(tester.getBottomLeft(blur).dy, lessThanOrEqualTo(80));
    }
    expect(find.text('Danach 19'), findsOneWidget);
    expect(find.text('Außerhalb'), findsNothing);
  });
}
