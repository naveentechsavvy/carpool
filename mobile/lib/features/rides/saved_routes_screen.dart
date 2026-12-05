import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../data/models.dart';
import '../../shared/widgets.dart';
import '../trips/trip_widgets.dart';
import 'ride_request_screens.dart';

String _hm(String hhmm, BuildContext context) {
  final p = hhmm.split(':');
  return TimeOfDay(hour: int.parse(p[0]), minute: int.parse(p[1])).format(context);
}

String _toHm(TimeOfDay t) => '${t.hour.toString().padLeft(2, '0')}:${t.minute.toString().padLeft(2, '0')}';

// =====================================================================================================
// List
// =====================================================================================================

/// The passenger's regular journeys. Matching rides get a seat request automatically.
class SavedRoutesScreen extends ConsumerStatefulWidget {
  const SavedRoutesScreen({super.key});

  @override
  ConsumerState<SavedRoutesScreen> createState() => _SavedRoutesScreenState();
}

class _SavedRoutesScreenState extends ConsumerState<SavedRoutesScreen> {
  late Future<List<SavedRoute>> _future;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() {
    setState(() {
      _future = ref.read(apiProvider).mySavedRoutes();
    });
  }

  Future<void> _update(SavedRoute r, {bool? active, bool? autoRequest}) async {
    try {
      await ref.read(apiProvider).updateSavedRoute(r.id, active: active, autoRequest: autoRequest);
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _delete(SavedRoute r) async {
    final both = r.pairId != null;
    if (!await confirm(context, both ? 'Delete this commute?' : 'Delete this saved route?',
        both ? 'Both directions are deleted. No more automatic requests for them.' : 'No more automatic requests for it.',
        action: 'Delete', danger: true)) {
      return;
    }
    try {
      await ref.read(apiProvider).deleteSavedRoute(r.id);
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Saved routes')),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => context.push('/saved-routes/new').then((_) => _load()),
        icon: const Icon(Icons.add_rounded),
        label: const Text('Save a route'),
      ),
      body: FutureBuilder<List<SavedRoute>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done && !snap.hasData) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final items = snap.data!;
          if (items.isEmpty) {
            return EmptyView(
              icon: Icons.route_rounded,
              title: 'Travel the same way often?',
              message: 'Save your regular journey once, for example home to office on weekdays. When a driver '
                  'offers a ride that fits, we request a seat for you automatically.',
              action: FilledButton(
                  onPressed: () => context.push('/saved-routes/new').then((_) => _load()),
                  child: const Text('Save a route')),
            );
          }
          final groups = _commutes(items);
          return RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView.separated(
              padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, 100),
              itemCount: groups.length,
              separatorBuilder: (_, _) => const SizedBox(height: AppTheme.space3),
              itemBuilder: (context, i) => _RouteCard(
                routes: groups[i],
                onActive: (v) => _update(groups[i].first, active: v),
                onAuto: (v) => _update(groups[i].first, autoRequest: v),
                onDelete: () => _delete(groups[i].first),
              ),
            ),
          );
        },
      ),
    );
  }
}

/// Groups a commute's two directions into one entry (going first: the earlier leaving time).
List<List<SavedRoute>> _commutes(List<SavedRoute> items) {
  final groups = <List<SavedRoute>>[];
  final seen = <String>{};
  for (final r in items) {
    if (r.pairId == null) {
      groups.add([r]);
    } else if (seen.add(r.pairId!)) {
      final pair = items.where((x) => x.pairId == r.pairId).toList()
        ..sort((a, b) => a.leaveFrom.compareTo(b.leaveFrom));
      groups.add(pair);
    }
  }
  return groups;
}

class _RouteCard extends StatelessWidget {
  const _RouteCard({required this.routes, required this.onActive, required this.onAuto, required this.onDelete});

  /// One route, or a commute's two directions (going, then coming back).
  final List<SavedRoute> routes;
  final ValueChanged<bool> onActive;
  final ValueChanged<bool> onAuto;
  final VoidCallback onDelete;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final r = routes.first;
    final commute = routes.length > 1;
    final sent = routes.fold<int>(0, (s, x) => s + x.requestsSent);

    Widget timeRow(IconData icon, String label, SavedRoute x) => Padding(
          padding: const EdgeInsets.only(top: 4),
          child: Row(children: [
            Icon(icon, size: 16, color: scheme.onSurfaceVariant),
            const SizedBox(width: 6),
            Text('$label  ', style: theme.textTheme.labelMedium?.copyWith(color: scheme.onSurfaceVariant)),
            Text('${_hm(x.leaveFrom, context)} – ${_hm(x.leaveUntil, context)}',
                style: theme.textTheme.labelLarge?.copyWith(fontWeight: FontWeight.w700)),
          ]),
        );

