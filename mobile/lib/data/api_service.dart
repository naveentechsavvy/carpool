import 'package:dio/dio.dart';
import 'package:image_picker/image_picker.dart';

import '../core/api/api_client.dart';
import 'models.dart';

/// Every backend endpoint the app uses, in one typed place.
class ApiService {
  ApiService(this.client);

  final ApiClient client;

  /// Reads the picked file as bytes: works on phones and in the browser (where files have no path).
  static Future<MultipartFile> _multipart(XFile file) async =>
      MultipartFile.fromBytes(await file.readAsBytes(), filename: file.name);

  // ---------------------------------------------------------------- app & auth

  Future<AppSettings> appConfig() async => AppSettings.fromJson(await client.get('/api/v1/app/config'));

  /// Asks the server for a code. The server checks the sending limits; with the "dev" provider it also
  /// makes the code. Returns seconds until a resend is allowed and whether an SMS should go out.
  Future<({int resendAfter, bool sendSms})> sendOtp(String phone, String purpose) async {
    final res = await client.post('/api/v1/auth/otp/send', body: {'phone': phone, 'purpose': purpose}, auth: false);
    return (
      resendAfter: (res['resendAfterSeconds'] as num?)?.toInt() ?? 60,
      sendSms: res['sendSms'] != false,
    );
  }

  Future<Map<String, dynamic>> register({
    required String phone,
    required String fullName,
    String? email,
    required String password,
    String? otpCode,
    String? firebaseIdToken,
    String? gender,
    String? referralCode,
    required bool acceptTerms,
  }) async =>
      await client.post('/api/v1/auth/register', auth: false, body: {
        'acceptTerms': acceptTerms,
        if (referralCode != null && referralCode.trim().isNotEmpty) 'referralCode': referralCode.trim(),
        'phone': phone,
        'fullName': fullName,
        'email': (email == null || email.isEmpty) ? null : email,
        'password': password,
        'otpCode': otpCode,
        'firebaseIdToken': firebaseIdToken,
        'gender': gender,
      }) as Map<String, dynamic>;

  /// Log in with a phone number or a verified email (decided by whether [id] contains "@").
  Future<Map<String, dynamic>> login(String id, String password) async => await client.post('/api/v1/auth/login',
      auth: false, body: {if (id.contains('@')) 'email': id.trim() else 'phone': id, 'password': password}) as Map<String, dynamic>;

  // ---- email verification and password reset by email

  Future<int> sendEmailCode() async =>
      ((await client.post('/api/v1/me/email/send-code'))['resendAfterSeconds'] as num).toInt();

  Future<Me> verifyEmail(String code) async =>
      Me.fromJson(await client.post('/api/v1/me/email/verify', body: {'code': code}) as Map<String, dynamic>);

  Future<void> sendEmailResetCode(String email) =>
      client.post('/api/v1/auth/password/email-code', auth: false, body: {'email': email.trim()});

  Future<void> resetPasswordByEmail(String email, String code, String newPassword) =>
      client.post('/api/v1/auth/password/reset-by-email',
          auth: false, body: {'email': email.trim(), 'code': code, 'newPassword': newPassword});

  Future<void> logout(String refreshToken) =>
      client.post('/api/v1/auth/logout', auth: false, body: {'refreshToken': refreshToken});

  Future<void> resetPassword(String phone, String newPassword, {String? otpCode, String? firebaseIdToken}) =>
      client.post('/api/v1/auth/password/reset', auth: false, body: {
        'phone': phone,
        'newPassword': newPassword,
        'otpCode': otpCode,
        'firebaseIdToken': firebaseIdToken,
      });

  // ---------------------------------------------------------------- profile

  Future<Me> me() async => Me.fromJson(await client.get('/api/v1/me'));

  /// Accept the current Terms of Service and Privacy Policy.
  Future<Me> acceptTerms() async => Me.fromJson(await client.post('/api/v1/me/accept-terms') as Map<String, dynamic>);

  Future<Me> updateProfile(Map<String, dynamic> body) async => Me.fromJson(await client.put('/api/v1/me', body: body));

