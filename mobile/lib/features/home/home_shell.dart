import 'dart:async';

import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:geolocator/geolocator.dart';
import 'package:go_router/go_router.dart';

import '../../core/location/locate.dart';
import '../../core/providers.dart';
import '../../core/push/push_service.dart';
import '../../shared/notification_route.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/illustrations.dart';
import '../../shared/widgets.dart';
import '../legal/legal.dart';
import '../search/search_screens.dart';
import '../trips/trip_widgets.dart';
import 'women_widgets.dart';
import '../rides/ride_request_screens.dart';

/// Bottom navigation: Home, My trips, Chats, Profile. Also refreshes the unread badge on real-time events.
class HomeShell extends ConsumerStatefulWidget {
  const HomeShell({super.key, required this.shell});

  final StatefulNavigationShell shell;

  @override
  ConsumerState<HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends ConsumerState<HomeShell> {
  StreamSubscription<Map<String, dynamic>>? _sub;
  StreamSubscription<RemoteMessage>? _pushTapSub;

  /// The push that launched the app is handled once per app start, not every time the shell is rebuilt.
  static bool _launchPushHandled = false;

  @override
  void initState() {
    super.initState();
    _sub = ref.read(realtimeProvider).notifications.listen((n) {
      ref.invalidate(unreadCountProvider);
      if (!mounted || n['title'] == null) return;
      final type = n['type'] as String?;
      final data = n['data'] is Map ? Map<String, dynamic>.from(n['data'] as Map) : <String, dynamic>{};
      // A new seat request gets a "View" button that opens Accept / Decline for that trip.
      final route = type == 'BOOKING_REQUESTED' ? notificationRoute(type, data) : null;
      showMessage(context, '${n['title']}: ${n['body'] ?? ''}',
          actionLabel: route == null ? null : 'View', onAction: route == null ? null : () => context.push(route));
    });
    _listenForPushTaps();
  }

  /// Tapping a seat-request push notification (app in background or closed) opens Accept / Decline.
  void _listenForPushTaps() {
    if (kIsWeb || !FirebaseSetup.ready) return;
    _pushTapSub = FirebaseMessaging.onMessageOpenedApp.listen(_openPush);
    if (!_launchPushHandled) {
      _launchPushHandled = true;
      FirebaseMessaging.instance.getInitialMessage().then((m) {
        if (m != null) _openPush(m);
      }).catchError((_) {});
    }
  }

  void _openPush(RemoteMessage m) {
    final type = m.data['type'] as String?;
    if (type != 'BOOKING_REQUESTED' || !mounted) return;
    final route = notificationRoute(type, m.data);
    if (route == null) return;
    final id = m.data['notificationId'] as String?;
    if (id != null) {
      ref.read(apiProvider).markNotificationRead(id).then((_) => ref.invalidate(unreadCountProvider)).catchError((_) {});
    }
    context.push(route);
  }

  @override
  void dispose() {
    _sub?.cancel();
    _pushTapSub?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    // Accounts that have not accepted the current terms must do so before using the app.
    final needsTerms = ref.watch(sessionProvider.select((s) => s.me != null && !s.me!.termsAccepted));
    if (needsTerms) return const AcceptTermsScreen();
    return Scaffold(
      body: widget.shell,
      bottomNavigationBar: DecoratedBox(
        // A thin line instead of a shadow keeps the bar light.
        decoration: BoxDecoration(
          border: Border(top: BorderSide(color: Theme.of(context).colorScheme.outlineVariant)),
        ),
        child: NavigationBar(
          selectedIndex: widget.shell.currentIndex,
          onDestinationSelected: (i) {
            widget.shell.goBranch(i, initialLocation: i == widget.shell.currentIndex);
            ref.read(tabVisitProvider.notifier).visited();
            ref.invalidate(unreadCountProvider);
          },
          destinations: [
            const NavigationDestination(icon: Icon(Icons.search_outlined), selectedIcon: Icon(Icons.search), label: 'Find'),
            const NavigationDestination(icon: Icon(Icons.route_outlined), selectedIcon: Icon(Icons.route), label: 'My trips'),
            const NavigationDestination(
              icon: Icon(Icons.chat_bubble_outline),
              selectedIcon: Icon(Icons.chat_bubble),
              label: 'Chats',
            ),
            NavigationDestination(
              icon: const _ProfileTabIcon(selected: false),
              selectedIcon: const _ProfileTabIcon(selected: true),
              label: 'Profile',
            ),
          ],
        ),
      ),
    );
  }
}

/// The Profile tab shows the user's own photo (initials when there is none); a ring marks the selected tab.
class _ProfileTabIcon extends ConsumerWidget {
  const _ProfileTabIcon({required this.selected});

