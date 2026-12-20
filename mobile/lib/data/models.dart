// Data models that mirror the backend's JSON responses.

DateTime? _date(dynamic v) => v == null ? null : DateTime.parse(v as String).toLocal();

double _d(dynamic v) => v == null ? 0 : (v as num).toDouble();

int? _i(dynamic v) => v == null ? null : (v as num).toInt();

List<T> _list<T>(dynamic v, T Function(Map<String, dynamic>) f) =>
    v == null ? <T>[] : (v as List).map((e) => f(e as Map<String, dynamic>)).toList();

class PageResult<T> {
  PageResult(this.items, this.page, this.totalElements, this.totalPages);

  final List<T> items;
  final int page;
  final int totalElements;
  final int totalPages;

  bool get hasMore => page + 1 < totalPages;

  factory PageResult.fromJson(Map<String, dynamic> j, T Function(Map<String, dynamic>) f) =>
      PageResult(_list(j['items'], f), j['page'] as int, (j['totalElements'] as num).toInt(), j['totalPages'] as int);
}

class GeoLocation {
  const GeoLocation({required this.address, required this.lat, required this.lng});

  final String address;
  final double lat;
  final double lng;

  factory GeoLocation.fromJson(Map<String, dynamic> j) =>
      GeoLocation(address: j['address'] as String, lat: _d(j['lat']), lng: _d(j['lng']));

  Map<String, dynamic> toJson() => {'address': address, 'lat': lat, 'lng': lng};

  /// First part of the address ("MG Road, Bengaluru" -> "MG Road").
  String get short => address.split(',').first.trim();
}

class Place {
  Place(this.displayName, this.lat, this.lng, [this.kind]);

  final String displayName;
  final double lat;
  final double lng;

  /// airport, train, bus, area or city for suggested main places; otherwise the map's place type.
  final String? kind;

  /// A well-known pickup point from the app's list (bus stand, station, airport, big area).
  bool get isPopular => const {'airport', 'train', 'bus', 'area'}.contains(kind);

  factory Place.fromJson(Map<String, dynamic> j) =>
      Place(j['displayName'] as String, _d(j['lat']), _d(j['lng']), j['kind'] as String?);

  GeoLocation toLocation() => GeoLocation(address: displayName, lat: lat, lng: lng);
}

class UserSummary {
  UserSummary(this.id, this.fullName, this.photoUrl, this.ratingAvg, this.ratingCount, this.verifiedDriver);

  final String id;
  final String fullName;
  final String? photoUrl;
  final double ratingAvg;
  final int ratingCount;
  final bool verifiedDriver;

  factory UserSummary.fromJson(Map<String, dynamic> j) => UserSummary(j['id'] as String, j['fullName'] as String,
      j['photoUrl'] as String?, _d(j['ratingAvg']), (j['ratingCount'] ?? 0) as int, j['verifiedDriver'] == true);
}

class DriverStatus {
  DriverStatus(this.licenceStatus, this.licenceRejectionReason, this.licenceVerified, this.hasApprovedVehicle,
      this.canPublishTrips, [this.canDriveCar = false, this.canRideBike = false, this.bikeLicenceStatus = 'NONE',
      this.bikeLicenceRejectionReason]);

  /// Licence approved for cars and an approved car.
  final bool canDriveCar;

  /// Licence approved for two-wheelers and an approved bike.
  final bool canRideBike;

  /// NONE, PENDING, APPROVED or REJECTED.
  final String bikeLicenceStatus;
  final String? bikeLicenceRejectionReason;

  final String? licenceStatus;
  final String? licenceRejectionReason;
  final bool licenceVerified;
  final bool hasApprovedVehicle;
  final bool canPublishTrips;

  factory DriverStatus.fromJson(Map<String, dynamic> j) => DriverStatus(j['licenceStatus'] as String?,
      j['licenceRejectionReason'] as String?, j['licenceVerified'] == true, j['hasApprovedVehicle'] == true,
      j['canPublishTrips'] == true, j['canDriveCar'] == true, j['canRideBike'] == true,
      (j['bikeLicenceStatus'] as String?) ?? 'NONE', j['bikeLicenceRejectionReason'] as String?);
}

/// Women-only section. [verified] is true only after an admin approved her ID.
class WomenStatus {
  WomenStatus(this.status, this.rejectionReason, this.verified, this.femalePassengersOnly);

  final String? status;
  final String? rejectionReason;
  final bool verified;
  final bool femalePassengersOnly;

  static final none = WomenStatus(null, null, false, false);

  factory WomenStatus.fromJson(Map<String, dynamic>? j) => j == null
      ? none
      : WomenStatus(j['status'] as String?, j['rejectionReason'] as String?, j['verified'] == true,
          j['femalePassengersOnly'] == true);
}

