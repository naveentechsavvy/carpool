import 'dart:async';

import 'package:geolocator/geolocator.dart';

/// Result of [locateMe]. [accuracyM] is the radius in metres the device is ~68% sure about.
class MyLocation {
  const MyLocation(this.lat, this.lng, this.accuracyM);

  final double lat;
  final double lng;
  final double accuracyM;

  /// Phones with GPS give 5–30 m. Laptops/desktops in a browser have no GPS and guess from Wi-Fi or
  /// the internet connection, often several kilometres off (sometimes another town).
  bool get isApproximate => accuracyM > 300;

  /// "±40 m", "±2.5 km".
  String get accuracyText =>
      accuracyM < 1000 ? '±${accuracyM.round()} m' : '±${(accuracyM / 1000).toStringAsFixed(accuracyM < 10000 ? 1 : 0)} km';

  /// A map zoom that shows the whole uncertainty circle.
  double get zoom => switch (accuracyM) {
        <= 50 => 17,
        <= 150 => 16,
        <= 400 => 15,
        <= 1500 => 14,
        <= 4000 => 13,
        <= 10000 => 12,
        _ => 10,
      };
}

enum LocateError { serviceOff, denied, unavailable }

class LocateException implements Exception {
  const LocateException(this.error);

  final LocateError error;
}

/// Gets the user's position as precisely as the device allows: takes the first fix, then keeps
/// listening for up to [maxWait] for a more accurate one (GPS often needs a few seconds), stopping
/// early once it is better than [goodEnoughM].
Future<MyLocation> locateMe({Duration maxWait = const Duration(seconds: 8), double goodEnoughM = 30}) async {
  if (!await Geolocator.isLocationServiceEnabled()) throw const LocateException(LocateError.serviceOff);
  var perm = await Geolocator.checkPermission();
  if (perm == LocationPermission.denied) perm = await Geolocator.requestPermission();
  if (perm == LocationPermission.denied || perm == LocationPermission.deniedForever) {
    throw const LocateException(LocateError.denied);
  }

  const settings = LocationSettings(accuracy: LocationAccuracy.best);
  Position? best;
  try {
    best = await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(accuracy: LocationAccuracy.best, timeLimit: Duration(seconds: 15)));
  } catch (_) {
    // Fall through to the stream below.
  }
  if (best == null || best.accuracy > goodEnoughM) {
    final done = Completer<void>();
    StreamSubscription<Position>? sub;
    sub = Geolocator.getPositionStream(locationSettings: settings).listen((p) {
      if (best == null || p.accuracy < best!.accuracy) best = p;
      if (p.accuracy <= goodEnoughM && !done.isCompleted) done.complete();
    }, onError: (_) {
      if (!done.isCompleted) done.complete();
    });
    await Future.any([done.future, Future<void>.delayed(maxWait)]);
    await sub.cancel();
  }
  final p = best;
  if (p == null) throw const LocateException(LocateError.unavailable);
  return MyLocation(p.latitude, p.longitude, p.accuracy);
}