  final bool selected;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final me = ref.watch(sessionProvider).me;
    final scheme = Theme.of(context).colorScheme;
    if (me == null) return Icon(selected ? Icons.account_circle : Icons.account_circle_outlined);
    return Container(
      padding: const EdgeInsets.all(2),
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        border: Border.all(color: selected ? scheme.primary : scheme.outlineVariant, width: selected ? 2 : 1),
      ),
      child: UserAvatar(
        // Keyed by the photo address so a new photo replaces the old one straight away.
        key: ValueKey(me.photoUrl),
        name: me.fullName,
        photoUrl: me.photoUrl,
        radius: 12,
      ),
    );
  }
}

class HomeScreen extends ConsumerStatefulWidget {
  const HomeScreen({super.key});

  @override
  ConsumerState<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends ConsumerState<HomeScreen> {
  GeoLocation? _from;
  GeoLocation? _to;
  DateTime _date = DateTime.now();
  int _seats = 1;
  Future<List<NearbyTrip>>? _nearby;
  String? _locationNote;

  /// "Women only" tab: shown to women; usable once an admin has verified her.
  bool _womenOnly = false;

  bool _fabExtended = true;

  /// The wide button is shown only at the top of a list that fits on screen, where it can't cover a
  /// card; while scrolling, or when content reaches under it, it shrinks to a round "+".
  void _updateFab(ScrollMetrics m) {
    if (m.axis != Axis.vertical) return;
    final extended = m.pixels <= 8 && m.maxScrollExtent <= 8;
    if (extended != _fabExtended) setState(() => _fabExtended = extended);
  }

  void _setWomenOnly(bool on, Me? me) {
    if (on && !(me?.women.verified ?? false)) {
      _askToVerify(me);
      return;
    }
    setState(() => _womenOnly = on);
    _loadNearby();
  }

  void _askToVerify(Me? me) {
    showModalBottomSheet<void>(
      context: context,
      showDragHandle: true,
      isScrollControlled: true,
      backgroundColor: Theme.of(context).colorScheme.surfaceContainerLowest,
      builder: (ctx) => WomenIntroSheet(
        status: me?.women.status,
        rejectionReason: me?.women.rejectionReason,
        onVerify: () {
          Navigator.pop(ctx);
          context.push('/women-verification');
        },
      ),
    );
  }

  @override
  void initState() {
    super.initState();
    _loadNearby();
  }

  Future<Position?> _position() async {
    try {
      if (!await Geolocator.isLocationServiceEnabled()) return null;
      var perm = await Geolocator.checkPermission();
      if (perm == LocationPermission.denied) perm = await Geolocator.requestPermission();
      if (perm == LocationPermission.denied || perm == LocationPermission.deniedForever) return null;
      return await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(accuracy: LocationAccuracy.medium, timeLimit: Duration(seconds: 10)),
      );
    } catch (_) {
      return null;
    }
  }

  void _loadNearby() {
    setState(() {
      _nearby = () async {
        final pos = await _position();
        if (pos == null) {
          _locationNote = 'Turn on location to see rides starting near you.';
          return <NearbyTrip>[];
        }
        _locationNote = null;
        return ref.read(apiProvider).nearbyTrips(pos.latitude, pos.longitude, womenOnly: _womenOnly);
      }();
    });
  }