class Me {
  Me(this.id, this.phone, this.email, this.role, this.status, this.fullName, this.photoUrl, this.gender,
      this.dateOfBirth, this.bio, this.ratingAvg, this.ratingCount, this.memberSince, this.driver, this.women,
      [this.emailVerified = false, this.termsAccepted = true]);

  bool get isFemale => gender == 'FEMALE';

  final String id;
  final String phone;
  final String? email;
  final String role;
  final String status;
  final String fullName;
  final String? photoUrl;
  final String? gender;
  final DateTime? dateOfBirth;
  final String? bio;
  final double ratingAvg;
  final int ratingCount;
  final DateTime? memberSince;
  final DriverStatus driver;
  final WomenStatus women;

  /// True once the email was confirmed with a code; only then can it be used to log in.
  final bool emailVerified;

  /// False until the user accepts the current Terms of Service and Privacy Policy (the app then asks first).
  final bool termsAccepted;

  factory Me.fromJson(Map<String, dynamic> j) => Me(
      j['id'] as String,
      j['phone'] as String,
      j['email'] as String?,
      j['role'] as String,
      j['status'] as String,
      j['fullName'] as String,
      j['photoUrl'] as String?,
      j['gender'] as String?,
      j['dateOfBirth'] == null ? null : DateTime.parse(j['dateOfBirth'] as String),
      j['bio'] as String?,
      _d(j['ratingAvg']),
      (j['ratingCount'] ?? 0) as int,
      _date(j['memberSince']),
      DriverStatus.fromJson(j['driver'] as Map<String, dynamic>),
      WomenStatus.fromJson(j['women'] as Map<String, dynamic>?),
      j['emailVerified'] == true,
      // Missing (an older server) counts as accepted, so nobody is locked out.
      j['termsAccepted'] != false);
}

class PublicProfile {
  PublicProfile(this.id, this.fullName, this.photoUrl, this.bio, this.ratingAvg, this.ratingCount, this.memberSince,
      this.verifiedDriver, this.completedTripsAsDriver, this.completedTripsAsPassenger);

  final String id;
  final String fullName;
  final String? photoUrl;
  final String? bio;
  final double ratingAvg;
  final int ratingCount;
  final DateTime? memberSince;
  final bool verifiedDriver;
  final int completedTripsAsDriver;
  final int completedTripsAsPassenger;

  factory PublicProfile.fromJson(Map<String, dynamic> j) => PublicProfile(
      j['id'] as String,
      j['fullName'] as String,
      j['photoUrl'] as String?,
      j['bio'] as String?,
      _d(j['ratingAvg']),
      (j['ratingCount'] ?? 0) as int,
      _date(j['memberSince']),
      j['verifiedDriver'] == true,
      (j['completedTripsAsDriver'] as num).toInt(),
      (j['completedTripsAsPassenger'] as num).toInt());
}

class Review {
  Review(this.id, this.reviewer, this.rating, this.comment, this.createdAt);

  final String id;
  final UserSummary? reviewer;
  final int rating;
  final String? comment;
  final DateTime? createdAt;

  factory Review.fromJson(Map<String, dynamic> j) => Review(
      j['id'] as String,
      j['reviewer'] == null ? null : UserSummary.fromJson(j['reviewer'] as Map<String, dynamic>),
      j['rating'] as int,
      j['comment'] as String?,
      _date(j['createdAt']));
}

class EmergencyContact {
  EmergencyContact(this.id, this.name, this.phone, this.relationship);

  final String id;
  final String name;
  final String phone;
  final String? relationship;

  factory EmergencyContact.fromJson(Map<String, dynamic> j) =>
      EmergencyContact(j['id'] as String, j['name'] as String, j['phone'] as String, j['relationship'] as String?);
}

class VehicleDocument {
  VehicleDocument(this.id, this.documentType, this.contentType, this.uploadedAt, this.plateRead, this.plateCheck);

  final String id;
  final String documentType;
  final String contentType;
  final DateTime? uploadedAt;

  /// PHOTO only: plate text read from the photo, and MATCHED / MISMATCH / NOT_CHECKED.
  final String? plateRead;
  final String? plateCheck;

  factory VehicleDocument.fromJson(Map<String, dynamic> j) => VehicleDocument(j['id'] as String,
      j['documentType'] as String, j['contentType'] as String, _date(j['uploadedAt']), j['plateRead'] as String?,
      j['plateCheck'] as String?);
}

class Vehicle {
  Vehicle(this.id, this.vehicleType, this.make, this.model, this.color, this.manufactureYear, this.registrationNumber,
      this.seatCapacity, this.verificationStatus, this.verified, this.rejectionReason, this.documents, this.powerType);

  final String id;
  final String vehicleType;
  final String make;
  final String model;
  final String color;
  final int? manufactureYear;
  final String registrationNumber;
  final int seatCapacity;
  final String verificationStatus;
  final bool verified;
  final String? rejectionReason;
  final List<VehicleDocument> documents;

  /// ELECTRIC or FUEL (petrol, diesel, CNG).
  final String powerType;

