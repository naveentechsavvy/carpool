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
import '../rides/ride_request_screens.dart';

class SearchQuery {
  const SearchQuery(
      {required this.from, required this.to, required this.date, required this.seats, this.womenOnly = false});

  final GeoLocation from;
  final GeoLocation to;
  final DateTime date;
  final int seats;

  /// Women-only section: only rides from verified women drivers that accept women.
  final bool womenOnly;
}

/// Results from the PostGIS route matching. The search radius can be widened if nothing matches.
class SearchResultsScreen extends ConsumerStatefulWidget {
  const SearchResultsScreen({super.key, required this.query});

  final SearchQuery query;

  @override
  ConsumerState<SearchResultsScreen> createState() => _SearchResultsScreenState();
}

class _SearchResultsScreenState extends ConsumerState<SearchResultsScreen> {
  static const _radii = [1000, 3000, 5000, 10000, 20000];
  int _radius = 3000;
  final List<TripMatch> _items = [];
  int _page = 0;
  bool _hasMore = true;
  bool _loading = false;
  Object? _error;
  RouteEstimate? _estimate;
  List<TripMatch> _otherDays = [];

  /// null = all rides, or CAR / BIKE.
  String? _kind;

  /// Bike rides where the rider carries a spare helmet.
  bool _helmet = false;

  @override
  void initState() {
    super.initState();
    _reload();
    ref.read(apiProvider).estimate(widget.query.from, widget.query.to).then((e) {
      if (mounted) setState(() => _estimate = e);
    }).catchError((_) {});
  }

  /// Nothing on the chosen date: rides on the same route in the next 30 days (for example a ride at
  /// 12:30 AM belongs to the next day, which is easy to miss).
  Future<void> _loadOtherDays() async {
    try {
      final res = await ref.read(apiProvider).searchTrips(
          pickup: widget.query.from,
          dropoff: widget.query.to,
          seats: widget.query.seats,
          radiusM: _radius,
          womenOnly: widget.query.womenOnly,
          vehicle: _kind,
          helmet: _helmet);
      if (mounted && _items.isEmpty) {
        final items = res.items.toList()..sort((a, b) => a.trip.departureAt.compareTo(b.trip.departureAt));
        setState(() => _otherDays = items);
      }
    } catch (_) {
      // Only a suggestion; the empty state still works without it.
    }
  }

  Future<void> _reload() async {
    setState(() {
      _otherDays = [];
      _items.clear();
      _page = 0;
      _hasMore = true;
      _error = null;
    });
    await _loadMore();
  }

