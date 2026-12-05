import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import '../../core/location/locate.dart';
import 'package:latlong2/latlong.dart';

import '../../core/maps/map_tiles.dart';
import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/widgets.dart';

/// Choose a place by searching (OpenStreetMap / Nominatim through the backend) or by moving the
/// map under the centre pin. The address under the pin updates live. Returns a [GeoLocation].
class LocationPickerScreen extends ConsumerStatefulWidget {
  const LocationPickerScreen({super.key, required this.title});

  final String title;

  @override
  ConsumerState<LocationPickerScreen> createState() => _LocationPickerScreenState();
}

class _LocationPickerScreenState extends ConsumerState<LocationPickerScreen> {
  final _map = MapController();
  final _query = TextEditingController();
  final _focus = FocusNode();
  Timer? _searchDebounce;
  Timer? _reverseDebounce;
  List<Place> _results = [];
  String? _noResultsFor;
  bool _searching = false;

  /// Address of the point under the pin (null while looking it up).
  String? _address;
  bool _resolving = false;
  bool _moving = false;
  int _reverseRequest = 0;

  LatLng? _me;
  double? _meAccuracy;
  bool _locating = false;

  static const _fallbackCenter = LatLng(12.9716, 77.5946); // Bengaluru, until we know where the user is

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _resolveCenter();
      _goToMyLocation(silent: true);
    });
  }

  @override
  void dispose() {
    _searchDebounce?.cancel();
    _reverseDebounce?.cancel();
    _query.dispose();
    _focus.dispose();
    super.dispose();
  }

  Future<void> _goToMyLocation({bool silent = false}) async {
    setState(() => _locating = true);
    try {
      final loc = await locateMe();
      if (!mounted) return;
      setState(() {
        _me = LatLng(loc.lat, loc.lng);
        _meAccuracy = loc.accuracyM;
      });
      // A rough fix is shown zoomed out with its circle, so nobody mistakes it for an exact spot.
      _moveTo(_me!, loc.zoom);
      _resolveCenter();
    } on LocateException catch (e) {
      if (!silent && mounted) {
        showMessage(
            context,
            switch (e.error) {
              LocateError.serviceOff => 'Location is turned off on this device. Turn it on, or move the map to your spot.',
              LocateError.denied => 'Location access is blocked. Allow it in the browser/phone settings, or move the map.',
              LocateError.unavailable => 'Could not get your location. Move the map to your spot.',
            },
            error: true);
      }
    } catch (_) {
      if (!silent && mounted) showMessage(context, 'Could not get your location. Move the map to your spot.', error: true);
    } finally {
      if (mounted) setState(() => _locating = false);
    }
  }

  LatLng get _center => _map.camera.center;

  void _moveTo(LatLng p, double zoom) => _map.move(p, zoom);

  void _onMapEvent(MapEvent e) {
    if (e is MapEventMoveStart) {
      setState(() => _moving = true);
    } else if (e is MapEventMoveEnd || e is MapEventFlingAnimationEnd || e is MapEventDoubleTapZoomEnd) {
      setState(() => _moving = false);
      _reverseDebounce?.cancel();
      _reverseDebounce = Timer(const Duration(milliseconds: 500), _resolveCenter);
    }
  }

  /// Looks up the address of the point under the pin (latest request wins).
  Future<void> _resolveCenter() async {
    final c = _center;
    final request = ++_reverseRequest;
    setState(() {
      _resolving = true;
      _address = null;
    });
    String text = '${c.latitude.toStringAsFixed(5)}, ${c.longitude.toStringAsFixed(5)}';
    try {
      final place = await ref.read(apiProvider).reverseGeocode(c.latitude, c.longitude);
      if (place != null) text = place.displayName;
    } catch (_) {
      // Coordinates alone are still a valid location.
    }
    if (!mounted || request != _reverseRequest) return;
    setState(() {
      _address = text;
      _resolving = false;
    });
  }

  void _onQuery(String q) {
    _searchDebounce?.cancel();
    if (q.trim().length < 2) {
      setState(() {
        _results = [];
        _noResultsFor = null;
      });
      return;
    }
    _searchDebounce = Timer(const Duration(milliseconds: 350), () async {
      setState(() => _searching = true);
      try {
        // Results near the area the map shows rank higher.
        final c = _center;
        final r = await ref.read(apiProvider).searchPlaces(q.trim(), lat: c.latitude, lng: c.longitude);
        if (mounted && _query.text.trim() == q.trim()) {
          setState(() {
            _results = r;
            _noResultsFor = r.isEmpty ? q.trim() : null;
          });
        }
      } catch (e) {
        if (mounted) showError(context, e);
      } finally {
        if (mounted) setState(() => _searching = false);
      }
    });
  }

  static IconData _kindIcon(String? kind) => switch (kind) {
        'airport' => Icons.flight_rounded,
        'train' => Icons.train_rounded,
        'bus' => Icons.directions_bus_rounded,
        'fallback' => Icons.pin_drop_outlined,
        'city' || 'town' || 'village' || 'district' || 'county' || 'state' => Icons.location_city_rounded,
        'street' => Icons.add_road_rounded,
        'area' || 'locality' => Icons.holiday_village_outlined,
        _ => Icons.place_outlined,
      };

  void _pickResult(Place p) {
    _focus.unfocus();
    if (p.kind == 'fallback') {
      // The landmark isn't on the map: open the town close enough to find the spot, and say so.
      final searched = _query.text.trim();
      setState(() {
        _noResultsFor = null;
        _results = [];
        _query.text = p.displayName.split(',').first;
      });
      _moveTo(LatLng(p.lat, p.lng), 15);
      showMessage(context,
          '"$searched" isn\'t on the map yet. Drag the map so the pin sits on the exact spot, then confirm.');
      return;
    }
    setState(() {
      _noResultsFor = null;
      _results = [];
      _query.text = p.displayName.split(',').first;
      _address = p.displayName;
      _resolving = false;
      _reverseRequest++; // ignore any lookup still in flight
    });
    // A whole city opens zoomed out; a specific place zooms in.
    _moveTo(LatLng(p.lat, p.lng), p.kind == 'city' || p.kind == 'county' || p.kind == 'state' ? 12 : 16);
  }

  void _confirm() {
    final c = _center;
    Navigator.pop(context,
        GeoLocation(address: _address ?? '${c.latitude.toStringAsFixed(5)}, ${c.longitude.toStringAsFixed(5)}',
            lat: c.latitude, lng: c.longitude));
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    return Scaffold(
      body: Stack(children: [
        FlutterMap(
          mapController: _map,
          options: MapOptions(
            initialCenter: _fallbackCenter,
            initialZoom: 13,
            onMapEvent: _onMapEvent,
            onTap: (_, _) => _focus.unfocus(),
          ),
          children: [
            const AppTileLayer(),
            if (_me != null)
              CircleLayer(circles: [
                if ((_meAccuracy ?? 0) > 0)
                  CircleMarker(
                    point: _me!,
                    radius: _meAccuracy!,
                    useRadiusInMeter: true,
                    color: BrandConfig.primary.withValues(alpha: 0.12),
                    borderColor: BrandConfig.primary.withValues(alpha: 0.35),
                    borderStrokeWidth: 1,
                  ),
                CircleMarker(point: _me!, radius: 8, color: BrandConfig.primary, borderColor: Colors.white, borderStrokeWidth: 3),
              ]),
            const AppMapAttribution(),
          ],
        ),

        // Centre pin (lifts while the map moves).
        IgnorePointer(
          child: Center(
            child: AnimatedSlide(
              duration: const Duration(milliseconds: 150),
              offset: Offset(0, _moving ? -0.75 : -0.5),
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                Container(
                  padding: const EdgeInsets.all(6),
                  decoration: BoxDecoration(
                    color: scheme.primary,
                    shape: BoxShape.circle,
                    boxShadow: const [BoxShadow(color: Colors.black26, blurRadius: 8, offset: Offset(0, 3))],
                  ),
                  child: Icon(Icons.place_rounded, color: scheme.onPrimary, size: 26),
                ),
                Container(width: 3, height: 14, color: scheme.primary),
                Container(
                  width: _moving ? 6 : 10,
                  height: 4,
                  decoration: BoxDecoration(color: Colors.black26, borderRadius: BorderRadius.circular(4)),
                ),
              ]),
            ),
          ),
        ),

        // Top: back button + search box + results.
        SafeArea(
          child: Padding(
            padding: const EdgeInsets.all(AppTheme.space3),
            child: Column(children: [
              Material(
                elevation: 1,
                shadowColor: Colors.black12,
                borderRadius: BorderRadius.circular(AppTheme.cardRadius),
                color: scheme.surfaceContainerLowest,
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  Row(children: [
                    IconButton(tooltip: 'Back', icon: const Icon(Icons.arrow_back), onPressed: () => Navigator.pop(context)),
                    Expanded(
                      child: TextField(
                        controller: _query,
                        focusNode: _focus,
                        onChanged: _onQuery,
                        textInputAction: TextInputAction.search,
                        decoration: InputDecoration(
                          hintText: widget.title == 'Choose location' ? 'Search a place or address' : 'Search: ${widget.title}',
                          border: InputBorder.none,
                          enabledBorder: InputBorder.none,
                          focusedBorder: InputBorder.none,
                          filled: false,
                        ),
                      ),
                    ),
                    if (_searching)
                      const Padding(
                          padding: EdgeInsets.all(12),
                          child: SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)))
                    else if (_query.text.isNotEmpty)
                      IconButton(
                          tooltip: 'Clear',
                          icon: const Icon(Icons.close),
                          onPressed: () => setState(() {
                                _query.clear();
                                _results = [];
                              })),
                  ]),
                  if (_results.isNotEmpty) ...[
                    const Divider(),
                    ConstrainedBox(
                      constraints: const BoxConstraints(maxHeight: 320),
                      child: ListView.separated(
                        shrinkWrap: true,
                        padding: const EdgeInsets.symmetric(vertical: 4),
                        itemCount: _results.length,
                        separatorBuilder: (_, _) => const Divider(indent: 56),
                        itemBuilder: (_, i) {
                          final p = _results[i];
                          final parts = p.displayName.split(',');
                          final popular = p.isPopular;
                          return ListTile(
                            leading: IconChip(_kindIcon(p.kind), size: 34,
                                color: popular ? BrandConfig.onAccent : null),
                            title: Row(children: [
                              Flexible(
                                  child: Text(parts.first.trim(),
                                      style: theme.textTheme.titleSmall, overflow: TextOverflow.ellipsis)),
                              if (popular) ...[
                                const SizedBox(width: 6),
                                Container(
                                  padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
                                  decoration: BoxDecoration(
                                      color: BrandConfig.accent.withValues(alpha: 0.35),
                                      borderRadius: BorderRadius.circular(999)),
                                  child: Text('Popular',
                                      style: theme.textTheme.labelSmall?.copyWith(fontWeight: FontWeight.w700)),
                                ),
                              ],
                            ]),
                            subtitle: p.kind == 'fallback'
                                ? Text('This place isn\'t on the map yet. Tap to open ${parts.first.trim()} and '
                                    'move the pin to the exact spot.',
                                    maxLines: 2,
                                    overflow: TextOverflow.ellipsis,
                                    style: theme.textTheme.bodySmall?.copyWith(color: BrandConfig.warning))
                                : Text(parts.skip(1).join(',').trim(), maxLines: 1, overflow: TextOverflow.ellipsis),
                            onTap: () => _pickResult(p),
                          );
                        },
                      ),
                    ),
                  ] else if (_noResultsFor != null && !_searching) ...[
                    const Divider(),
                    Padding(
                      padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, AppTheme.space3),
                      child: Row(children: [
                        Icon(Icons.search_off_rounded, color: scheme.outline),
                        const SizedBox(width: AppTheme.space3),
                        Expanded(
                          child: Text('No places found for "$_noResultsFor". Try a nearby town, landmark or '
                              'area name, or move the map and drop the pin.',
                              style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
                        ),
                      ]),
                    ),
                  ],
                ]),
              ),
            ]),
          ),
        ),

        // Bottom: my-location button + address card + confirm.
        Positioned(
          left: AppTheme.space3,
          right: AppTheme.space3,
          bottom: AppTheme.space3,
          child: SafeArea(
            top: false,
            child: Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
              FloatingActionButton.small(
                heroTag: 'myloc',
                tooltip: 'My location',
                onPressed: _locating ? null : _goToMyLocation,
                child: _locating
                    ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                    : const Icon(Icons.my_location_rounded),
              ),
              const SizedBox(height: AppTheme.space3),
              if (_locating)
                _LocationNote(
                  icon: Icons.gps_not_fixed_rounded,
                  text: 'Finding your exact location…',
                  color: scheme.primary,
                )
              else if (_me != null && (_meAccuracy ?? 0) > 300)
                _LocationNote(
                  icon: Icons.gps_off_rounded,
                  color: BrandConfig.warning,
                  text: 'Approximate location (${MyLocation(0, 0, _meAccuracy!).accuracyText}). This device has no GPS fix, '
                      'so it guessed from your internet connection. Move the map so the pin is on your exact spot.',
                ),
              Material(
                elevation: 1,
                shadowColor: Colors.black12,
                borderRadius: BorderRadius.circular(AppTheme.cardRadius),
                color: scheme.surfaceContainerLowest,
                child: Padding(
                  padding: const EdgeInsets.all(AppTheme.space4),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(widget.title.toUpperCase(),
                        style: theme.textTheme.labelSmall?.copyWith(
                            color: scheme.onSurfaceVariant, fontWeight: FontWeight.w700, letterSpacing: 0.8)),
                    const SizedBox(height: AppTheme.space2),
                    Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      const IconChip(Icons.place_rounded, size: 36),
                      const SizedBox(width: AppTheme.space3),
                      Expanded(
                        child: _resolving || _moving
                            ? Padding(
                                padding: const EdgeInsets.only(top: 8),
                                child: Text(_moving ? 'Move the map to place the pin…' : 'Finding address…',
                                    style: theme.textTheme.bodyMedium?.copyWith(color: scheme.onSurfaceVariant)),
                              )
                            : Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                                Text((_address ?? '').split(',').first.trim(),
                                    style: theme.textTheme.titleSmall, maxLines: 1, overflow: TextOverflow.ellipsis),
                                Text((_address ?? '').split(',').skip(1).join(',').trim(),
                                    style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant),
                                    maxLines: 2,
                                    overflow: TextOverflow.ellipsis),
                              ]),
                      ),
                    ]),
                    const SizedBox(height: AppTheme.space4),
                    FilledButton(
                      onPressed: _resolving || _moving ? null : _confirm,
                      child: const Text('Confirm this location'),
                    ),
                  ]),
                ),
              ),
            ]),
          ),
        ),
      ]),
    );
  }
}

/// A small notice above the address card (finding location / location is only approximate).
class _LocationNote extends StatelessWidget {
  const _LocationNote({required this.icon, required this.text, required this.color});

  final IconData icon;
  final String text;
  final Color color;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Container(
      width: double.infinity,
      margin: const EdgeInsets.only(bottom: AppTheme.space2),
      padding: const EdgeInsets.all(AppTheme.space3),
      decoration: BoxDecoration(
        color: Color.alphaBlend(color.withValues(alpha: 0.1), theme.colorScheme.surfaceContainerLowest),
        borderRadius: BorderRadius.circular(AppTheme.radius),
        border: Border.all(color: color.withValues(alpha: 0.35)),
      ),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Icon(icon, size: 18, color: color),
        const SizedBox(width: AppTheme.space2),
        Expanded(child: Text(text, style: theme.textTheme.bodySmall)),
      ]),
    );
  }
}
