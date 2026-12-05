import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { AdminBooking, Page } from '../core/models';
import { FilterChips, Pager, StatusBadge, inr, statusOptions } from '../shared/ui';

@Component({
  selector: 'app-bookings',
  imports: [DatePipe, RouterLink, StatusBadge, Pager, FilterChips],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Bookings</h1>
        <div class="muted">{{ tripId() ? 'Bookings for one trip' : 'All seat requests and bookings' }}</div></div>
        @if (tripId()) { <a routerLink="/bookings" class="btn">Show all bookings</a> }
      </div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      <app-filter-chips label="Status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />
      <div class="table-wrap">
        <table>
          <thead><tr><th>Requested</th><th>Trip</th><th>Departure</th><th>Passenger</th><th class="num">Seats</th>
            <th class="num">Amount</th><th>Payment</th><th>Status</th></tr></thead>
          <tbody>
            @for (row of page()?.items ?? []; track row.booking.id) {
              <tr>
                <td>{{ row.booking.createdAt | date: 'd MMM, HH:mm' }}</td>
                <td>{{ row.tripTitle }}</td>
                <td>{{ row.departureAt | date: 'd MMM y, HH:mm' }}</td>
                <td><a [routerLink]="['/users', row.booking.passenger.id]">{{ row.booking.passenger.fullName }}</a></td>
                <td class="num">{{ row.booking.seats }}</td>
                <td class="num">{{ inr(row.booking.totalAmount) }}</td>
                <td>@if (row.booking.paymentStatus) { <app-status [status]="row.booking.paymentStatus" /> } @else { <span class="muted">Not paid</span> }</td>
                <td><app-status [status]="row.booking.status" />
                  @if (row.booking.cancellationReason) { <div class="small muted">{{ row.booking.cancellationReason }}</div> }</td>
              </tr>
            } @empty { <tr><td colspan="8" class="empty">No bookings</td></tr> }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
    </div>
  `,
})
export class BookingsPage implements OnInit {
  /** Optional ?tripId=… query parameter (bound by the router). */
  readonly tripId = input<string>();
  private readonly api = inject(AdminApi);
  protected readonly inr = inr;
  protected readonly status = signal('');
  protected readonly page = signal<Page<AdminBooking> | null>(null);
  protected readonly error = signal('');
  protected readonly statuses = statusOptions(['PENDING', 'ACCEPTED', 'COMPLETED', 'REJECTED', 'CANCELLED']);

  ngOnInit(): void {
    this.go(0);
  }

  go(page: number): void {
    this.api.bookings({ status: this.status(), tripId: this.tripId(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
