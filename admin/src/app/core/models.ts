// Types matching the backend's admin API responses.

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface UserSummary {
  id: string;
  fullName: string;
  photoUrl?: string;
  ratingAvg: number;
  ratingCount: number;
  verifiedDriver: boolean;
}

export interface Location {
  address: string;
  lat: number;
  lng: number;
}

export interface Stats {
  totalUsers: number;
  activeUsers: number;
  suspendedUsers: number;
  newUsersLast7Days: number;
  verifiedDrivers: number;
  pendingDriverVerifications: number;
  pendingVehicleVerifications: number;
  upcomingPublishedTrips: number;
  completedTrips: number;
  cancelledTrips: number;
  pendingBookings: number;
  acceptedBookings: number;
  completedBookings: number;
  totalPaidAmount: number;
  openReports: number;
  activeSosAlerts: number;
  pendingWomenVerifications: number;
  openRideRequests: number;
}

export interface DailyPoint {
  day: string;
  newUsers: number;
  tripsCreated: number;
  bookingsCreated: number;
  paidAmount: number;
}

export interface Analytics {
  days: number;
  points: DailyPoint[];
}

export interface AdminUser {
  id: string;
  phone: string;
  email?: string;
  fullName?: string;
  role: string;
  status: string;
  ratingAvg: number;
  ratingCount: number;
  driverLicenceStatus?: string;
  createdAt: string;
  lastLoginAt?: string;
}

export interface VehicleDocument {
  id: string;
  documentType: string;
  contentType: string;
  sizeBytes: number;
  uploadedAt: string;
  contentUrl: string;
  /** PHOTO only: plate text the app read from the photo, and the server's comparison with the number. */
  plateRead?: string;
  plateCheck?: 'MATCHED' | 'MISMATCH' | 'NOT_CHECKED';
}

export interface Vehicle {
  id: string;
  vehicleType: string;
  make: string;
  model: string;
  color: string;
  manufactureYear?: number;
  registrationNumber: string;
  seatCapacity: number;
  /** ELECTRIC or FUEL (petrol, diesel, CNG). */
  powerType: 'ELECTRIC' | 'FUEL';
  verificationStatus: string;
  verified: boolean;
  rejectionReason?: string;
  active: boolean;
  /** Approved without a photo: the photo is due by this time (ISO). */
  photoDueAt?: string | null;
  documents: VehicleDocument[];
}

export interface DriverVerification {
  id: string;
  licenceNumber: string;
  licenceExpiry: string;
  status: string;
  rejectionReason?: string;
  submittedAt: string;
  reviewedAt?: string;
}

export interface EmergencyContact {
  id: string;
  name: string;
  phone: string;
  relationship?: string;
}

export interface AdminUserDetail {
  user: AdminUser;
  driverVerification?: DriverVerification;
  vehicles: Vehicle[];
  tripsAsDriver: number;
  completedBookingsAsPassenger: number;
  reportsAgainst: number;
  emergencyContacts: EmergencyContact[];
}

export interface AdminWomenVerification {
  id: string;
  user: UserSummary;
  phone: string;
  gender?: string;
  status: string;
  rejectionReason?: string;
  submittedAt: string;
  reviewedAt?: string;
  documentUrl: string;
}

export interface AdminDriverVerification {
  id: string;
  user: UserSummary;
  phone: string;
  licenceNumber: string;
  licenceExpiry: string;
  status: string;
  rejectionReason?: string;
  submittedAt: string;
  reviewedAt?: string;
  documentUrl: string;
  /** The licence covers cars. */
  coversCar: boolean;
  /** Two-wheeler approval: NONE, PENDING, APPROVED or REJECTED. */
  bikeStatus: string;
}

export interface AdminVehicle {
  vehicle: Vehicle;
  owner: UserSummary;
  /** Last change by the owner: for a pending vehicle, when it started waiting for review. */
  submittedAt: string;
}

export interface Trip {
  id: string;
  driver: UserSummary;
  vehicle?: { make: string; model: string; color: string; registrationNumber: string; verified: boolean };
  origin: Location;
  destination: Location;
  departureAt: string;
  seatsTotal: number;
  seatsAvailable: number;
  pricePerSeat: number;
  status: string;
  cancellationReason?: string;
  routeDistanceM?: number;
  routeDurationS?: number;
  routeSource?: string;
  createdAt: string;
}