  String get title => '$make $model';
  bool get isBike => vehicleType == 'BIKE';
  bool get isElectric => powerType == 'ELECTRIC';
  VehicleDocument? get photo => documents.where((d) => d.documentType == 'PHOTO').firstOrNull;

  factory Vehicle.fromJson(Map<String, dynamic> j) => Vehicle(
      j['id'] as String,
      j['vehicleType'] as String,
      j['make'] as String,
      j['model'] as String,
      j['color'] as String,
      _i(j['manufactureYear']),
      j['registrationNumber'] as String,
      (j['seatCapacity'] as num).toInt(),
      j['verificationStatus'] as String,
      j['verified'] == true,
      j['rejectionReason'] as String?,
      _list(j['documents'], VehicleDocument.fromJson),
      j['powerType'] as String? ?? 'FUEL');
}

class VehicleSummary {
  VehicleSummary(this.id, this.vehicleType, this.make, this.model, this.color, this.registrationNumber, this.verified);

  bool get isBike => vehicleType == 'BIKE';

  final String id;
  final String vehicleType;
  final String make;
  final String model;
  final String color;
  final String registrationNumber;
  final bool verified;

  factory VehicleSummary.fromJson(Map<String, dynamic> j) => VehicleSummary(j['id'] as String,
      j['vehicleType'] as String, j['make'] as String, j['model'] as String, j['color'] as String,
      j['registrationNumber'] as String, j['verified'] == true);
}

class DriverVerification {
  DriverVerification(this.licenceNumber, this.licenceExpiry, this.status, this.rejectionReason,
      [this.coversCar = true, this.bikeStatus = 'NONE', this.bikeRejectionReason]);

  final bool coversCar;

  /// Two-wheeler approval: NONE, PENDING, APPROVED or REJECTED.
  final String bikeStatus;
  final String? bikeRejectionReason;

  final String licenceNumber;
  final DateTime licenceExpiry;
  final String status;
  final String? rejectionReason;

  factory DriverVerification.fromJson(Map<String, dynamic> j) => DriverVerification(j['licenceNumber'] as String,
      DateTime.parse(j['licenceExpiry'] as String), j['status'] as String, j['rejectionReason'] as String?,
      j['coversCar'] != false, (j['bikeStatus'] as String?) ?? 'NONE', j['bikeRejectionReason'] as String?);
}

class TripPreferences {
  const TripPreferences({
    this.smokingAllowed = false,
    this.petsAllowed = false,
    this.musicAllowed = true,
    this.luggageAllowed = true,
    this.womenOnly = false,
    this.spareHelmet = false,
  });

  /// Bike rides: the rider carries a spare helmet for the passenger.
  final bool spareHelmet;

  final bool smokingAllowed;
  final bool petsAllowed;
  final bool musicAllowed;
  final bool luggageAllowed;
  final bool womenOnly;

  factory TripPreferences.fromJson(Map<String, dynamic> j) => TripPreferences(
      smokingAllowed: j['smokingAllowed'] == true,
      petsAllowed: j['petsAllowed'] == true,
      musicAllowed: j['musicAllowed'] == true,
      luggageAllowed: j['luggageAllowed'] == true,
      womenOnly: j['womenOnly'] == true,
      spareHelmet: j['spareHelmet'] == true);

  Map<String, dynamic> toJson() => {
        'smokingAllowed': smokingAllowed,
        'petsAllowed': petsAllowed,
        'musicAllowed': musicAllowed,
        'luggageAllowed': luggageAllowed,
        'womenOnly': womenOnly,
        'spareHelmet': spareHelmet,
      };
}

class Booking {
  Booking(this.id, this.tripId, this.passenger, this.seats, this.pickup, this.dropoff, this.pricePerSeat,
      this.totalAmount, this.message, this.status, this.cancellationReason, this.cancelledByDriver, this.paymentStatus,
      this.createdAt);

  final String id;
  final String tripId;
  final UserSummary? passenger;
  final int seats;
  final GeoLocation pickup;
  final GeoLocation dropoff;
  final double pricePerSeat;
  final double totalAmount;
  final String? message;
  final String status;
  final String? cancellationReason;
  final bool cancelledByDriver;
  final String? paymentStatus;
  final DateTime? createdAt;

  bool get isActive => status == 'PENDING' || status == 'ACCEPTED';

  bool get isPaid => paymentStatus == 'PAID' || paymentStatus == 'REFUND_PENDING' || paymentStatus == 'REFUNDED';

  factory Booking.fromJson(Map<String, dynamic> j) => Booking(
      j['id'] as String,
      j['tripId'] as String,
      j['passenger'] == null ? null : UserSummary.fromJson(j['passenger'] as Map<String, dynamic>),
      (j['seats'] as num).toInt(),
      GeoLocation.fromJson(j['pickup'] as Map<String, dynamic>),
      GeoLocation.fromJson(j['dropoff'] as Map<String, dynamic>),
      _d(j['pricePerSeat']),
      _d(j['totalAmount']),
      j['message'] as String?,
      j['status'] as String,
      j['cancellationReason'] as String?,
      j['cancelledByDriver'] == true,
      j['paymentStatus'] as String?,
      _date(j['createdAt']));
}

