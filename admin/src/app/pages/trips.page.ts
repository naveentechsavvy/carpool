import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { Page, Trip } from '../core/models';
import { ReasonDialog } from '../shared/reason-dialog';
import { FilterChips, Pager, StatusBadge, inr, km, shortPlace, statusOptions } from '../shared/ui';

@Component({
  selector: 'app-trips',
  imports: [DatePipe, RouterLink, StatusBadge, Pager, FilterChips, ReasonDialog],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Trips</h1><div class="muted">All published, ongoing and past trips</div></div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert success">{{ message() }}</div> }
      <app-filter-chips label="Status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />
      <div class="table-wrap">
        <table>
          <thead><tr><th>Departure</th><th>Route</th><th>Driver</th><th>Vehicle</th><th class="num">Seats</th>
            <th class="num">Price/seat</th><th>Distance</th><th>Status</th><th></th></tr></thead>
          <tbody>
            @for (t of page()?.items ?? []; track t.id) {
              <tr>
                <td>{{ t.departureAt | date: 'd MMM y, HH:mm' }}</td>
                <td>{{ short(t.origin.address) }} → {{ short(t.destination.address) }}</td>
                <td><a [routerLink]="['/users', t.driver.id]">{{ t.driver.fullName }}</a></td>
                <td>{{ t.vehicle ? t.vehicle.make + ' ' + t.vehicle.model : '—' }}</td>
                <td class="num">{{ t.seatsTotal - t.seatsAvailable }}/{{ t.seatsTotal }} booked</td>
                <td class="num">{{ inr(t.pricePerSeat) }}</td>
                <td>{{ km(t.routeDistanceM) }} <span class="small muted">{{ t.routeSource === 'OSRM' ? 'road' : 'straight' }}</span></td>
                <td><app-status [status]="t.status" />
                  @if (t.cancellationReason) { <div class="small muted">{{ t.cancellationReason }}</div> }</td>
                <td class="row">
                  <a class="btn small" [routerLink]="['/bookings']" [queryParams]="{ tripId: t.id }">Bookings</a>
                  @if (t.status === 'PUBLISHED' || t.status === 'DRAFT') {
                    <button class="btn small danger" (click)="startCancel(t)">Cancel</button>
                  }
                </td>
              </tr>
            } @empty { <tr><td colspan="9" class="empty">No trips</td></tr> }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
      <app-reason-dialog #cancel title="Cancel trip" hint="All passengers are notified and fully refunded."
        [presets]="cancelReasons" action="Cancel trip" (confirmed)="doCancel($event)" />
    </div>
  `,
})
export class TripsPage implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly inr = inr;
  protected readonly km = km;
  protected readonly short = shortPlace;
  protected readonly status = signal('');
  protected readonly page = signal<Page<Trip> | null>(null);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly statuses = statusOptions(['PUBLISHED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED', 'DRAFT']);
  private readonly cancelDialog = viewChild.required<ReasonDialog>('cancel');
  private target: Trip | null = null;

  protected readonly cancelReasons = [
    'The trip was reported as unsafe',
    'The driver asked us to cancel it',
    'This is a duplicate trip',
    'The route or details are wrong',
    'The trip breaks our community rules',
  ];

  ngOnInit(): void {
    this.go(0);
  }

  go(page: number): void {
    this.api.trips({ status: this.status(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  startCancel(t: Trip): void {
    this.target = t;
    this.cancelDialog().open();
  }

  doCancel(reason: string): void {
    const t = this.target;
    if (!t) return;
    this.api.cancelTrip(t.id, reason).subscribe({
      next: () => { this.message.set('Trip cancelled; passengers notified'); this.go(this.page()?.page ?? 0); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
