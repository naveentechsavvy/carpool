/// Where tapping a notification takes the user. Shared by the notification list, the live in-app
/// message and phone push notifications so they all open the same screen.
///
/// [data] is the notification's data map (tripId, bookingId, kind...). Returns null when the
/// notification has no screen to open.
String? notificationRoute(String? type, Map<String, dynamic> data) {
  if (data['kind'] == 'PLAN') return '/driver/plan';
  if (data['kind'] == 'REFERRAL') return '/refer';
  if (type == 'RIDE_INVITE') return '/ride-requests';
  // A new seat request goes straight to the driver's Accept / Decline screen for that trip.
  if (type == 'BOOKING_REQUESTED' && data['tripId'] != null) return '/trips/${data['tripId']}/requests';
  if (data['bookingId'] != null) return '/bookings/${data['bookingId']}';
  if (data['tripId'] != null) return '/trips/${data['tripId']}';
  if (type == 'VERIFICATION_UPDATE') return data['kind'] == 'VEHICLE' ? '/vehicles' : '/driver/verification';
  return null;
}