class TripStop {
  TripStop(this.seq, this.address, this.lat, this.lng);

  final int seq;
  final String address;
  final double lat;
  final double lng;

  factory TripStop.fromJson(Map<String, dynamic> j) =>
      TripStop((j['seq'] as num).toInt(), j['address'] as String, _d(j['lat']), _d(j['lng']));
}

class Trip {
  Trip(
      this.id,
      this.driver,
      this.vehicle,
      this.origin,
      this.destination,
      this.stops,
      this.departureAt,
      this.seatsTotal,
      this.seatsAvailable,
      this.pricePerSeat,
      this.currency,
      this.description,
      this.preferences,
      this.status,
      this.cancellationReason,
      this.routeDistanceM,
      this.routeDurationS,
      this.routeSource,
      this.estimatedArrivalAt,
      this.myBooking,
      [this.seriesId]);

  final String id;
  final UserSummary driver;
  final VehicleSummary? vehicle;
  final GeoLocation origin;
  final GeoLocation destination;
  final List<TripStop> stops;
  final DateTime departureAt;
  final int seatsTotal;
  final int seatsAvailable;
  final double pricePerSeat;
  final String currency;
  final String? description;
  final TripPreferences preferences;
  final String status;
  final String? cancellationReason;

  /// Road distance/time from the routing provider when [routeSource] is OSRM. With STRAIGHT_LINE,
  /// the distance is geographic and the duration is unknown.
  final int? routeDistanceM;
  final int? routeDurationS;
  final String? routeSource;
  final DateTime? estimatedArrivalAt;
  final Booking? myBooking;

  /// Set when this trip is one day of a repeat ride.
  final String? seriesId;

  String get title => '${origin.short} → ${destination.short}';

  bool get isRoadRoute => routeSource == 'OSRM';

  factory Trip.fromJson(Map<String, dynamic> j) => Trip(
      j['id'] as String,
      UserSummary.fromJson(j['driver'] as Map<String, dynamic>),
      j['vehicle'] == null ? null : VehicleSummary.fromJson(j['vehicle'] as Map<String, dynamic>),
      GeoLocation.fromJson(j['origin'] as Map<String, dynamic>),
      GeoLocation.fromJson(j['destination'] as Map<String, dynamic>),
      _list(j['stops'], TripStop.fromJson),
      _date(j['departureAt'])!,
      (j['seatsTotal'] as num).toInt(),
      (j['seatsAvailable'] as num).toInt(),
      _d(j['pricePerSeat']),
      (j['currency'] ?? 'INR') as String,
      j['description'] as String?,
      TripPreferences.fromJson((j['preferences'] ?? const {}) as Map<String, dynamic>),
      j['status'] as String,
      j['cancellationReason'] as String?,
      _i(j['routeDistanceM']),
      _i(j['routeDurationS']),
      j['routeSource'] as String?,
      _date(j['estimatedArrivalAt']),
      j['myBooking'] == null ? null : Booking.fromJson(j['myBooking'] as Map<String, dynamic>),
      j['seriesId'] as String?);
}

class TripMatch {
  TripMatch(this.trip, this.pickupDistanceFromRouteM, this.dropoffDistanceFromRouteM, this.segmentDistanceM,
      this.segmentDurationS);

  final Trip trip;
  final double pickupDistanceFromRouteM;
  final double dropoffDistanceFromRouteM;
  final int? segmentDistanceM;
  final int? segmentDurationS;

  factory TripMatch.fromJson(Map<String, dynamic> j) => TripMatch(
      Trip.fromJson(j['trip'] as Map<String, dynamic>),
      _d(j['pickupDistanceFromRouteM']),
      _d(j['dropoffDistanceFromRouteM']),
      _i(j['estimatedSegmentDistanceM']),
      _i(j['estimatedSegmentDurationS']));
}

class NearbyTrip {
  NearbyTrip(this.trip, this.distanceFromYouM);

  final Trip trip;
  final double distanceFromYouM;

  factory NearbyTrip.fromJson(Map<String, dynamic> j) =>
      NearbyTrip(Trip.fromJson(j['trip'] as Map<String, dynamic>), _d(j['distanceFromYouM']));
}

class MyBooking {
  MyBooking(this.booking, this.trip, this.canReview, [this.pickupCode, this.plateConfirmed = false]);

  /// Bike rides: the 4-digit code to show the rider at pickup (passenger only, once accepted).
  final String? pickupCode;
  final bool plateConfirmed;

  final Booking booking;
  final Trip trip;
  final bool canReview;

