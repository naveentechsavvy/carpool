import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';

import '../../core/maps/map_tiles.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';

/// Compact trip summary used in search results, nearby lists and "My trips".
class TripCard extends StatelessWidget {
  const TripCard({super.key, required this.trip, this.onTap, this.extra, this.showDriver = true, this.badge});

  final Trip trip;
  final VoidCallback? onTap;
  final String? extra;
  final bool showDriver;
  final Widget? badge;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    return Card(
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space4, AppTheme.space4, AppTheme.space3),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                Icon(Icons.schedule_rounded, size: 16, color: scheme.onSurfaceVariant),
                const SizedBox(width: 6),
                Expanded(
                  child: Text(Fmt.dateTime(trip.departureAt),
                      style: theme.textTheme.labelLarge?.copyWith(color: scheme.onSurfaceVariant)),
                ),
                badge ?? PricePill(amount: trip.pricePerSeat),
              ]),
              const SizedBox(height: AppTheme.space3),
              RouteSummary(
                from: trip.origin.address,
                to: trip.destination.address,
                fromTime: Fmt.time(trip.departureAt),
                toTime: trip.estimatedArrivalAt == null ? null : '~${Fmt.time(trip.estimatedArrivalAt)}',
              ),
              if (extra != null) ...[
                const SizedBox(height: AppTheme.space3),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                  decoration: BoxDecoration(
                    color: scheme.primaryContainer.withValues(alpha: 0.5),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Text(extra!, style: theme.textTheme.labelMedium?.copyWith(color: scheme.onPrimaryContainer)),
                ),
              ],
            ]),
          ),
          const Divider(),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: AppTheme.space4, vertical: AppTheme.space3),
            child: Row(children: [
              if (showDriver) ...[
                UserAvatar(name: trip.driver.fullName, photoUrl: trip.driver.photoUrl, radius: 16),
                const SizedBox(width: AppTheme.space2),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Row(children: [
                      Flexible(
                          child: Text(trip.driver.fullName, style: theme.textTheme.titleSmall, overflow: TextOverflow.ellipsis)),
                      if (trip.driver.verifiedDriver) ...[const SizedBox(width: 4), const VerifiedBadge(label: '')],
                    ]),
                    RatingBadge(rating: trip.driver.ratingAvg, count: trip.driver.ratingCount),
                  ]),
                ),
              ] else
                const Spacer(),
              if (trip.preferences.womenOnly) ...[
                const WomenOnlyBadge(compact: true),
                const SizedBox(width: AppTheme.space2),
              ],
              if (trip.vehicle?.isBike == true) ...[
                BikeBadge(helmet: trip.preferences.spareHelmet),
                const SizedBox(width: AppTheme.space2),
              ],
              if (trip.vehicle?.isBike != true)
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                decoration: BoxDecoration(color: scheme.secondaryContainer, borderRadius: BorderRadius.circular(999)),
                child: Row(mainAxisSize: MainAxisSize.min, children: [
                  Icon(Icons.event_seat_rounded, size: 15, color: scheme.onSecondaryContainer),
                  const SizedBox(width: 4),
                  Text('${trip.seatsAvailable}/${trip.seatsTotal} left', style: theme.textTheme.labelMedium),
                ]),
              ),
            ]),
          ),
        ]),
      ),
    );
  }
}

/// Marks a bike ride, with a helmet icon when the rider carries a spare helmet for the passenger.
class BikeBadge extends StatelessWidget {
  const BikeBadge({super.key, this.helmet = false, this.compact = true});

  final bool helmet;
  final bool compact;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final style = Theme.of(context).textTheme.labelMedium?.copyWith(color: scheme.primary, fontWeight: FontWeight.w700);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
      decoration: BoxDecoration(color: scheme.primary.withValues(alpha: 0.1), borderRadius: BorderRadius.circular(999)),
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        Icon(Icons.two_wheeler_rounded, size: 16, color: scheme.primary),
        if (!compact) ...[const SizedBox(width: 3), Text('Bike', style: style)],
        if (helmet) ...[
          const SizedBox(width: 4),
          Icon(Icons.sports_motorsports_rounded, size: 15, color: scheme.primary),
          if (!compact) ...[const SizedBox(width: 3), Text('Spare helmet', style: style)],
        ],
      ]),
    );
  }
}

/// Marks a women-only ride (woman driver, women passengers only).
class WomenOnlyBadge extends StatelessWidget {
  const WomenOnlyBadge({super.key, this.compact = false});

  final bool compact;

