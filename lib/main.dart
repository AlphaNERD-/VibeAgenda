import 'package:flutter/foundation.dart'
    show LicenseEntryWithLineBreaks, LicenseRegistry, listEquals, mapEquals;

import 'dart:convert';
import 'dart:ui' as ui;

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import 'agenda_colors.dart';

void main() {
  LicenseRegistry.addLicense(() async* {
    yield LicenseEntryWithLineBreaks(const [
      'Nunito Sans',
    ], await rootBundle.loadString('assets/fonts/OFL.txt'));
  });
  runApp(const AgendaApp());
}

class AgendaApp extends StatefulWidget {
  const AgendaApp({super.key});
  @override
  State<AgendaApp> createState() => _AgendaAppState();
}

class _AgendaAppState extends State<AgendaApp> {
  ThemeMode mode = ThemeMode.system;
  Map<String, int>? palette;
  void changeMode(ThemeMode value, Map<String, int>? colors) {
    if (mode == value && mapEquals(palette, colors)) return;
    setState(() {
      mode = value;
      palette = colors;
    });
  }

  @override
  Widget build(BuildContext context) {
    ThemeData theme(Brightness b) {
      final colors = AgendaColors.scheme(b, palette);
      const expressive = StyleVariant.material3Expressive;
      return ThemeData(
        useMaterial3: true,
        fontFamily: 'Nunito Sans',
        colorScheme: colors,
        typography: Typography.material2025(colorScheme: colors),
        iconButtonTheme: const IconButtonThemeData(variant: expressive),
        filledButtonTheme: const FilledButtonThemeData(variant: expressive),
        outlinedButtonTheme: const OutlinedButtonThemeData(variant: expressive),
        textButtonTheme: const TextButtonThemeData(variant: expressive),
        floatingActionButtonTheme: FloatingActionButtonThemeData(
          variant: expressive,
          backgroundColor: colors.primary,
          foregroundColor: colors.onPrimary,
        ),
        sliderTheme: SliderThemeData(
          trackHeight: 16,
          trackGap: 6,
          thumbShape: const HandleThumbShape(),
          trackShape: const GappedSliderTrackShape(),
          thumbSize: const WidgetStatePropertyAll(Size(4, 44)),
          tickMarkShape: SliderTickMarkShape.noTickMark,
          inactiveTrackColor: colors.secondaryContainer,
        ),
        progressIndicatorTheme: const ProgressIndicatorThemeData(
          trackGap: 4,
          stopIndicatorRadius: 2,
          borderRadius: BorderRadius.all(Radius.circular(8)),
        ),
        switchTheme: SwitchThemeData(
          thumbIcon: WidgetStateProperty.resolveWith(
            (states) => Icon(
              states.contains(WidgetState.selected) ? Icons.check : Icons.close,
              size: 16,
            ),
          ),
        ),
        checkboxTheme: CheckboxThemeData(
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(5)),
        ),
      );
    }

    return MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'VibeAgenda',
      theme: theme(Brightness.light),
      darkTheme: theme(Brightness.dark),
      themeMode: mode,
      home: Home(onThemeChanged: changeMode),
    );
  }
}

typedef Entry = Map<dynamic, dynamic>;
const platform = MethodChannel('agenda');

class Home extends StatefulWidget {
  const Home({super.key, required this.onThemeChanged});
  final void Function(ThemeMode, Map<String, int>?) onThemeChanged;
  @override
  State<Home> createState() => _HomeState();
}

class _HomeState extends State<Home> {
  bool busy = false,
      allowed = false,
      editing = true,
      widgetMode = false,
      configuring = false;
  String? error, saved;
  List<Entry> calendars = [], events = [];
  Set<String> ids = {};
  int days = 7;
  ThemeMode mode = ThemeMode.system;
  bool materialYou = false;
  Map<String, int>? palette;
  void selectMode(ThemeMode value) {
    mode = value;
    widget.onThemeChanged(value, materialYou ? palette : null);
  }