  factory MyBooking.fromJson(Map<String, dynamic> j) => MyBooking(Booking.fromJson(j['booking'] as Map<String, dynamic>),
      Trip.fromJson(j['trip'] as Map<String, dynamic>), j['canReview'] == true, j['pickupCode'] as String?,
      j['plateConfirmed'] == true);
}

class Participant {
  Participant(this.userId, this.fullName, this.phone, this.role, this.seats, this.pickupAddress);

  final String userId;
  final String? fullName;
  final String? phone;
  final String role;
  final int seats;
  final String? pickupAddress;

  factory Participant.fromJson(Map<String, dynamic> j) => Participant(j['userId'] as String, j['fullName'] as String?,
      j['phone'] as String?, j['role'] as String, (j['seats'] as num).toInt(), j['pickupAddress'] as String?);
}

class ChatMessage {
  ChatMessage(this.id, this.bookingId, this.senderId, this.body, this.createdAt, this.readAt);

  final String id;
  final String bookingId;
  final String senderId;
  final String body;
  final DateTime createdAt;
  final DateTime? readAt;

  factory ChatMessage.fromJson(Map<String, dynamic> j) => ChatMessage(j['id'] as String, j['bookingId'] as String,
      j['senderId'] as String, j['body'] as String, _date(j['createdAt'])!, _date(j['readAt']));
}

class Conversation {
  Conversation(this.bookingId, this.tripId, this.tripTitle, this.departureAt, this.otherUser, this.myRole,
      this.bookingStatus, this.lastMessage, this.lastMessageAt, this.unreadCount);

  final String bookingId;
  final String tripId;
  final String tripTitle;
  final DateTime? departureAt;
  final UserSummary? otherUser;
  final String myRole;
  final String bookingStatus;
  final String? lastMessage;
  final DateTime? lastMessageAt;
  final int unreadCount;

  factory Conversation.fromJson(Map<String, dynamic> j) => Conversation(
      j['bookingId'] as String,
      j['tripId'] as String,
      j['tripTitle'] as String,
      _date(j['departureAt']),
      j['otherUser'] == null ? null : UserSummary.fromJson(j['otherUser'] as Map<String, dynamic>),
      j['myRole'] as String,
      j['bookingStatus'] as String,
      j['lastMessage'] as String?,
      _date(j['lastMessageAt']),
      (j['unreadCount'] as num).toInt());
}

class AppNotification {
  AppNotification(this.id, this.type, this.title, this.body, this.data, this.read, this.createdAt);

  final String id;
  final String type;
  final String title;
  final String body;
  final String? data;
  final bool read;
  final DateTime? createdAt;

  factory AppNotification.fromJson(Map<String, dynamic> j) => AppNotification(j['id'] as String, j['type'] as String,
      j['title'] as String, j['body'] as String, j['data'] as String?, j['read'] == true, _date(j['createdAt']));
}

class CheckoutOrder {
  CheckoutOrder(this.razorpayOrderId, this.razorpayKeyId, this.amountPaise, this.currency, this.name,
      this.description, this.prefillPhone, this.prefillEmail);

  final String razorpayOrderId;
  final String razorpayKeyId;
  final int amountPaise;
  final String currency;
  final String name;
  final String description;
  final String? prefillPhone;
  final String? prefillEmail;

  factory CheckoutOrder.fromJson(Map<String, dynamic> j) => CheckoutOrder(
      j['razorpayOrderId'] as String,
      j['razorpayKeyId'] as String,
      (j['amountPaise'] as num).toInt(),
      j['currency'] as String,
      j['name'] as String,
      j['description'] as String,
      j['prefillPhone'] as String?,
      j['prefillEmail'] as String?);
}

class Payment {
  Payment(this.id, this.bookingId, this.amount, this.status, this.refundAmount, this.createdAt);

  final String id;
  final String bookingId;
  final double amount;
  final String status;
  final double? refundAmount;
  final DateTime? createdAt;

  factory Payment.fromJson(Map<String, dynamic> j) => Payment(j['id'] as String, j['bookingId'] as String,
      _d(j['amount']), j['status'] as String, j['refundAmount'] == null ? null : _d(j['refundAmount']),
      _date(j['createdAt']));
}

class AppSettings {
  AppSettings(this.appName, this.otpProvider, this.paymentsEnabled, this.razorpayKeyId, this.pushEnabled);

  final String appName;
  final String otpProvider;
  final bool paymentsEnabled;
  final String? razorpayKeyId;
  final bool pushEnabled;

  factory AppSettings.fromJson(Map<String, dynamic> j) => AppSettings(j['appName'] as String,
      j['otpProvider'] as String, j['paymentsEnabled'] == true, j['razorpayKeyId'] as String?, j['pushEnabled'] == true);
}

class SosResult {
  SosResult(this.emergencyNumber, this.contacts, this.shareText);

  final String emergencyNumber;
  final List<EmergencyContact> contacts;
  final String shareText;

  factory SosResult.fromJson(Map<String, dynamic> j) => SosResult(
      j['emergencyNumber'] as String, _list(j['contacts'], EmergencyContact.fromJson), j['shareText'] as String);
}

