import { Component, input, output } from '@angular/core';

/** Status label with a reserved colour; the text always carries the meaning. */
@Component({
  selector: 'app-status',
  template: `<span [class]="'badge ' + tone()">{{ label() }}</span>`,
})
export class StatusBadge {
  readonly status = input.required<string>();

  label(): string {
    const s = this.status() ?? '';
    return s.charAt(0) + s.slice(1).toLowerCase().replace(/_/g, ' ');
  }

  tone(): string {
    switch (this.status()) {
      case 'ACTIVE': case 'APPROVED': case 'PUBLISHED': case 'ACCEPTED': case 'COMPLETED': case 'PAID': case 'RESOLVED': case 'REFUNDED':
        return 'ok';
      case 'PENDING': case 'DRAFT': case 'IN_PROGRESS': case 'OPEN': case 'IN_REVIEW': case 'CREATED': case 'REFUND_PENDING': case 'DEACTIVATED':
        return 'warn';
      case 'REJECTED': case 'CANCELLED': case 'SUSPENDED': case 'FAILED': case 'DELETED':
        return 'danger';
      case 'ADMIN':
        return 'info';
      default:
        return '';
    }
  }
}

/** Review within this many hours; items waiting longer are shown in red. */
export const REVIEW_TARGET_HOURS = 24;

/** "3 h", "2 d": how long ago, in whole hours or days (under an hour: "under 1 h"). */
export function waitingFor(since: string | Date, now: Date = new Date()): string {
  const hours = Math.max(0, (now.getTime() - new Date(since).getTime()) / 3_600_000);
  if (hours < 1) return 'under 1 h';
  if (hours < 48) return `${Math.floor(hours)} h`;
  return `${Math.floor(hours / 24)} d`;
}

export function isOverdue(since: string | Date, now: Date = new Date()): boolean {
  return now.getTime() - new Date(since).getTime() > REVIEW_TARGET_HOURS * 3_600_000;
}

/** "Waiting 5 h" for an item still in the review queue; red once past the review target. */
@Component({
  selector: 'app-waiting',
  template: `<span class="waiting" [class.overdue]="overdue()"
    [title]="overdue() ? 'Waiting longer than ' + target + ' hours: please review soon' : 'Time since submitted'">
    Waiting {{ label() }}</span>`,
  styles: `
    .waiting { display: inline-block; font-size: 12px; font-weight: 600; padding: 2px 8px; border-radius: 999px;
               background: #FEF3C7; color: #92400E; white-space: nowrap; }
    .waiting.overdue { background: #FEE2E2; color: #B91C1C; }
  `,
})
export class WaitingTag {
  readonly since = input.required<string>();
  readonly target = REVIEW_TARGET_HOURS;

  label(): string {
    return waitingFor(this.since());
  }

  overdue(): boolean {
    return isOverdue(this.since());
  }
}

/** Previous / next pagination. */
@Component({
  selector: 'app-pager',
  template: `
    @if (totalPages() > 1) {
      <div class="row" style="justify-content: flex-end; margin-top: 12px">
        <span class="muted small">Page {{ page() + 1 }} of {{ totalPages() }} · {{ total() }} total</span>
        <button class="btn small" [disabled]="page() === 0" (click)="changed.emit(page() - 1)">Previous</button>
        <button class="btn small" [disabled]="page() + 1 >= totalPages()" (click)="changed.emit(page() + 1)">Next</button>
      </div>
    }
  `,
})
export class Pager {
  readonly page = input.required<number>();
  readonly totalPages = input.required<number>();
  readonly total = input<number>(0);
  readonly changed = output<number>();
}

/** Row of filter chips; '' means "all". */
@Component({
  selector: 'app-filter-chips',
  template: `
    <div class="segmented" role="group" [attr.aria-label]="label()">
      @for (o of options(); track o.value) {
        <button class="chip" [class.active]="o.value === value()" (click)="selected.emit(o.value)">{{ o.label }}</button>
      }
    </div>
  `,
})
export class FilterChips {
  readonly options = input.required<{ value: string; label: string }[]>();
  readonly value = input.required<string>();
  readonly label = input<string>('Filter');
  readonly selected = output<string>();
}

export function statusOptions(values: string[]): { value: string; label: string }[] {
  return [{ value: '', label: 'All' }, ...values.map((v) => ({ value: v, label: v.charAt(0) + v.slice(1).toLowerCase().replace(/_/g, ' ') }))];
}

export function inr(v: number | null | undefined): string {
  if (v === null || v === undefined) return '—';
  const n = Number(v);
  // ₹1,500 for whole amounts, ₹1,500.50 when there are paise.
  const digits = Number.isInteger(n) ? 0 : 2;
  return new Intl.NumberFormat('en-IN', {
    style: 'currency', currency: 'INR', minimumFractionDigits: digits, maximumFractionDigits: digits,
  }).format(n);
}

export function km(m: number | null | undefined): string {
  if (m === null || m === undefined) return '—';
  return m < 1000 ? `${Math.round(m)} m` : `${(m / 1000).toFixed(1)} km`;
}

export function shortPlace(address: string): string {
  return (address ?? '').split(',')[0].trim();
}