  Future<Me> uploadPhoto(XFile file) async {
    final form = FormData.fromMap({'file': await _multipart(file)});
    return Me.fromJson(await client.put('/api/v1/me/photo', body: form));
  }

  Future<Me> removePhoto() async => Me.fromJson(await client.delete('/api/v1/me/photo') as Map<String, dynamic>);

  Future<void> changePassword(String current, String next) =>
      client.post('/api/v1/me/password', body: {'currentPassword': current, 'newPassword': next});

  Future<void> deactivate(String password) => client.post('/api/v1/me/deactivate', body: {'password': password});

  /// Permanently deletes the account and erases personal data. [confirm] must be the word DELETE.
  Future<void> deleteAccount(String password, String confirm) =>
      client.post('/api/v1/me/delete', body: {'password': password, 'confirm': confirm});

  Future<PublicProfile> publicProfile(String userId) async =>
      PublicProfile.fromJson(await client.get('/api/v1/users/$userId'));

  Future<PageResult<Review>> reviews(String userId, {int page = 0}) async =>
      PageResult.fromJson(await client.get('/api/v1/users/$userId/reviews', query: {'page': page}), Review.fromJson);

  Future<List<EmergencyContact>> emergencyContacts() async =>
      (await client.get('/api/v1/me/emergency-contacts') as List)
          .map((e) => EmergencyContact.fromJson(e as Map<String, dynamic>))
          .toList();

  Future<void> addEmergencyContact(String name, String phone, String? relationship) => client
      .post('/api/v1/me/emergency-contacts', body: {'name': name, 'phone': phone, 'relationship': relationship});

  Future<void> deleteEmergencyContact(String id) => client.delete('/api/v1/me/emergency-contacts/$id');

  // ---------------------------------------------------------------- women-only section

  Future<WomenStatus> womenStatus() async =>
      WomenStatus.fromJson(await client.get('/api/v1/me/women-verification') as Map<String, dynamic>);

  Future<WomenStatus> submitWomenVerification(XFile file) async {
    final form = FormData.fromMap({'document': await _multipart(file)});
    return WomenStatus.fromJson(await client.post('/api/v1/me/women-verification', body: form) as Map<String, dynamic>);
  }

  Future<WomenStatus> setFemalePassengersOnly(bool on) async => WomenStatus.fromJson(
      await client.put('/api/v1/me/women-preferences', body: {'femalePassengersOnly': on}) as Map<String, dynamic>);

  // ---------------------------------------------------------------- driver & vehicles

  Future<DriverVerification?> driverVerification() async {
    try {
      return DriverVerification.fromJson(await client.get('/api/v1/driver/verification'));
    } catch (e) {
      if (e.toString().contains('not found')) return null;
      rethrow;
    }
  }

  /// [covers]: CAR, BIKE or BOTH (what the licence allows).
  Future<void> submitLicence(String number, DateTime expiry, XFile file, {String covers = 'CAR'}) async {
    final form = FormData.fromMap({
      'covers': covers,
      'licenceNumber': number,
      'licenceExpiry': expiry.toIso8601String().substring(0, 10),
      'document': await _multipart(file),
    });
    await client.post('/api/v1/driver/verification', body: form);
  }

  /// "My licence also covers bikes": asks the team to approve two-wheelers.
  Future<void> requestBikeLicence() => client.post('/api/v1/driver/verification/bike');

  Future<List<Vehicle>> vehicles() async =>
      (await client.get('/api/v1/vehicles') as List).map((e) => Vehicle.fromJson(e as Map<String, dynamic>)).toList();

  Future<Vehicle> saveVehicle(Map<String, dynamic> body, {String? id}) async => Vehicle.fromJson(
      id == null ? await client.post('/api/v1/vehicles', body: body) : await client.put('/api/v1/vehicles/$id', body: body));

  Future<void> removeVehicle(String id) => client.delete('/api/v1/vehicles/$id');

  /// For a PHOTO, [plateRead] is the number plate text the app read from it (null if it could not check).
  Future<void> uploadVehicleDocument(String vehicleId, String type, XFile file, {String? plateRead}) async {
    final form = FormData.fromMap({'file': await _multipart(file)});
    await client.dio.post('/api/v1/vehicles/$vehicleId/documents',
        data: form, queryParameters: {'type': type, 'plateRead': ?plateRead});
  }

