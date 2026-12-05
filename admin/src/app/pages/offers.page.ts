import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { Offer, OfferRequest } from '../core/models';
import { ConfirmService } from '../shared/confirm-dialog';
import { Icon } from '../shared/icon';
import { inr } from '../shared/ui';

/** The form uses local date-time strings (yyyy-MM-ddTHH:mm) for the date inputs. */
interface OfferForm extends Omit<OfferRequest, 'startsAt' | 'endsAt'> {
  startsAt: string;
  endsAt: string;
}

const EMPTY: OfferForm = {
  code: '', title: '', description: '', discountType: 'FLAT', discountValue: 50, maxDiscount: null, minFare: 0,
  firstRideOnly: false, vehicleKind: 'ANY', showInApp: true, startsAt: '', endsAt: '', maxUses: null, perUserLimit: 1,
  active: true,
};

/**
 * Offers: promo codes passengers apply to an accepted booking before paying. The platform covers the
 * discount, so drivers still earn on the full fare.
 */
@Component({
  selector: 'app-offers',
  imports: [DatePipe, FormsModule, Icon],
  template: `
    <div class="page">
      <div class="page-header">
        <div><h1>Offers</h1>
          <div class="muted">Promo codes passengers use when paying for a seat. The platform covers the discount; drivers earn on the full fare.</div>
        </div>
        <button class="btn primary" (click)="startNew()"><app-icon name="ticket" [size]="18" /> New offer</button>
      </div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert success">{{ message() }}</div> }

      <div class="grid grid-4" style="margin-bottom: 24px">
        <div class="card stat"><div class="stat-icon"><app-icon name="ticket" [size]="20" /></div>
          <div class="label">Live offers</div><div class="value">{{ liveCount() }}</div>
          <div class="hint">{{ offers().length }} in total</div></div>
        <div class="card stat"><div class="stat-icon ok"><app-icon name="check" [size]="20" /></div>
          <div class="label">Times used</div><div class="value">{{ usedCount() }}</div>
          <div class="hint">Paid bookings with an offer</div></div>
        <div class="card stat"><div class="stat-icon accent"><app-icon name="payment" [size]="20" /></div>
          <div class="label">Discount given</div><div class="value">{{ inr(totalDiscount()) }}</div>
          <div class="hint">Covered by the platform</div></div>
      </div>

      @if (form(); as f) {
        <div class="card" style="max-width: 760px; margin-bottom: 24px">
          <h2 style="margin-top: 0">{{ editingId() ? 'Edit offer ' + f.code : 'New offer' }}</h2>
          <div class="grid grid-2" style="gap: 14px">
            <label class="field">Code (letters and digits)
              <input [(ngModel)]="f.code" [disabled]="!!editingId()" maxlength="20" placeholder="e.g. FIRST50"
                     style="text-transform: uppercase; letter-spacing: 1px" /></label>
            <label class="field">Title (shown in the app)
              <input [(ngModel)]="f.title" maxlength="80" placeholder="e.g. ₹50 off your first ride" /></label>
            <label class="field" style="grid-column: 1 / -1">Description (optional)
              <input [(ngModel)]="f.description" maxlength="300" placeholder="A short line about the offer" /></label>
            <label class="field">Discount type
              <select [(ngModel)]="f.discountType">
                <option value="FLAT">Flat amount (₹)</option>
                <option value="PERCENT">Percentage (%)</option>
              </select></label>
            <label class="field">{{ f.discountType === 'PERCENT' ? 'Percent off' : 'Amount off (₹)' }}
              <input type="number" min="1" [max]="f.discountType === 'PERCENT' ? 100 : 100000" [(ngModel)]="f.discountValue" /></label>
            @if (f.discountType === 'PERCENT') {
              <label class="field">Most saved per booking (₹, optional)
                <input type="number" min="1" [(ngModel)]="f.maxDiscount" /></label>
            }
            <label class="field">Minimum seat fare (₹)
              <input type="number" min="0" [(ngModel)]="f.minFare" /></label>
            <label class="field">Works on
              <select [(ngModel)]="f.vehicleKind">
                <option value="ANY">All rides</option>
                <option value="CAR">Car rides only</option>
                <option value="BIKE">Bike rides only</option>
              </select></label>
            <label class="field">Uses per person
              <input type="number" min="1" max="100" [(ngModel)]="f.perUserLimit" /></label>
            <label class="field">Total uses (empty = no limit)
              <input type="number" min="1" [(ngModel)]="f.maxUses" /></label>
            <label class="field">Starts (optional)
              <input type="datetime-local" [(ngModel)]="f.startsAt" /></label>
            <label class="field">Ends (optional)
              <input type="datetime-local" [(ngModel)]="f.endsAt" /></label>
          </div>
          <div class="row" style="gap: 20px; margin: 14px 0; flex-wrap: wrap">
            <label class="row" style="gap: 6px"><input type="checkbox" [(ngModel)]="f.firstRideOnly" /> First ride only</label>
            <label class="row" style="gap: 6px"><input type="checkbox" [(ngModel)]="f.showInApp" /> List on the app's Offers screen</label>
            <label class="row" style="gap: 6px"><input type="checkbox" [(ngModel)]="f.active" /> Active</label>
          </div>
          <p class="small muted">Unlisted codes still work for anyone who knows them (for partners or campaigns).
            A passenger always pays at least ₹1. Only paid bookings count as uses.</p>
          <div class="row" style="justify-content: flex-end; gap: 8px">
            <button class="btn" (click)="form.set(null)">Cancel</button>
            <button class="btn primary" [disabled]="busy() || !f.code.trim() || !f.title.trim() || !f.discountValue"
                    (click)="save(f)">{{ editingId() ? 'Save changes' : 'Create offer' }}</button>
          </div>
        </div>
      }

      <div class="table-wrap">
        <table>
          <thead><tr><th>Code</th><th>Offer</th><th>Rules</th><th>Valid</th><th class="num">Used</th>
            <th class="num">Discount given</th><th>Status</th><th></th></tr></thead>
          <tbody>
            @for (o of offers(); track o.id) {
              <tr>
                <td><strong style="letter-spacing: 1px">{{ o.code }}</strong>
                  @if (!o.showInApp) { <div class="small muted">Unlisted</div> }</td>
                <td>{{ o.title }}<div class="small muted">{{ value(o) }}</div></td>
                <td class="small">{{ rules(o) }}</td>
                <td class="small">
                  {{ o.startsAt ? (o.startsAt | date: 'd MMM y') : 'Now' }} → {{ o.endsAt ? (o.endsAt | date: 'd MMM y') : 'No end' }}
                </td>
                <td class="num">{{ o.used }}{{ o.maxUses ? ' / ' + o.maxUses : '' }}</td>
                <td class="num">{{ inr(o.totalDiscount) }}</td>
                <td><span [class]="'badge ' + statusTone(o)">{{ status(o) }}</span></td>
                <td class="row" style="gap: 6px; justify-content: flex-end">
                  <button class="btn small" (click)="edit(o)">Edit</button>
                  <button class="btn small" [disabled]="busy()" (click)="toggle(o)">{{ o.active ? 'Pause' : 'Resume' }}</button>
                </td>
              </tr>
            } @empty { <tr><td colspan="8" class="empty">No offers yet. Create one with "New offer".</td></tr> }
          </tbody>
        </table>
      </div>
    </div>
  `,
})
export class OffersPage implements OnInit {
  private readonly api = inject(AdminApi);
  private readonly confirm = inject(ConfirmService);
  protected readonly inr = inr;
  protected readonly offers = signal<Offer[]>([]);
  protected readonly form = signal<OfferForm | null>(null);
  protected readonly editingId = signal<string | null>(null);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly busy = signal(false);

