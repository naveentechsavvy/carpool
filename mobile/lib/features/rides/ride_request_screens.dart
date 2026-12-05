import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';
import '../trips/trip_widgets.dart';

/// Values carried over from the Find screen or an empty search, so the form starts filled in.
class RideRequestDraft {
  const RideRequestDraft({this.from, this.to, this.date, this.seats = 1, this.womenOnly = false});

  final GeoLocation? from;
  final GeoLocation? to;
  final DateTime? date;
  final int seats;
  final bool womenOnly;
}

String _window(DateTime a, DateTime b) => '${Fmt.time(a)} – ${Fmt.time(b)}';

// =====================================================================================================
// Post a ride request
// =====================================================================================================

/// Passenger: "I need a ride from A to B, leaving between X and Y." Drivers going that way can invite her.
class PostRideRequestScreen extends ConsumerStatefulWidget {
  const PostRideRequestScreen({super.key, this.draft});

  final RideRequestDraft? draft;

  @override
  ConsumerState<PostRideRequestScreen> createState() => _PostRideRequestScreenState();
}

class _PostRideRequestScreenState extends ConsumerState<PostRideRequestScreen> {
  static const _windows = [30, 60, 120, 180];

  GeoLocation? _from;
  GeoLocation? _to;
  late DateTime _date;
  late TimeOfDay _start;
  int _windowMin = 60;
  int _seats = 1;
  bool _womenOnly = false;
  final _note = TextEditingController();
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    final d = widget.draft;
    _from = d?.from;
    _to = d?.to;
    _seats = d?.seats ?? 1;
    _womenOnly = d?.womenOnly ?? false;
    final now = DateTime.now();
    _date = d?.date ?? now;
    // Default start: the next half hour, at least 30 minutes from now.
    final soon = now.add(const Duration(minutes: 30));
    _start = TimeOfDay(hour: soon.hour, minute: soon.minute < 30 ? 30 : 0);
    if (soon.minute >= 30) _start = TimeOfDay(hour: (soon.hour + 1) % 24, minute: 0);
  }

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  DateTime get _earliest => DateTime(_date.year, _date.month, _date.day, _start.hour, _start.minute);
  DateTime get _latest => _earliest.add(Duration(minutes: _windowMin));

  Future<void> _pick(bool from) async {
    final loc = await context.push<GeoLocation>('/pick-location', extra: from ? 'Pickup location' : 'Destination');
    if (loc != null) setState(() => from ? _from = loc : _to = loc);
  }

  Future<void> _submit() async {
    if (_from == null || _to == null) {
      showMessage(context, 'Choose pickup and destination', error: true);
      return;
    }
    if (!_latest.isAfter(DateTime.now().add(const Duration(minutes: 10)))) {
      showMessage(context, 'Choose a time in the future', error: true);
      return;
    }
    setState(() => _busy = true);
    try {
      await ref.read(apiProvider).postRideRequest(
            origin: _from!,
            destination: _to!,
            earliest: _earliest,
            latest: _latest,
            seats: _seats,
            womenOnly: _womenOnly,
            note: _note.text,
          );
      if (!mounted) return;
      showMessage(context, 'Posted. Drivers going your way can now invite you.');
      context.pushReplacement('/ride-requests');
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
      appBar: AppBar(title: const Text('Post a ride request')),
      body: ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
        _Explainer(
          icon: Icons.campaign_outlined,
          text: 'Tell drivers where and when you need to go. Anyone driving that way at that time can '
              'invite you, and you choose whom to ride with.',
        ),
        const SizedBox(height: AppTheme.space4),
        Card(
          child: Column(children: [
            _PickRow(icon: Icons.trip_origin_rounded, label: 'Leaving from', value: _from?.address, onTap: () => _pick(true)),
            const Divider(indent: 56),
            _PickRow(icon: Icons.location_on_rounded, label: 'Going to', value: _to?.address, onTap: () => _pick(false)),
          ]),
        ),
        const SectionTitle('When can you leave?'),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(AppTheme.space4),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                Expanded(
                  child: _FieldButton(
                    icon: Icons.calendar_today_rounded,
                    label: Fmt.date(_date),
                    onTap: () async {
                      final d = await showDatePicker(
                          context: context,
                          initialDate: _date,
                          firstDate: DateTime.now(),
                          lastDate: DateTime.now().add(const Duration(days: 30)));
                      if (d != null) setState(() => _date = d);
                    },
                  ),
                ),
                const SizedBox(width: AppTheme.space2),
                Expanded(
                  child: _FieldButton(
                    icon: Icons.schedule_rounded,
                    label: 'From ${_start.format(context)}',
                    onTap: () async {
                      final t = await showTimePicker(context: context, initialTime: _start);
                      if (t != null) setState(() => _start = t);
                    },
                  ),
                ),
              ]),
              const SizedBox(height: AppTheme.space3),
              Text('How flexible are you?', style: theme.textTheme.labelLarge),
              const SizedBox(height: AppTheme.space2),
              Wrap(spacing: AppTheme.space2, runSpacing: AppTheme.space2, children: [
                for (final w in _windows)
                  ChoiceChip(
                    label: Text(w < 60 ? '$w min' : '${w ~/ 60} h'),
                    selected: _windowMin == w,
                    onSelected: (_) => setState(() => _windowMin = w),
                  ),
              ]),
              const SizedBox(height: AppTheme.space3),
              Container(
                width: double.infinity,
                padding: const EdgeInsets.all(AppTheme.space3),
                decoration: BoxDecoration(
                  color: scheme.primary.withValues(alpha: 0.06),
                  borderRadius: BorderRadius.circular(AppTheme.radius),
                ),
                child: Row(children: [
                  Icon(Icons.timelapse_rounded, size: 18, color: scheme.primary),
                  const SizedBox(width: AppTheme.space2),
                  Expanded(
                    child: Text('Leave between ${_window(_earliest, _latest)}',
                        style: theme.textTheme.titleSmall?.copyWith(color: scheme.primary)),
                  ),
                ]),
              ),
            ]),
          ),
        ),
        const SectionTitle('Details'),
        Card(
          child: Column(children: [
            ListTile(
              leading: const Icon(Icons.event_seat_rounded),
              title: const Text('Seats needed'),
              trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                IconButton(
                    tooltip: 'Fewer seats',
                    onPressed: _seats > 1 ? () => setState(() => _seats--) : null,
                    icon: const Icon(Icons.remove_circle_outline)),
                Text('$_seats', style: theme.textTheme.titleMedium),
                IconButton(
                    tooltip: 'More seats',
                    onPressed: _seats < 6 ? () => setState(() => _seats++) : null,
                    icon: const Icon(Icons.add_circle_outline)),
              ]),
            ),
            if (me != null && me.women.verified) ...[
              const Divider(indent: 56),
              SwitchListTile(
                secondary: const Icon(Icons.female_rounded, color: WomenOnlyBadge.color),
                title: const Text('Women-only rides'),
                subtitle: const Text('Only women drivers with women-only rides can invite you'),
                value: _womenOnly,
                onChanged: (v) => setState(() => _womenOnly = v),
              ),
            ],
          ]),
        ),
        const SizedBox(height: AppTheme.space3),
        TextField(
          controller: _note,
          maxLength: 300,
          maxLines: 2,
          decoration: const InputDecoration(labelText: 'Note for drivers (optional)', hintText: 'e.g. one small bag'),
        ),
        Row(children: [
          Icon(Icons.lock_outline_rounded, size: 15, color: scheme.outline),
          const SizedBox(width: 6),
          Expanded(
            child: Text('Drivers see your first name and the area only. Your exact pickup is shared after you accept.',
                style: theme.textTheme.bodySmall?.copyWith(color: scheme.outline)),
          ),
        ]),
        const SizedBox(height: AppTheme.space4),
        BusyButton(label: 'Post ride request', icon: Icons.send_rounded, busy: _busy, onPressed: _submit),
        const SizedBox(height: AppTheme.space6),
      ]),
    );
  }
}

