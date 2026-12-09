import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:geolocator/geolocator.dart';
import 'package:latlong2/latlong.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';
import '../driver/driver_plan_screen.dart';
import '../safety/safety_actions.dart';
import 'trip_widgets.dart';

// =====================================================================================
// Trip details (passenger and driver view)
// =====================================================================================

class TripDetailsScreen extends ConsumerStatefulWidget {
  const TripDetailsScreen({super.key, required this.tripId, this.match});

  final String tripId;
  final TripMatch? match;

  @override
  ConsumerState<TripDetailsScreen> createState() => _TripDetailsScreenState();
}

class _TripDetailsScreenState extends ConsumerState<TripDetailsScreen> {
  late Future<(Trip, List<List<double>>)> _future;
  bool _busy = false;

  // ---- live trip: during the trip the driver's app sends its position every few seconds while this
  // screen is open, and passengers' apps fetch it to move the car on the map.
  static const _liveEvery = Duration(seconds: 10);
  Timer? _liveTimer;
  LiveLocation? _live;
  bool _liveAsDriver = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _liveTimer?.cancel();
    super.dispose();
  }

  void _load() {
    final api = ref.read(apiProvider);
    setState(() {
      _future = () async {
        final results = await Future.wait([api.trip(widget.tripId), api.tripRoute(widget.tripId)]);
        final trip = results[0] as Trip;
        _syncLive(trip);
        return (trip, results[1] as List<List<double>>);
      }();
    });
  }

  /// Starts or stops live updates depending on the trip's status and who is looking.
  void _syncLive(Trip trip) {
    final myId = ref.read(sessionProvider).me?.id;
    final isDriver = myId == trip.driver.id;
    final confirmed = trip.myBooking?.status == 'ACCEPTED';
    final live = trip.status == 'IN_PROGRESS' && (isDriver || confirmed);
    if (!live) {
      _liveTimer?.cancel();
      _liveTimer = null;
      return;
    }
    if (_liveTimer != null && _liveAsDriver == isDriver) return;
    _liveTimer?.cancel();
    _liveAsDriver = isDriver;
    _liveTick();
    _liveTimer = Timer.periodic(_liveEvery, (_) => _liveTick());
  }

  Future<void> _liveTick() async {
    final api = ref.read(apiProvider);
    try {
      if (_liveAsDriver) {
        final p = await Geolocator.getCurrentPosition(
            locationSettings: const LocationSettings(accuracy: LocationAccuracy.high, timeLimit: Duration(seconds: 8)));
        await api.sendTripLocation(widget.tripId, p.latitude, p.longitude);
        if (mounted) setState(() => _live = LiveLocation(p.latitude, p.longitude, DateTime.now()));
      } else {
        final l = await api.tripLocation(widget.tripId);
        if (mounted && l != null) setState(() => _live = l);
      }
    } catch (_) {
      // No GPS fix or a network blip: try again on the next tick.
    }
  }

  Future<void> _shareLive(Trip trip) async {
    String url;
    try {
      url = await ref.read(apiProvider).shareTrip(trip.id);
    } catch (e) {
      if (mounted) showError(context, e);
      return;
    }
    if (!mounted) return;
    final text = 'Follow my ride live (${trip.origin.short} → ${trip.destination.short}): $url';
    await showModalBottomSheet<void>(
      context: context,
      showDragHandle: true,
      builder: (ctx) {
        final theme = Theme.of(ctx);
        return SafeArea(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(AppTheme.space5, 0, AppTheme.space5, AppTheme.space4),
            child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('Share your live trip', style: theme.textTheme.titleLarge),
              const SizedBox(height: AppTheme.space2),
              Text('Family can open this link in any browser, without the app, to see the car on a map with the '
                  'driver\'s name and number plate. It stops working when the trip ends or when you stop sharing.',
                  style: theme.textTheme.bodyMedium?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
              const SizedBox(height: AppTheme.space3),
              Container(
                width: double.infinity,
                padding: const EdgeInsets.all(AppTheme.space3),
                decoration: BoxDecoration(
                    color: theme.colorScheme.surfaceContainerLow, borderRadius: BorderRadius.circular(AppTheme.radius)),
                child: SelectableText(url, style: theme.textTheme.bodySmall),
              ),
              const SizedBox(height: AppTheme.space4),
              FilledButton.icon(
                onPressed: () => launchUrl(Uri.parse('https://wa.me/?text=${Uri.encodeComponent(text)}'),
                    mode: LaunchMode.externalApplication),
                icon: const Icon(Icons.chat_rounded, size: 18),
                label: const Text('Send on WhatsApp'),
              ),
              const SizedBox(height: AppTheme.space2),
              OutlinedButton.icon(
                onPressed: () async {
                  await Clipboard.setData(ClipboardData(text: text));
                  if (ctx.mounted) showMessage(ctx, 'Link copied');
                },
                icon: const Icon(Icons.copy_rounded, size: 18),
                label: const Text('Copy link'),
              ),
              TextButton(
                onPressed: () async {
                  await ref.read(apiProvider).stopSharingTrip(trip.id).catchError((_) {});
                  if (ctx.mounted) Navigator.pop(ctx);
                  if (mounted) showMessage(context, 'Sharing stopped. Links you sent no longer work.');
                },
                child: const Text('Stop sharing'),
              ),
            ]),
          ),
        );
      },
    );
  }

  /// The live-trip card: what is being shared, when the car was last seen, and the share button.
  Widget _liveCard(Trip trip, bool isDriver) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final inProgress = trip.status == 'IN_PROGRESS';
    String status;
    if (!inProgress) {
      status = 'Live location starts when the driver taps Start trip.';
    } else if (isDriver) {
      status = 'Passengers see your car on the map while this screen is open.';
    } else if (_live == null) {
      status = 'Waiting for the driver\'s location…';
    } else {
      final s = DateTime.now().difference(_live!.updatedAt ?? DateTime.now()).inSeconds;
      status = 'Car location updated ${s < 60 ? 'just now' : '${s ~/ 60} min ago'}.';
    }
    return Card(
      margin: const EdgeInsets.only(top: AppTheme.space3),
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            Icon(inProgress ? Icons.radar_rounded : Icons.share_location_rounded,
                color: inProgress ? BrandConfig.success : scheme.primary),
            const SizedBox(width: AppTheme.space2),
            Expanded(child: Text(inProgress ? 'Live trip' : 'Share your trip', style: theme.textTheme.titleSmall)),
          ]),
          const SizedBox(height: AppTheme.space1),
          Text(status, style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
          const SizedBox(height: AppTheme.space3),
          SizedBox(
            width: double.infinity,
            child: OutlinedButton.icon(
              onPressed: () => _shareLive(trip),
              icon: const Icon(Icons.ios_share_rounded, size: 18),
              label: const Text('Share live trip with family'),
            ),
          ),
        ]),
      ),
    );
  }

  Future<void> _action(String action, {String? confirmText, bool askReason = false}) async {
    String? reason;
    if (confirmText != null && !await confirm(context, 'Are you sure?', confirmText, danger: action == 'cancel')) return;
    if (askReason) {
      if (!mounted) return;
      reason = await askText(context, 'Reason (shared with passengers)', hint: 'e.g. car breakdown');
      if (reason == null) return;
    }
    setState(() => _busy = true);
    try {
      await ref.read(apiProvider).tripAction(widget.tripId, action, reason: reason);
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// Bike rides with a passenger: the rider enters the passenger's 4-digit pickup code to start.
  Future<void> _startBike() async {
    final code = await askText(context, 'Pickup code',
        hint: 'Ask your passenger for the 4-digit code in their app', required: true);
    if (code == null || code.trim().isEmpty) return;
    setState(() => _busy = true);
    try {
      await ref.read(apiProvider).startTrip(widget.tripId, pickupCode: code.trim());
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _showParticipants() async {
    try {
      final people = await ref.read(apiProvider).participants(widget.tripId);
      if (!mounted) return;
      showModalBottomSheet<void>(
        context: context,
        showDragHandle: true,
        builder: (ctx) => SafeArea(
          child: ListView(shrinkWrap: true, children: [
            const ListTile(title: Text('People on this trip')),
            for (final p in people)
              ListTile(
                leading: Icon(p.role == 'DRIVER' ? Icons.drive_eta : Icons.person),
                title: Text(p.fullName ?? 'User'),
                subtitle: Text(p.role == 'DRIVER' ? 'Driver' : '${p.seats} seat(s) · pickup ${p.pickupAddress ?? ''}'),
                trailing: p.phone == null
                    ? null
                    : IconButton(
                        tooltip: 'Call',
                        icon: const Icon(Icons.call_outlined),
                        onPressed: () => launchUrl(Uri(scheme: 'tel', path: p.phone))),
              ),
          ]),
        ),
      );
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final me = ref.watch(sessionProvider).me;
    return FutureBuilder<(Trip, List<List<double>>)>(
      future: _future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return Scaffold(appBar: AppBar(), body: const LoadingView());
        }
        if (snap.hasError) return Scaffold(appBar: AppBar(), body: ErrorView(error: snap.error!, onRetry: _load));
        final (trip, route) = snap.data!;
        final isDriver = me?.id == trip.driver.id;
        final myBooking = trip.myBooking;
        final confirmedPassenger = myBooking != null && (myBooking.status == 'ACCEPTED' || myBooking.status == 'COMPLETED');
        final onTrip = isDriver || confirmedPassenger;
        final theme = Theme.of(context);
        final scheme = theme.colorScheme;
        final showSos = onTrip && (trip.status == 'PUBLISHED' || trip.status == 'IN_PROGRESS');
        return Scaffold(
          bottomNavigationBar: _bottomBar(trip, isDriver, myBooking),
          body: RefreshIndicator(
            onRefresh: () async => _load(),
            child: CustomScrollView(slivers: [
              SliverAppBar(
                pinned: true,
                expandedHeight: 280,
                backgroundColor: scheme.surfaceContainerLowest,
                leading: _CircleAction(icon: Icons.arrow_back, tooltip: 'Back', onTap: () => context.pop()),
                title: Text(trip.title, overflow: TextOverflow.ellipsis),
                actions: [
                  if (showSos)
                    _CircleAction(
                        icon: Icons.sos_rounded,
                        tooltip: 'SOS',
                        color: BrandConfig.danger,
                        onTap: () => triggerSos(context, ref, tripId: trip.id)),
                  if (!isDriver)
                    PopupMenuButton<String>(
                      icon: const Icon(Icons.more_vert),
                      onSelected: (v) {
                        if (v == 'report') reportUser(context, ref, trip.driver.id, tripId: trip.id);
                        if (v == 'block') blockUser(context, ref, trip.driver.id, trip.driver.fullName);
                      },
                      itemBuilder: (_) => const [
                        PopupMenuItem(value: 'report', child: Text('Report driver')),
                        PopupMenuItem(value: 'block', child: Text('Block driver')),
                      ],
                    ),
                  const SizedBox(width: 4),
                ],
                flexibleSpace: FlexibleSpaceBar(
                  collapseMode: CollapseMode.parallax,
                  background: RouteMap(
                      trip: trip,
                      route: route,
                      pickup: myBooking?.pickup,
                      dropoff: myBooking?.dropoff,
                      height: 340,
                      rounded: false,
                      live: _live == null || trip.status != 'IN_PROGRESS' ? null : LatLng(_live!.lat, _live!.lng)),
                ),
              ),
              SliverToBoxAdapter(
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space4, AppTheme.space4, AppTheme.space6),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                    // ---- summary
                    Card(
                      child: Padding(
                        padding: const EdgeInsets.all(AppTheme.space4),
                        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          Row(children: [
                            Icon(Icons.event_rounded, size: 18, color: scheme.primary),
                            const SizedBox(width: 6),
                            Expanded(child: Text(Fmt.dateTime(trip.departureAt), style: theme.textTheme.titleMedium)),
                            StatusChip(trip.status),
                          ]),
                          const SizedBox(height: AppTheme.space4),
                          RouteSummary(
                            from: trip.origin.address,
                            to: trip.destination.address,
                            fromTime: Fmt.time(trip.departureAt),
                            toTime: trip.estimatedArrivalAt == null ? null : '~${Fmt.time(trip.estimatedArrivalAt)}',
                          ),
                          if (trip.stops.isNotEmpty) ...[
                            const SizedBox(height: AppTheme.space3),
                            Wrap(spacing: 6, runSpacing: 6, children: [
                              for (final s in trip.stops)
                                _MiniPill(icon: Icons.more_vert_rounded, label: 'Stop: ${s.address.split(',').first}'),
                            ]),
                          ],
                          const SizedBox(height: AppTheme.space4),
                          const Divider(),
                          const SizedBox(height: AppTheme.space3),
                          Row(children: [
                            _Stat(
                                label: trip.isRoadRoute ? 'Road distance' : 'Straight line',
                                value: Fmt.distance(trip.routeDistanceM)),
                            _Stat(label: 'Driving time', value: trip.isRoadRoute ? Fmt.duration(trip.routeDurationS) : '—'),
                            _Stat(label: 'Seats left', value: '${trip.seatsAvailable} of ${trip.seatsTotal}'),
                          ]),
                        ]),
                      ),
                    ),
                    if (widget.match != null) ...[
                      const SizedBox(height: AppTheme.space3),
                      Container(
                        padding: const EdgeInsets.all(AppTheme.space3),
                        decoration: BoxDecoration(
                          color: scheme.primaryContainer.withValues(alpha: 0.45),
                          borderRadius: BorderRadius.circular(AppTheme.radius),
                        ),
                        child: Row(children: [
                          Icon(Icons.alt_route_rounded, color: scheme.onPrimaryContainer),
                          const SizedBox(width: AppTheme.space3),
                          Expanded(
                            child: Text(
                              widget.match!.segmentDistanceM == null
                                  ? 'Your pickup is ${Fmt.distance(widget.match!.pickupDistanceFromRouteM)} from the route.'
                                  : 'Your part of the trip is about ${Fmt.distance(widget.match!.segmentDistanceM)}'
                                      '${widget.match!.segmentDurationS == null ? '' : ' (${Fmt.duration(widget.match!.segmentDurationS)})'}. '
                                      'Pickup is ${Fmt.distance(widget.match!.pickupDistanceFromRouteM)} from the route.',
                              style: theme.textTheme.bodyMedium?.copyWith(color: scheme.onPrimaryContainer),
                            ),
                          ),
                        ]),
                      ),
                    ],
                    if (trip.cancellationReason != null) ...[
                      const SizedBox(height: AppTheme.space3),
                      Container(
                        padding: const EdgeInsets.all(AppTheme.space3),
                        decoration: BoxDecoration(
                          color: BrandConfig.danger.withValues(alpha: 0.08),
                          borderRadius: BorderRadius.circular(AppTheme.radius),
                        ),
                        child: Row(children: [
                          const Icon(Icons.cancel_outlined, color: BrandConfig.danger),
                          const SizedBox(width: AppTheme.space3),
                          Expanded(child: Text('Cancelled: ${trip.cancellationReason}')),
                        ]),
                      ),
                    ],

                    // ---- passenger's own booking
                    if (!isDriver && myBooking != null && myBooking.status != 'CANCELLED' && myBooking.status != 'REJECTED') ...[
                      const _Heading('Your booking'),
                      Card(
                        clipBehavior: Clip.antiAlias,
                        child: Column(children: [
                          ListTile(
                            leading: const IconChip(Icons.confirmation_number_outlined),
                            title: Text('${myBooking.seats} seat(s) · ${Fmt.money(myBooking.totalAmount)}',
                                style: theme.textTheme.titleSmall),
                            subtitle: Text('Pickup: ${myBooking.pickup.short}'),
                            trailing: StatusChip(myBooking.status),
                            onTap: () => context.push('/bookings/${myBooking.id}').then((_) => _load()),
                          ),
                          if (myBooking.isActive) ...[
                            const Divider(),
                            ListTile(
                              leading: const IconChip(Icons.chat_bubble_outline_rounded),
                              title: const Text('Message the driver'),
                              trailing: const Icon(Icons.chevron_right),
                              onTap: () => context.push('/chat/${myBooking.id}', extra: trip.driver.fullName),
                            ),
                          ],
                        ]),
                      ),
                    ],

                    // ---- driver
                    const _Heading('Driver'),
                    Card(
                      clipBehavior: Clip.antiAlias,
                      child: ListTile(
                        contentPadding: const EdgeInsets.symmetric(horizontal: AppTheme.space4, vertical: AppTheme.space2),
                        leading: UserAvatar(name: trip.driver.fullName, photoUrl: trip.driver.photoUrl, radius: 26),
                        title: Text(trip.driver.fullName, style: theme.textTheme.titleMedium),
                        subtitle: Padding(
                          padding: const EdgeInsets.only(top: 4),
                          child: Wrap(spacing: AppTheme.space3, runSpacing: 4, children: [
                            RatingBadge(rating: trip.driver.ratingAvg, count: trip.driver.ratingCount),
                            if (trip.driver.verifiedDriver) const VerifiedBadge(label: 'Licence verified'),
                          ]),
                        ),
                        trailing: const Icon(Icons.chevron_right),
                        onTap: () => context.push('/users/${trip.driver.id}'),
                      ),
                    ),

                    // ---- vehicle
                    if (trip.vehicle != null) ...[
                      const _Heading('Vehicle'),
                      Card(
                        child: ListTile(
                          contentPadding: const EdgeInsets.symmetric(horizontal: AppTheme.space4, vertical: AppTheme.space2),
                          leading: const IconChip(Icons.directions_car_rounded, size: 48),
                          title: Text('${trip.vehicle!.make} ${trip.vehicle!.model}', style: theme.textTheme.titleMedium),
                          subtitle: Text(
                              '${trip.vehicle!.color} · ${Fmt.status(trip.vehicle!.vehicleType)} · ${trip.vehicle!.registrationNumber}'),
                          trailing: trip.vehicle!.verified
                              ? const VerifiedBadge()
                              : Text('Not verified', style: theme.textTheme.labelSmall),
                        ),
                      ),
                    ],

                    // ---- preferences
                    const _Heading('Ride preferences'),
                    Wrap(spacing: AppTheme.space2, runSpacing: AppTheme.space2, children: [
                      _Pref(Icons.smoke_free_rounded, Icons.smoking_rooms_rounded, 'Smoking', trip.preferences.smokingAllowed),
                      _Pref(Icons.pets_rounded, Icons.pets_rounded, 'Pets', trip.preferences.petsAllowed),
                      _Pref(Icons.music_off_rounded, Icons.music_note_rounded, 'Music', trip.preferences.musicAllowed),
                      _Pref(Icons.no_luggage_rounded, Icons.luggage_rounded, 'Luggage', trip.preferences.luggageAllowed),
                      if (trip.preferences.womenOnly) const _MiniPill(icon: Icons.female_rounded, label: 'Women only'),
                    ]),

                    if (trip.description != null) ...[
                      const _Heading('About this ride'),
                      Card(
                        child: Padding(
                          padding: const EdgeInsets.all(AppTheme.space4),
                          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                            Icon(Icons.format_quote_rounded, color: scheme.primary),
                            const SizedBox(width: AppTheme.space2),
                            Expanded(child: Text(trip.description!, style: theme.textTheme.bodyMedium?.copyWith(height: 1.5))),
                          ]),
                        ),
                      ),
                    ],

                    // ---- live trip and sharing (driver and confirmed passengers)
                    if (onTrip && (trip.status == 'PUBLISHED' || trip.status == 'IN_PROGRESS')) _liveCard(trip, isDriver),

                    // ---- driver tools
                    if (isDriver) ...[
                      const _Heading('Manage trip'),
                      Card(
                        clipBehavior: Clip.antiAlias,
                        child: Column(children: _driverTools(trip)),
                      ),
                    ],

                    if (onTrip) ...[
                      const SizedBox(height: AppTheme.space3),
                      OutlinedButton.icon(
                          onPressed: _showParticipants,
                          icon: const Icon(Icons.groups_outlined),
                          label: const Text('People on this trip')),
                    ],
                  ]),
                ),
              ),
            ]),
          ),
        );
      },
    );
  }

  /// Rows in the driver's "Manage trip" card.
  List<Widget> _driverTools(Trip trip) {
    final rows = <Widget>[
      if (trip.status == 'PUBLISHED' || trip.status == 'IN_PROGRESS')
        GroupTile(
          icon: Icons.how_to_reg_outlined,
          title: 'Seat requests & passengers',
          subtitle: '${trip.seatsTotal - trip.seatsAvailable} of ${trip.seatsTotal} seats booked',
          onTap: () => context.push('/trips/${trip.id}/requests').then((_) => _load()),
        ),
      if (trip.status == 'PUBLISHED' && trip.seatsAvailable > 0 && trip.departureAt.isAfter(DateTime.now()))
        GroupTile(
          icon: Icons.person_search_rounded,
          title: 'People going your way',
          subtitle: 'Passengers who need a ride on your route: invite them',
          onTap: () => context.push('/trips/${trip.id}/passengers').then((_) => _load()),
        ),
      if (trip.status == 'DRAFT' || trip.status == 'PUBLISHED')
        GroupTile(
          icon: Icons.edit_outlined,
          title: 'Edit trip',
          onTap: () => context.push('/trips/${trip.id}/edit', extra: trip).then((_) => _load()),
        ),
      if (trip.status == 'DRAFT' || trip.status == 'PUBLISHED')
        GroupTile(
          icon: Icons.cancel_outlined,
          color: BrandConfig.danger,
          title: 'Cancel trip',
          subtitle: 'Passengers are notified and refunded in full',
          onTap: _busy
              ? null
              : () => _action('cancel', confirmText: 'All passengers will be notified and refunded in full.', askReason: true),
        ),
    ];
    final out = <Widget>[];
    for (var i = 0; i < rows.length; i++) {
      if (i > 0) out.add(const Divider(indent: 68));
      out.add(rows[i]);
    }
    if (out.isEmpty) {
      out.add(const ListTile(title: Text('This trip is finished. No more changes are possible.')));
    }
    return out;
  }

  /// Sticky bottom bar with the price and the main action for this viewer.
  Widget? _bottomBar(Trip trip, bool isDriver, Booking? myBooking) {
    final theme = Theme.of(context);
    Widget bar({required Widget left, required Widget button}) => Container(
          decoration: BoxDecoration(
            color: theme.colorScheme.surfaceContainerLowest,
            border: Border(top: BorderSide(color: theme.colorScheme.outlineVariant.withValues(alpha: 0.5))),
            boxShadow: const [BoxShadow(color: Color(0x08000000), blurRadius: 8, offset: Offset(0, -1))],
          ),
          child: SafeArea(
            top: false,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space4, AppTheme.space3),
              child: Row(children: [
                Expanded(child: left),
                const SizedBox(width: AppTheme.space3),
                SizedBox(width: 200, child: button),
              ]),
            ),
          ),
        );
    Widget price() => Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          PricePill(amount: trip.pricePerSeat, large: true),
          const SizedBox(height: 4),
          Text('per seat · ${trip.seatsAvailable} left', style: theme.textTheme.bodySmall),
        ]);

    if (isDriver) {
      return switch (trip.status) {
        'DRAFT' => bar(
            left: Text('Draft: only you can see it', style: theme.textTheme.bodyMedium),
            button: BusyButton(label: 'Publish', busy: _busy, onPressed: () => _action('publish'))),
        'PUBLISHED' => bar(
            left: Text('${trip.seatsTotal - trip.seatsAvailable}/${trip.seatsTotal} seats booked',
                style: theme.textTheme.titleSmall),
            button: BusyButton(
                label: trip.vehicle?.isBike == true ? 'Start ride' : 'Start trip',
                busy: _busy,
                onPressed: () => trip.vehicle?.isBike == true && trip.seatsAvailable < trip.seatsTotal
                    ? _startBike()
                    : _action('start', confirmText: 'Start this trip now?'))),
        'IN_PROGRESS' => bar(
            left: Text('Trip in progress', style: theme.textTheme.titleSmall),
            button: BusyButton(
                label: 'Complete trip',
                busy: _busy,
                onPressed: () => _action('complete', confirmText: 'Mark this trip as completed?'))),
        _ => null,
      };
    }
    if (myBooking != null && myBooking.status != 'CANCELLED' && myBooking.status != 'REJECTED') {
      return bar(
        left: Row(children: [
          Text('Your booking ', style: theme.textTheme.bodyMedium),
          StatusChip(myBooking.status),
        ]),
        button: FilledButton(
          onPressed: () => context.push('/bookings/${myBooking.id}').then((_) => _load()),
          child: const Text('View booking'),
        ),
      );
    }
    final bookable = trip.status == 'PUBLISHED' && trip.seatsAvailable > 0 && trip.departureAt.isAfter(DateTime.now());
    return bar(
      left: price(),
      button: FilledButton(
        onPressed: bookable ? () => context.push('/trips/${trip.id}/book', extra: trip).then((_) => _load()) : null,
        child: Text(bookable ? 'Request a seat' : (trip.seatsAvailable == 0 ? 'Full' : 'Not available')),
      ),
    );
  }
}

