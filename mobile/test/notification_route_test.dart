import 'package:carpooling_app/shared/notification_route.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('a new seat request opens Accept / Decline for that trip', () {
    expect(notificationRoute('BOOKING_REQUESTED', {'tripId': 't1', 'bookingId': 'b1'}), '/trips/t1/requests');
  });

  test('other notifications keep their screens', () {
    expect(notificationRoute('BOOKING_ACCEPTED', {'tripId': 't1', 'bookingId': 'b1'}), '/bookings/b1');
    expect(notificationRoute('TRIP_UPDATED', {'tripId': 't1'}), '/trips/t1');
    expect(notificationRoute('RIDE_INVITE', {'tripId': 't1'}), '/ride-requests');
    expect(notificationRoute('VERIFICATION_UPDATE', {'kind': 'VEHICLE'}), '/vehicles');
    expect(notificationRoute('VERIFICATION_UPDATE', {}), '/driver/verification');
    expect(notificationRoute('X', {'kind': 'PLAN'}), '/driver/plan');
    expect(notificationRoute('X', {'kind': 'REFERRAL'}), '/refer');
    expect(notificationRoute('X', {}), isNull);
  });
}