  // ---------------------------------------------------------------- trips

  Future<Trip> createTrip(Map<String, dynamic> body) async => Trip.fromJson(await client.post('/api/v1/trips', body: body));

  Future<Trip> updateTrip(String id, Map<String, dynamic> body) async =>
      Trip.fromJson(await client.put('/api/v1/trips/$id', body: body));

  Future<Trip> trip(String id) async => Trip.fromJson(await client.get('/api/v1/trips/$id'));

  Future<Trip> tripAction(String id, String action, {String? reason}) async =>
      Trip.fromJson(await client.post('/api/v1/trips/$id/$action', body: reason == null ? null : {'reason': reason}));

  /// Start a trip; bike rides with a passenger need the passenger's pickup code.
  Future<Trip> startTrip(String id, {String? pickupCode}) async => Trip.fromJson(
      await client.post('/api/v1/trips/$id/start', body: pickupCode == null ? null : {'pickupCode': pickupCode}));

  Future<List<Trip>> myUpcomingTrips() async =>
      (await client.get('/api/v1/trips/mine') as List).map((e) => Trip.fromJson(e as Map<String, dynamic>)).toList();

  Future<PageResult<Trip>> myTripHistory({int page = 0}) async =>
      PageResult.fromJson(await client.get('/api/v1/trips/mine/history', query: {'page': page}), Trip.fromJson);

  Future<List<List<double>>> tripRoute(String id) async {
    final res = await client.get('/api/v1/trips/$id/route');
    return (res['coordinates'] as List)
        .map((p) => (p as List).map((v) => (v as num).toDouble()).toList())
        .toList();
  }

  Future<List<Participant>> participants(String tripId) async =>
      (await client.get('/api/v1/trips/$tripId/participants') as List)
          .map((e) => Participant.fromJson(e as Map<String, dynamic>))
          .toList();

  Future<PageResult<TripMatch>> searchTrips({
    required GeoLocation pickup,
    required GeoLocation dropoff,
    DateTime? date,
    int seats = 1,
    int? radiusM,
    bool womenOnly = false,
    int page = 0,
    String? vehicle,
    bool helmet = false,
  }) async =>
      PageResult.fromJson(
          await client.get('/api/v1/trips/search', query: {
            'pickupLat': pickup.lat,
            'pickupLng': pickup.lng,
            'dropLat': dropoff.lat,
            'dropLng': dropoff.lng,
            // Rides that name these places match even if they're a bit off the route.
            'pickupAddress': pickup.address,
            'dropAddress': dropoff.address,
            'date': date?.toIso8601String().substring(0, 10),
            'seats': seats,
            'radiusM': radiusM,
            if (womenOnly) 'womenOnly': true,
            'page': page,
            'vehicle': vehicle,
            if (helmet) 'helmet': true,
          }),
          TripMatch.fromJson);

  Future<List<NearbyTrip>> nearbyTrips(double lat, double lng, {int radiusM = 5000, bool womenOnly = false}) async =>
      (await client.get('/api/v1/trips/nearby',
              query: {'lat': lat, 'lng': lng, 'radiusM': radiusM, if (womenOnly) 'womenOnly': true}) as List)
          .map((e) => NearbyTrip.fromJson(e as Map<String, dynamic>))
          .toList();

  // ---------------------------------------------------------------- bookings

  Future<Booking> requestBooking(String tripId, int seats, {GeoLocation? pickup, GeoLocation? dropoff, String? message}) async =>
      Booking.fromJson(await client.post('/api/v1/trips/$tripId/bookings', body: {
        'seats': seats,
        'pickup': pickup?.toJson(),
        'dropoff': dropoff?.toJson(),
        'message': message,
      }));

  Future<List<Booking>> tripBookings(String tripId) async =>
      (await client.get('/api/v1/trips/$tripId/bookings') as List)
          .map((e) => Booking.fromJson(e as Map<String, dynamic>))
          .toList();