/// White circular button that stays readable on top of the map.
class _CircleAction extends StatelessWidget {
  const _CircleAction({required this.icon, required this.tooltip, required this.onTap, this.color});

  final IconData icon;
  final String tooltip;
  final VoidCallback onTap;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.all(6),
      child: Material(
        color: Theme.of(context).colorScheme.surfaceContainerLowest,
        shape: const CircleBorder(),
        elevation: 1,
        child: IconButton(
          tooltip: tooltip,
          visualDensity: VisualDensity.compact,
          icon: Icon(icon, color: color ?? Theme.of(context).colorScheme.onSurface),
          onPressed: onTap,
        ),
      ),
    );
  }
}

class _Heading extends StatelessWidget {
  const _Heading(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(AppTheme.space1, AppTheme.space5, AppTheme.space1, AppTheme.space2),
      child: Text(text.toUpperCase(),
          style: theme.textTheme.labelMedium
              ?.copyWith(color: theme.colorScheme.onSurfaceVariant, fontWeight: FontWeight.w700, letterSpacing: 0.8)),
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Expanded(
      child: Column(children: [
        Text(value, style: theme.textTheme.titleMedium, maxLines: 1, overflow: TextOverflow.ellipsis),
        const SizedBox(height: 2),
        Text(label, style: theme.textTheme.labelSmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
      ]),
    );
  }
}

class _MiniPill extends StatelessWidget {
  const _MiniPill({required this.icon, required this.label});