  static const color = Color(0xFFB0306A);

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
      decoration: BoxDecoration(color: color.withValues(alpha: 0.1), borderRadius: BorderRadius.circular(999)),
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        const Icon(Icons.female_rounded, size: 15, color: color),
        if (!compact) ...[
          const SizedBox(width: 3),
          Text('Women only',
              style: Theme.of(context).textTheme.labelMedium?.copyWith(color: color, fontWeight: FontWeight.w700)),
        ],
      ]),
    );
  }
}

/// Price highlighted with the brand's yellow accent (dark text for readability).
class PricePill extends StatelessWidget {
  const PricePill({super.key, required this.amount, this.large = false});

  final double amount;
  final bool large;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Container(
      padding: EdgeInsets.symmetric(horizontal: large ? 14 : 12, vertical: large ? 6 : 4),
      decoration: BoxDecoration(color: BrandConfig.accent, borderRadius: BorderRadius.circular(999)),
      child: Text(Fmt.money(amount),
          style: (large ? theme.textTheme.titleLarge : theme.textTheme.titleMedium)
              ?.copyWith(color: BrandConfig.onAccent, fontWeight: FontWeight.w800)),
    );
  }
}

/// OpenStreetMap with the trip's route line and markers for start, stops and destination.
class RouteMap extends StatelessWidget {
  const RouteMap({super.key, required this.trip, required this.route, this.pickup, this.dropoff, this.height = 220,
      this.rounded = true, this.live});

  final Trip trip;
  final List<List<double>> route;
  final GeoLocation? pickup;
  final GeoLocation? dropoff;
  final double height;
  final bool rounded;

  /// The car's live position during the trip, if known.
  final LatLng? live;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final points = route.isNotEmpty
        ? route.map((p) => LatLng(p[0], p[1])).toList()
        : [LatLng(trip.origin.lat, trip.origin.lng), LatLng(trip.destination.lat, trip.destination.lng)];

    // Round dot with a white ring: readable on any map background.
    Marker dot(double lat, double lng, Color color, {double size = 18, IconData? icon}) => Marker(
          point: LatLng(lat, lng),
          width: size + 10,
          height: size + 10,
          child: Container(
            decoration: BoxDecoration(
              color: color,
              shape: BoxShape.circle,
              border: Border.all(color: Colors.white, width: 3),
              boxShadow: const [BoxShadow(color: Colors.black26, blurRadius: 4, offset: Offset(0, 1))],
            ),
            child: icon == null ? null : Icon(icon, color: Colors.white, size: size * 0.7),
          ),
        );

    final map = FlutterMap(
      options: MapOptions(
        initialCameraFit: CameraFit.coordinates(coordinates: points, padding: const EdgeInsets.all(40)),
        interactionOptions: const InteractionOptions(flags: InteractiveFlag.pinchZoom | InteractiveFlag.drag),
      ),
      children: [
        const AppTileLayer(),
        // Casing + line, like navigation apps, so the route stands out.
        PolylineLayer(polylines: [
          Polyline(points: points, strokeWidth: 7, color: Colors.white),
          Polyline(points: points, strokeWidth: 4.5, color: scheme.primary),
        ]),
        MarkerLayer(markers: [
          for (final s in trip.stops) dot(s.lat, s.lng, scheme.tertiary, size: 12),
          dot(trip.origin.lat, trip.origin.lng, scheme.primary, size: 16),
          dot(trip.destination.lat, trip.destination.lng, BrandConfig.danger, size: 22, icon: Icons.flag_rounded),
          if (pickup != null) dot(pickup!.lat, pickup!.lng, BrandConfig.success, size: 22, icon: Icons.person_rounded),
          if (dropoff != null) dot(dropoff!.lat, dropoff!.lng, BrandConfig.warning, size: 22, icon: Icons.person_rounded),
          if (live != null)
            Marker(
              point: live!,
              width: 40,
              height: 40,
              child: Container(
                decoration: BoxDecoration(
                  color: scheme.primary,
                  shape: BoxShape.circle,
                  border: Border.all(color: Colors.white, width: 3),
                  boxShadow: [BoxShadow(color: scheme.primary.withValues(alpha: 0.35), blurRadius: 10, spreadRadius: 4)],
                ),
                child: const Icon(Icons.directions_car_filled_rounded, color: Colors.white, size: 20),
              ),
            ),
        ]),
        const AppMapAttribution(),
      ],
    );
    return SizedBox(
      height: height,
      child: rounded ? ClipRRect(borderRadius: BorderRadius.circular(AppTheme.cardRadius), child: map) : map,
    );
  }
}
