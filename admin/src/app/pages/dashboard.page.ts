import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { AuthService } from '../core/auth.service';
import { Analytics, AuditLog, Stats } from '../core/models';
import { BarChart, BarPoint } from '../shared/bar-chart';
import { Icon } from '../shared/icon';
import { FilterChips, inr } from '../shared/ui';

interface Kpi {
  label: string;
  value: string;
  hint: string;
  icon: string;
  link?: string;
  /** '' normal, 'warn' needs attention, 'danger' urgent. Always paired with text, never colour alone. */
  tone?: '' | 'warn' | 'danger';
}

@Component({
  selector: 'app-dashboard',
  imports: [BarChart, FilterChips, RouterLink, DatePipe, Icon],
  template: `
    <div class="page">
      <div class="page-header">
        <div>
          <h1>Dashboard</h1>
          <div class="muted">Welcome back, {{ auth.user()?.fullName }} · {{ today | date: 'EEEE d MMMM y' }}</div>
        </div>
        <button class="btn" (click)="load()"><app-icon name="refresh" [size]="18" /> Refresh</button>
      </div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }

      @if (stats()) {
        <h2 class="section-title">Needs attention</h2>
        <div class="kpis">
          @for (k of attention(); track k.label) {
            <a class="kpi" [class.warn]="k.tone === 'warn'" [class.danger]="k.tone === 'danger'" [routerLink]="k.link">
              <span class="kpi-icon"><app-icon [name]="k.icon" /></span>
              <span class="kpi-body">
                <span class="kpi-label">{{ k.label }}</span>
                <span class="kpi-value">{{ k.value }}</span>
                <span class="kpi-hint">{{ k.hint }}</span>
              </span>
              <app-icon class="kpi-go" name="chevron" [size]="18" />
            </a>
          }
        </div>

        <h2 class="section-title">Platform</h2>
        <div class="kpis">
          @for (k of platform(); track k.label) {
            <a class="kpi" [routerLink]="k.link">
              <span class="kpi-icon"><app-icon [name]="k.icon" /></span>
              <span class="kpi-body">
                <span class="kpi-label">{{ k.label }}</span>
                <span class="kpi-value">{{ k.value }}</span>
                <span class="kpi-hint">{{ k.hint }}</span>
              </span>
            </a>
          }
        </div>
      }

      <div class="tabbar" role="tablist">
        <button role="tab" class="tab" [class.active]="tab() === 'charts'" [attr.aria-selected]="tab() === 'charts'"
                (click)="tab.set('charts')">
          <app-icon name="dashboard" [size]="17" /> Activity over time
        </button>
        <button role="tab" class="tab" [class.active]="tab() === 'activity'" [attr.aria-selected]="tab() === 'activity'"
                (click)="tab.set('activity')">
          <app-icon name="history" [size]="17" /> Recent activity
          @if (activity().length) { <span class="count">{{ activity().length }}</span> }
        </button>
        <span class="spacer"></span>
        @if (tab() === 'charts') {
          <app-filter-chips label="Time range" [options]="ranges" [value]="days()" (selected)="setDays($event)" />
          <button class="btn small" (click)="showTable.set(!showTable())">{{ showTable() ? 'Show charts' : 'Show as table' }}</button>
        } @else {
          <a routerLink="/activity" class="see-all">See all activity →</a>
        }
      </div>

      @if (tab() === 'charts' && analytics(); as a) {
        @if (showTable()) {
          <div class="table-wrap">
            <table>
              <thead><tr><th>Day (UTC)</th><th class="num">New users</th><th class="num">Trips created</th>
                <th class="num">Bookings</th><th class="num">Paid</th></tr></thead>
              <tbody>
                @for (p of a.points; track p.day) {
                  <tr><td>{{ p.day | date: 'EEE d MMM' }}</td><td class="num">{{ p.newUsers }}</td><td class="num">{{ p.tripsCreated }}</td>
                    <td class="num">{{ p.bookingsCreated }}</td><td class="num">{{ inr(p.paidAmount) }}</td></tr>
                }
              </tbody>
            </table>
          </div>
        } @else {
          <div class="grid grid-2">
            <div class="card"><div class="chart-head"><h2>New users</h2><span class="total">{{ totals().users }}</span></div>
              <app-bar-chart [points]="series().users" ariaLabel="New users per day" /></div>
            <div class="card"><div class="chart-head"><h2>Trips created</h2><span class="total">{{ totals().trips }}</span></div>
              <app-bar-chart [points]="series().trips" ariaLabel="Trips created per day" /></div>
            <div class="card"><div class="chart-head"><h2>Booking requests</h2><span class="total">{{ totals().bookings }}</span></div>
              <app-bar-chart [points]="series().bookings" ariaLabel="Booking requests per day" /></div>
            <div class="card"><div class="chart-head"><h2>Payments received</h2><span class="total">{{ inr(totals().paid) }}</span></div>
              <app-bar-chart [points]="series().paid" [format]="inr" ariaLabel="Payments per day" /></div>
          </div>
        }
      }

      @if (tab() === 'activity') {
      <div class="feed card">
        @for (l of activity(); track l.id) {
          <div class="feed-item">
            <span class="feed-icon" [class]="'feed-icon tone-' + tone(l.action)"><app-icon [name]="iconFor(l.action)" [size]="18" /></span>
            <div class="feed-body">
              <div class="feed-line">
                <span class="feed-avatar" [class.admin]="isAdmin(l)">{{ initials(l.actorName) }}</span>
                <strong>{{ l.actorName || 'System' }}</strong>
                <span class="feed-action">{{ readable(l.action).toLowerCase() }}</span>
              </div>
              @if (l.details) { <div class="feed-details">{{ l.details }}</div> }
            </div>
            <span class="feed-time" [title]="(l.createdAt | date: 'd MMM y, HH:mm') ?? ''">{{ ago(l.createdAt) }}</span>
          </div>
        } @empty {
          <div class="empty">No activity yet</div>
        }
      </div>
      }
    </div>
  `,
  styles: `
    .section-title { font-size: 13px; font-weight: 650; text-transform: uppercase; letter-spacing: 0.06em;
      color: var(--text-muted); margin: 8px 0 10px; }
    .section-row { margin: 28px 0 10px; }
    /* Cards fill the row evenly (4 or 5 across on wide screens, fewer on narrow ones). */
    .kpis { display: grid; gap: 14px; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); margin-bottom: 18px; }
    .kpi { display: flex; align-items: flex-start; gap: 14px; padding: 16px; border-radius: var(--radius);
      background: var(--surface); border: 1px solid var(--border); color: inherit; box-shadow: var(--shadow);
      transition: border-color .15s, box-shadow .15s; }
    .kpi:hover { text-decoration: none; border-color: var(--brand); box-shadow: var(--shadow-hover); }
    .kpi-icon { width: 40px; height: 40px; border-radius: 10px; display: grid; place-items: center;
      background: var(--brand-soft); color: var(--brand-strong); flex-shrink: 0; }
    .kpi.warn .kpi-icon { background: var(--warn-soft); color: var(--warn); }
    .kpi.danger { border-color: var(--danger); }
    .kpi.danger .kpi-icon { background: var(--danger-soft); color: var(--danger); }
    .kpi-body { display: flex; flex-direction: column; min-width: 0; flex: 1; }
    .kpi-label { font-size: 13px; color: var(--text-muted); }
    .kpi-value { font-size: 28px; font-weight: 700; line-height: 1.2; margin: 2px 0; font-variant-numeric: tabular-nums; }
    .kpi-hint { font-size: 12px; color: var(--text-muted); }
    .kpi.warn .kpi-hint { color: var(--warn); font-weight: 600; }
    .kpi.danger .kpi-hint { color: var(--danger); font-weight: 600; }
    .kpi-go { color: var(--text-muted); align-self: center; }
    .chart-head { display: flex; align-items: baseline; justify-content: space-between; }
    .chart-head h2 { margin: 0 0 8px; }
    .total { font-size: 20px; font-weight: 700; font-variant-numeric: tabular-nums; }
    .tabbar { display: flex; align-items: center; gap: 4px 6px; flex-wrap: wrap; margin: 26px 0 16px;
      border-bottom: 1px solid var(--border); }
    .tab { font: inherit; font-weight: 600; font-size: 14px; display: inline-flex; align-items: center; gap: 8px;
      padding: 10px 14px; margin-bottom: -1px; border: none; border-bottom: 2.5px solid transparent;
      background: none; color: var(--text-muted); cursor: pointer; border-radius: 8px 8px 0 0;
      transition: color .15s, border-color .15s, background .15s; }
    .tab:hover { color: var(--text); background: var(--surface-2); }
    .tab.active { color: var(--brand-strong); border-bottom-color: var(--brand); }
    .count { font-size: 11px; font-weight: 700; padding: 1px 8px; border-radius: 999px;
      background: var(--brand-soft); color: var(--brand-strong); }
    .tabbar app-filter-chips { margin-bottom: 6px; }
    .tabbar .btn { margin-bottom: 6px; }
    .see-all { margin-bottom: 6px; font-size: 13px; }
    .grid-2 { grid-template-columns: repeat(auto-fit, minmax(420px, 1fr)); }
    .card { padding: 20px 22px; }
    .chart-head h2 { font-size: 14px; color: var(--text-muted); font-weight: 600; }
    .total { font-size: 24px; font-weight: 800; letter-spacing: -0.01em; }

    .feed { padding: 6px 0; }
    .feed-item { display: flex; align-items: center; gap: 14px; padding: 12px 20px; }
    .feed-item + .feed-item { border-top: 1px solid var(--border); }
    .feed-item:hover { background: var(--surface-2); }
    .feed-icon { width: 36px; height: 36px; border-radius: 10px; display: grid; place-items: center; flex-shrink: 0;
      background: var(--brand-soft); color: var(--brand-strong); }
    .feed-icon.tone-ok { background: var(--ok-soft); color: var(--ok); }
    .feed-icon.tone-danger { background: var(--danger-soft); color: var(--danger); }
    .feed-icon.tone-warn { background: var(--warn-soft); color: var(--warn); }
    .feed-body { flex: 1; min-width: 0; }
    .feed-line { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
    .feed-avatar { width: 22px; height: 22px; border-radius: 50%; display: grid; place-items: center;
      font-size: 10px; font-weight: 700; background: var(--surface-2); color: var(--text-muted); border: 1px solid var(--border); }
    .feed-avatar.admin { background: var(--brand); color: var(--on-brand); border-color: var(--brand); }
    .feed-action { color: var(--text-muted); }
    .feed-details { font-size: 13px; color: var(--text-muted); margin: 3px 0 0 30px;
      white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .feed-time { font-size: 12px; color: var(--text-muted); white-space: nowrap; font-variant-numeric: tabular-nums; }
    @media (max-width: 600px) { .grid-2 { grid-template-columns: 1fr; } }
  `,
})
export class DashboardPage implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly auth = inject(AuthService);
  protected readonly inr = inr;
  protected readonly today = new Date();
  protected readonly stats = signal<Stats | null>(null);
  protected readonly analytics = signal<Analytics | null>(null);
  protected readonly activity = signal<AuditLog[]>([]);
  protected readonly error = signal('');
  protected readonly days = signal('30');
  protected readonly showTable = signal(false);
  protected readonly tab = signal<'charts' | 'activity'>('charts');
  protected readonly ranges = [
    { value: '7', label: '7 days' },
    { value: '30', label: '30 days' },
    { value: '90', label: '90 days' },
  ];

  protected readonly attention = computed<Kpi[]>(() => {
    const s = this.stats();
    if (!s) return [];
    const pending = (n: number, what: string): Pick<Kpi, 'hint' | 'tone'> =>
      n > 0 ? { hint: `${n} waiting for review`, tone: 'warn' } : { hint: `No ${what} waiting`, tone: '' };
    return [
      { label: 'SOS alerts', value: String(s.activeSosAlerts), icon: 'sos', link: '/sos',
        ...(s.activeSosAlerts > 0 ? { hint: 'Active now: respond immediately', tone: 'danger' as const } : { hint: 'No active alerts', tone: '' as const }) },
      { label: 'Driver licences', value: String(s.pendingDriverVerifications), icon: 'licence', link: '/driver-verifications',
        ...pending(s.pendingDriverVerifications, 'licences') },
      { label: 'Vehicles', value: String(s.pendingVehicleVerifications), icon: 'car', link: '/vehicles',
        ...pending(s.pendingVehicleVerifications, 'vehicles') },
      { label: 'Women verification', value: String(s.pendingWomenVerifications ?? 0), icon: 'female',
        link: '/women-verifications', ...pending(s.pendingWomenVerifications ?? 0, 'IDs') },
      { label: 'Open reports', value: String(s.openReports), icon: 'flag', link: '/reports',
        ...(s.openReports > 0 ? { hint: `${s.openReports} to moderate`, tone: 'warn' as const } : { hint: 'Moderation queue is empty', tone: '' as const }) },
    ];
  });

  protected readonly platform = computed<Kpi[]>(() => {
    const s = this.stats();
    if (!s) return [];
    return [
      { label: 'Users', value: String(s.totalUsers), icon: 'people', link: '/users',
        hint: `${s.activeUsers} active · ${s.newUsersLast7Days} new this week${s.suspendedUsers ? ' · ' + s.suspendedUsers + ' suspended' : ''}` },
      { label: 'Verified drivers', value: String(s.verifiedDrivers), icon: 'verified', link: '/driver-verifications',
        hint: 'Licence approved by an admin' },
      { label: 'Upcoming trips', value: String(s.upcomingPublishedTrips), icon: 'route', link: '/trips',
        hint: `${s.completedTrips} completed · ${s.cancelledTrips} cancelled` },
      { label: 'Open ride requests', value: String(s.openRideRequests ?? 0), icon: 'people', link: '/trips',
        hint: 'Passengers waiting for a driver to invite them' },
      { label: 'Confirmed bookings', value: String(s.acceptedBookings), icon: 'seat', link: '/bookings',
        hint: `${s.pendingBookings} pending · ${s.completedBookings} completed` },
      { label: 'Payments received', value: inr(s.totalPaidAmount), icon: 'payment', link: '/payments',
        hint: 'Razorpay (test mode)' },
    ];
  });

  protected readonly series = computed(() => {
    const pts = this.analytics()?.points ?? [];
    const label = (d: string) => new Date(d + 'T00:00:00Z').toLocaleDateString('en-IN', { day: 'numeric', month: 'short' });
    const map = (f: (p: (typeof pts)[number]) => number): BarPoint[] => pts.map((p) => ({ label: label(p.day), value: f(p) }));
    return {
      users: map((p) => p.newUsers),
      trips: map((p) => p.tripsCreated),
      bookings: map((p) => p.bookingsCreated),
      paid: map((p) => Number(p.paidAmount)),
    };
  });

  protected readonly totals = computed(() => {
    const pts = this.analytics()?.points ?? [];
    const sum = (f: (p: (typeof pts)[number]) => number) => pts.reduce((a, p) => a + f(p), 0);
    return {
      users: sum((p) => p.newUsers),
      trips: sum((p) => p.tripsCreated),
      bookings: sum((p) => p.bookingsCreated),
      paid: sum((p) => Number(p.paidAmount)),
    };
  });

  ngOnInit(): void {
    this.load();
  }

  /** "TRIP_PUBLISHED" -> "Trip published" */
  readable(action: string): string {
    const s = action.toLowerCase().replace(/_/g, ' ');
    return s.charAt(0).toUpperCase() + s.slice(1);
  }

  /** Colour for an audit action: approvals green, rejections/cancellations red, SOS/reports amber. */
  tone(action: string): 'ok' | 'danger' | 'warn' | 'info' {
    if (/APPROVED|COMPLETED|ACTIVATED|PAID|RESOLVED/.test(action)) return 'ok';
    if (/REJECTED|CANCELLED|SUSPENDED|REVOKED|FAILED/.test(action)) return 'danger';
    if (/SOS|REPORT/.test(action)) return 'warn';
    return 'info';
  }

  iconFor(action: string): string {
    if (action.startsWith('WOMEN')) return 'female';
    if (action.includes('VEHICLE')) return 'car';
    if (action.includes('DRIVER') || action.includes('LICENCE')) return 'licence';
    if (action.includes('TRIP')) return 'route';
    if (action.includes('BOOKING')) return 'seat';
    if (action.includes('PAYMENT') || action.includes('REFUND')) return 'payment';
    if (action.includes('SOS')) return 'sos';
    if (action.includes('REPORT')) return 'flag';
    if (action.includes('USER')) return 'people';
    return 'history';
  }

  isAdmin(l: AuditLog): boolean {
    return (l.actorName ?? '').toLowerCase().includes('admin');
  }

  initials(name?: string | null): string {
    const parts = (name ?? '?').trim().split(/\s+/);
    return ((parts[0]?.[0] ?? '?') + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase();
  }

  /** "just now", "5 min ago", "3 h ago", "2 days ago", then a date. */
  ago(iso: string): string {
    const mins = Math.floor((Date.now() - new Date(iso).getTime()) / 60000);
    if (mins < 1) return 'just now';
    if (mins < 60) return `${mins} min ago`;
    const h = Math.floor(mins / 60);
    if (h < 24) return `${h} h ago`;
    const d = Math.floor(h / 24);
    if (d < 7) return `${d} day${d > 1 ? 's' : ''} ago`;
    return new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' });
  }

  setDays(d: string): void {
    this.days.set(d);
    this.api.analytics(Number(d)).subscribe({ next: (a) => this.analytics.set(a), error: (e) => this.error.set(errorMessage(e)) });
  }

  load(): void {
    this.error.set('');
    forkJoin({ stats: this.api.stats(), analytics: this.api.analytics(Number(this.days())), activity: this.api.activity(0) }).subscribe({
      next: (r) => {
        this.stats.set(r.stats);
        this.analytics.set(r.analytics);
        this.activity.set(r.activity.items.slice(0, 8));
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