  final IconData icon;
  final String label;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
      decoration: BoxDecoration(color: scheme.surfaceContainerLow, borderRadius: BorderRadius.circular(999)),
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        Icon(icon, size: 15, color: scheme.primary),
        const SizedBox(width: 4),
        Text(label, style: Theme.of(context).textTheme.labelMedium),
      ]),
    );
  }
}

/// Preference pill: green with the "allowed" icon, or grey with the "not allowed" icon.
class _Pref extends StatelessWidget {
  const _Pref(this.offIcon, this.onIcon, this.label, this.allowed);

  final IconData offIcon;
  final IconData onIcon;
  final String label;
  final bool allowed;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final color = allowed ? BrandConfig.success : scheme.onSurfaceVariant;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      decoration: BoxDecoration(
        color: allowed ? BrandConfig.success.withValues(alpha: 0.08) : scheme.surfaceContainerLow,
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: allowed ? BrandConfig.success.withValues(alpha: 0.4) : scheme.outlineVariant),
      ),
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        Icon(allowed ? onIcon : offIcon, size: 16, color: color),
        const SizedBox(width: 6),
        Text(allowed ? '$label OK' : 'No ${label.toLowerCase()}',
            style: Theme.of(context).textTheme.labelMedium?.copyWith(color: color)),
      ]),
    );
  }
}