class RouteEstimate {
  RouteEstimate(this.straightLineDistanceM, this.roadDistanceM, this.roadDurationS);

  final double straightLineDistanceM;
  final int? roadDistanceM;
  final int? roadDurationS;

  factory RouteEstimate.fromJson(Map<String, dynamic> j) =>
      RouteEstimate(_d(j['straightLineDistanceM']), _i(j['roadDistanceM']), _i(j['roadDurationS']));
}

/// A driver's invite on one of the passenger's ride requests.
class TripInvite {
  TripInvite(this.id, this.rideRequestId, this.status, this.message, this.bookingId, this.createdAt, this.trip);

  final String id;
  final String rideRequestId;

  /// PENDING, ACCEPTED, DECLINED, CANCELLED or EXPIRED.
  final String status;
  final String? message;
  final String? bookingId;
  final DateTime? createdAt;
  final Trip? trip;

  bool get isPending => status == 'PENDING';

  factory TripInvite.fromJson(Map<String, dynamic> j) => TripInvite(
      j['id'] as String,
      j['rideRequestId'] as String,
      j['status'] as String,
      j['message'] as String?,
      j['bookingId'] as String?,
      _date(j['createdAt']),
      j['trip'] == null ? null : Trip.fromJson(j['trip'] as Map<String, dynamic>));
}

/// The passenger's own "ride needed" post.
class RideRequest {
  RideRequest(this.id, this.origin, this.destination, this.earliestDeparture, this.latestDeparture, this.seats,
      this.womenOnly, this.note, this.status, this.bookingId, this.matchingTrips, this.invites);

  final String id;
  final GeoLocation origin;
  final GeoLocation destination;
  final DateTime earliestDeparture;
  final DateTime latestDeparture;
  final int seats;
  final bool womenOnly;
  final String? note;

  /// ACTIVE, MATCHED, CANCELLED or EXPIRED.
  final String status;
  final String? bookingId;
  final int matchingTrips;
  final List<TripInvite> invites;

  bool get isActive => status == 'ACTIVE';
  List<TripInvite> get pendingInvites => invites.where((i) => i.isPending).toList();

  factory RideRequest.fromJson(Map<String, dynamic> j) => RideRequest(
      j['id'] as String,
      GeoLocation.fromJson(j['origin'] as Map<String, dynamic>),
      GeoLocation.fromJson(j['destination'] as Map<String, dynamic>),
      _date(j['earliestDeparture'])!,
      _date(j['latestDeparture'])!,
      (j['seats'] as num).toInt(),
      j['womenOnly'] == true,
      j['note'] as String?,
      j['status'] as String,
      j['bookingId'] as String?,
      (j['matchingTrips'] ?? 0) as int,
      _list(j['invites'], TripInvite.fromJson));
}

/// A passenger whose request fits the driver's trip (first name and area only, for privacy).
class RequestMatch {
  RequestMatch(this.requestId, this.passenger, this.pickupArea, this.dropoffArea, this.pickupDistanceFromRouteM,
      this.dropoffDistanceFromRouteM, this.earliestDeparture, this.latestDeparture, this.estimatedPickupAt, this.seats,
      this.note, this.inviteStatus);

  final String requestId;
  final UserSummary passenger;
  final String pickupArea;
  final String dropoffArea;
  final double pickupDistanceFromRouteM;
  final double dropoffDistanceFromRouteM;
  final DateTime earliestDeparture;
  final DateTime latestDeparture;
  final DateTime estimatedPickupAt;
  final int seats;
  final String? note;

  /// null when not invited yet; otherwise PENDING, ACCEPTED, DECLINED or CANCELLED.
  final String? inviteStatus;

  factory RequestMatch.fromJson(Map<String, dynamic> j) => RequestMatch(
      j['requestId'] as String,
      UserSummary.fromJson(j['passenger'] as Map<String, dynamic>),
      j['pickupArea'] as String,
      j['dropoffArea'] as String,
      _d(j['pickupDistanceFromRouteM']),
      _d(j['dropoffDistanceFromRouteM']),
      _date(j['earliestDeparture'])!,
      _date(j['latestDeparture'])!,
      _date(j['estimatedPickupAt'])!,
      (j['seats'] as num).toInt(),
      j['note'] as String?,
      j['inviteStatus'] as String?);
}

const weekdayShort = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];

/// "Mon–Fri", "Every day", "Mon, Wed, Fri". [days] are ISO numbers (1 = Monday).
String daysLabel(List<int> days) {
  final d = [...days]..sort();
  if (d.length == 7) return 'Every day';
  if (d.length == 5 && d.first == 1 && d.last == 5) return 'Mon–Fri';
  if (d.length == 2 && d.first == 6 && d.last == 7) return 'Weekends';
  return d.map((x) => weekdayShort[x - 1]).join(', ');
}

