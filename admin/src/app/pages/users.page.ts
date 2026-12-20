import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { AdminUser, Page } from '../core/models';
import { FilterChips, Pager, StatusBadge, statusOptions } from '../shared/ui';

@Component({
  selector: 'app-users',
  imports: [FormsModule, RouterLink, DatePipe, StatusBadge, Pager, FilterChips],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Users</h1><div class="muted">Drivers and passengers share one account type</div></div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      <div class="filters">
        <input [(ngModel)]="q" (keyup.enter)="go(0)" placeholder="Search name, phone or email" style="min-width:260px" />
        <button class="btn" (click)="go(0)">Search</button>
      </div>
      <app-filter-chips label="Account status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />
      <div class="table-wrap">
        <table>
          <thead><tr><th>Name</th><th>Phone</th><th>Email</th><th>Role</th><th>Status</th><th>Licence</th>
            <th class="num">Rating</th><th>Joined</th></tr></thead>
          <tbody>
            @for (u of page()?.items ?? []; track u.id) {
              <tr>
                <td><a [routerLink]="['/users', u.id]">{{ u.fullName || '—' }}</a></td>
                <td>{{ u.phone }}</td>
                <td>{{ u.email || '—' }}</td>
                <td><app-status [status]="u.role" /></td>
                <td><app-status [status]="u.status" /></td>
                <td>@if (u.driverLicenceStatus) { <app-status [status]="u.driverLicenceStatus" /> } @else { <span class="muted">—</span> }</td>
                <td class="num">{{ u.ratingCount ? (u.ratingAvg + ' (' + u.ratingCount + ')') : '—' }}</td>
                <td>{{ u.createdAt | date: 'd MMM y' }}</td>
              </tr>
            } @empty {
              <tr><td colspan="8" class="empty">No users found</td></tr>
            }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
    </div>
  `,
})
export class UsersPage implements OnInit {
  private readonly api = inject(AdminApi);
  protected q = '';
  protected readonly status = signal('');
  protected readonly page = signal<Page<AdminUser> | null>(null);
  protected readonly error = signal('');
  protected readonly statuses = statusOptions(['ACTIVE', 'SUSPENDED', 'DEACTIVATED', 'DELETED']);

  ngOnInit(): void {
    this.go(0);
  }

  go(page: number): void {
    this.api.users({ q: this.q, status: this.status(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
