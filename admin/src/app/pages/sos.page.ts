import { DatePipe } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { ConfirmService } from '../shared/confirm-dialog';
import { Page, SosEvent } from '../core/models';
import { FilterChips, Pager, StatusBadge, statusOptions } from '../shared/ui';

/** SOS alerts. The list refreshes every 30 seconds while this page is open. */
@Component({
  selector: 'app-sos',
  imports: [DatePipe, RouterLink, StatusBadge, Pager, FilterChips],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>SOS alerts</h1>
        <div class="muted">Contact the user immediately. If they are in danger, involve emergency services (112).</div></div>
        <button class="btn" (click)="go(page()?.page ?? 0)">Refresh</button></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      <app-filter-chips label="Status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />
      <div class="table-wrap">
        <table>
          <thead><tr><th>Time</th><th>User</th><th>Phone</th><th>Location</th><th>Trip</th><th>Message</th><th>Status</th><th></th></tr></thead>
          <tbody>
            @for (s of page()?.items ?? []; track s.id) {
              <tr>
                <td>{{ s.createdAt | date: 'd MMM, HH:mm:ss' }}</td>
                <td><a [routerLink]="['/users', s.user.id]">{{ s.user.fullName }}</a></td>
                <td>@if (s.userPhone) { <a [href]="'tel:' + s.userPhone">{{ s.userPhone }}</a> }</td>
                <td>
                  @if (s.lat !== null && s.lat !== undefined) {
                    <a target="_blank" rel="noopener" [href]="mapUrl(s)">Open map</a>
                  } @else { <span class="muted">Not shared</span> }
                </td>
                <td>@if (s.tripId) { <a [routerLink]="['/bookings']" [queryParams]="{ tripId: s.tripId }">Trip bookings</a> } @else { — }</td>
                <td>{{ s.message || '—' }}</td>
                <td><app-status [status]="s.status" /></td>
                <td>@if (s.status === 'ACTIVE') { <button class="btn small primary" (click)="resolve(s)">Mark resolved</button> }</td>
              </tr>
            } @empty { <tr><td colspan="8" class="empty">No SOS alerts</td></tr> }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
    </div>
  `,
})
export class SosPage implements OnInit, OnDestroy {
  private readonly api = inject(AdminApi);
  private readonly confirmer = inject(ConfirmService);
  protected readonly status = signal('ACTIVE');
  protected readonly page = signal<Page<SosEvent> | null>(null);
  protected readonly error = signal('');
  protected readonly statuses = statusOptions(['ACTIVE', 'RESOLVED']);
  private timer?: ReturnType<typeof setInterval>;

  ngOnInit(): void {
    this.go(0);
    this.timer = setInterval(() => this.go(this.page()?.page ?? 0), 30_000);
  }

  ngOnDestroy(): void {
    clearInterval(this.timer);
  }

  mapUrl(s: SosEvent): string {
    return `https://www.openstreetmap.org/?mlat=${s.lat}&mlon=${s.lng}#map=17/${s.lat}/${s.lng}`;
  }

  go(page: number): void {
    this.api.sos({ status: this.status(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  async resolve(s: SosEvent): Promise<void> {
    if (!(await this.confirmer.ask({ title: 'Resolve this SOS alert?', icon: 'sos', tone: 'ok', action: 'Mark resolved',
      message: `Only do this after you have confirmed ${s.user.fullName} is safe.` }))) return;
    this.api.resolveSos(s.id).subscribe({
      next: () => this.go(this.page()?.page ?? 0),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