// =====================================================================================
// Create / edit trip
// =====================================================================================

class TripFormScreen extends ConsumerStatefulWidget {
  const TripFormScreen({super.key, this.existing});

  final Trip? existing;

  @override
  ConsumerState<TripFormScreen> createState() => _TripFormScreenState();
}

class _TripFormScreenState extends ConsumerState<TripFormScreen> {
  final _price = TextEditingController();
  final _description = TextEditingController();
  GeoLocation? _origin;
  GeoLocation? _destination;
  final List<GeoLocation> _stops = [];
  DateTime? _departure;
  int _seats = 3;
  String? _vehicleId;

  // Repeat ride: the same trip on these weekdays (1 = Monday) for [_weeks] weeks.
  bool _repeat = false;
  final Set<int> _repeatDays = {};
  int _weeks = 4;
  TripPreferences _prefs = const TripPreferences();
  bool _busy = false;
  late Future<(List<Vehicle>, Me)> _setup;

  bool get _editing => widget.existing != null;

  @override
  void initState() {
    super.initState();
    final t = widget.existing;
    if (t != null) {
      _origin = t.origin;
      _destination = t.destination;
      _stops.addAll(t.stops.map((s) => GeoLocation(address: s.address, lat: s.lat, lng: s.lng)));
      _departure = t.departureAt;
      _seats = t.seatsTotal;
      _vehicleId = t.vehicle?.id;
      _prefs = t.preferences;
      _price.text = t.pricePerSeat.toStringAsFixed(0);
      _description.text = t.description ?? '';
    }
    _loadSetup();
  }

  void _loadSetup() {
    final api = ref.read(apiProvider);
    _setup = () async {
      final results = await Future.wait([api.vehicles(), api.me()]);
      final vehicles = results[0] as List<Vehicle>;
      if (_vehicleId == null && vehicles.isNotEmpty) _vehicleId = vehicles.first.id;
      return (vehicles, results[1] as Me);
    }();
  }

  @override
  void dispose() {
    _price.dispose();
    _description.dispose();
    super.dispose();
  }

  Future<GeoLocation?> _pick(String title) => context.push<GeoLocation>('/pick-location', extra: title);

  Future<void> _pickDeparture() async {
    final now = DateTime.now();
    final d = await showDatePicker(
        context: context,
        initialDate: _departure ?? now,
        firstDate: now,
        lastDate: now.add(const Duration(days: 90)));
    if (d == null || !mounted) return;
    final t = await showTimePicker(
        context: context, initialTime: TimeOfDay.fromDateTime(_departure ?? now.add(const Duration(hours: 1))));
    if (t == null) return;
    setState(() => _departure = DateTime(d.year, d.month, d.day, t.hour, t.minute));
  }