  Future<List<MyBooking>> myBookings(String scope) async =>
      (await client.get('/api/v1/bookings/mine', query: {'scope': scope}) as List)
          .map((e) => MyBooking.fromJson(e as Map<String, dynamic>))
          .toList();

  Future<MyBooking> booking(String id) async => MyBooking.fromJson(await client.get('/api/v1/bookings/$id'));

  /// Bike rides: the passenger confirms the number plate matches.
  Future<void> confirmPlate(String bookingId) => client.post('/api/v1/bookings/$bookingId/plate-check');

  Future<void> bookingAction(String id, String action, {String? reason}) =>
      client.post('/api/v1/bookings/$id/$action', body: reason == null ? null : {'reason': reason});

  Future<Map<String, dynamic>> cancelBooking(String id, {String? reason}) async =>
      await client.post('/api/v1/bookings/$id/cancel', body: {'reason': reason}) as Map<String, dynamic>;

  Future<void> review(String bookingId, int rating, String? comment) =>
      client.post('/api/v1/bookings/$bookingId/reviews', body: {'rating': rating, 'comment': comment});

  // ---------------------------------------------------------------- payments

  Future<CheckoutOrder> paymentOrder(String bookingId) async =>
      CheckoutOrder.fromJson(await client.post('/api/v1/bookings/$bookingId/payments/order'));

  Future<void> verifyPayment(String orderId, String paymentId, String signature) => client.post('/api/v1/payments/verify',
      body: {'razorpayOrderId': orderId, 'razorpayPaymentId': paymentId, 'razorpaySignature': signature});

  Future<void> paymentFailed(String orderId, String? reason) =>
      client.post('/api/v1/payments/failed', body: {'razorpayOrderId': orderId, 'reason': reason});

  Future<PageResult<Payment>> payments({int page = 0}) async =>
      PageResult.fromJson(await client.get('/api/v1/payments/mine', query: {'page': page}), Payment.fromJson);

  // ---------------------------------------------------------------- driver plan & earnings

  Future<DriverPlan> driverPlan() async => DriverPlan(await client.get('/api/v1/driver/plan'));

  /// [plan] is MONTHLY or YEARLY. Prepaid through Razorpay; no auto-debit.
  Future<CheckoutOrder> subscriptionOrder(String plan) async =>
      CheckoutOrder.fromJson(await client.post('/api/v1/driver/subscription/order', body: {'plan': plan}));

  Future<DriverPlan> verifySubscription(String orderId, String paymentId, String signature) async =>
      DriverPlan(await client.post('/api/v1/driver/subscription/verify',
          body: {'razorpayOrderId': orderId, 'razorpayPaymentId': paymentId, 'razorpaySignature': signature}));

  Future<PageResult<DriverEarning>> driverEarnings({int page = 0}) async => PageResult.fromJson(
      await client.get('/api/v1/driver/earnings', query: {'page': page}), DriverEarning.fromJson);

  Future<DriverPlan> savePayoutDetails(String upiId, String accountName) async => DriverPlan(
      await client.put('/api/v1/driver/payout-details', body: {'upiId': upiId, 'accountName': accountName}));

  // ---------------------------------------------------------------- refer friends

  Future<ReferralSummary> referrals() async => ReferralSummary(await client.get('/api/v1/me/referrals'));

  Future<ReferralSummary> applyReferralCode(String code) async =>
      ReferralSummary(await client.post('/api/v1/me/referrals/apply', body: {'code': code.trim()}));

  // ---------------------------------------------------------------- offers

  Future<OffersSummary> offers() async => OffersSummary(await client.get('/api/v1/offers'));

  /// Looks up any code, including ones not listed in the app.
  Future<Offer> checkOffer(String code) async =>
      Offer(await client.post('/api/v1/offers/check', body: {'code': code.trim()}));

  /// The offer applied to a booking, or null when none.
  Future<AppliedOffer?> bookingOffer(String bookingId) async {
    final r = await client.get('/api/v1/bookings/$bookingId/offer');
    return r is Map<String, dynamic> ? AppliedOffer(r) : null;
  }