export interface Booking {
  id: string;
  tripId: string;
  passenger: UserSummary;
  seats: number;
  pickup: Location;
  dropoff: Location;
  totalAmount: number;
  status: string;
  cancellationReason?: string;
  paymentStatus?: string;
  createdAt: string;
}

export interface AdminBooking {
  booking: Booking;
  driverId: string;
  tripTitle: string;
  departureAt: string;
}

export interface Report {
  id: string;
  reporter: UserSummary;
  reportedUser: UserSummary;
  tripId?: string;
  category: string;
  description: string;
  status: string;
  adminNotes?: string;
  createdAt: string;
  resolvedAt?: string;
}

export interface Payment {
  id: string;
  bookingId: string;
  tripId?: string;
  amount: number;
  currency: string;
  status: string;
  providerOrderId: string;
  providerPaymentId?: string;
  failureReason?: string;
  refundAmount?: number;
  paidAt?: string;
  refundedAt?: string;
  createdAt: string;
}

export interface AdminPayment {
  payment: Payment;
  payer: UserSummary;
}

export interface SosEvent {
  id: string;
  user: UserSummary;
  userPhone?: string;
  tripId?: string;
  lat?: number;
  lng?: number;
  message?: string;
  status: string;
  createdAt: string;
  resolvedAt?: string;
}

export interface AuditLog {
  id: number;
  actorId?: string;
  actorName: string;
  action: string;
  targetType?: string;
  targetId?: string;
  details?: string;
  createdAt: string;
}

export interface Me {
  id: string;
  fullName: string;
  role: string;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  expiresInSeconds: number;
  user: Me;
}

export interface ApiError {
  status: number;
  code: string;
  message: string;
  fieldErrors?: Record<string, string>;
}

// ---- driver plans & payouts

export interface PlanSettings {
  freeRides: number;
  commissionPercent: number;
  priceMonthly: number;
  priceYearly: number;
  /** Extra free rides each side gets when a referred friend completes a first ride. */
  referralBonusRides: number;
  /** Bike-only riders: cheaper plan prices. */
  bikePriceMonthly: number;
  bikePriceYearly: number;
  /** Longest bike ride (km) and highest bike price per km (keeps it cost-sharing). */
  bikeMaxKm: number;
  bikeMaxPricePerKm: number;
}

export interface PayoutDue {
  driver: UserSummary;
  phone: string;
  upiId: string | null;
  accountName: string | null;
  amount: number;
  bookings: number;
  oldest: string;
}

export interface PlanOverview {
  settings: PlanSettings;
  activeSubscriptions: number;
  subscriptionRevenue: number;
  payoutsDue: number;
  commissionEarned: number;
  due: PayoutDue[];
}

export interface DriverSubscription {
  id: string;
  driver: UserSummary;
  phone: string;
  plan: 'MONTHLY' | 'YEARLY' | 'GIFT';
  amount: number;
  status: string;
  startsAt: string | null;
  endsAt: string | null;
  note: string | null;
  createdAt: string;
}

export interface DriverPayout {
  id: string;
  driver: UserSummary;
  amount: number;
  upiId: string | null;
  reference: string;
  note: string | null;
  paidAt: string;
}

/** An offer (promo code) passengers apply before paying; the platform covers the discount. */
export interface Offer {
  id: string;
  code: string;
  title: string;
  description: string | null;
  discountType: 'PERCENT' | 'FLAT';
  discountValue: number;
  maxDiscount: number | null;
  minFare: number;
  firstRideOnly: boolean;
  vehicleKind: 'ANY' | 'CAR' | 'BIKE';
  showInApp: boolean;
  startsAt: string | null;
  endsAt: string | null;
  maxUses: number | null;
  perUserLimit: number;
  active: boolean;
  used: number;
  totalDiscount: number;
  createdAt: string;
}

export type OfferRequest = Omit<Offer, 'id' | 'used' | 'totalDiscount' | 'createdAt'>;