  /// "Repeat this ride": weekday chips and how many weeks. Each day is published about a week ahead.
  Widget _repeatCard(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    return Card(
      margin: const EdgeInsets.only(top: AppTheme.space2),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        SwitchListTile(
          secondary: const Icon(Icons.repeat_rounded),
          title: const Text('Repeat this ride'),
          subtitle: const Text('Same time on the days you choose, e.g. Mon–Fri for office'),
          value: _repeat,
          onChanged: (v) => setState(() {
            _repeat = v;
            if (v && _repeatDays.isEmpty) {
              final d = (_departure ?? DateTime.now()).weekday;
              _repeatDays.addAll(d <= 5 ? {1, 2, 3, 4, 5} : {d});
            }
          }),
        ),
        if (_repeat)
          Padding(
            padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space4),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Wrap(spacing: 6, runSpacing: 6, children: [
                for (var d = 1; d <= 7; d++)
                  FilterChip(
                    label: Text(weekdayShort[d - 1]),
                    selected: _repeatDays.contains(d),
                    showCheckmark: false,
                    onSelected: (on) => setState(() => on ? _repeatDays.add(d) : _repeatDays.remove(d)),
                  ),
              ]),
              const SizedBox(height: AppTheme.space3),
              Row(children: [
                const Expanded(child: Text('For how long?')),
                DropdownButton<int>(
                  value: _weeks,
                  items: [for (final w in [1, 2, 4, 6, 8]) DropdownMenuItem(value: w, child: Text('$w week${w > 1 ? 's' : ''}'))],
                  onChanged: (w) => setState(() => _weeks = w ?? 4),
                ),
              ]),
              Text(
                _repeatDays.isEmpty
                    ? 'Choose at least one day.'
                    : '${daysLabel(_repeatDays.toList())} at ${_departure == null ? 'the time above' : Fmt.time(_departure)}, '
                        'for $_weeks week${_weeks > 1 ? 's' : ''}. Each day is published a week ahead, and you can stop any time.',
                style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant),
              ),
            ]),
          ),
      ]),
    );
  }

  Future<void> _save({required bool publish}) async {
    final price = double.tryParse(_price.text.trim());
    if (_origin == null || _destination == null) return showMessage(context, 'Choose start and destination', error: true);
    if (_departure == null) return showMessage(context, 'Choose the departure time', error: true);
    if (_vehicleId == null) return showMessage(context, 'Add and choose a vehicle', error: true);
    if (price == null || price < 0) return showMessage(context, 'Enter the price per seat', error: true);
    final body = <String, dynamic>{
      'vehicleId': _vehicleId,
      'origin': _origin!.toJson(),
      'destination': _destination!.toJson(),
      'stops': _stops.map((s) => s.toJson()).toList(),
      'departureAt': _departure!.toUtc().toIso8601String(),
      'seats': _seats,
      'pricePerSeat': price,
      'description': _description.text.trim(),
      'preferences': _prefs.toJson(),
    };
    setState(() => _busy = true);
    try {
      final api = ref.read(apiProvider);
      final Trip trip;
      if (_editing) {
        final t = widget.existing!;
        // Only send fields that changed; the server refuses route/time/price changes once people have booked.
        final changes = <String, dynamic>{
          'seats': _seats,
          'description': _description.text.trim(),
          'preferences': _prefs.toJson(),
          if (_vehicleId != t.vehicle?.id) 'vehicleId': _vehicleId,
          if (_departure != t.departureAt) 'departureAt': _departure!.toUtc().toIso8601String(),
          if (price != t.pricePerSeat) 'pricePerSeat': price,
          if (_origin!.address != t.origin.address) 'origin': _origin!.toJson(),
          if (_destination!.address != t.destination.address) 'destination': _destination!.toJson(),
          if (_stops.length != t.stops.length ||
              List.generate(_stops.length, (i) => _stops[i].address != t.stops[i].address).any((c) => c))
            'stops': _stops.map((s) => s.toJson()).toList(),
        };
        trip = await api.updateTrip(t.id, changes);
      } else if (_repeat && publish) {
        if (_repeatDays.isEmpty) {
          showMessage(context, 'Choose the days to repeat on', error: true);
          return;
        }
        final series = await api.createTripSeries({...body, 'publish': true}, _repeatDays.toList()..sort(), _weeks);
        if (!mounted) return;
        showMessage(context,
            'Repeat ride created: ${series.createdNow} day${series.createdNow == 1 ? '' : 's'} published so far. '
            'Later days are added automatically.');
        context.go('/my-trips');
        return;
      } else {
        trip = await api.createTrip({...body, 'publish': publish});
      }
      if (!mounted) return;
      showMessage(context, _editing ? 'Trip updated' : (publish ? 'Trip published' : 'Draft saved'));
      context.pushReplacement('/trips/${trip.id}');
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(_editing ? 'Edit trip' : 'Offer a ride')),
      body: FutureBuilder<(List<Vehicle>, Me)>(
        future: _setup,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: () => setState(_loadSetup));
          final (vehicles, me) = snap.data!;
          if (vehicles.isEmpty) {
            return EmptyView(
              icon: Icons.directions_car_outlined,
              title: 'Add your vehicle first',
              message: 'Trips need a vehicle with its registration details.',
              action: FilledButton(
                  onPressed: () => context.push('/vehicles').then((_) => setState(_loadSetup)),
                  child: const Text('Add vehicle')),
            );
          }
          final vehicle = vehicles.firstWhere((v) => v.id == _vehicleId, orElse: () => vehicles.first);
          final maxSeats = vehicle.seatCapacity - 1;
          if (_seats > maxSeats) _seats = maxSeats;
          return ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
            if (!me.driver.canPublishTrips)
              Card(
                color: Theme.of(context).colorScheme.tertiaryContainer,
                child: ListTile(
                  leading: const Icon(Icons.info_outline),
                  title: const Text('Verification needed to publish'),
                  subtitle: const Text(
                      'You can save a draft now. Publishing needs an admin-approved driving licence and vehicle.'),
                  onTap: () => context.push('/driver/verification'),
                ),
              ),
            if (!_editing && me.driver.canPublishTrips) const DriverPlanHint(),
            const SectionTitle('Route'),
            _PickTile(icon: Icons.trip_origin, label: 'Start', value: _origin?.address, onTap: () async {
              final l = await _pick('Start location');
              if (l != null) setState(() => _origin = l);
            }),
            for (var i = 0; i < _stops.length; i++)
              ListTile(
                leading: const Icon(Icons.more_vert),
                title: Text(_stops[i].address, maxLines: 1, overflow: TextOverflow.ellipsis),
                subtitle: Text('Stop ${i + 1}'),
                trailing: IconButton(
                    tooltip: 'Remove stop', icon: const Icon(Icons.close), onPressed: () => setState(() => _stops.removeAt(i))),
              ),
            if (_stops.length < 5)
              TextButton.icon(
                onPressed: () async {
                  final l = await _pick('Add a stop');
                  if (l != null) setState(() => _stops.add(l));
                },
                icon: const Icon(Icons.add_location_alt_outlined),
                label: const Text('Add intermediate stop'),
              ),
            _PickTile(icon: Icons.flag_outlined, label: 'Destination', value: _destination?.address, onTap: () async {
              final l = await _pick('Destination');
              if (l != null) setState(() => _destination = l);
            }),
            const SectionTitle('When'),
            _PickTile(
                icon: Icons.schedule,
                label: 'Departure date & time',
                value: _departure == null ? null : Fmt.dateTime(_departure),
                onTap: _pickDeparture),
            if (!_editing) _repeatCard(context),
            const SectionTitle('Vehicle & seats'),
            DropdownButtonFormField<String>(
              initialValue: vehicle.id,
              isExpanded: true, // items use Flexible, which needs a bounded width
              items: vehicles
                  .map((v) => DropdownMenuItem(
                      value: v.id,
                      child: Row(children: [
                        Icon(v.isBike ? Icons.two_wheeler_rounded : Icons.directions_car_outlined, size: 20),
                        const SizedBox(width: AppTheme.space2),
                        Flexible(
                          child: Text('${v.title} · ${v.registrationNumber}${v.verified ? '' : ' (not verified)'}',
                              overflow: TextOverflow.ellipsis),
                        ),
                      ])))
                  .toList(),
              onChanged: (v) => setState(() => _vehicleId = v),
              decoration: const InputDecoration(labelText: 'Vehicle'),
            ),
            const SizedBox(height: AppTheme.space3),
            Row(children: [
              const Expanded(child: Text('Seats offered')),
              IconButton(
                  tooltip: 'Fewer seats',
                  onPressed: _seats > 1 ? () => setState(() => _seats--) : null,
                  icon: const Icon(Icons.remove_circle_outline)),
              Text('$_seats', style: Theme.of(context).textTheme.titleMedium),
              IconButton(
                  tooltip: 'More seats',
                  onPressed: _seats < maxSeats ? () => setState(() => _seats++) : null,
                  icon: const Icon(Icons.add_circle_outline)),
            ]),
            if (vehicle.isBike) ...[
              const SizedBox(height: AppTheme.space2),
              _BikeNote(
                  allowed: me.driver.canRideBike,
                  onFix: () => context.push('/driver/verification').then((_) => setState(_loadSetup))),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                secondary: const Icon(Icons.sports_motorsports_rounded),
                title: const Text('I carry a spare helmet'),
                subtitle: const Text('Passengers can look for rides with a helmet for them'),
                value: _prefs.spareHelmet,
                onChanged: (v) => setState(() => _prefs = _copyPrefs(helmet: v)),
              ),
            ],
            // Explain why "+" stops: seats are limited by the vehicle's registered capacity.
            if (_seats >= maxSeats && !vehicle.isBike)
              Container(
                margin: const EdgeInsets.only(top: AppTheme.space1),
                padding: const EdgeInsets.fromLTRB(AppTheme.space3, AppTheme.space2, AppTheme.space1, AppTheme.space2),
                decoration: BoxDecoration(
                  color: BrandConfig.warning.withValues(alpha: 0.08),
                  borderRadius: BorderRadius.circular(AppTheme.radius),
                ),
                child: Row(children: [
                  const Icon(Icons.info_outline_rounded, size: 18, color: BrandConfig.warning),
                  const SizedBox(width: AppTheme.space2),
                  Expanded(
                    child: Text(
                      'Your ${vehicle.title} is registered with ${vehicle.seatCapacity} seats including you, so up to '
                      '$maxSeats passenger${maxSeats == 1 ? '' : 's'}. Wrong number? Update it in My vehicles '
                      '(the vehicle is checked again by our team).',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ),
                  TextButton(
                    onPressed: () => context.push('/vehicles').then((_) => setState(_loadSetup)),
                    child: const Text('Fix'),
                  ),
                ]),
              ),
            const SizedBox(height: AppTheme.space3),
            TextField(
              controller: _price,
              keyboardType: const TextInputType.numberWithOptions(decimal: true),
              decoration: const InputDecoration(labelText: 'Cost per passenger (₹)', prefixText: '₹ '),
            ),
            const SectionTitle('Preferences'),
            SwitchListTile(
                title: const Text('Smoking allowed'),
                value: _prefs.smokingAllowed,
                onChanged: (v) => setState(() => _prefs = _copyPrefs(smoking: v))),
            SwitchListTile(
                title: const Text('Pets allowed'),
                value: _prefs.petsAllowed,
                onChanged: (v) => setState(() => _prefs = _copyPrefs(pets: v))),
            SwitchListTile(
                title: const Text('Music'),
                value: _prefs.musicAllowed,
                onChanged: (v) => setState(() => _prefs = _copyPrefs(music: v))),
            SwitchListTile(
                title: const Text('Luggage space'),
                value: _prefs.luggageAllowed,
                onChanged: (v) => setState(() => _prefs = _copyPrefs(luggage: v))),
            if (me.isFemale && me.women.verified)
              SwitchListTile(
                  secondary: const Icon(Icons.female_rounded, color: WomenOnlyBadge.color),
                  title: const Text('Women passengers only'),
                  subtitle: Text(me.women.femalePassengersOnly
                      ? 'On for all your rides (change it in Profile → Women-only section)'
                      : 'Only verified women can see and book this ride'),
                  value: me.women.femalePassengersOnly || _prefs.womenOnly,
                  onChanged: me.women.femalePassengersOnly
                      ? null
                      : (v) => setState(() => _prefs = _copyPrefs(women: v)))
            else if (me.isFemale)
              ListTile(
                leading: const Icon(Icons.lock_outline_rounded),
                title: const Text('Women passengers only'),
                subtitle: const Text('Verify your ID to offer rides only to women'),
                trailing: const Icon(Icons.chevron_right),
                onTap: () => context.push('/women-verification').then((_) => setState(_loadSetup)),
              ),
            const SizedBox(height: AppTheme.space3),
            TextField(
              controller: _description,
              maxLines: 3,
              maxLength: 1000,
              decoration: const InputDecoration(labelText: 'Notes for passengers (optional)'),
            ),
            const SizedBox(height: AppTheme.space4),
            if (_editing)
              BusyButton(label: 'Save changes', busy: _busy, onPressed: () => _save(publish: true))
            else ...[
              BusyButton(
                  label: 'Publish trip',
                  busy: _busy,
                  onPressed: (vehicle.isBike ? me.driver.canRideBike : me.driver.canDriveCar)
                      ? () => _save(publish: true)
                      : null),
              const SizedBox(height: AppTheme.space2),
              OutlinedButton(onPressed: _busy ? null : () => _save(publish: false), child: const Text('Save as draft')),
            ],
            const SizedBox(height: AppTheme.space6),
          ]);
        },
      ),
    );
  }

  TripPreferences _copyPrefs({bool? smoking, bool? pets, bool? music, bool? luggage, bool? women, bool? helmet}) =>
      TripPreferences(
        smokingAllowed: smoking ?? _prefs.smokingAllowed,
        petsAllowed: pets ?? _prefs.petsAllowed,
        musicAllowed: music ?? _prefs.musicAllowed,
        luggageAllowed: luggage ?? _prefs.luggageAllowed,
        womenOnly: women ?? _prefs.womenOnly,
        spareHelmet: helmet ?? _prefs.spareHelmet,
      );
}