// =====================================================================================================
// My ride requests (with driver invites)
// =====================================================================================================

class MyRideRequestsScreen extends ConsumerStatefulWidget {
  const MyRideRequestsScreen({super.key});

  @override
  ConsumerState<MyRideRequestsScreen> createState() => _MyRideRequestsScreenState();
}

class _MyRideRequestsScreenState extends ConsumerState<MyRideRequestsScreen> {
  late Future<List<RideRequest>> _future;
  String? _busyInvite;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() {
    setState(() {
      _future = ref.read(apiProvider).myRideRequests();
    });
  }

  Future<void> _accept(TripInvite i) async {
    final ok = await confirm(context, 'Accept this ride?',
        'Your seat will be booked straight away. Other drivers\' invites for this request will be withdrawn.',
        action: 'Accept & book');
    if (!ok || !mounted) return;
    setState(() => _busyInvite = i.id);
    try {
      final bookingId = await ref.read(apiProvider).acceptInvite(i.id);
      if (!mounted) return;
      showMessage(context, 'Booked! Your seat is confirmed.');
      await context.push('/bookings/$bookingId');
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
      _load();
    } finally {
      if (mounted) setState(() => _busyInvite = null);
    }
  }

  Future<void> _decline(TripInvite i) async {
    setState(() => _busyInvite = i.id);
    try {
      await ref.read(apiProvider).declineInvite(i.id);
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busyInvite = null);
    }
  }

  Future<void> _cancel(RideRequest r) async {
    if (!await confirm(context, 'Cancel this request?', 'Drivers will no longer see it.', action: 'Cancel request', danger: true)) {
      return;
    }
    try {
      await ref.read(apiProvider).cancelRideRequest(r.id);
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('My ride requests')),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => context.push('/ride-requests/new').then((_) => _load()),
        icon: const Icon(Icons.add_rounded),
        label: const Text('New request'),
      ),
      body: FutureBuilder<List<RideRequest>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done && !snap.hasData) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final items = snap.data!;
          if (items.isEmpty) {
            return EmptyView(
              icon: Icons.campaign_outlined,
              title: 'No ride requests yet',
              message: 'Post where and when you need to go. Drivers going your way can invite you.',
              action: FilledButton(
                  onPressed: () => context.push('/ride-requests/new').then((_) => _load()),
                  child: const Text('Post a ride request')),
            );
          }
          return RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView.separated(
              padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, 100),
              itemCount: items.length,
              separatorBuilder: (_, _) => const SizedBox(height: AppTheme.space3),
              itemBuilder: (context, i) => _RequestCard(
                request: items[i],
                busyInvite: _busyInvite,
                onAccept: _accept,
                onDecline: _decline,
                onCancel: () => _cancel(items[i]),
                onMatches: () => context.push('/ride-requests/${items[i].id}/matches').then((_) => _load()),
              ),
            ),
          );
        },
      ),
    );
  }
}