/// A repeat ride: the same trip on chosen weekdays.
class TripSeries {
  TripSeries(this.id, this.origin, this.destination, this.days, this.departureTime, this.startDate, this.endDate,
      this.active, this.seats, this.pricePerSeat, this.upcomingTrips, this.createdNow);

  final String id;
  final GeoLocation origin;
  final GeoLocation destination;
  final List<int> days;
  final String departureTime;
  final DateTime? startDate;
  final DateTime? endDate;
  final bool active;
  final int seats;
  final double pricePerSeat;
  final int upcomingTrips;
  final int createdNow;

  factory TripSeries.fromJson(Map<String, dynamic> j) => TripSeries(
      j['id'] as String,
      GeoLocation.fromJson(j['origin'] as Map<String, dynamic>),
      GeoLocation.fromJson(j['destination'] as Map<String, dynamic>),
      (j['days'] as List).map((e) => (e as num).toInt()).toList(),
      j['departureTime'] as String,
      j['startDate'] == null ? null : DateTime.parse(j['startDate'] as String),
      j['endDate'] == null ? null : DateTime.parse(j['endDate'] as String),
      j['active'] == true,
      (j['seats'] as num).toInt(),
      _d(j['pricePerSeat']),
      (j['upcomingTrips'] ?? 0) as int,
      (j['createdNow'] ?? 0) as int);
}

/// A passenger's regular journey; seats are requested automatically on matching rides.
class SavedRoute {
  SavedRoute(this.id, this.origin, this.destination, this.days, this.leaveFrom, this.leaveUntil, this.seats,
      this.womenOnly, this.autoRequest, this.active, this.requestsSent, this.matchesFoundNow, [this.pairId,
      this.vehiclePref = 'ANY']);

  /// ANY, CAR or BIKE.
  final String vehiclePref;

  final String id;

  /// Shared with its return trip ("I also travel back"); null for a one-way route.
  final String? pairId;
  final GeoLocation origin;
  final GeoLocation destination;
  final List<int> days;
  final String leaveFrom;
  final String leaveUntil;
  final int seats;
  final bool womenOnly;
  final bool autoRequest;
  final bool active;
  final int requestsSent;
  final int matchesFoundNow;

  factory SavedRoute.fromJson(Map<String, dynamic> j) => SavedRoute(
      j['id'] as String,
      GeoLocation.fromJson(j['origin'] as Map<String, dynamic>),
      GeoLocation.fromJson(j['destination'] as Map<String, dynamic>),
      (j['days'] as List).map((e) => (e as num).toInt()).toList(),
      j['leaveFrom'] as String,
      j['leaveUntil'] as String,
      (j['seats'] as num).toInt(),
      j['womenOnly'] == true,
      j['autoRequest'] == true,
      j['active'] == true,
      (j['requestsSent'] ?? 0) as int,
      (j['matchesFoundNow'] ?? 0) as int,
      j['pairId'] as String?,
      (j['vehiclePref'] as String?) ?? 'ANY');
}

/// Where the car is during a trip.
class LiveLocation {
  LiveLocation(this.lat, this.lng, this.updatedAt);

  final double lat;
  final double lng;
  final DateTime? updatedAt;

  factory LiveLocation.fromJson(Map<String, dynamic> j) => LiveLocation(_d(j['lat']), _d(j['lng']), _date(j['updatedAt']));
}

// ---------------------------------------------------------------- driver plan & earnings

DateTime? _dtOrNull(dynamic v) => v == null ? null : DateTime.parse(v as String).toLocal();

/// Free rides, subscription and earnings totals for the driver. Passengers never pay a plan.
class DriverPlan {
  DriverPlan(this.json);

  final Map<String, dynamic> json;

  int get freeRides => (json['freeRides'] as num).toInt();
  int get bonusRides => (json['bonusRides'] as num? ?? 0).toInt();
  int get completedRides => (json['completedRides'] as num).toInt();
  int get freeRidesLeft => (json['freeRidesLeft'] as num).toInt();
  bool get subscribed => json['subscribed'] == true;
  DateTime? get subscriptionEndsAt => _dtOrNull(json['subscriptionEndsAt']);
  double get commissionPercentNow => _d(json['commissionPercentNow']);
  double get commissionPercent => _d(json['commissionPercent']);
  double get priceMonthly => _d(json['priceMonthly']);
  double get priceYearly => _d(json['priceYearly']);
  bool get paymentsEnabled => json['paymentsEnabled'] == true;
  double get pendingAmount => _d(json['pendingAmount']);
  double get paidOutAmount => _d(json['paidOutAmount']);
  double get totalEarned => _d(json['totalEarned']);
  String? get payoutUpiId => json['payoutUpiId'] as String?;
  String? get payoutAccountName => json['payoutAccountName'] as String?;
  bool get onFreeRides => freeRidesLeft > 0;

  /// Rides only bikes: sees the cheaper bike plan prices.
  bool get bikeRider => json['bikeRider'] == true;