  Future<AppliedOffer> applyOffer(String bookingId, String code) async =>
      AppliedOffer(await client.post('/api/v1/bookings/$bookingId/offer', body: {'code': code.trim()}));

  Future<void> removeOffer(String bookingId) => client.delete('/api/v1/bookings/$bookingId/offer');

  // ---------------------------------------------------------------- chat & notifications

  Future<List<Conversation>> conversations() async =>
      (await client.get('/api/v1/chats') as List).map((e) => Conversation.fromJson(e as Map<String, dynamic>)).toList();

  Future<List<ChatMessage>> messages(String bookingId, {DateTime? before}) async =>
      (await client.get('/api/v1/bookings/$bookingId/messages',
              query: {'before': before?.toUtc().toIso8601String()}) as List)
          .map((e) => ChatMessage.fromJson(e as Map<String, dynamic>))
          .toList();

  Future<ChatMessage> sendMessage(String bookingId, String body) async =>
      ChatMessage.fromJson(await client.post('/api/v1/bookings/$bookingId/messages', body: {'body': body}));

  Future<void> markChatRead(String bookingId) => client.post('/api/v1/bookings/$bookingId/messages/read');

  Future<PageResult<AppNotification>> notifications({int page = 0}) async =>
      PageResult.fromJson(await client.get('/api/v1/notifications', query: {'page': page}), AppNotification.fromJson);

  Future<int> unreadCount() async => ((await client.get('/api/v1/notifications/unread-count'))['unread'] as num).toInt();

  Future<void> markNotificationRead(String id) => client.post('/api/v1/notifications/$id/read');

  Future<void> markAllNotificationsRead() => client.post('/api/v1/notifications/read-all');

  Future<void> registerDevice(String token, String platform) =>
      client.post('/api/v1/devices', body: {'token': token, 'platform': platform});

  // ---------------------------------------------------------------- maps

  Future<List<Place>> searchPlaces(String q, {double? lat, double? lng}) async =>
      (await client.get('/api/v1/geo/search', query: {'q': q, 'lat': ?lat, 'lng': ?lng}) as List)
          .map((e) => Place.fromJson(e as Map<String, dynamic>))
          .toList();

  Future<Place?> reverseGeocode(double lat, double lng) async {
    final list = await client.get('/api/v1/geo/reverse', query: {'lat': lat, 'lng': lng}) as List;
    return list.isEmpty ? null : Place.fromJson(list.first as Map<String, dynamic>);
  }

  Future<RouteEstimate> estimate(GeoLocation from, GeoLocation to) async => RouteEstimate.fromJson(await client.get(
      '/api/v1/geo/estimate',
      query: {'fromLat': from.lat, 'fromLng': from.lng, 'toLat': to.lat, 'toLng': to.lng}));

  // ---------------------------------------------------------------- safety

  Future<void> report(String userId, String category, String description, {String? tripId}) =>
      client.post('/api/v1/reports',
          body: {'reportedUserId': userId, 'category': category, 'description': description, 'tripId': tripId});

  Future<void> block(String userId) => client.post('/api/v1/blocks/$userId');

  Future<void> unblock(String userId) => client.delete('/api/v1/blocks/$userId');

  Future<List<UserSummary>> blockedUsers() async => (await client.get('/api/v1/blocks') as List)
      .map((e) => UserSummary.fromJson((e as Map<String, dynamic>)['user'] as Map<String, dynamic>))
      .toList();

  Future<SosResult> sos({String? tripId, double? lat, double? lng}) async =>
      SosResult.fromJson(await client.post('/api/v1/sos', body: {'tripId': tripId, 'lat': lat, 'lng': lng}));

  // ---------------------------------------------------------------- ride requests (two-way matching)

  Future<RideRequest> postRideRequest({
    required GeoLocation origin,
    required GeoLocation destination,
    required DateTime earliest,
    required DateTime latest,
    required int seats,
    bool womenOnly = false,
    String? note,
  }) async =>
      RideRequest.fromJson(await client.post('/api/v1/ride-requests', body: {
        'origin': origin.toJson(),
        'destination': destination.toJson(),
        'earliestDeparture': earliest.toUtc().toIso8601String(),
        'latestDeparture': latest.toUtc().toIso8601String(),
        'seats': seats,
        'womenOnly': womenOnly,
        'note': (note == null || note.trim().isEmpty) ? null : note.trim(),
      }) as Map<String, dynamic>);