class _RequestCard extends StatelessWidget {
  const _RequestCard({
    required this.request,
    required this.busyInvite,
    required this.onAccept,
    required this.onDecline,
    required this.onCancel,
    required this.onMatches,
  });

  final RideRequest request;
  final String? busyInvite;
  final ValueChanged<TripInvite> onAccept;
  final ValueChanged<TripInvite> onDecline;
  final VoidCallback onCancel;
  final VoidCallback onMatches;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final r = request;
    final pending = r.pendingInvites;
    final accepted = r.invites.where((i) => i.status == 'ACCEPTED').toList();
    return Card(
      clipBehavior: Clip.antiAlias,
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space2, 0),
          child: Row(children: [
            Icon(Icons.schedule_rounded, size: 16, color: scheme.onSurfaceVariant),
            const SizedBox(width: 6),
            Expanded(
              child: Text('${Fmt.date(r.earliestDeparture)} · ${_window(r.earliestDeparture, r.latestDeparture)}',
                  style: theme.textTheme.labelLarge?.copyWith(color: scheme.onSurfaceVariant)),
            ),
            if (r.womenOnly) ...[const WomenOnlyBadge(compact: true), const SizedBox(width: 6)],
            _RequestStatus(r.status),
            if (r.isActive)
              PopupMenuButton<String>(
                tooltip: 'More',
                onSelected: (_) => onCancel(),
                itemBuilder: (_) => const [PopupMenuItem(value: 'cancel', child: Text('Cancel request'))],
              )
            else
              const SizedBox(width: AppTheme.space2),
          ]),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, AppTheme.space3),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            RouteSummary(from: r.origin.address, to: r.destination.address),
            const SizedBox(height: AppTheme.space2),
            Text('${r.seats} seat${r.seats > 1 ? 's' : ''}${r.note == null ? '' : ' · ${r.note}'}',
                style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
          ]),
        ),
        if (r.isActive && r.matchingTrips > 0)
          Padding(
            padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space3),
            child: SizedBox(
              width: double.infinity,
              child: OutlinedButton.icon(
                onPressed: onMatches,
                icon: const Icon(Icons.directions_car_rounded, size: 18),
                label: Text('${r.matchingTrips} ride${r.matchingTrips > 1 ? 's' : ''} already going your way'),
              ),
            ),
          )
        else if (r.isActive && pending.isEmpty)
          Padding(
            padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space3),
            child: Row(children: [
              Icon(Icons.hourglass_empty_rounded, size: 16, color: scheme.outline),
              const SizedBox(width: 6),
              Expanded(
                child: Text('Waiting for drivers. We\'ll notify you when someone can take you.',
                    style: theme.textTheme.bodySmall?.copyWith(color: scheme.outline)),
              ),
            ]),
          ),
        if (accepted.isNotEmpty && accepted.first.bookingId != null)
          Padding(
            padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space3),
            child: SizedBox(
              width: double.infinity,
              child: FilledButton.tonalIcon(
                onPressed: () => context.push('/bookings/${accepted.first.bookingId}'),
                icon: const Icon(Icons.confirmation_number_outlined, size: 18),
                label: const Text('View your booking'),
              ),
            ),
          ),
        if (r.isActive && pending.isNotEmpty) ...[
          Container(
            width: double.infinity,
            color: scheme.primary.withValues(alpha: 0.05),
            padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space4, AppTheme.space1),
            child: Text('${pending.length} driver${pending.length > 1 ? 's' : ''} invited you',
                style: theme.textTheme.titleSmall?.copyWith(color: scheme.primary)),
          ),
          for (final inv in pending)
            _InviteTile(
              invite: inv,
              busy: busyInvite == inv.id,
              onAccept: () => onAccept(inv),
              onDecline: () => onDecline(inv),
            ),
        ],
      ]),
    );
  }
}