  Future<void> _useMyLocation() async {
    if (mounted) showMessage(context, 'Finding your location…');
    MyLocation loc;
    try {
      loc = await locateMe();
    } catch (_) {
      if (mounted) {
        showMessage(context, 'Location is unavailable. Tap "Leaving from" to choose it on the map.', error: true);
      }
      return;
    }
    // A guess from the internet connection can be in another town: let the user place it on the map instead.
    if (loc.isApproximate) {
      if (!mounted) return;
      showMessage(
        context,
        'This device only knows your approximate location (${loc.accuracyText}). '
        'Opening the map so you can put the pin on your exact spot.',
        error: true,
      );
      await _pick(true);
      return;
    }
    String address = 'Current location';
    try {
      final place = await ref.read(apiProvider).reverseGeocode(loc.lat, loc.lng);
      if (place != null) address = place.displayName;
    } catch (_) {}
    if (mounted) setState(() => _from = GeoLocation(address: address, lat: loc.lat, lng: loc.lng));
  }

  Future<void> _pick(bool from) async {
    final loc = await context.push<GeoLocation>('/pick-location', extra: from ? 'Pickup location' : 'Destination');
    if (loc != null) setState(() => from ? _from = loc : _to = loc);
  }

  void _search() {
    if (_from == null || _to == null) {
      showMessage(context, 'Choose pickup and destination', error: true);
      return;
    }
    context.push(
      '/search',
      extra: SearchQuery(from: _from!, to: _to!, date: _date, seats: _seats, womenOnly: _womenOnly),
    );
  }

