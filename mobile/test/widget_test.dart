import 'package:carpooling_app/app.dart';
import 'package:carpooling_app/core/location/locate.dart';
import 'package:carpooling_app/core/providers.dart';
import 'package:carpooling_app/data/models.dart';
import 'package:carpooling_app/features/auth/phone_otp.dart';
import 'package:carpooling_app/shared/format.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('navigation by login state', () {
    test('logged-out users leave the splash screen for onboarding', () {
      expect(sessionRedirect(SessionStatus.loggedOut, '/splash'), '/onboarding');
    });
    test('logged-in users leave the splash screen for home', () {
      expect(sessionRedirect(SessionStatus.loggedIn, '/splash'), '/home');
    });
    test('while the session is being checked, stay on splash', () {
      expect(sessionRedirect(SessionStatus.unknown, '/splash'), isNull);
      expect(sessionRedirect(SessionStatus.unknown, '/home'), '/splash');
    });
    test('private screens need a login; login screens are skipped when logged in', () {
      expect(sessionRedirect(SessionStatus.loggedOut, '/home'), '/onboarding');
      expect(sessionRedirect(SessionStatus.loggedOut, '/login'), isNull);
      expect(sessionRedirect(SessionStatus.loggedIn, '/login'), '/home');
      expect(sessionRedirect(SessionStatus.loggedIn, '/trips/abc'), isNull);
    });
  });

  group('phone numbers', () {
    test('10-digit Indian numbers get +91', () {
      expect(normalizePhone('98765 43210'), '+919876543210');
      expect(normalizePhone('+91 98765-43210'), '+919876543210');
    });

    test('validation', () {
      expect(validatePhone('9876543210'), isNull);
      expect(validatePhone('12345'), isNotNull);
    });
  });

  test('password rules match the backend', () {
    expect(validatePassword('short1'), isNotNull);
    expect(validatePassword('onlyletters'), isNotNull);
    expect(validatePassword('letters123'), isNull);
  });

  group('formatting', () {
    test('distance', () {
      expect(Fmt.distance(850), '850 m');
      expect(Fmt.distance(1500), '1.5 km');
      expect(Fmt.distance(25000), '25 km');
      expect(Fmt.distance(null), '—');
    });

    test('duration', () {
      expect(Fmt.duration(600), '10 min');
      expect(Fmt.duration(5400), '1 h 30 min');
    });
  });

  test('trip JSON parses, including road vs straight-line route', () {
    final trip = Trip.fromJson({
      'id': 't1',
      'driver': {'id': 'd1', 'fullName': 'Asha K', 'ratingAvg': 4.5, 'ratingCount': 3, 'verifiedDriver': true},
      'vehicle': null,
      'origin': {'address': 'MG Road, Bengaluru', 'lat': 12.97, 'lng': 77.6},
      'destination': {'address': 'Mysuru Palace, Mysuru', 'lat': 12.3, 'lng': 76.65},
      'stops': [],
      'departureAt': '2026-12-01T03:30:00Z',
      'seatsTotal': 3,
      'seatsAvailable': 2,
      'pricePerSeat': 350,
      'currency': 'INR',
      'preferences': {'musicAllowed': true},
      'status': 'PUBLISHED',
      'routeDistanceM': 145000,
      'routeDurationS': 10800,
      'routeSource': 'OSRM',
    });
    expect(trip.title, 'MG Road → Mysuru Palace');
    expect(trip.isRoadRoute, isTrue);
    expect(trip.driver.verifiedDriver, isTrue);
    expect(trip.preferences.musicAllowed, isTrue);
  });

  test('women-only status: unverified unless the admin approved', () {
    expect(WomenStatus.fromJson(null).verified, isFalse);
    final pending = WomenStatus.fromJson({'status': 'PENDING', 'verified': false, 'femalePassengersOnly': false});
    expect(pending.verified, isFalse);
    final ok = WomenStatus.fromJson({'status': 'APPROVED', 'verified': true, 'femalePassengersOnly': true});
    expect(ok.verified, isTrue);
    expect(ok.femalePassengersOnly, isTrue);
  });

  test('ride request with a pending driver invite parses', () {
    final r = RideRequest.fromJson({
      'id': 'r1',
      'origin': {'address': 'Koramangala, Bengaluru', 'lat': 12.94, 'lng': 77.62},
      'destination': {'address': 'Bommanahalli', 'lat': 12.88, 'lng': 77.65},
      'earliestDeparture': '2026-12-01T03:00:00Z',
      'latestDeparture': '2026-12-01T04:30:00Z',
      'seats': 2,
      'womenOnly': false,
      'status': 'ACTIVE',
      'matchingTrips': 1,
      'invites': [
        {'id': 'i1', 'rideRequestId': 'r1', 'status': 'PENDING', 'message': 'Hop in'}
      ],
    });
    expect(r.isActive, isTrue);
    expect(r.pendingInvites.single.message, 'Hop in');
    expect(r.latestDeparture.difference(r.earliestDeparture).inMinutes, 90);
  });

  test('location accuracy: GPS is exact, a browser guess is approximate', () {
    const gps = MyLocation(12.68, 78.62, 12);
    expect(gps.isApproximate, isFalse);
    expect(gps.zoom, 17);
    const guess = MyLocation(10.8, 78.7, 25000);
    expect(guess.isApproximate, isTrue);
    expect(guess.accuracyText, '±25 km');
    expect(guess.zoom, 10);
  });

  test('log-in field accepts a mobile number or an email', () {
    expect(validatePhoneOrEmail('9876543210'), isNull);
    expect(validatePhoneOrEmail('gowtham@example.com'), isNull);
    expect(validatePhoneOrEmail('gowtham@example'), isNotNull);
    expect(validatePhoneOrEmail('12345'), isNotNull);
  });

  test('repeat days read naturally', () {
    expect(daysLabel([1, 2, 3, 4, 5]), 'Mon–Fri');
    expect(daysLabel([1, 2, 3, 4, 5, 6, 7]), 'Every day');
    expect(daysLabel([6, 7]), 'Weekends');
    expect(daysLabel([5, 1, 3]), 'Mon, Wed, Fri');
  });
}