/// Bike rides: the rules in one line, and what to do if the licence isn't approved for bikes yet.
class _BikeNote extends StatelessWidget {
  const _BikeNote({required this.allowed, required this.onFix});

  final bool allowed;
  final VoidCallback onFix;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final color = allowed ? theme.colorScheme.primary : BrandConfig.warning;
    return Container(
      padding: const EdgeInsets.fromLTRB(AppTheme.space3, AppTheme.space2, AppTheme.space1, AppTheme.space2),
      decoration: BoxDecoration(color: color.withValues(alpha: 0.08), borderRadius: BorderRadius.circular(AppTheme.radius)),
      child: Row(children: [
        Icon(allowed ? Icons.two_wheeler_rounded : Icons.info_outline_rounded, size: 18, color: color),
        const SizedBox(width: AppTheme.space2),
        Expanded(
          child: Text(
            allowed
                ? 'Bike ride: 1 passenger, up to 60 km, about ₹3 per km at most (cost-sharing). Both wear helmets.'
                : 'Your licence isn\'t approved for bikes yet. You can save a draft; publishing needs bike approval.',
            style: theme.textTheme.bodySmall,
          ),
        ),
        if (!allowed) TextButton(onPressed: onFix, child: const Text('Fix')),
      ]),
    );
  }
}

class _PickTile extends StatelessWidget {
  const _PickTile({required this.icon, required this.label, required this.value, required this.onTap});

  final IconData icon;
  final String label;
  final String? value;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return ListTile(
      leading: Icon(icon, color: Theme.of(context).colorScheme.primary),
      title: Text(value ?? 'Choose ${label.toLowerCase()}', maxLines: 2, overflow: TextOverflow.ellipsis),
      subtitle: Text(label),
      trailing: const Icon(Icons.chevron_right),
      onTap: onTap,
    );
  }
}

// =====================================================================================
// My trips: passenger bookings + driver trips
// =====================================================================================

class MyTripsScreen extends ConsumerStatefulWidget {
  const MyTripsScreen({super.key});

  @override
  ConsumerState<MyTripsScreen> createState() => _MyTripsScreenState();
}

class _MyTripsScreenState extends ConsumerState<MyTripsScreen> {
  late Future<List<MyBooking>> _upcomingBookings;
  late Future<List<MyBooking>> _pastBookings;
  late Future<List<Trip>> _driving;
  late Future<PageResult<Trip>> _drivenHistory;
  late Future<List<TripSeries>> _series;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() {
    final api = ref.read(apiProvider);
    setState(() {
      _upcomingBookings = api.myBookings('upcoming');
      _pastBookings = api.myBookings('past');
      _driving = api.myUpcomingTrips();
      _drivenHistory = api.myTripHistory();
      _series = api.myTripSeries().catchError((_) => <TripSeries>[]);
    });
  }