  @override
  Widget build(BuildContext context) {
    final me = ref.watch(sessionProvider).me;
    final unread = ref.watch(unreadCountProvider).value ?? 0;
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final firstName = me == null ? '' : me.fullName.split(' ').first;
    // Women see the "All rides / Women only" cards on the header, which makes the header taller.
    final showWomen = me != null && me.isFemale;
    // The header gradient continues seamlessly into the band behind the search card.
    final headerMid = Color.lerp(scheme.primary, Colors.black, 0.06)!;
    return Scaffold(
      // Full "Offer a ride" button only when it covers nothing; otherwise a round "+".
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => context.push('/trips/new'),
        tooltip: 'Offer a ride',
        isExtended: _fabExtended,
        extendedPadding: const EdgeInsetsDirectional.only(start: 16, end: 20),
        icon: const Icon(Icons.add_road_rounded),
        label: const Text('Offer a ride'),
      ),
      body: NotificationListener<ScrollMetricsNotification>(
        onNotification: (n) {
          _updateFab(n.metrics);
          return false;
        },
        child: NotificationListener<ScrollUpdateNotification>(
          onNotification: (n) {
            _updateFab(n.metrics);
            return false;
          },
          child: RefreshIndicator(
            onRefresh: () async => _loadNearby(),
            child: ListView(
              padding: const EdgeInsets.only(bottom: 104),
              children: [
                // ---- branded header. It grows with its content (status bar, font size, women cards), and
                // the search card overlaps only a coloured band below it, so nothing can ever be covered.
                Column(
                  children: [
                    Container(
                      width: double.infinity,
                      decoration: BoxDecoration(
                        gradient: LinearGradient(
                          colors: [scheme.primary, headerMid],
                          begin: Alignment.topCenter,
                          end: Alignment.bottomCenter,
                        ),
                      ),
                      // Faint dashed route and a small car behind the greeting, as on the website banner.
                      child: Stack(children: [
                        const Positioned.fill(
                          child: IgnorePointer(child: ExcludeSemantics(child: CustomPaint(painter: HeaderRoutePainter()))),
                        ),
                        Positioned(
                          right: AppTheme.space5,
                          bottom: AppTheme.space1,
                          child: IgnorePointer(
                            child: ExcludeSemantics(
                              child: Icon(Icons.directions_car_filled_rounded,
                                  size: 30, color: const Color(0xFFFCD34D).withValues(alpha: 0.85)),
                            ),
                          ),
                        ),
                        Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          SafeArea(
                            bottom: false,
                            child: Padding(
                              padding: const EdgeInsets.fromLTRB(AppTheme.space5, AppTheme.space3, AppTheme.space3, 0),
                              child: Row(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Expanded(
                                    child: Column(
                                      crossAxisAlignment: CrossAxisAlignment.start,
                                      children: [
                                        Text(
                                          firstName.isEmpty ? 'Hello' : 'Hi, $firstName',
                                          style: theme.textTheme.titleMedium?.copyWith(
                                            color: scheme.onPrimary.withValues(alpha: 0.85),
                                          ),
                                        ),
                                        const SizedBox(height: 4),
                                        Text(
                                          'Where are you going?',
                                          style: theme.textTheme.titleLarge?.copyWith(color: scheme.onPrimary),
                                        ),
                                      ],
                                    ),
                                  ),
                                  IconButton(
                                    tooltip: 'Notifications',
                                    onPressed: () async {
                                      await context.push('/notifications');
                                      ref.invalidate(unreadCountProvider);
                                    },
                                    icon: Badge(
                                      isLabelVisible: unread > 0,
                                      label: Text('$unread'),
                                      child: Icon(Icons.notifications_none_rounded, color: scheme.onPrimary, size: 24),
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                          if (showWomen)
                            Padding(
                              padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space4, AppTheme.space4, 0),
                              child: RideTypeCards(
                                womenOnly: _womenOnly,
                                locked: !me.women.verified,
                                onChanged: (v) => _setWomenOnly(v, me),
                              ),
                            ),
                          const SizedBox(height: AppTheme.space5),
                        ],
                      ),
                      ]),
                    ),
                    Stack(
                      children: [
                        // Coloured band behind the top of the search card, with the rounded bottom edge.
                        Positioned(
                          top: 0,
                          left: 0,
                          right: 0,
                          height: 56,
                          child: Container(
                            decoration: BoxDecoration(
                              gradient: LinearGradient(
                                colors: [headerMid, Color.lerp(scheme.primary, Colors.black, 0.12)!],
                                begin: Alignment.topCenter,
                                end: Alignment.bottomCenter,
                              ),
                              borderRadius: const BorderRadius.vertical(bottom: Radius.circular(20)),
                            ),
                          ),
                        ),
                        Padding(
                          padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, 0),
                          child: Container(
                            decoration: BoxDecoration(
                              color: scheme.surfaceContainerLowest,
                              borderRadius: BorderRadius.circular(AppTheme.cardRadius),
                              border: Border.all(color: scheme.outlineVariant),
                              boxShadow: BrandConfig.softShadow,
                            ),
                            child: Padding(
                              padding: const EdgeInsets.fromLTRB(
                                AppTheme.space2,
                                AppTheme.space1,
                                AppTheme.space2,
                                AppTheme.space3,
                              ),
                              child: Column(
                                children: [
                                  Row(
                                    children: [
                                      Expanded(
                                        child: Column(
                                          children: [
                                            _LocationField(
                                              icon: Icons.trip_origin_rounded,
                                              label: 'Leaving from',
                                              value: _from?.address,
                                              onTap: () => _pick(true),
                                              trailing: IconButton(
                                                tooltip: 'Use my location',
                                                icon: Icon(Icons.my_location_rounded, color: scheme.primary),
                                                onPressed: _useMyLocation,
                                              ),
                                            ),
                                            const Divider(indent: 48),
                                            _LocationField(
                                              icon: Icons.location_on_rounded,
                                              label: 'Going to',
                                              value: _to?.address,
                                              onTap: () => _pick(false),
                                            ),
                                          ],
                                        ),
                                      ),
                                      Padding(
                                        padding: const EdgeInsets.only(left: 4),
                                        child: IconButton.filledTonal(
                                          tooltip: 'Swap pickup and destination',
                                          visualDensity: VisualDensity.compact,
                                          onPressed: (_from == null && _to == null)
                                              ? null
                                              : () => setState(() {
                                                  final tmp = _from;
                                                  _from = _to;
                                                  _to = tmp;
                                                }),
                                          icon: const Icon(Icons.swap_vert_rounded),
                                        ),
                                      ),
                                    ],
                                  ),
                                  const SizedBox(height: AppTheme.space2),
                                  Row(
                                    children: [
                                      Expanded(
                                        child: _Pill(
                                          icon: Icons.calendar_today_rounded,
                                          label: Fmt.date(_date),
                                          onTap: () async {
                                            final d = await showDatePicker(
                                              context: context,
                                              initialDate: _date,
                                              firstDate: DateTime.now(),
                                              lastDate: DateTime.now().add(const Duration(days: 90)),
                                            );
                                            if (d != null) setState(() => _date = d);
                                          },
                                        ),
                                      ),
                                      const SizedBox(width: AppTheme.space2),
                                      Container(
                                        decoration: BoxDecoration(
                                          color: scheme.surfaceContainerLow,
                                          borderRadius: BorderRadius.circular(AppTheme.radius),
                                        ),
                                        child: Row(
                                          children: [
                                            IconButton(
                                              tooltip: 'Fewer seats',
                                              visualDensity: VisualDensity.compact,
                                              onPressed: _seats > 1 ? () => setState(() => _seats--) : null,
                                              icon: const Icon(Icons.remove_rounded),
                                            ),
                                            Icon(Icons.person_rounded, size: 18, color: scheme.primary),
                                            Text(' $_seats', style: theme.textTheme.titleSmall),
                                            IconButton(
                                              tooltip: 'More seats',
                                              visualDensity: VisualDensity.compact,
                                              onPressed: _seats < 6 ? () => setState(() => _seats++) : null,
                                              icon: const Icon(Icons.add_rounded),
                                            ),
                                          ],
                                        ),
                                      ),
                                    ],
                                  ),
                                  const SizedBox(height: AppTheme.space3),
                                  FilledButton.icon(
                                    onPressed: _search,
                                    icon: const Icon(Icons.search_rounded),
                                    label: const Text('Search rides'),
                                  ),
                                ],
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),
                  ],
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space4, AppTheme.space4, 0),
                  child: _RideRequestBanner(
                    onPost: () => context.push(
                      '/ride-requests/new',
                      extra: RideRequestDraft(from: _from, to: _to, date: _date, seats: _seats, womenOnly: _womenOnly),
                    ),
                    onMine: () => context.push('/ride-requests'),
                  ),
                ),
                SectionTitle(_womenOnly ? 'Women-only rides near you' : 'Rides starting near you'),
                FutureBuilder<List<NearbyTrip>>(
                  future: _nearby,
                  builder: (context, snap) {
                    if (snap.connectionState != ConnectionState.done) {
                      return const Padding(padding: EdgeInsets.all(AppTheme.space5), child: LoadingView());
                    }
                    if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _loadNearby);
                    final items = snap.data ?? [];
                    if (items.isEmpty) {
                      return Padding(
                        padding: const EdgeInsets.symmetric(horizontal: AppTheme.space4),
                        child: Card(
                          child: Padding(
                            padding: const EdgeInsets.all(AppTheme.space4),
                            child: Row(
                              children: [
                                IconChip(_locationNote != null ? Icons.location_off_outlined : Icons.near_me_outlined),
                                const SizedBox(width: AppTheme.space3),
                                Expanded(
                                  child: Text(
                                    _locationNote ??
                                        (_womenOnly
                                            ? 'No women-only rides starting near you in the next 24 hours.'
                                            : 'No rides starting near you in the next 24 hours.'),
                                    style: theme.textTheme.bodyMedium?.copyWith(color: scheme.onSurfaceVariant),
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                      );
                    }
                    return Column(
                      children: items
                          .map(
                            (n) => Padding(
                              padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space3),
                              child: TripCard(
                                trip: n.trip,
                                extra: '${Fmt.distance(n.distanceFromYouM)} from you',
                                onTap: () => context.push('/trips/${n.trip.id}'),
                              ),
                            ),
                          )
                          .toList(),
                    );
                  },
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// "Can't find a ride? Post a request": passengers tell drivers where and when they need to go.
class _RideRequestBanner extends StatelessWidget {
  const _RideRequestBanner({required this.onPost, required this.onMine});

  final VoidCallback onPost;
  final VoidCallback onMine;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    return Container(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          colors: [BrandConfig.accent.withValues(alpha: 0.22), BrandConfig.accent.withValues(alpha: 0.08)],
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
        ),
        borderRadius: BorderRadius.circular(AppTheme.cardRadius),
        border: Border.all(color: BrandConfig.accent.withValues(alpha: 0.45)),
      ),
      padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space2, AppTheme.space3),
      child: Row(
        children: [
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(color: BrandConfig.accent, borderRadius: BorderRadius.circular(12)),
            child: const Icon(Icons.campaign_rounded, color: BrandConfig.onAccent, size: 22),
          ),
          const SizedBox(width: AppTheme.space3),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Can\'t find a ride?', style: theme.textTheme.titleSmall),
                const SizedBox(height: 2),
                Text(
                  'Post a request. Drivers going your way can invite you.',
                  style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant),
                ),
                const SizedBox(height: 4),
                Wrap(spacing: AppTheme.space4, children: [
                  GestureDetector(
                    onTap: onMine,
                    child: Text('My requests', style: theme.textTheme.labelLarge?.copyWith(color: scheme.primary)),
                  ),
                  // Regular journeys: seats are requested automatically on matching rides.
                  GestureDetector(
                    onTap: () => context.push('/saved-routes'),
                    child: Text('Daily routes', style: theme.textTheme.labelLarge?.copyWith(color: scheme.primary)),
                  ),
                ]),
              ],
            ),
          ),
          FilledButton(
            onPressed: onPost,
            style: FilledButton.styleFrom(
              backgroundColor: BrandConfig.onAccent,
              foregroundColor: Colors.white,
              minimumSize: const Size(0, 38),
              padding: const EdgeInsets.symmetric(horizontal: 14),
            ),
            child: const Text('Post'),
          ),
        ],
      ),
    );
  }
}

class _LocationField extends StatelessWidget {
  const _LocationField({
    required this.icon,
    required this.label,
    required this.value,
    required this.onTap,
    this.trailing,
  });

  final IconData icon;
  final String label;
  final String? value;
  final VoidCallback onTap;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return ListTile(
      contentPadding: const EdgeInsets.symmetric(horizontal: AppTheme.space2),
      dense: true,
      visualDensity: const VisualDensity(vertical: -1),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(AppTheme.radius)),
      leading: Icon(icon, color: theme.colorScheme.primary),
      title: Text(
        value ?? label,
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
        style: value == null
            ? theme.textTheme.bodyLarge?.copyWith(color: theme.colorScheme.onSurfaceVariant)
            : theme.textTheme.titleSmall,
      ),
      subtitle: value == null ? null : Text(label, style: theme.textTheme.bodySmall),
      trailing: trailing,
      onTap: onTap,
    );
  }
}

/// Rounded tappable chip-like field (date picker on the search card).
class _Pill extends StatelessWidget {
  const _Pill({required this.icon, required this.label, required this.onTap});

  final IconData icon;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Material(
      color: scheme.surfaceContainerLow,
      borderRadius: BorderRadius.circular(AppTheme.radius),
      child: InkWell(
        borderRadius: BorderRadius.circular(AppTheme.radius),
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: AppTheme.space3, vertical: 10),
          child: Row(
            children: [
              Icon(icon, size: 18, color: scheme.primary),
              const SizedBox(width: AppTheme.space2),
              Expanded(
                child: Text(label, style: Theme.of(context).textTheme.titleSmall, overflow: TextOverflow.ellipsis),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