class _InviteTile extends StatelessWidget {
  const _InviteTile({required this.invite, required this.busy, required this.onAccept, required this.onDecline});

  final TripInvite invite;
  final bool busy;
  final VoidCallback onAccept;
  final VoidCallback onDecline;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final t = invite.trip;
    return Container(
      color: scheme.primary.withValues(alpha: 0.05),
      padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, AppTheme.space3),
      child: Container(
        padding: const EdgeInsets.all(AppTheme.space3),
        decoration: BoxDecoration(
          color: scheme.surfaceContainerLowest,
          borderRadius: BorderRadius.circular(AppTheme.radius),
          border: Border.all(color: scheme.outlineVariant),
        ),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          if (t != null)
            InkWell(
              onTap: () => context.push('/trips/${t.id}'),
              child: Row(children: [
                UserAvatar(name: t.driver.fullName, photoUrl: t.driver.photoUrl, radius: 18),
                const SizedBox(width: AppTheme.space2),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Row(children: [
                      Flexible(child: Text(t.driver.fullName, style: theme.textTheme.titleSmall, overflow: TextOverflow.ellipsis)),
                      if (t.driver.verifiedDriver) ...[const SizedBox(width: 4), const VerifiedBadge(label: '')],
                    ]),
                    RatingBadge(rating: t.driver.ratingAvg, count: t.driver.ratingCount),
                  ]),
                ),
                PricePill(amount: t.pricePerSeat),
              ]),
            ),
          if (t != null) ...[
            const SizedBox(height: AppTheme.space2),
            Text('Leaves ${Fmt.dateTime(t.departureAt)} · ${t.origin.short} → ${t.destination.short}',
                style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
          ],
          if (invite.message != null) ...[
            const SizedBox(height: AppTheme.space2),
            Text('"${invite.message}"', style: theme.textTheme.bodyMedium?.copyWith(fontStyle: FontStyle.italic)),
          ],
          const SizedBox(height: AppTheme.space3),
          Row(children: [
            Expanded(
              child: OutlinedButton(onPressed: busy ? null : onDecline, child: const Text('Decline')),
            ),
            const SizedBox(width: AppTheme.space2),
            Expanded(
              child: FilledButton(
                onPressed: busy ? null : onAccept,
                child: busy
                    ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                    : const Text('Accept'),
              ),
            ),
          ]),
        ]),
      ),
    );
  }
}