  static String pct(double v) => v == v.roundToDouble() ? v.toInt().toString() : v.toString();
}

class DriverEarning {
  DriverEarning(this.id, this.tripId, this.route, this.departureAt, this.gross, this.commissionPercent, this.commission,
      this.net, this.reason, this.status);

  final String id;
  final String tripId;
  final String route;
  final DateTime departureAt;
  final double gross;
  final double commissionPercent;
  final double commission;
  final double net;
  final String reason; // FREE_RIDE, SUBSCRIBED, COMMISSION
  final String status; // PENDING, PAID_OUT

  factory DriverEarning.fromJson(Map<String, dynamic> j) => DriverEarning(
      j['id'] as String,
      j['tripId'] as String,
      j['route'] as String,
      DateTime.parse(j['departureAt'] as String).toLocal(),
      _d(j['gross']),
      _d(j['commissionPercent']),
      _d(j['commission']),
      _d(j['net']),
      j['reason'] as String,
      j['status'] as String);
}

// ---------------------------------------------------------------- refer friends

class ReferralFriend {
  ReferralFriend(this.friend, this.status, this.ridesEarned, this.joinedAt);

  final UserSummary? friend;
  final String status; // PENDING, REWARDED
  final int ridesEarned;
  final DateTime joinedAt;

  factory ReferralFriend.fromJson(Map<String, dynamic> j) => ReferralFriend(
      j['friend'] == null ? null : UserSummary.fromJson(j['friend'] as Map<String, dynamic>),
      j['status'] as String,
      (j['ridesEarned'] as num).toInt(),
      DateTime.parse(j['joinedAt'] as String).toLocal());
}

/// My share code, the friends I invited and the extra free rides earned (both sides, after a first ride).
class ReferralSummary {
  ReferralSummary(Map<String, dynamic> j)
      : code = j['code'] as String,
        bonusRidesPerFriend = (j['bonusRidesPerFriend'] as num).toInt(),
        invited = (j['invited'] as num).toInt(),
        rewarded = (j['rewarded'] as num).toInt(),
        bonusRidesEarned = (j['bonusRidesEarned'] as num).toInt(),
        referredBy = j['referredBy'] == null ? null : UserSummary.fromJson(j['referredBy'] as Map<String, dynamic>),
        referredByStatus = j['referredByStatus'] as String?,
        canApplyCode = j['canApplyCode'] == true,
        friends = [for (final f in (j['friends'] as List? ?? const [])) ReferralFriend.fromJson(f as Map<String, dynamic>)];

  final String code;
  final int bonusRidesPerFriend;
  final int invited;
  final int rewarded;
  final int bonusRidesEarned;
  final UserSummary? referredBy;
  final String? referredByStatus;
  final bool canApplyCode;
  final List<ReferralFriend> friends;
}

// ---------------------------------------------------------------- offers (promo codes)

/// An offer the team created. The passenger applies its code before paying; the platform covers the saving.
class Offer {
  Offer(Map<String, dynamic> j)
      : id = j['id'] as String,
        code = j['code'] as String,
        title = j['title'] as String,
        description = j['description'] as String?,
        isPercent = j['discountType'] == 'PERCENT',
        value = _d(j['discountValue']),
        maxDiscount = j['maxDiscount'] == null ? null : _d(j['maxDiscount']),
        minFare = _d(j['minFare']),
        firstRideOnly = j['firstRideOnly'] == true,
        vehicleKind = (j['vehicleKind'] as String?) ?? 'ANY',
        endsAt = _date(j['endsAt']),
        usesLeftForMe = (j['usesLeftForMe'] as num? ?? 0).toInt(),
        available = j['available'] == true,
        unavailableReason = j['unavailableReason'] as String?;

  final String id;
  final String code;
  final String title;
  final String? description;
  final bool isPercent;
  final double value;
  final double? maxDiscount;
  final double minFare;
  final bool firstRideOnly;

  /// ANY, CAR or BIKE.
  final String vehicleKind;
  final DateTime? endsAt;
  final int usesLeftForMe;
  final bool available;
  final String? unavailableReason;
}

class OffersSummary {
  OffersSummary(Map<String, dynamic> j)
      : offers = [for (final o in (j['offers'] as List? ?? const [])) Offer(o as Map<String, dynamic>)],
        totalSaved = _d(j['totalSaved']),
        offersUsed = (j['offersUsed'] as num? ?? 0).toInt();

  final List<Offer> offers;
  final double totalSaved;
  final int offersUsed;
}

/// The offer applied to a booking: the fare, the saving and what is left to pay.
class AppliedOffer {
  AppliedOffer(Map<String, dynamic> j)
      : code = j['code'] as String,
        title = j['title'] as String,
        fare = _d(j['fare']),
        discount = _d(j['discount']),
        payable = _d(j['payable']);

  final String code;
  final String title;
  final double fare;
  final double discount;
  final double payable;
}