  Future<void> _stopSeries(TripSeries s) async {
    final ok = await confirm(context, 'Stop this repeat ride?',
        'No new days will be added. Upcoming days that nobody has booked are cancelled; booked days stay.',
        action: 'Stop repeating', danger: true);
    if (!ok) return;
    try {
      await ref.read(apiProvider).stopTripSeries(s.id);
      if (mounted) showMessage(context, 'Repeat ride stopped');
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    ref.listen(tabVisitProvider, (_, _) => _load());
    return DefaultTabController(
      length: 2,
      child: Scaffold(
        appBar: AppBar(
          title: const Text('My trips'),
          bottom: PreferredSize(
            preferredSize: const Size.fromHeight(56),
            child: Padding(
              padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space2),
              child: Container(
                height: 44,
                padding: const EdgeInsets.all(4),
                decoration: BoxDecoration(
                  color: Theme.of(context).colorScheme.surfaceContainerHigh,
                  borderRadius: BorderRadius.circular(999),
                ),
                child: TabBar(
                  indicator: BoxDecoration(
                    color: Theme.of(context).colorScheme.surfaceContainerLowest,
                    borderRadius: BorderRadius.circular(999),
                    boxShadow: const [BoxShadow(color: Colors.black12, blurRadius: 4, offset: Offset(0, 1))],
                  ),
                  labelColor: Theme.of(context).colorScheme.primary,
                  unselectedLabelColor: Theme.of(context).colorScheme.onSurfaceVariant,
                  tabs: const [
                    Tab(icon: null, text: 'As passenger', height: 36),
                    Tab(text: 'As driver', height: 36),
                  ],
                ),
              ),
            ),
          ),
        ),
        body: TabBarView(children: [
          RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
              _ListHeading('Upcoming'),
              const SizedBox(height: AppTheme.space2),
              _bookingList(_upcomingBookings, 'No upcoming bookings. Search for a ride on the Find tab.'),
              const SizedBox(height: AppTheme.space5),
              _ListHeading('Previous'),
              const SizedBox(height: AppTheme.space2),
              _bookingList(_pastBookings, 'No previous trips yet.'),
            ]),
          ),
          RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
              Row(children: [
                Expanded(child: _ListHeading('Upcoming')),
                TextButton.icon(
                    onPressed: () => context.push('/trips/new').then((_) => _load()),
                    icon: const Icon(Icons.add),
                    label: const Text('New trip')),
              ]),
              _tripList(_driving, 'You have no upcoming trips as a driver.'),
              FutureBuilder<List<TripSeries>>(
                future: _series,
                builder: (context, snap) {
                  final active = (snap.data ?? []).where((s) => s.active).toList();
                  if (active.isEmpty) return const SizedBox.shrink();
                  return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const SizedBox(height: AppTheme.space4),
                    _ListHeading('Repeating rides'),
                    const SizedBox(height: AppTheme.space2),
                    for (final s in active) _SeriesCard(series: s, onStop: () => _stopSeries(s)),
                  ]);
                },
              ),
              const SizedBox(height: AppTheme.space5),
              _ListHeading('Trip history'),
              const SizedBox(height: AppTheme.space2),
              FutureBuilder<PageResult<Trip>>(
                future: _drivenHistory,
                builder: (context, snap) {
                  if (snap.connectionState != ConnectionState.done) return const LoadingView();
                  if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
                  final past = snap.data!.items.where((t) => t.status == 'COMPLETED' || t.status == 'CANCELLED').toList();
                  if (past.isEmpty) return const _EmptyCard(icon: Icons.history_rounded, text: 'No completed or cancelled trips yet.');
                  return Column(children: past.map((t) => _tripTile(t)).toList());
                },
              ),
            ]),
          ),
        ]),
      ),
    );
  }

  Widget _bookingList(Future<List<MyBooking>> future, String empty) {
    return FutureBuilder<List<MyBooking>>(
      future: future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) return const LoadingView();
        if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
        final items = snap.data!;
        if (items.isEmpty) return _EmptyCard(icon: Icons.confirmation_number_outlined, text: empty);
        return Column(
          children: items
              .map((b) => Padding(
                    padding: const EdgeInsets.only(bottom: AppTheme.space3),
                    child: TripCard(
                      trip: b.trip,
                      badge: StatusChip(_liveStatus(b.trip) ?? b.booking.status),
                      extra: '${_passengerNote(b)}${b.booking.seats} seat(s) · ${Fmt.money(b.booking.totalAmount)}'
                          '${b.canReview ? ' · Tap to rate your driver' : ''}',
                      onTap: () => context.push('/bookings/${b.booking.id}').then((_) => _load()),
                    ),
                  ))
              .toList(),
        );
      },
    );
  }

  Widget _tripList(Future<List<Trip>> future, String empty) {
    return FutureBuilder<List<Trip>>(
      future: future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) return const LoadingView();
        if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
        if (snap.data!.isEmpty) return _EmptyCard(icon: Icons.directions_car_outlined, text: empty);
        return Column(children: snap.data!.map(_tripTile).toList());
      },
    );
  }

  Widget _tripTile(Trip t) => Padding(
        padding: const EdgeInsets.only(bottom: AppTheme.space3),
        child: TripCard(
          trip: t,
          showDriver: false,
          badge: StatusChip(_liveStatus(t) ?? t.status),
          extra: _liveStatus(t) == 'NOT_STARTED'
              ? 'Departure time has passed. Open the trip to Start it, or Cancel it if it isn\'t happening.'
              : null,
          onTap: () => context.push('/trips/${t.id}').then((_) => _load()),
        ),
      );

  /// What is really happening now: a published trip past its departure time was never started;
  /// a trip in progress is on the way. null means "use the normal status".
  static String? _liveStatus(Trip t) {
    if (t.status == 'IN_PROGRESS') return 'ON_THE_WAY';
    if (t.status == 'PUBLISHED' && t.departureAt.isBefore(DateTime.now())) return 'NOT_STARTED';
    return null;
  }

  static String _passengerNote(MyBooking b) => switch (_liveStatus(b.trip)) {
        'NOT_STARTED' when b.booking.status == 'ACCEPTED' => 'Departure time passed · waiting for the driver to start · ',
        'NOT_STARTED' => 'Departure time passed · ',
        'ON_THE_WAY' => 'Trip in progress · ',
        _ => '',
      };
}

// =====================================================================================
// Driver: seat requests for a trip
// =====================================================================================

class _ListHeading extends StatelessWidget {
  const _ListHeading(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.only(left: AppTheme.space1, bottom: AppTheme.space2),
      child: Text(text.toUpperCase(),
          style: theme.textTheme.labelMedium
              ?.copyWith(color: theme.colorScheme.onSurfaceVariant, fontWeight: FontWeight.w700, letterSpacing: 0.8)),
    );
  }
}

/// One repeat ride on the driver tab: route, days and time, how many days are published, and Stop.
class _SeriesCard extends StatelessWidget {
  const _SeriesCard({required this.series, required this.onStop});

  final TripSeries series;
  final VoidCallback onStop;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final s = series;
    final parts = s.departureTime.split(':');
    final time = TimeOfDay(hour: int.parse(parts[0]), minute: int.parse(parts[1])).format(context);
    return Card(
      margin: const EdgeInsets.only(bottom: AppTheme.space3),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space2, AppTheme.space3),
        child: Row(children: [
          const IconChip(Icons.repeat_rounded),
          const SizedBox(width: AppTheme.space3),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('${s.origin.short} → ${s.destination.short}',
                  style: theme.textTheme.titleSmall, maxLines: 1, overflow: TextOverflow.ellipsis),
              const SizedBox(height: 2),
              Text('${daysLabel(s.days)} · $time · until ${Fmt.date(s.endDate)}',
                  style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
              Text('${s.upcomingTrips} upcoming day${s.upcomingTrips == 1 ? '' : 's'} published',
                  style: theme.textTheme.bodySmall?.copyWith(color: scheme.primary)),
            ]),
          ),
          TextButton(onPressed: onStop, child: const Text('Stop')),
        ]),
      ),
    );
  }
}

class _EmptyCard extends StatelessWidget {
  const _EmptyCard({required this.icon, required this.text});

  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space4),
        child: Row(children: [
          IconChip(icon),
          const SizedBox(width: AppTheme.space3),
          Expanded(
            child: Text(text, style: theme.textTheme.bodyMedium?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
          ),
        ]),
      ),
    );
  }
}

class TripRequestsScreen extends ConsumerStatefulWidget {
  const TripRequestsScreen({super.key, required this.tripId});

  final String tripId;

  @override
  ConsumerState<TripRequestsScreen> createState() => _TripRequestsScreenState();
}

class _TripRequestsScreenState extends ConsumerState<TripRequestsScreen> {
  late Future<List<Booking>> _future;
  String? _busyId;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() => setState(() { _future = ref.read(apiProvider).tripBookings(widget.tripId); });

  Future<void> _act(Booking b, String action) async {
    String? reason;
    if (action == 'reject' || action == 'cancel') {
      reason = await askText(context, action == 'reject' ? 'Decline request' : 'Cancel this booking',
          hint: 'Optional message for the passenger');
      if (reason == null) return;
    }
    setState(() => _busyId = b.id);
    try {
      await ref.read(apiProvider).bookingAction(b.id, action, reason: reason);
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busyId = null);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Seat requests')),
      body: FutureBuilder<List<Booking>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final all = snap.data!;
          if (all.isEmpty) {
            return const EmptyView(
                icon: Icons.event_seat_outlined, title: 'No requests yet', message: 'You will be notified when someone requests a seat.');
          }
          final order = {'PENDING': 0, 'ACCEPTED': 1, 'COMPLETED': 2, 'REJECTED': 3, 'CANCELLED': 4};
          all.sort((a, b) => (order[a.status] ?? 9).compareTo(order[b.status] ?? 9));
          final pending = all.where((b) => b.status == 'PENDING').toList();
          final confirmed = all.where((b) => b.status == 'ACCEPTED').toList();
          final earlier = all.where((b) => b.status != 'PENDING' && b.status != 'ACCEPTED').toList();
          Widget card(Booking b) =>
              _SeatRequestCard(booking: b, busy: _busyId == b.id, onAction: (action) => _act(b, action));
          return RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, AppTheme.space5),
              children: [
                if (pending.isNotEmpty) ...[
                  SectionTitle('Waiting for your answer (${pending.length})'),
                  for (final b in pending) ...[card(b), const SizedBox(height: AppTheme.space3)],
                ],
                if (confirmed.isNotEmpty) ...[
                  SectionTitle('Confirmed (${confirmed.length})'),
                  for (final b in confirmed) ...[card(b), const SizedBox(height: AppTheme.space3)],
                ],
                if (earlier.isNotEmpty) ...[
                  const SectionTitle('Earlier'),
                  for (final b in earlier) ...[card(b), const SizedBox(height: AppTheme.space3)],
                ],
              ],
            ),
          );
        },
      ),
    );
  }
}