class _RequestStatus extends StatelessWidget {
  const _RequestStatus(this.status);

  final String status;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final (label, color) = switch (status) {
      'ACTIVE' => ('Looking', scheme.primary),
      'MATCHED' => ('Booked', BrandConfig.success),
      'CANCELLED' => ('Cancelled', BrandConfig.danger),
      _ => ('Expired', scheme.outline),
    };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(color: color.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(6)),
      child: Text(label, style: TextStyle(color: color, fontSize: 12, fontWeight: FontWeight.w700)),
    );
  }
}

// =====================================================================================================
// Rides that already fit a request
// =====================================================================================================

class RideRequestMatchesScreen extends ConsumerStatefulWidget {
  const RideRequestMatchesScreen({super.key, required this.requestId});

  final String requestId;

  @override
  ConsumerState<RideRequestMatchesScreen> createState() => _RideRequestMatchesScreenState();
}

class _RideRequestMatchesScreenState extends ConsumerState<RideRequestMatchesScreen> {
  late Future<List<TripMatch>> _future;

  @override
  void initState() {
    super.initState();
    _future = ref.read(apiProvider).rideRequestMatches(widget.requestId);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Rides going your way')),
      body: FutureBuilder<List<TripMatch>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) {
            return ErrorView(
                error: snap.error!,
                onRetry: () => setState(() {
                      _future = ref.read(apiProvider).rideRequestMatches(widget.requestId);
                    }));
          }
          final items = snap.data!;
          if (items.isEmpty) {
            return const EmptyView(
              icon: Icons.search_off,
              title: 'No rides right now',
              message: 'Your request stays posted. We\'ll notify you when a driver going your way publishes a ride.',
            );
          }
          return ListView.separated(
            padding: const EdgeInsets.all(AppTheme.space4),
            itemCount: items.length,
            separatorBuilder: (_, _) => const SizedBox(height: AppTheme.space3),
            itemBuilder: (context, i) {
              final m = items[i];
              return TripCard(
                trip: m.trip,
                extra: 'Pickup ${Fmt.distance(m.pickupDistanceFromRouteM)} from route'
                    '${m.segmentDistanceM == null ? '' : ' · your part ≈ ${Fmt.distance(m.segmentDistanceM)}'}',
                onTap: () => context.push('/trips/${m.trip.id}', extra: m),
              );
            },
          );
        },
      ),
    );
  }
}

// =====================================================================================================
// Driver: people going your way
// =====================================================================================================

class MatchingPassengersScreen extends ConsumerStatefulWidget {
  const MatchingPassengersScreen({super.key, required this.tripId});

  final String tripId;

  @override
  ConsumerState<MatchingPassengersScreen> createState() => _MatchingPassengersScreenState();
}

class _MatchingPassengersScreenState extends ConsumerState<MatchingPassengersScreen> {
  late Future<List<RequestMatch>> _future;
  String? _busy;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() {
    setState(() {
      _future = ref.read(apiProvider).matchingPassengers(widget.tripId);
    });
  }