  protected readonly liveCount = computed(() => this.offers().filter((o) => this.status(o) === 'Live').length);
  protected readonly usedCount = computed(() => this.offers().reduce((n, o) => n + o.used, 0));
  protected readonly totalDiscount = computed(() => this.offers().reduce((n, o) => n + Number(o.totalDiscount), 0));

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.api.offers().subscribe({ next: (o) => this.offers.set(o), error: (e) => this.error.set(errorMessage(e)) });
  }

  startNew(): void {
    this.editingId.set(null);
    this.message.set('');
    this.form.set({ ...EMPTY });
  }

  edit(o: Offer): void {
    this.editingId.set(o.id);
    this.message.set('');
    this.form.set({
      code: o.code, title: o.title, description: o.description ?? '', discountType: o.discountType,
      discountValue: o.discountValue, maxDiscount: o.maxDiscount, minFare: o.minFare, firstRideOnly: o.firstRideOnly,
      vehicleKind: o.vehicleKind, showInApp: o.showInApp, startsAt: toLocal(o.startsAt), endsAt: toLocal(o.endsAt),
      maxUses: o.maxUses, perUserLimit: o.perUserLimit, active: o.active,
    });
  }

  save(f: OfferForm): void {
    const body: OfferRequest = {
      ...f,
      code: f.code.trim().toUpperCase(),
      maxDiscount: f.discountType === 'PERCENT' && f.maxDiscount ? f.maxDiscount : null,
      maxUses: f.maxUses ? f.maxUses : null,
      startsAt: f.startsAt ? new Date(f.startsAt).toISOString() : null,
      endsAt: f.endsAt ? new Date(f.endsAt).toISOString() : null,
    };
    const id = this.editingId();
    this.busy.set(true);
    this.error.set('');
    (id ? this.api.updateOffer(id, body) : this.api.createOffer(body)).subscribe({
      next: (o) => {
        this.busy.set(false);
        this.form.set(null);
        this.message.set(id ? `Offer ${o.code} updated` : `Offer ${o.code} created`);
        this.load();
      },
      error: (e) => { this.busy.set(false); this.error.set(errorMessage(e)); },
    });
  }

  async toggle(o: Offer): Promise<void> {
    if (o.active) {
      const ok = await this.confirm.ask({
        title: `Pause ${o.code}?`,
        message: 'Passengers can no longer apply it. Codes already applied to unpaid bookings are removed when they pay.',
        action: 'Pause',
      });
      if (!ok) return;
    }
    this.busy.set(true);
    this.api.setOfferActive(o.id, !o.active).subscribe({
      next: () => { this.busy.set(false); this.message.set(`${o.code} ${o.active ? 'paused' : 'resumed'}`); this.load(); },
      error: (e) => { this.busy.set(false); this.error.set(errorMessage(e)); },
    });
  }

  protected value(o: Offer): string {
    return o.discountType === 'PERCENT'
      ? `${o.discountValue}% off${o.maxDiscount ? ', up to ' + inr(o.maxDiscount) : ''}`
      : `${inr(o.discountValue)} off`;
  }

  protected rules(o: Offer): string {
    const r: string[] = [];
    if (o.firstRideOnly) r.push('First ride');
    if (o.vehicleKind !== 'ANY') r.push(o.vehicleKind === 'BIKE' ? 'Bikes only' : 'Cars only');
    if (Number(o.minFare) > 0) r.push(`Fare ${inr(o.minFare)}+`);
    r.push(`${o.perUserLimit}× per person`);
    return r.join(' · ');
  }

  protected status(o: Offer): string {
    const now = Date.now();
    if (!o.active) return 'Paused';
    if (o.endsAt && new Date(o.endsAt).getTime() <= now) return 'Ended';
    if (o.maxUses && o.used >= o.maxUses) return 'Fully claimed';
    if (o.startsAt && new Date(o.startsAt).getTime() > now) return 'Scheduled';
    return 'Live';
  }

  protected statusTone(o: Offer): string {
    switch (this.status(o)) {
      case 'Live': return 'ok';
      case 'Scheduled': return 'info';
      case 'Paused': return 'warn';
      default: return '';
    }
  }
}

/** ISO instant → value for a datetime-local input, in the browser's time zone. */
function toLocal(iso: string | null): string {
  if (!iso) return '';
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}