  bool get canAdd =>
      allowed &&
      !editing &&
      calendars.any(
        (calendar) =>
            ids.contains(calendar['id']) && calendar['writable'] == true,
      );
  late final AppLifecycleListener lifecycle;

  @override
  void initState() {
    super.initState();
    lifecycle = AppLifecycleListener(
      onResume: () {
        if (busy) return;
        if (palette != null) reloadPalette();
        if (!editing && allowed) run(refresh);
      },
    );
    run(init);
  }

  @override
  void dispose() {
    lifecycle.dispose();
    super.dispose();
  }

  Future<void> run(Future<void> Function() task) async {
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await task();
    } catch (e) {
      error = e is FormatException
          ? e.message
          : 'Aktion fehlgeschlagen. Bitte Kalenderzugriff oder Datei prüfen.';
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> reloadPalette() async {
    final colors = await platform.invokeMapMethod<String, int>('palette');
    if (!mounted || mapEquals(palette, colors)) return;
    setState(() {
      palette = colors;
      selectMode(mode);
    });
  }

  Future<void> init() async {
    final info = (await platform.invokeMapMethod('init'))!;
    palette = (info['palette'] as Map?)?.cast<String, int>();
    configuring = info['configure'];
    widgetMode = info['widget'];
    allowed = info['allowed'];
    saved = info['config'];
    if (allowed) await load();
  }

  Future<void> load() async {
    calendars = (await platform.invokeListMethod('calendars'))!.cast<Entry>();
    editing = true;
    if (saved != null) {
      restore(saved!);
      if (!configuring && error == null) {
        await refresh(reloadCalendars: false);
        editing = false;
      }
    } else {
      ids = calendars.map((c) => c['id'] as String).toSet();
    }
  }

  void restore(String data) {
    try {
      final json = jsonDecode(data) as Entry;
      final count = json['days'] as int;
      final list = json['calendars'] as List;
      if (json['version'] != 1 || count < 1 || count > 365 || list.isEmpty) {
        throw const FormatException();
      }
      final selected = <String>{};
      for (final c in list) {
        final matches = calendars.where(
          (v) => v['name'] == c['name'] && v['account'] == c['account'],
        );
        if (matches.length == 1) {
          selected.add(matches.single['id']);
        } else if (matches.any((v) => v['id'] == c['id'])) {
          selected.add(c['id']);
        }
      }
      final theme = ThemeMode.values.byName(json['theme'] ?? 'system');
      materialYou = json['materialYou'] as bool? ?? false;
      selectMode(theme);
      days = count;

      ids = selected;
      if (selected.length != list.length) {
        error = 'Einige Kalender fehlen oder sind nicht eindeutig. Bitte Auswahl prüfen.';
      }
    } catch (_) {
      throw const FormatException('Ungültige VibeAgenda-Datei.');
    }
  }

  String config() {
    if (ids.isEmpty) {
      throw const FormatException('Bitte mindestens einen Kalender wählen.');
    }
    return jsonEncode({
      'version': 1,
      'days': days,
      'theme': mode.name,
      'materialYou': materialYou,
      'ids': ids.toList(),
      'calendars': [
        for (final c in calendars)
          if (ids.contains(c['id']))
            {'id': c['id'], 'name': c['name'], 'account': c['account']},
      ],
    });
  }

  Future<void> refresh({bool reloadCalendars = true}) async {
    if (reloadCalendars) {
      calendars = [];
      calendars = (await platform.invokeListMethod('calendars'))!.cast<Entry>();
    }
    events = (await platform.invokeListMethod('events', saved))!.cast<Entry>();
  }

  Future<void> save() async {
    final data = config();
    await platform.invokeMethod('save', data);
    saved = data;
    if (!configuring) {
      await refresh();
      editing = false;
    }
  }

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final underBar = allowed && !busy && error == null;
    final inset = underBar
        ? MediaQuery.paddingOf(context).top + kToolbarHeight
        : 0.0;
    return Scaffold(
      extendBodyBehindAppBar: underBar,
      backgroundColor: colors.surfaceContainerLow,
      floatingActionButton: canAdd
          ? FloatingActionButton(
              tooltip: 'Termin hinzufügen',
              onPressed: busy
                  ? null
                  : () => run(() => platform.invokeMethod<void>('addEvent')),
              child: const Icon(Icons.add),
            )
          : null,
      appBar: AppBar(
        // The transparent app bar cannot convey the brightness of its backdrop.
        systemOverlayStyle: SystemUiOverlayStyle(
          statusBarColor: Colors.transparent,
          statusBarIconBrightness: colors.brightness == Brightness.dark
              ? Brightness.light
              : Brightness.dark,
          statusBarBrightness: colors.brightness,
        ),
        backgroundColor: Colors.transparent,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        flexibleSpace: const _AgendaBlur(),
        titleTextStyle: Theme.of(context).textTheme.titleLargeEmphasized
            ?.copyWith(
              fontFamily: 'Nunito Sans',
              fontWeight: FontWeight.w900,
              fontVariations: const [ui.FontVariation('wght', 900)],
            ),
        actionsPadding: const EdgeInsets.only(right: 12),
        title: Text(
          editing && allowed
              ? (widgetMode ? 'Widget einrichten' : 'VibeAgenda einrichten')
              : 'VibeAgenda',
        ),
        actions: [
          if (!editing && allowed) ...[
            IconButton.filledTonal(
              tooltip: 'Aktualisieren',
              onPressed: busy ? null : () => run(refresh),
              icon: const Icon(Icons.refresh),
            ),
            const SizedBox(width: 4),
            IconButton.filledTonal(
              tooltip: 'Einstellungen',
              onPressed: busy
                  ? null
                  : () => run(() async {
                      restore(saved!);
                      editing = true;
                    }),
              icon: const Icon(Icons.tune),
            ),
          ],
        ],
      ),
      body: SafeArea(
        top: !underBar,
        child: Column(
          children: [
            if (busy) const LinearProgressIndicator(),
            if (error != null)
              Container(
                width: double.infinity,
                color: colors.errorContainer,
                padding: const EdgeInsets.all(16),
                child: Text(
                  error!,
                  style: TextStyle(color: colors.onErrorContainer),
                ),
              ),
            Expanded(
              child: AbsorbPointer(
                absorbing: busy,
                child: !allowed
                    ? Center(
                        child: Padding(
                          padding: const EdgeInsets.all(28),
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(
                                Icons.calendar_month_rounded,
                                size: 64,
                                color: colors.primary,
                              ),
                              const SizedBox(height: 20),
                              const Text(
                                'VibeAgenda benötigt Lesezugriff auf deine Kalender, damit du Termine auswählen und anzeigen kannst.',
                                textAlign: TextAlign.center,
                              ),
                              const SizedBox(height: 24),
                              FilledButton(
                                onPressed: () => run(() async {
                                  allowed = await platform.invokeMethod(
                                    'permission',
                                  );
                                  if (allowed) {
                                    await load();
                                  } else {
                                    error = 'Bitte Kalenderzugriff in den App-Einstellungen erlauben und erneut versuchen.';
                                  }
                                }),
                                child: const Text('Kalender freigeben'),
                              ),
                              TextButton(
                                onPressed: () =>
                                    platform.invokeMethod('settings'),
                                child: const Text('App-Einstellungen'),
                              ),
                            ],
                          ),
                        ),
                      )
                    : editing
                    ? ListView(
                        padding: EdgeInsets.fromLTRB(20, inset + 20, 20, 20),
                        children: [
                          if (!widgetMode)
                            const Padding(
                              padding: EdgeInsets.only(bottom: 20),
                              child: Text(
                                'Für ein eigenes Widget den Startbildschirm gedrückt halten und unter Widgets „VibeAgenda“ auswählen.',
                              ),
                            ),
                          Text(
                            'Darstellung',
                            style: Theme.of(context)
                                .textTheme
                                .titleMediumEmphasized
                                ?.copyWith(color: colors.primary),
                          ),
                          const SizedBox(height: 8),
                          ModeButtons(
                            mode: mode,
                            onChanged: (v) => setState(() => selectMode(v)),
                          ),
                          const SizedBox(height: 12),
                          GroupSurface(
                            index: 0,
                            count: 1,
                            child: SwitchListTile(
                              title: const Text('Material You'),
                              subtitle: Text(
                                palette == null
                                    ? 'Systemfarben ab Android 12 verfügbar'
                                    : materialYou
                                    ? 'Systemfarben verwenden'
                                    : 'VibeAgenda-Farbschema verwenden',
                              ),
                              value: materialYou && palette != null,
                              onChanged: palette == null
                                  ? null
                                  : (enabled) => setState(() {
                                      materialYou = enabled;
                                      selectMode(mode);
                                    }),
                            ),
                          ),
                          const SizedBox(height: 20),
                          Text(
                            'Vorschau · $days ${days == 1 ? "Tag" : "Tage"}',
                            style: Theme.of(context)
                                .textTheme
                                .titleMediumEmphasized
                                ?.copyWith(color: colors.primary),
                          ),
                          const SizedBox(height: 8),
                          GroupSurface(
                            index: 0,
                            count: 1,
                            child: Padding(
                              padding: const EdgeInsets.all(10),
                              child: Column(
                                children: [
                                  Row(
                                    children: [
                                      IconButton.filledTonal(
                                        tooltip: 'Einen Tag weniger',
                                        onPressed: days > 1
                                            ? () => setState(() => days--)
                                            : null,
                                        icon: const Icon(Icons.remove),
                                      ),
                                      Expanded(
                                        child: Slider(
                                          min: 1,
                                          max: 365,
                                          divisions: 364,
                                          value: days.toDouble(),
                                          label: '$days',
                                          onChanged: (v) =>
                                              setState(() => days = v.round()),
                                        ),
                                      ),
                                      IconButton.filledTonal(
                                        tooltip: 'Einen Tag mehr',
                                        onPressed: days < 365
                                            ? () => setState(() => days++)
                                            : null,
                                        icon: const Icon(Icons.add),
                                      ),
                                    ],
                                  ),
                                  Text(
                                    '1 bis 365 Tage, einschließlich heute',
                                    style: Theme.of(context)
                                        .textTheme
                                        .bodySmall,
                                  ),
                                ],
                              ),
                            ),
                          ),
                          const SizedBox(height: 24),
                          Text(
                            'Kalender',
                            style: Theme.of(context)
                                .textTheme
                                .titleMediumEmphasized
                                ?.copyWith(color: colors.primary),
                          ),
                          const SizedBox(height: 8),
                          if (calendars.isEmpty)
                            TextButton(
                              onPressed: () => run(init),
                              child: const Text(
                                'Keine Kalender gefunden · Erneut suchen',
                              ),
                            ),
                          for (final (i, c) in calendars.indexed)
                            GroupSurface(
                              index: i,
                              count: calendars.length,
                              selected: ids.contains(c['id']),
                              child: CheckboxListTile(
                                secondary: CircleAvatar(
                                  radius: 8,
                                  backgroundColor: Color(
                                    c['color'] | 0xff000000,
                                  ),
                                ),
                                title: Text(c['name']),
                                subtitle: Text(c['account']),
                                value: ids.contains(c['id']),
                                onChanged: (v) => setState(() {
                                  if (v == true) {
                                    ids.add(c['id']);
                                  } else {
                                    ids.remove(c['id']);
                                  }
                                }),
                              ),
                            ),
                          const SizedBox(height: 24),
                          Wrap(
                            spacing: 8,
                            runSpacing: 4,
                            alignment: WrapAlignment.center,
                            children: [
                              FilledButton.tonalIcon(
                                icon: const Icon(Icons.file_open_outlined),
                                label: const Text('Importieren'),
                                onPressed: () => run(() async {
                                  final data = await platform
                                      .invokeMethod<String>('import');
                                  if (data != null) restore(data);
                                }),
                              ),
                              FilledButton.tonalIcon(
                                icon: const Icon(Icons.save_alt),
                                label: const Text('Exportieren'),
                                onPressed: () => run(() async {
                                  await platform.invokeMethod(
                                    'export',
                                    config(),
                                  );
                                }),
                              ),
                            ],
                          ),
                          const SizedBox(height: 8),
                          Text(
                            'Die Datei enthält Kalender- und Kontonamen sowie deine Einstellungen. Termine werden nicht exportiert.',
                            style: Theme.of(context).textTheme.bodySmall
                                ?.copyWith(color: colors.onSurfaceVariant),
                          ),
                          const SizedBox(height: 24),
                          FilledButton.icon(
                            style: FilledButton.styleFrom(
                              minimumSize: const Size(0, 56),
                            ),
                            icon: const Icon(Icons.check_rounded),
                            onPressed: () => run(save),
                            label: Text(
                              configuring
                                  ? 'Widget speichern'
                                  : 'Speichern und anzeigen',
                            ),
                          ),
                        ],
                      )
                    : AgendaList(
                        events: events,
                        toolbarInset: inset,
                        days: days,
                        reserveButtonSpace: canAdd,
                        onOpen: (e) => run(
                          () => platform.invokeMethod<void>('openEvent', {
                            'eventId': e['eventId'],
                            'begin': e['begin'],
                            'end': e['end'],
                          }),
                        ),
                      ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _AgendaBlur extends StatelessWidget {
  const _AgendaBlur({super.key, this.pinned = false});
  final bool pinned;

  @override
  Widget build(BuildContext context) {
    final tint = Theme.of(context).colorScheme.surfaceContainerLow;
    // Keep filters disjoint. The gradient softens the transition between bands.
    return IgnorePointer(
      child: Stack(
        fit: StackFit.expand,
        children: [
          Column(
            children: [
              for (final sigma in pinned ? const [4.0, 1.5] : const [9.0, 4.0])
                Expanded(
                  child: ClipRect(
                    child: BackdropFilter(
                      filter: ui.ImageFilter.blur(sigmaX: sigma, sigmaY: sigma),
                      child: const SizedBox.expand(),
                    ),
                  ),
                ),
            ],
          ),
          DecoratedBox(
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topCenter,
                end: Alignment.bottomCenter,
                stops: const [0, 0.6, 1],
                colors: [
                  tint.withValues(alpha: pinned ? .32 : .88),
                  tint.withValues(alpha: pinned ? .18 : .65),
                  tint.withValues(alpha: pinned ? 0 : .32),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _PinnedEvents extends StatelessWidget {
  const _PinnedEvents({required this.child});
  final Widget child;

  @override
  Widget build(BuildContext context) {
    // Reuse both layouts across scroll ticks. Only the backdrop needs repainting.
    final content = RepaintBoundary(child: child);
    Widget header(bool pinned) => PinnedHeaderSliver(
      child: Stack(
        children: [
          if (pinned)
            const Positioned.fill(
              child: _AgendaBlur(key: ValueKey('pinnedBlur'), pinned: true),
            ),
          content,
        ],
      ),
    );
    final normal = header(false);
    final pinned = header(true);
    return SliverLayoutBuilder(
      builder: (context, constraints) =>
          constraints.overlap > 0 || constraints.scrollOffset > 0
          ? pinned
          : normal,
    );
  }
}

String dateLabel(String iso) {
  final d = DateTime.parse(iso);
  const names = ['Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa', 'So'];
  return '${names[d.weekday - 1]}, ${d.day}.${d.month}.';
}

class AgendaList extends StatelessWidget {
  const AgendaList({
    super.key,
    required this.events,
    required this.days,
    this.today,
    this.toolbarInset = 0,
    this.reserveButtonSpace = false,
    this.onOpen,
  });
  final List<Entry> events;
  final int days;
  final DateTime? today;
  final double toolbarInset;
  final bool reserveButtonSpace;
  final ValueChanged<Entry>? onOpen;
  @override
  Widget build(BuildContext context) {
    final now = today ?? DateTime.now();
    final colors = Theme.of(context).colorScheme;
    final groups = <({List<Entry> active, List<Widget> rows})>[];
    for (var i = 0; i < days; i++) {
      final key = DateTime(
        now.year,
        now.month,
        now.day + i,
      ).toIso8601String().substring(0, 10);
      final active = <Entry>[], single = <Entry>[];
      for (final e in events) {
        if (key.compareTo(e['from']) < 0 || key.compareTo(e['to']) > 0) {
          continue;
        }
        (e['from'] == e['to'] ? single : active).add(e);
      }
      if (active.isEmpty && single.isEmpty) continue;
      // A shared sliver group pins the banner until its set of events changes.
      if (groups.isEmpty || !listEquals(groups.last.active, active)) {
        groups.add((active: active, rows: []));
      }
      if (single.isNotEmpty) {
        groups.last.rows.add(
          Padding(
            padding: const EdgeInsets.fromLTRB(24, 20, 16, 8),
            child: Text(
              '${i == 0
                  ? "Heute · "
                  : i == 1
                  ? "Morgen · "
                  : ""}${dateLabel(key)}',
              style: Theme.of(context).textTheme.titleMediumEmphasized
                  ?.copyWith(color: colors.primary),
            ),
          ),
        );
        groups.last.rows.addAll(eventRows(context, single));
      }
    }
    if (groups.isEmpty) {
      return const Center(child: Text('Keine anstehenden Termine'));
    }
    return CustomScrollView(
      slivers: [
        // Reserve the toolbar for pinned entries while regular rows scroll behind it.
        if (toolbarInset > 0)
          PinnedHeaderSliver(child: SizedBox(height: toolbarInset)),
        for (final group in groups)
          SliverMainAxisGroup(
            slivers: [
              if (group.active.isNotEmpty)
                _PinnedEvents(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Padding(
                        padding: const EdgeInsets.fromLTRB(12, 8, 12, 6),
                        child: DecoratedBox(
                          decoration: ShapeDecoration(
                            color: colors.secondaryContainer,
                            shape: const StadiumBorder(),
                          ),
                          child: Padding(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 4,
                            ),
                            child: Text(
                              'Mehrtägig',
                              style: Theme.of(context)
                                  .textTheme
                                  .titleMediumEmphasized
                                  ?.copyWith(
                                    color: colors.onSecondaryContainer,
                                  ),
                            ),
                          ),
                        ),
                      ),
                      ...eventRows(context, group.active),
                    ],
                  ),
                ),
              if (group.rows.isNotEmpty) SliverList.list(children: group.rows),
            ],
          ),
        if (reserveButtonSpace)
          const SliverToBoxAdapter(child: SizedBox(height: 88)),
      ],
    );
  }

  Iterable<Widget> eventRows(BuildContext context, List<Entry> entries) sync* {
    final theme = Theme.of(context);
    final text = theme.textTheme;
    final colors = theme.colorScheme;
    for (final (index, e) in entries.indexed) {
      final multi = e['from'] != e['to'];
      yield Padding(
        padding: const EdgeInsets.symmetric(horizontal: 12),
        child: GroupSurface(
          index: index,
          count: entries.length,
          highlighted: multi,
          stripe: Color(e['color']),
          onTap: onOpen == null ? null : () => onOpen!(e),
          child: Container(
            constraints: BoxConstraints(minHeight: multi ? 88 : 72),
            padding: const EdgeInsets.fromLTRB(11, 10, 12, 10),
            alignment: Alignment.centerLeft,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  e['time'],
                  style: text.labelMediumEmphasized?.copyWith(
                    color: colors.primary,
                  ),
                ),
                Text(
                  e['title'],
                  style: text.bodyLargeEmphasized?.copyWith(
                    color: colors.onSurface,
                  ),
                ),
                if (multi)
                  Text(
                    '${dateLabel(e["from"])} – ${dateLabel(e["to"])}',
                    style: text.bodyMedium?.copyWith(
                      color: colors.onSurfaceVariant,
                    ),
                  ),
              ],
            ),
          ),
        ),
      );
    }
  }
}

class GroupSurface extends StatefulWidget {
  const GroupSurface({
    super.key,
    required this.index,
    required this.count,
    required this.child,
    this.onTap,
    this.selected = false,
    this.highlighted = false,
    this.stripe,
  });
  final int index, count;
  final Widget child;
  final VoidCallback? onTap;
  final bool selected, highlighted;
  final Color? stripe;
  @override
  State<GroupSurface> createState() => _GroupSurfaceState();
}

class _GroupSurfaceState extends State<GroupSurface> {
  bool pressed = false;
  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final top = Radius.circular(
      pressed
          ? 12
          : widget.index == 0
          ? 20
          : 4,
    );
    final bottom = Radius.circular(
      pressed
          ? 12
          : widget.index == widget.count - 1
          ? 20
          : 4,
    );
    return Padding(
      padding: const EdgeInsets.only(bottom: 2),
      child: TweenAnimationBuilder<BorderRadius?>(
        tween: BorderRadiusTween(
          end: BorderRadius.vertical(top: top, bottom: bottom),
        ),
        duration: MediaQuery.disableAnimationsOf(context)
            ? Duration.zero
            : const Duration(milliseconds: 160),
        builder: (context, corners, child) {
          const offset = 5.0;
          final front = Material(
            animationDuration: Duration.zero,
            shape: RoundedRectangleBorder(borderRadius: corners!),
            clipBehavior: Clip.antiAlias,
            color: widget.selected
                ? colors.secondaryContainer
                : widget.highlighted
                ? colors.surfaceContainerHigh
                : colors.surfaceContainer,
            child: child,
          );
          if (widget.stripe == null) return front;
          return Stack(
            children: [
              Positioned.fill(
                right: offset,
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    color: widget.stripe,
                    borderRadius: corners,
                  ),
                ),
              ),
              Padding(
                padding: const EdgeInsets.only(left: offset),
                child: front,
              ),
            ],
          );
        },
        child: widget.onTap == null
            ? widget.child
            : InkWell(
                onHighlightChanged: (v) => setState(() => pressed = v),
                onTap: widget.onTap,
                child: widget.child,
              ),
      ),
    );
  }
}

class ModeButtons extends StatelessWidget {
  const ModeButtons({super.key, required this.mode, required this.onChanged});
  final ThemeMode mode;
  final ValueChanged<ThemeMode> onChanged;
  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    return Row(
      children: [
        for (final (value, label) in const [
          (ThemeMode.system, 'System'),
          (ThemeMode.light, 'Hell'),
          (ThemeMode.dark, 'Dunkel'),
        ])
          Expanded(
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 1),
              child: Semantics(
                selected: mode == value,
                inMutuallyExclusiveGroup: true,
                child: FilledButton(
                  style: FilledButton.styleFrom(
                    backgroundColor: mode == value
                        ? colors.primary
                        : colors.secondaryContainer,
                    foregroundColor: mode == value
                        ? colors.onPrimary
                        : colors.onSecondaryContainer,
                    padding: const EdgeInsets.symmetric(
                      horizontal: 4,
                      vertical: 12,
                    ),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.horizontal(
                        left: Radius.circular(
                          mode == value || value == ThemeMode.system ? 28 : 6,
                        ),
                        right: Radius.circular(
                          mode == value || value == ThemeMode.dark ? 28 : 6,
                        ),
                      ),
                    ),
                  ),
                  onPressed: () => onChanged(value),
                  child: Text(label),
                ),
              ),
            ),
          ),
      ],
    );
  }
}
