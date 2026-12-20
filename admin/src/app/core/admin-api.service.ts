import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';

import { API_BASE_URL } from './config';
import {
  AdminBooking, AdminDriverVerification, AdminPayment, AdminWomenVerification, AdminUser, AdminUserDetail, AdminVehicle, Analytics,
  ApiError, AuditLog, DriverPayout, DriverSubscription, Offer, OfferRequest, Page, PlanOverview, PlanSettings, Report, SosEvent,
  Stats, Trip,
} from './models';

type Query = Record<string, string | number | null | undefined>;

/** Typed wrapper around /api/v1/admin/** (every call requires an ADMIN token). */
@Injectable({ providedIn: 'root' })
export class AdminApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/api/v1/admin`;

  private params(q: Query): HttpParams {
    let p = new HttpParams();
    for (const [k, v] of Object.entries(q)) {
      if (v !== null && v !== undefined && v !== '') p = p.set(k, String(v));
    }
    return p;
  }

  stats = () => this.http.get<Stats>(`${this.base}/stats`);
  analytics = (days: number) => this.http.get<Analytics>(`${this.base}/analytics`, { params: this.params({ days }) });
  activity = (page: number) => this.http.get<Page<AuditLog>>(`${this.base}/activity`, { params: this.params({ page, size: 50 }) });

  users = (q: Query) => this.http.get<Page<AdminUser>>(`${this.base}/users`, { params: this.params(q) });
  user = (id: string) => this.http.get<AdminUserDetail>(`${this.base}/users/${id}`);
  suspend = (id: string, reason: string) => this.http.post(`${this.base}/users/${id}/suspend`, { reason });
  deleteUser = (id: string, reason: string) => this.http.post(`${this.base}/users/${id}/delete`, { reason });
  activate = (id: string) => this.http.post(`${this.base}/users/${id}/activate`, {});

  driverVerifications = (q: Query) =>
    this.http.get<Page<AdminDriverVerification>>(`${this.base}/driver-verifications`, { params: this.params(q) });
  approveDriver = (id: string) => this.http.post(`${this.base}/driver-verifications/${id}/approve`, {});
  rejectDriver = (id: string, reason: string) => this.http.post(`${this.base}/driver-verifications/${id}/reject`, { reason });
  /** Deletes a wrongly uploaded licence; the user is asked, with the reason, to upload it again. */
  removeDriverLicence = (id: string, reason: string) =>
    this.http.post(`${this.base}/driver-verifications/${id}/remove`, { reason });
  approveBike = (id: string) => this.http.post(`${this.base}/driver-verifications/${id}/bike/approve`, {});
  rejectBike = (id: string, reason: string) => this.http.post(`${this.base}/driver-verifications/${id}/bike/reject`, { reason });

  womenVerifications = (q: Query) =>
    this.http.get<Page<AdminWomenVerification>>(`${this.base}/women-verifications`, { params: this.params(q) });
  approveWoman = (id: string) => this.http.post(`${this.base}/women-verifications/${id}/approve`, {});
  rejectWoman = (id: string, reason: string) => this.http.post(`${this.base}/women-verifications/${id}/reject`, { reason });

  vehicles = (q: Query) => this.http.get<Page<AdminVehicle>>(`${this.base}/vehicles`, { params: this.params(q) });
  /** message is required by the server when the vehicle has no photo yet. */
  approveVehicle = (id: string, message?: string) =>
    this.http.post(`${this.base}/vehicles/${id}/approve`, message ? { message } : {});
  rejectVehicle = (id: string, reason: string) => this.http.post(`${this.base}/vehicles/${id}/reject`, { reason });
  /** Removes a wrongly uploaded document; the owner is notified with the reason and asked to upload it again. */
  removeVehicleDocument = (vehicleId: string, documentId: string, reason: string) =>
    this.http.post(`${this.base}/vehicles/${vehicleId}/documents/${documentId}/remove`, { reason });

  trips = (q: Query) => this.http.get<Page<Trip>>(`${this.base}/trips`, { params: this.params(q) });
  cancelTrip = (id: string, reason: string) => this.http.post(`${this.base}/trips/${id}/cancel`, { reason });
  bookings = (q: Query) => this.http.get<Page<AdminBooking>>(`${this.base}/bookings`, { params: this.params(q) });

  reports = (q: Query) => this.http.get<Page<Report>>(`${this.base}/reports`, { params: this.params(q) });
  updateReport = (id: string, status: string, adminNotes: string) =>
    this.http.patch<Report>(`${this.base}/reports/${id}`, { status, adminNotes });

  payments = (q: Query) => this.http.get<Page<AdminPayment>>(`${this.base}/payments`, { params: this.params(q) });
  retryRefund = (id: string) => this.http.post(`${this.base}/payments/${id}/retry-refund`, {});

  sos = (q: Query) => this.http.get<Page<SosEvent>>(`${this.base}/sos`, { params: this.params(q) });
  resolveSos = (id: string) => this.http.post(`${this.base}/sos/${id}/resolve`, {});

  // driver plans & payouts
  planOverview = () => this.http.get<PlanOverview>(`${this.base}/plan-overview`);
  savePlanSettings = (s: PlanSettings) => this.http.put<PlanSettings>(`${this.base}/plan-settings`, s);
  subscriptions = () => this.http.get<DriverSubscription[]>(`${this.base}/subscriptions`);
  payouts = () => this.http.get<DriverPayout[]>(`${this.base}/payouts`);
  recordPayout = (driverId: string, reference: string, note?: string) =>
    this.http.post<DriverPayout>(`${this.base}/payouts`, { driverId, reference, note });
  giftSubscription = (driverId: string, days: number, note?: string) =>
    this.http.post(`${this.base}/drivers/${driverId}/gift-subscription`, { days, note });

  // offers (promo codes)
  offers = () => this.http.get<Offer[]>(`${this.base}/offers`);
  createOffer = (o: OfferRequest) => this.http.post<Offer>(`${this.base}/offers`, o);
  updateOffer = (id: string, o: OfferRequest) => this.http.put<Offer>(`${this.base}/offers/${id}`, o);
  setOfferActive = (id: string, active: boolean) => this.http.post<Offer>(`${this.base}/offers/${id}/active`, { active });

  /** Loads a protected document (licence, RC...) with the admin token and returns a temporary object URL. */
  documentUrl(path: string): Observable<string> {
    const url = path.startsWith('http') ? path : `${API_BASE_URL}${path}`;
    return this.http.get(url, { responseType: 'blob' }).pipe(map((blob) => URL.createObjectURL(blob)));
  }
}

/** Human-readable message from any HTTP error. */
export function errorMessage(err: unknown): string {
  if (err instanceof HttpErrorResponse) {
    const body = err.error as ApiError | null;
    if (body?.message) return body.message;
    if (err.status === 0) return 'Cannot reach the server. Is the backend running on port 8081?';
    return `Request failed (${err.status})`;
  }
  return err instanceof Error ? err.message : 'Something went wrong';
}