    return Card(
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space1, 0),
          child: Row(children: [
            Icon(commute ? Icons.sync_alt_rounded : Icons.repeat_rounded, size: 18,
                color: r.active ? scheme.primary : scheme.outline),
            if (r.vehiclePref != 'ANY') ...[
              const SizedBox(width: 4),
              Icon(r.vehiclePref == 'BIKE' ? Icons.two_wheeler_rounded : Icons.directions_car_rounded,
                  size: 18, color: r.active ? scheme.primary : scheme.outline),
            ],
            const SizedBox(width: 6),
            Expanded(
              child: Text(
                  commute
                      ? 'Commute · ${daysLabel(r.days)}'
                      : '${daysLabel(r.days)} · ${_hm(r.leaveFrom, context)} – ${_hm(r.leaveUntil, context)}',
                  style: theme.textTheme.labelLarge?.copyWith(color: scheme.onSurfaceVariant)),
            ),
            if (r.womenOnly) const WomenOnlyBadge(compact: true),
            IconButton(tooltip: 'Delete', onPressed: onDelete, icon: const Icon(Icons.delete_outline_rounded)),
          ]),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space2),
          child: Opacity(
            opacity: r.active ? 1 : 0.5,
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              RouteSummary(from: r.origin.address, to: r.destination.address),
              if (commute) ...[
                const SizedBox(height: AppTheme.space2),
                timeRow(Icons.arrow_forward_rounded, 'Going', routes[0]),
                timeRow(Icons.keyboard_return_rounded, 'Coming back', routes[1]),
              ],
            ]),
          ),
        ),
        const Divider(),
        SwitchListTile(
          dense: true,
          title: const Text('Request seats automatically'),
          subtitle: Text(r.autoRequest
              ? 'We send the request; the driver accepts as usual${sent > 0 ? ' · $sent sent so far' : ''}'
              : 'You only get a notification when a ride fits'),
          value: r.autoRequest,
          onChanged: r.active ? onAuto : null,
        ),
        SwitchListTile(
          dense: true,
          title: Text(commute ? 'Commute on' : 'Route on'),
          subtitle: Text(r.active ? (commute ? 'Watching for rides both ways' : 'Watching for rides') : 'Paused'),
          value: r.active,
          onChanged: onActive,
        ),
      ]),
    );
  }
}

// =====================================================================================================
// New saved route
// =====================================================================================================

class SavedRouteFormScreen extends ConsumerStatefulWidget {
  const SavedRouteFormScreen({super.key, this.draft});

  final RideRequestDraft? draft;

  @override
  ConsumerState<SavedRouteFormScreen> createState() => _SavedRouteFormScreenState();
}