  Future<List<RideRequest>> myRideRequests() async => (await client.get('/api/v1/ride-requests/mine') as List)
      .map((e) => RideRequest.fromJson(e as Map<String, dynamic>))
      .toList();

  Future<void> cancelRideRequest(String id) => client.delete('/api/v1/ride-requests/$id');

  Future<List<TripMatch>> rideRequestMatches(String id) async =>
      (await client.get('/api/v1/ride-requests/$id/matching-trips') as List)
          .map((e) => TripMatch.fromJson(e as Map<String, dynamic>))
          .toList();

  /// Returns the new booking id.
  Future<String> acceptInvite(String inviteId) async =>
      (await client.post('/api/v1/invites/$inviteId/accept'))['bookingId'] as String;

  Future<void> declineInvite(String inviteId) => client.post('/api/v1/invites/$inviteId/decline');

  Future<List<RequestMatch>> matchingPassengers(String tripId) async =>
      (await client.get('/api/v1/trips/$tripId/matching-passengers') as List)
          .map((e) => RequestMatch.fromJson(e as Map<String, dynamic>))
          .toList();

  Future<void> invitePassenger(String tripId, String rideRequestId, {String? message}) =>
      client.post('/api/v1/trips/$tripId/invites', body: {'rideRequestId': rideRequestId, 'message': message});

  // ---------------------------------------------------------------- repeat rides (driver)

  /// [trip] is the same body as [createTrip]; [days] are ISO weekdays (1 = Monday).
  Future<TripSeries> createTripSeries(Map<String, dynamic> trip, List<int> days, int weeks) async =>
      TripSeries.fromJson(await client.post('/api/v1/trip-series', body: {
        'trip': trip,
        'days': days,
        'weeks': weeks,
        'timezone': 'Asia/Kolkata',
      }) as Map<String, dynamic>);

  Future<List<TripSeries>> myTripSeries() async => (await client.get('/api/v1/trip-series/mine') as List)
      .map((e) => TripSeries.fromJson(e as Map<String, dynamic>))
      .toList();

  Future<void> stopTripSeries(String id, {bool cancelUnbooked = true}) =>
      client.post('/api/v1/trip-series/$id/stop?cancelUnbooked=$cancelUnbooked');

  // ---------------------------------------------------------------- saved routes (passenger)

  Future<SavedRoute> createSavedRoute(Map<String, dynamic> body) async =>
      SavedRoute.fromJson(await client.post('/api/v1/saved-routes', body: body) as Map<String, dynamic>);

  Future<List<SavedRoute>> mySavedRoutes() async => (await client.get('/api/v1/saved-routes/mine') as List)
      .map((e) => SavedRoute.fromJson(e as Map<String, dynamic>))
      .toList();

  Future<SavedRoute> updateSavedRoute(String id, {bool? active, bool? autoRequest}) async =>
      SavedRoute.fromJson(await client.patch('/api/v1/saved-routes/$id',
          body: {'active': ?active, 'autoRequest': ?autoRequest}) as Map<String, dynamic>);

  Future<void> deleteSavedRoute(String id) => client.delete('/api/v1/saved-routes/$id');

  // ---------------------------------------------------------------- live trip

  Future<void> sendTripLocation(String tripId, double lat, double lng) =>
      client.post('/api/v1/trips/$tripId/location', body: {'lat': lat, 'lng': lng});

  /// Null when no recent position is known yet.
  Future<LiveLocation?> tripLocation(String tripId) async {
    final res = await client.get('/api/v1/trips/$tripId/location');
    return res is Map<String, dynamic> ? LiveLocation.fromJson(res) : null;
  }

  /// A link family can open in any browser to follow the car.
  Future<String> shareTrip(String tripId) async =>
      (await client.post('/api/v1/trips/$tripId/share'))['url'] as String;

  Future<void> stopSharingTrip(String tripId) => client.delete('/api/v1/trips/$tripId/share');
}