  Future<void> _invite(RequestMatch m) async {
    final message = await showDialog<String>(context: context, builder: (_) => _InviteDialog(name: m.passenger.fullName));
    if (message == null || !mounted) return;
    setState(() => _busy = m.requestId);
    try {
      await ref.read(apiProvider).invitePassenger(widget.tripId, m.requestId, message: message.isEmpty ? null : message);
      if (mounted) showMessage(context, 'Invite sent to ${m.passenger.fullName}');
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
      _load();
    } finally {
      if (mounted) setState(() => _busy = null);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('People going your way')),
      body: FutureBuilder<List<RequestMatch>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done && !snap.hasData) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final items = snap.data!;
          if (items.isEmpty) {
            return const EmptyView(
              icon: Icons.people_outline,
              title: 'No one yet',
              message: 'Passengers who post a ride request that fits your route and time will appear here.',
            );
          }
          return RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView.separated(
              padding: const EdgeInsets.all(AppTheme.space4),
              itemCount: items.length + 1,
              separatorBuilder: (_, _) => const SizedBox(height: AppTheme.space3),
              itemBuilder: (context, i) {
                if (i == 0) {
                  return Text(
                    '${items.length} passenger${items.length > 1 ? 's' : ''} need${items.length > 1 ? '' : 's'} a ride '
                    'along your route at this time. Invite them; they choose whether to join.',
                    style: theme.textTheme.bodyMedium?.copyWith(color: theme.colorScheme.onSurfaceVariant),
                  );
                }
                final m = items[i - 1];
                return _PassengerCard(match: m, busy: _busy == m.requestId, onInvite: () => _invite(m));
              },
            ),
          );
        },
      ),
    );
  }
}

class _PassengerCard extends StatelessWidget {
  const _PassengerCard({required this.match, required this.busy, required this.onInvite});

  final RequestMatch match;
  final bool busy;
  final VoidCallback onInvite;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final m = match;
    final invited = m.inviteStatus;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            UserAvatar(name: m.passenger.fullName, photoUrl: m.passenger.photoUrl, radius: 20),
            const SizedBox(width: AppTheme.space3),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Row(children: [
                  Flexible(child: Text(m.passenger.fullName, style: theme.textTheme.titleSmall)),
                  const SizedBox(width: AppTheme.space2),
                  const RoleChip(driver: false),
                ]),
                RatingBadge(rating: m.passenger.ratingAvg, count: m.passenger.ratingCount),
              ]),
            ),
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
              decoration: BoxDecoration(color: scheme.secondaryContainer, borderRadius: BorderRadius.circular(999)),
              child: Row(mainAxisSize: MainAxisSize.min, children: [
                Icon(Icons.event_seat_rounded, size: 15, color: scheme.onSecondaryContainer),
                const SizedBox(width: 4),
                Text('${m.seats}', style: theme.textTheme.labelMedium),
              ]),
            ),
          ]),
          const SizedBox(height: AppTheme.space3),
          RouteSummary(from: 'Near ${m.pickupArea}', to: 'Near ${m.dropoffArea}'),
          const SizedBox(height: AppTheme.space3),
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
            decoration: BoxDecoration(
              color: scheme.primaryContainer.withValues(alpha: 0.5),
              borderRadius: BorderRadius.circular(8),
            ),
            child: Text(
              'Leaves between ${_window(m.earliestDeparture, m.latestDeparture)} · you pass there ~${Fmt.time(m.estimatedPickupAt)}'
              '\nPickup ${Fmt.distance(m.pickupDistanceFromRouteM)} from your route',
              style: theme.textTheme.labelMedium?.copyWith(color: scheme.onPrimaryContainer),
            ),
          ),
          if (m.note != null) ...[
            const SizedBox(height: AppTheme.space2),
            Text('"${m.note}"', style: theme.textTheme.bodySmall?.copyWith(fontStyle: FontStyle.italic)),
          ],
          const SizedBox(height: AppTheme.space3),
          SizedBox(
            width: double.infinity,
            child: switch (invited) {
              null => FilledButton.icon(
                  onPressed: busy ? null : onInvite,
                  icon: const Icon(Icons.send_rounded, size: 18),
                  label: Text(busy ? 'Sending…' : 'Invite ${m.passenger.fullName}'),
                ),
              'PENDING' => const _InviteState(icon: Icons.hourglass_top_rounded, text: 'Invited · waiting for reply'),
              'ACCEPTED' => const _InviteState(icon: Icons.check_circle_rounded, text: 'Accepted · seat booked', ok: true),
              'DECLINED' => const _InviteState(icon: Icons.do_not_disturb_on_outlined, text: 'Declined'),
              _ => const _InviteState(icon: Icons.block_rounded, text: 'No longer available'),
            },
          ),
        ]),
      ),
    );
  }
}