class _SavedRouteFormScreenState extends ConsumerState<SavedRouteFormScreen> {
  static const _windows = [30, 60, 120, 180];
  GeoLocation? _from;
  GeoLocation? _to;
  final Set<int> _days = {1, 2, 3, 4, 5};
  TimeOfDay _start = const TimeOfDay(hour: 8, minute: 0);
  int _windowMin = 60;
  // "I also travel back": the reverse route on the same days, usually in the evening.
  bool _back = false;
  TimeOfDay _backStart = const TimeOfDay(hour: 18, minute: 0);
  int _backWindowMin = 60;
  int _seats = 1;
  /// ANY, CAR or BIKE: which rides to request.
  String _vehiclePref = 'ANY';
  bool _auto = true;
  bool _womenOnly = false;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    _from = widget.draft?.from;
    _to = widget.draft?.to;
    _seats = widget.draft?.seats ?? 1;
    _womenOnly = widget.draft?.womenOnly ?? false;
  }

  static TimeOfDay _plus(TimeOfDay t, int minutes) {
    final m = (t.hour * 60 + t.minute + minutes).clamp(0, 23 * 60 + 59);
    return TimeOfDay(hour: m ~/ 60, minute: m % 60);
  }

  TimeOfDay get _end => _plus(_start, _windowMin);
  TimeOfDay get _backEnd => _plus(_backStart, _backWindowMin);

  Future<void> _pick(bool from) async {
    final loc = await context.push<GeoLocation>('/pick-location', extra: from ? 'Pickup location' : 'Destination');
    if (loc != null) setState(() => from ? _from = loc : _to = loc);
  }

  Future<void> _save() async {
    if (_from == null || _to == null) return showMessage(context, 'Choose pickup and destination', error: true);
    if (_days.isEmpty) return showMessage(context, 'Choose at least one day', error: true);
    if (_end == _start || (_back && _backEnd == _backStart)) {
      return showMessage(context, 'Pick an earlier time so the window fits in the day', error: true);
    }
    setState(() => _busy = true);
    try {
      final r = await ref.read(apiProvider).createSavedRoute({
        'origin': _from!.toJson(),
        'destination': _to!.toJson(),
        'days': _days.toList()..sort(),
        'leaveFrom': _toHm(_start),
        'leaveUntil': _toHm(_end),
        'seats': _seats,
        'womenOnly': _womenOnly,
        'autoRequest': _auto,
        'timezone': 'Asia/Kolkata',
        'vehiclePref': _vehiclePref,
        if (_back) 'returnTrip': {'leaveFrom': _toHm(_backStart), 'leaveUntil': _toHm(_backEnd)},
      });
      if (!mounted) return;
      showMessage(
          context,
          r.matchesFoundNow > 0
              ? (_auto
                  ? 'Saved. We already requested seats on ${r.matchesFoundNow} ride${r.matchesFoundNow > 1 ? 's' : ''}.'
                  : 'Saved. ${r.matchesFoundNow} ride${r.matchesFoundNow > 1 ? 's' : ''} already fit; check your notifications.')
              : (_back
                  ? 'Commute saved, both ways. We\'ll request seats as soon as drivers offer rides that fit.'
                  : 'Saved. We\'ll request a seat as soon as a driver offers a ride that fits.'));
      context.pop();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final me = ref.watch(sessionProvider).me;
    return Scaffold(
      appBar: AppBar(title: const Text('Save a route')),
      body: ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
        Container(
          padding: const EdgeInsets.all(AppTheme.space3),
          decoration: BoxDecoration(
            color: scheme.primary.withValues(alpha: 0.06),
            borderRadius: BorderRadius.circular(AppTheme.radius),
          ),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Icon(Icons.auto_mode_rounded, color: scheme.primary),
            const SizedBox(width: AppTheme.space3),
            Expanded(
              child: Text('Save your regular journey once. Whenever a driver offers a ride that fits, '
                  'we request a seat for you automatically, so you don\'t have to search every day.',
                  style: theme.textTheme.bodyMedium),
            ),
          ]),
        ),
        const SizedBox(height: AppTheme.space4),
        Card(
          child: Column(children: [
            ListTile(
              leading: Icon(Icons.trip_origin_rounded, color: scheme.primary),
              title: Text(_from?.address ?? 'Leaving from', maxLines: 2, overflow: TextOverflow.ellipsis),
              subtitle: _from == null ? null : const Text('Leaving from'),
              trailing: const Icon(Icons.chevron_right),
              onTap: () => _pick(true),
            ),
            const Divider(indent: 56),
            ListTile(
              leading: Icon(Icons.location_on_rounded, color: scheme.primary),
              title: Text(_to?.address ?? 'Going to', maxLines: 2, overflow: TextOverflow.ellipsis),
              subtitle: _to == null ? null : const Text('Going to'),
              trailing: const Icon(Icons.chevron_right),
              onTap: () => _pick(false),
            ),
          ]),
        ),
        const SectionTitle('Which days?'),
        Wrap(spacing: 6, runSpacing: 6, children: [
          for (var d = 1; d <= 7; d++)
            FilterChip(
              label: Text(weekdayShort[d - 1]),
              selected: _days.contains(d),
              showCheckmark: false,
              onSelected: (on) => setState(() => on ? _days.add(d) : _days.remove(d)),
            ),
        ]),
        SectionTitle(_back ? 'Going: when can you leave?' : 'When can you leave?'),
        _timeCard(
          start: _start,
          end: _end,
          window: _windowMin,
          summary: '${daysLabel(_days.toList())}, leaving between',
          onStart: (t) => setState(() => _start = t),
          onWindow: (w) => setState(() => _windowMin = w),
        ),
        const SizedBox(height: AppTheme.space3),
        Card(
          child: Column(children: [
            SwitchListTile(
              secondary: Icon(Icons.keyboard_return_rounded, color: _back ? scheme.primary : null),
              title: const Text('I also travel back'),
              subtitle: Text(_back
                  ? 'We also watch for rides from ${_shortName(_to?.address, 'your destination')} '
                      'back to ${_shortName(_from?.address, 'your start')}'
                  : 'Save the return journey too, for example office to home in the evening'),
              value: _back,
              onChanged: (v) => setState(() => _back = v),
            ),
          ]),
        ),
        if (_back) ...[
          const SectionTitle('Coming back: when can you leave?'),
          _timeCard(
            start: _backStart,
            end: _backEnd,
            window: _backWindowMin,
            summary: 'Same days, coming back between',
            onStart: (t) => setState(() => _backStart = t),
            onWindow: (w) => setState(() => _backWindowMin = w),
          ),
        ],
        const SectionTitle('Ride in'),
        Wrap(spacing: AppTheme.space2, children: [
          for (final (value, icon, label) in const [
            ('ANY', Icons.commute_rounded, 'Car or bike'),
            ('CAR', Icons.directions_car_rounded, 'Car only'),
            ('BIKE', Icons.two_wheeler_rounded, 'Bike only'),
          ])
            ChoiceChip(
              avatar: Icon(icon, size: 18),
              label: Text(label),
              selected: _vehiclePref == value,
              onSelected: (_) => setState(() {
                _vehiclePref = value;
                // A bike carries one passenger.
                if (value == 'BIKE') _seats = 1;
              }),
            ),
        ]),
        const SizedBox(height: AppTheme.space3),
        Card(
          child: Column(children: [
            ListTile(
              leading: const Icon(Icons.event_seat_rounded),
              title: const Text('Seats'),
              trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                IconButton(
                    tooltip: 'Fewer seats',
                    onPressed: _seats > 1 ? () => setState(() => _seats--) : null,
                    icon: const Icon(Icons.remove_circle_outline)),
                Text('$_seats', style: theme.textTheme.titleMedium),
                IconButton(
                    tooltip: 'More seats',
                    onPressed: _seats < 6 && _vehiclePref != 'BIKE' ? () => setState(() => _seats++) : null,
                    icon: const Icon(Icons.add_circle_outline)),
              ]),
            ),
            const Divider(indent: 56),
            SwitchListTile(
              secondary: const Icon(Icons.auto_mode_rounded),
              title: const Text('Request seats automatically'),
              subtitle: const Text('Off: we only notify you when a ride fits'),
              value: _auto,
              onChanged: (v) => setState(() => _auto = v),
            ),
            if (me != null && me.women.verified) ...[
              const Divider(indent: 56),
              SwitchListTile(
                secondary: const Icon(Icons.female_rounded, color: WomenOnlyBadge.color),
                title: const Text('Women-only rides'),
                value: _womenOnly,
                onChanged: (v) => setState(() => _womenOnly = v),
              ),
            ],
          ]),
        ),
        const SizedBox(height: AppTheme.space5),
        BusyButton(
            label: _back ? 'Save commute (both ways)' : 'Save route',
            icon: Icons.bookmark_add_outlined,
            busy: _busy,
            onPressed: _save),
        const SizedBox(height: AppTheme.space6),
      ]),
    );
  }

  static String _shortName(String? address, String fallback) =>
      address == null ? fallback : address.split(',').first.trim();

  /// Earliest leaving time + how flexible, with a one-line summary.
  Widget _timeCard({
    required TimeOfDay start,
    required TimeOfDay end,
    required int window,
    required String summary,
    required ValueChanged<TimeOfDay> onStart,
    required ValueChanged<int> onWindow,
  }) {
    final theme = Theme.of(context);
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          OutlinedButton.icon(
            onPressed: () async {
              final t = await showTimePicker(context: context, initialTime: start);
              if (t != null) onStart(t);
            },
            icon: const Icon(Icons.schedule_rounded, size: 18),
            label: Text('From ${start.format(context)}'),
          ),
          const SizedBox(height: AppTheme.space3),
          Text('How flexible are you?', style: theme.textTheme.labelLarge),
          const SizedBox(height: AppTheme.space2),
          Wrap(spacing: AppTheme.space2, children: [
            for (final w in _windows)
              ChoiceChip(
                label: Text(w < 60 ? '$w min' : '${w ~/ 60} h'),
                selected: window == w,
                onSelected: (_) => onWindow(w),
              ),
          ]),
          const SizedBox(height: AppTheme.space3),
          Text('$summary ${start.format(context)} and ${end.format(context)}',
              style: theme.textTheme.titleSmall?.copyWith(color: theme.colorScheme.primary)),
        ]),
      ),
    );
  }
}