  Future<void> _loadMore() async {
    if (_loading || !_hasMore) return;
    setState(() => _loading = true);
    try {
      final res = await ref.read(apiProvider).searchTrips(
          pickup: widget.query.from,
          dropoff: widget.query.to,
          date: widget.query.date,
          seats: widget.query.seats,
          radiusM: _radius,
          womenOnly: widget.query.womenOnly,
          vehicle: _kind,
          helmet: _helmet,
          page: _page);
      setState(() {
        _items.addAll(res.items);
        _hasMore = res.hasMore;
        _page++;
      });
      if (_page == 1 && res.items.isEmpty) _loadOtherDays();
    } catch (e) {
      setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final q = widget.query;
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(
        title: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('${q.from.short} → ${q.to.short}', overflow: TextOverflow.ellipsis),
          Text('${q.womenOnly ? 'Women only · ' : ''}${Fmt.date(q.date)} · ${q.seats} seat${q.seats > 1 ? 's' : ''}',
              style: theme.textTheme.bodySmall),
        ]),
      ),
      body: Column(children: [
        if (_estimate != null)
          Padding(
            padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, 0),
            child: Text(
              _estimate!.roadDistanceM != null
                  ? 'Your journey: about ${Fmt.distance(_estimate!.roadDistanceM)} by road, ${Fmt.duration(_estimate!.roadDurationS)} driving'
                  : 'Your journey: ${Fmt.distance(_estimate!.straightLineDistanceM)} straight-line distance',
              style: theme.textTheme.bodySmall,
            ),
          ),
        _kindFilter(theme),
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: AppTheme.space4, vertical: AppTheme.space2),
          child: Row(children: [
            Text('Pickup within ', style: theme.textTheme.bodySmall),
            for (final r in _radii)
              Padding(
                padding: const EdgeInsets.only(right: AppTheme.space2),
                child: ChoiceChip(
                  label: Text(Fmt.distance(r)),
                  selected: _radius == r,
                  onSelected: (_) {
                    setState(() => _radius = r);
                    _reload();
                  },
                ),
              ),
          ]),
        ),
        Expanded(child: _body()),
      ]),
    );
  }

  /// All · Car · Bike, plus "Spare helmet" for bikes.
  Widget _kindFilter(ThemeData theme) {
    Widget chip(String? kind, IconData? icon, String label) => Padding(
          padding: const EdgeInsets.only(right: AppTheme.space2),
          child: ChoiceChip(
            avatar: icon == null ? null : Icon(icon, size: 18),
            label: Text(label),
            selected: _kind == kind,
            onSelected: (_) {
              setState(() {
                _kind = kind;
                if (kind != 'BIKE') _helmet = false;
              });
              _reload();
            },
          ),
        );
    return SingleChildScrollView(
      scrollDirection: Axis.horizontal,
      padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, 0),
      child: Row(children: [
        chip(null, null, 'All rides'),
        chip('CAR', Icons.directions_car_rounded, 'Car'),
        chip('BIKE', Icons.two_wheeler_rounded, 'Bike'),
        if (_kind == 'BIKE')
          FilterChip(
            avatar: const Icon(Icons.sports_motorsports_rounded, size: 18),
            label: const Text('Spare helmet'),
            selected: _helmet,
            onSelected: (v) {
              setState(() => _helmet = v);
              _reload();
            },
          ),
      ]),
    );
  }

  Widget _body() {
    if (_items.isEmpty && _loading) return const LoadingView();
    if (_items.isEmpty && _error != null) return ErrorView(error: _error!, onRetry: _reload);
    if (_items.isEmpty && _otherDays.isNotEmpty) return _otherDaysView();
    if (_items.isEmpty) {
      return EmptyView(
        icon: Icons.search_off,
        title: 'No rides found',
        message: 'No driver passes near both of your points on this date. Post a ride request and drivers going '
            'your way can invite you, or try a wider pickup distance.',
        action: Column(mainAxisSize: MainAxisSize.min, children: [
          FilledButton.icon(
            onPressed: () => context.push('/ride-requests/new',
                extra: RideRequestDraft(
                    from: widget.query.from,
                    to: widget.query.to,
                    date: widget.query.date,
                    seats: widget.query.seats,
                    womenOnly: widget.query.womenOnly)),
            icon: const Icon(Icons.campaign_rounded, size: 18),
            label: const Text('Post a ride request'),
          ),
          if (_radius < 20000) ...[
            const SizedBox(height: AppTheme.space2),
            OutlinedButton(
                onPressed: () {
                  setState(() => _radius = _radii.firstWhere((r) => r > _radius));
                  _reload();
                },
                child: const Text('Search a wider area')),
          ],
        ]),
      );
    }
    return NotificationListener<ScrollNotification>(
      onNotification: (n) {
        if (n.metrics.pixels > n.metrics.maxScrollExtent - 300) _loadMore();
        return false;
      },
      child: ListView.separated(
        padding: const EdgeInsets.all(AppTheme.space4),
        itemCount: _items.length + (_hasMore ? 1 : 0),
        separatorBuilder: (_, _) => const SizedBox(height: AppTheme.space3),
        itemBuilder: (context, i) {
          if (i >= _items.length) return const Padding(padding: EdgeInsets.all(16), child: LoadingView());
          final m = _items[i];
          final segment = m.segmentDistanceM == null
              ? 'Pickup ${Fmt.distance(m.pickupDistanceFromRouteM)} from route'
              : 'Your part ≈ ${Fmt.distance(m.segmentDistanceM)}${m.segmentDurationS == null ? '' : ', ${Fmt.duration(m.segmentDurationS)}'} · pickup ${Fmt.distance(m.pickupDistanceFromRouteM)} from route';
          return TripCard(
            trip: m.trip,
            extra: segment,
            onTap: () => context.push('/trips/${m.trip.id}', extra: m),
          );
        },
      ),
    );
  }

  Widget _otherDaysView() {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final q = widget.query;
    return ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
      Container(
        padding: const EdgeInsets.all(AppTheme.space4),
        decoration: BoxDecoration(
          color: BrandConfig.warning.withValues(alpha: 0.08),
          borderRadius: BorderRadius.circular(AppTheme.cardRadius),
          border: Border.all(color: BrandConfig.warning.withValues(alpha: 0.3)),
        ),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            const Icon(Icons.event_busy_rounded, color: BrandConfig.warning),
            const SizedBox(width: AppTheme.space2),
            Expanded(child: Text('No rides on ${Fmt.date(q.date)}', style: theme.textTheme.titleSmall)),
          ]),
          const SizedBox(height: AppTheme.space2),
          Text(
            'But ${_otherDays.length} ride${_otherDays.length > 1 ? 's go' : ' goes'} your way on other days. '
            'Tip: a ride at 12:30 AM counts as the next day.',
            style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant),
          ),
          const SizedBox(height: AppTheme.space3),
          SizedBox(
            width: double.infinity,
            child: OutlinedButton.icon(
              onPressed: () => context.push('/ride-requests/new',
                  extra: RideRequestDraft(
                      from: q.from, to: q.to, date: q.date, seats: q.seats, womenOnly: q.womenOnly)),
              icon: const Icon(Icons.campaign_rounded, size: 18),
              label: Text('Post a ride request for ${Fmt.date(q.date)}'),
            ),
          ),
        ]),
      ),
      const SectionTitle('Going your way on other days'),
      for (final m in _otherDays)
        Padding(
          padding: const EdgeInsets.only(bottom: AppTheme.space3),
          child: TripCard(
            trip: m.trip,
            extra: '${_dayLabel(m.trip.departureAt)} · pickup ${Fmt.distance(m.pickupDistanceFromRouteM)} from route',
            onTap: () => context.push('/trips/${m.trip.id}', extra: m),
          ),
        ),
    ]);
  }

  /// "Tomorrow", "Today" or the date, relative to the day the passenger searched for.
  String _dayLabel(DateTime d) {
    final today = DateTime.now();
    bool same(DateTime a, DateTime b) => a.year == b.year && a.month == b.month && a.day == b.day;
    if (same(d, today)) return 'Today';
    if (same(d, today.add(const Duration(days: 1)))) return 'Tomorrow';
    return Fmt.date(d);
  }
}