class _InviteState extends StatelessWidget {
  const _InviteState({required this.icon, required this.text, this.ok = false});

  final IconData icon;
  final String text;
  final bool ok;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final color = ok ? BrandConfig.success : theme.colorScheme.onSurfaceVariant;
    return Container(
      height: 44,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(AppTheme.radius),
      ),
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        Icon(icon, size: 18, color: color),
        const SizedBox(width: 6),
        Text(text, style: theme.textTheme.labelLarge?.copyWith(color: color)),
      ]),
    );
  }
}

class _InviteDialog extends StatefulWidget {
  const _InviteDialog({required this.name});

  final String name;

  @override
  State<_InviteDialog> createState() => _InviteDialogState();
}

class _InviteDialogState extends State<_InviteDialog> {
  final _text = TextEditingController();

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text('Invite ${widget.name}?'),
      content: Column(mainAxisSize: MainAxisSize.min, children: [
        const Text('If they accept, their seat is booked straight away.'),
        const SizedBox(height: AppTheme.space3),
        TextField(
          controller: _text,
          maxLength: 300,
          decoration: const InputDecoration(labelText: 'Message (optional)', hintText: 'e.g. I can pick you up at the bus stop'),
        ),
      ]),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
        FilledButton(onPressed: () => Navigator.pop(context, _text.text.trim()), child: const Text('Send invite')),
      ],
    );
  }
}

// =====================================================================================================
// Small shared pieces
// =====================================================================================================

class _Explainer extends StatelessWidget {
  const _Explainer({required this.icon, required this.text});

  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    return Container(
      padding: const EdgeInsets.all(AppTheme.space3),
      decoration: BoxDecoration(
        color: scheme.primary.withValues(alpha: 0.06),
        borderRadius: BorderRadius.circular(AppTheme.radius),
      ),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Icon(icon, color: scheme.primary, size: 22),
        const SizedBox(width: AppTheme.space3),
        Expanded(child: Text(text, style: theme.textTheme.bodyMedium)),
      ]),
    );
  }
}

class _PickRow extends StatelessWidget {
  const _PickRow({required this.icon, required this.label, required this.value, required this.onTap});

  final IconData icon;
  final String label;
  final String? value;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return ListTile(
      leading: Icon(icon, color: theme.colorScheme.primary),
      title: Text(value ?? label,
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: value == null ? theme.textTheme.bodyLarge?.copyWith(color: theme.colorScheme.onSurfaceVariant) : null),
      subtitle: value == null ? null : Text(label),
      trailing: const Icon(Icons.chevron_right),
      onTap: onTap,
    );
  }
}

class _FieldButton extends StatelessWidget {
  const _FieldButton({required this.icon, required this.label, required this.onTap});

  final IconData icon;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    return Material(
      color: scheme.surfaceContainerLow,
      borderRadius: BorderRadius.circular(AppTheme.radius),
      child: InkWell(
        borderRadius: BorderRadius.circular(AppTheme.radius),
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
          child: Row(children: [
            Icon(icon, size: 18, color: scheme.primary),
            const SizedBox(width: 8),
            Expanded(child: Text(label, style: theme.textTheme.titleSmall, overflow: TextOverflow.ellipsis)),
          ]),
        ),
      ),
    );
  }
}