/// One passenger's seat request: who, where from/to, seats and fare, then Accept / Decline.
class _SeatRequestCard extends StatelessWidget {
  const _SeatRequestCard({required this.booking, required this.busy, required this.onAction});

  final Booking booking;
  final bool busy;

  /// 'accept', 'reject' or 'cancel'.
  final void Function(String action) onAction;

  @override
  Widget build(BuildContext context) {
    final b = booking;
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final name = userSummaryName(b.passenger);
    final pending = b.status == 'PENDING';
    return Card(
      clipBehavior: Clip.antiAlias,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppTheme.cardRadius),
        side: BorderSide(
          color: pending ? BrandConfig.accent.withValues(alpha: 0.6) : scheme.outlineVariant,
          width: pending ? 1.5 : 1,
        ),
      ),
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space4),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // Passenger
            Row(
              children: [
                UserAvatar(name: name, photoUrl: b.passenger?.photoUrl, radius: 24),
                const SizedBox(width: AppTheme.space3),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        name,
                        style: theme.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                      ),
                      const SizedBox(height: 2),
                      RatingBadge(rating: b.passenger?.ratingAvg ?? 0, count: b.passenger?.ratingCount ?? 0),
                    ],
                  ),
                ),
                StatusChip(b.status),
              ],
            ),
            const SizedBox(height: AppTheme.space4),

            // Route
            Container(
              padding: const EdgeInsets.all(AppTheme.space3),
              decoration: BoxDecoration(
                color: scheme.surfaceContainerHighest.withValues(alpha: 0.5),
                borderRadius: BorderRadius.circular(AppTheme.radius),
              ),
              child: Column(
                children: [
                  _RouteStop(
                    icon: Icons.trip_origin_rounded,
                    color: BrandConfig.success,
                    label: 'PICKUP',
                    address: b.pickup.address,
                  ),
                  Padding(
                    padding: const EdgeInsets.only(left: 9),
                    child: Align(
                      alignment: Alignment.centerLeft,
                      child: Container(width: 2, height: 14, color: scheme.outlineVariant),
                    ),
                  ),
                  _RouteStop(
                    icon: Icons.location_on_rounded,
                    color: BrandConfig.danger,
                    label: 'DROP-OFF',
                    address: b.dropoff.address,
                  ),
                ],
              ),
            ),
            const SizedBox(height: AppTheme.space3),

            // Seats, payment and fare
            Row(
              children: [
                _Pill(icon: Icons.event_seat_outlined, text: '${b.seats} seat${b.seats == 1 ? '' : 's'}'),
                if (b.paymentStatus != null) ...[
                  const SizedBox(width: AppTheme.space2),
                  Flexible(
                    child: _Pill(icon: Icons.payments_outlined, text: Fmt.status(b.paymentStatus!)),
                  ),
                ],
                const Spacer(),
                Text(
                  Fmt.money(b.totalAmount),
                  style: theme.textTheme.titleLarge?.copyWith(fontWeight: FontWeight.w800, color: scheme.primary),
                ),
              ],
            ),

            // Passenger's note
            if (b.message != null && b.message!.trim().isNotEmpty) ...[
              const SizedBox(height: AppTheme.space3),
              Container(
                width: double.infinity,
                padding: const EdgeInsets.all(AppTheme.space3),
                decoration: BoxDecoration(
                  color: scheme.primaryContainer.withValues(alpha: 0.35),
                  borderRadius: const BorderRadius.only(
                    topRight: Radius.circular(AppTheme.radius),
                    bottomLeft: Radius.circular(AppTheme.radius),
                    bottomRight: Radius.circular(AppTheme.radius),
                  ),
                ),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Icon(Icons.format_quote_rounded, size: 18, color: scheme.primary),
                    const SizedBox(width: AppTheme.space2),
                    Expanded(child: Text(b.message!, style: theme.textTheme.bodyMedium)),
                  ],
                ),
              ),
            ],

            // Accept / Decline, or cancel a confirmed booking
            if (pending) ...[
              const SizedBox(height: AppTheme.space4),
              Row(
                children: [
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: busy ? null : () => onAction('reject'),
                      icon: const Icon(Icons.close_rounded),
                      label: const Text('Decline'),
                      style: OutlinedButton.styleFrom(
                        foregroundColor: BrandConfig.danger,
                        side: BorderSide(color: BrandConfig.danger.withValues(alpha: 0.5)),
                        minimumSize: const Size.fromHeight(48),
                      ),
                    ),
                  ),
                  const SizedBox(width: AppTheme.space3),
                  Expanded(
                    child: FilledButton.icon(
                      onPressed: busy ? null : () => onAction('accept'),
                      icon: busy
                          ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                          : const Icon(Icons.check_rounded),
                      label: const Text('Accept'),
                      style: FilledButton.styleFrom(
                        backgroundColor: BrandConfig.success,
                        foregroundColor: Colors.white,
                        minimumSize: const Size.fromHeight(48),
                      ),
                    ),
                  ),
                ],
              ),
            ],
            if (b.status == 'ACCEPTED') ...[
              const SizedBox(height: AppTheme.space4),
              OutlinedButton.icon(
                onPressed: busy ? null : () => onAction('cancel'),
                icon: const Icon(Icons.event_busy_outlined),
                label: const Text('Cancel booking'),
                style: OutlinedButton.styleFrom(minimumSize: const Size.fromHeight(44)),
              ),
            ],

            // Chat and profile
            if (b.isActive || b.passenger != null) ...[
              const SizedBox(height: AppTheme.space2),
              Divider(height: AppTheme.space4, color: scheme.outlineVariant),
              Row(
                children: [
                  if (b.isActive)
                    Expanded(
                      child: TextButton.icon(
                        onPressed: () => context.push('/chat/${b.id}', extra: name),
                        icon: const Icon(Icons.chat_bubble_outline_rounded, size: 20),
                        label: const Text('Chat'),
                      ),
                    ),
                  if (b.passenger != null)
                    Expanded(
                      child: TextButton.icon(
                        onPressed: () => context.push('/users/${b.passenger!.id}'),
                        icon: const Icon(Icons.person_outline_rounded, size: 20),
                        label: const Text('View profile'),
                      ),
                    ),
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _RouteStop extends StatelessWidget {
  const _RouteStop({required this.icon, required this.color, required this.label, required this.address});

  final IconData icon;
  final Color color;
  final String label;
  final String address;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Icon(icon, size: 20, color: color),
        const SizedBox(width: AppTheme.space3),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                label,
                style: theme.textTheme.labelSmall?.copyWith(
                  color: theme.colorScheme.onSurfaceVariant,
                  letterSpacing: 0.8,
                  fontWeight: FontWeight.w600,
                ),
              ),
              const SizedBox(height: 2),
              Text(
                address,
                style: theme.textTheme.bodyMedium?.copyWith(fontWeight: FontWeight.w500),
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _Pill extends StatelessWidget {
  const _Pill({required this.icon, required this.text});

  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
      decoration: BoxDecoration(
        color: scheme.surfaceContainerHighest.withValues(alpha: 0.6),
        borderRadius: BorderRadius.circular(999),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 16, color: scheme.onSurfaceVariant),
          const SizedBox(width: 6),
          Flexible(
            child: Text(
              text,
              style: Theme.of(context).textTheme.labelMedium?.copyWith(fontWeight: FontWeight.w600),
              overflow: TextOverflow.ellipsis,
            ),
          ),
        ],
      ),
    );
  }
}
