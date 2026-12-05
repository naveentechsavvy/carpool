import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { DriverPayout, DriverSubscription, PayoutDue, PlanOverview, PlanSettings } from '../core/models';
import { ConfirmService } from '../shared/confirm-dialog';
import { Icon } from '../shared/icon';
import { StatusBadge, inr } from '../shared/ui';

type Tab = 'due' | 'subscriptions' | 'history' | 'settings';

/**
 * Driver plans: the first N completed rides are free, then a commission applies unless the driver has a
 * prepaid subscription. Passengers pay in the app; admins send drivers their money weekly by UPI and record it here.
 */
@Component({
  selector: 'app-plans',
  imports: [DatePipe, FormsModule, Icon, RouterLink, StatusBadge],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Plans & payouts</h1>
        <div class="muted">Driver subscriptions, commission, and the weekly UPI payouts to drivers. Passengers never pay a plan.</div>
      </div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert success">{{ message() }}</div> }

      @if (overview(); as o) {
        <div class="grid grid-4" style="margin-bottom: 24px">
          <div class="card stat"><div class="stat-icon"><app-icon name="wallet" [size]="20" /></div>
            <div class="label">To pay drivers</div><div class="value">{{ inr(o.payoutsDue) }}</div>
            <div class="hint">{{ o.due.length }} driver(s) waiting</div></div>
          <div class="card stat"><div class="stat-icon ok"><app-icon name="verified" [size]="20" /></div>
            <div class="label">Active subscriptions</div><div class="value">{{ o.activeSubscriptions }}</div>
            <div class="hint">{{ inr(o.settings.priceMonthly) }}/month · {{ inr(o.settings.priceYearly) }}/year</div></div>
          <div class="card stat"><div class="stat-icon accent"><app-icon name="payment" [size]="20" /></div>
            <div class="label">Subscription income</div><div class="value">{{ inr(o.subscriptionRevenue) }}</div>
            <div class="hint">All paid plans (not gifts)</div></div>
          <div class="card stat"><div class="stat-icon"><app-icon name="dashboard" [size]="20" /></div>
            <div class="label">Commission earned</div><div class="value">{{ inr(o.commissionEarned) }}</div>
            <div class="hint">{{ o.settings.commissionPercent }}% after {{ o.settings.freeRides }} free rides</div></div>
        </div>
      }

      <div class="segmented" role="tablist">
        @for (t of tabs; track t.id) {
          <button class="chip" role="tab" [attr.aria-selected]="tab() === t.id" [class.active]="tab() === t.id"
                  (click)="open(t.id)">{{ t.label }}</button>
        }
      </div>

      @switch (tab()) {
        @case ('due') {
          <div class="table-wrap">
            <table>
              <thead><tr><th>Driver</th><th>UPI ID</th><th class="num">Bookings</th><th>Waiting since</th>
                <th class="num">Amount</th><th>UPI reference (UTR)</th><th></th></tr></thead>
              <tbody>
                @for (d of overview()?.due ?? []; track d.driver.id) {
                  <tr>
                    <td><a [routerLink]="['/users', d.driver.id]">{{ d.driver.fullName }}</a><div class="small muted">{{ d.phone }}</div></td>
                    <td>
                      @if (d.upiId) { <strong>{{ d.upiId }}</strong><div class="small muted">{{ d.accountName }}</div> }
                      @else { <span class="badge warn">Not added yet</span> }
                    </td>
                    <td class="num">{{ d.bookings }}</td>
                    <td>{{ d.oldest | date: 'd MMM y' }}</td>
                    <td class="num"><strong>{{ inr(d.amount) }}</strong></td>
                    <td><input [(ngModel)]="refs[d.driver.id]" placeholder="e.g. 4321 0987 6543" maxlength="100" style="width: 170px" /></td>
                    <td><button class="btn small primary" [disabled]="!(refs[d.driver.id] || '').trim() || busy()"
                                (click)="markPaid(d)">Mark paid</button></td>
                  </tr>
                } @empty { <tr><td colspan="7" class="empty">Nothing to pay right now</td></tr> }
              </tbody>
            </table>
          </div>
          <p class="small muted">Send the amount to the driver's UPI ID from the company account, then enter the UPI
            reference and press Mark paid. The driver is notified.</p>
        }
        @case ('subscriptions') {
          <div class="table-wrap">
            <table>
              <thead><tr><th>Driver</th><th>Plan</th><th class="num">Paid</th><th>From</th><th>Until</th><th>Note</th></tr></thead>
              <tbody>
                @for (s of subscriptions(); track s.id) {
                  <tr>
                    <td><a [routerLink]="['/users', s.driver.id]">{{ s.driver.fullName }}</a><div class="small muted">{{ s.phone }}</div></td>
                    <td><app-status [status]="s.plan" /></td>
                    <td class="num">{{ inr(s.amount) }}</td>
                    <td>{{ s.startsAt | date: 'd MMM y' }}</td>
                    <td>{{ s.endsAt | date: 'd MMM y' }}
                      @if (isPast(s.endsAt)) { <span class="small muted">(ended)</span> }</td>
                    <td class="small muted">{{ s.note || '—' }}</td>
                  </tr>
                } @empty { <tr><td colspan="6" class="empty">No subscriptions yet</td></tr> }
              </tbody>
            </table>
          </div>
          <p class="small muted">To give a driver free days (promotion or testing), open the driver's page and use "Give free subscription".</p>
        }
        @case ('history') {
          <div class="table-wrap">
            <table>
              <thead><tr><th>Paid on</th><th>Driver</th><th>UPI ID</th><th>Reference</th><th class="num">Amount</th></tr></thead>
              <tbody>
                @for (p of payouts(); track p.id) {
                  <tr>
                    <td>{{ p.paidAt | date: 'd MMM y, HH:mm' }}</td>
                    <td><a [routerLink]="['/users', p.driver.id]">{{ p.driver.fullName }}</a></td>
                    <td>{{ p.upiId || '—' }}</td>
                    <td class="small">{{ p.reference }}</td>
                    <td class="num">{{ inr(p.amount) }}</td>
                  </tr>
                } @empty { <tr><td colspan="5" class="empty">No payouts recorded yet</td></tr> }
              </tbody>
            </table>
          </div>
        }
        @case ('settings') {
          <div class="card" style="max-width: 640px">
            <div class="grid grid-2" style="gap: 14px">
              <label class="field">Free rides for new drivers
                <input type="number" min="0" max="1000" [(ngModel)]="form.freeRides" /></label>
              <label class="field">Commission after free rides (%)
                <input type="number" min="0" max="50" step="0.5" [(ngModel)]="form.commissionPercent" /></label>
              <label class="field">Monthly plan (₹)
                <input type="number" min="1" [(ngModel)]="form.priceMonthly" /></label>
              <label class="field">Yearly plan (₹)
                <input type="number" min="1" [(ngModel)]="form.priceYearly" /></label>
              <label class="field">Refer friends: free rides each
                <input type="number" min="0" max="100" [(ngModel)]="form.referralBonusRides" /></label>
              <label class="field">Bike plan, monthly (₹)
                <input type="number" min="1" [(ngModel)]="form.bikePriceMonthly" /></label>
              <label class="field">Bike plan, yearly (₹)
                <input type="number" min="1" [(ngModel)]="form.bikePriceYearly" /></label>
              <label class="field">Longest bike ride (km)
                <input type="number" min="5" max="500" [(ngModel)]="form.bikeMaxKm" /></label>
              <label class="field">Bike price cap (₹ per km)
                <input type="number" min="1" max="50" step="0.5" [(ngModel)]="form.bikeMaxPricePerKm" /></label>
            </div>
            <p class="small muted">Changes apply to rides completed from now on. Past earnings keep the numbers they were
              worked out with. Commission applies only to bookings paid online.</p>
            <div class="row" style="justify-content: flex-end">
              <button class="btn primary" [disabled]="busy()" (click)="saveSettings()">Save settings</button>
            </div>
          </div>
        }
      }
    </div>
  `,
})
export class PlansPage implements OnInit {
  private readonly api = inject(AdminApi);
  private readonly confirm = inject(ConfirmService);
  protected readonly inr = inr;
  protected readonly tabs: { id: Tab; label: string }[] = [
    { id: 'due', label: 'Payouts due' },
    { id: 'subscriptions', label: 'Subscriptions' },
    { id: 'history', label: 'Payout history' },
    { id: 'settings', label: 'Settings' },
  ];
  protected readonly tab = signal<Tab>('due');
  protected readonly overview = signal<PlanOverview | null>(null);
  protected readonly subscriptions = signal<DriverSubscription[]>([]);
  protected readonly payouts = signal<DriverPayout[]>([]);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly busy = signal(false);
  protected refs: Record<string, string> = {};
  protected form: PlanSettings = { freeRides: 25, commissionPercent: 10, priceMonthly: 99, priceYearly: 999, referralBonusRides: 10,
    bikePriceMonthly: 49, bikePriceYearly: 499, bikeMaxKm: 60, bikeMaxPricePerKm: 3 };

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.api.planOverview().subscribe({
      next: (o) => { this.overview.set(o); this.form = { ...o.settings }; },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  open(t: Tab): void {
    this.tab.set(t);
    this.error.set('');
    if (t === 'subscriptions') {
      this.api.subscriptions().subscribe({ next: (s) => this.subscriptions.set(s), error: (e) => this.error.set(errorMessage(e)) });
    } else if (t === 'history') {
      this.api.payouts().subscribe({ next: (p) => this.payouts.set(p), error: (e) => this.error.set(errorMessage(e)) });
    }
  }

  protected isPast(iso: string | null): boolean {
    return !!iso && new Date(iso).getTime() < Date.now();
  }

  async markPaid(d: PayoutDue): Promise<void> {
    const ref = (this.refs[d.driver.id] || '').trim();
    const ok = await this.confirm.ask({
      title: `Mark ${inr(d.amount)} as paid?`,
      message: `Only confirm after you have sent ${inr(d.amount)} to ${d.upiId || d.driver.fullName}. Reference: ${ref}`,
      action: 'Mark paid',
      tone: 'ok',
    });
    if (!ok) return;
    this.busy.set(true);
    this.api.recordPayout(d.driver.id, ref).subscribe({
      next: () => {
        this.busy.set(false);
        delete this.refs[d.driver.id];
        this.message.set(`Recorded ${inr(d.amount)} paid to ${d.driver.fullName}`);
        this.load();
      },
      error: (e) => { this.busy.set(false); this.error.set(errorMessage(e)); },
    });
  }

  async saveSettings(): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Change driver plan settings?',
      message: `${this.form.freeRides} free rides, then ${this.form.commissionPercent}% commission. `
        + `Plans: ₹${this.form.priceMonthly}/month, ₹${this.form.priceYearly}/year. `
        + `Refer friends: ${this.form.referralBonusRides} free rides each. `
        + `Bike plan: ₹${this.form.bikePriceMonthly}/month, ₹${this.form.bikePriceYearly}/year; bike rides up to ${this.form.bikeMaxKm} km at ₹${this.form.bikeMaxPricePerKm}/km.`,
      action: 'Save',
    });
    if (!ok) return;
    this.busy.set(true);
    this.api.savePlanSettings(this.form).subscribe({
      next: () => { this.busy.set(false); this.message.set('Settings saved'); this.load(); },
      error: (e) => { this.busy.set(false); this.error.set(errorMessage(e)); },
    });
  }
}
