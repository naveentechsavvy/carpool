import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { AdminPayment, Page } from '../core/models';
import { FilterChips, Pager, StatusBadge, inr, statusOptions } from '../shared/ui';

@Component({
  selector: 'app-payments',
  imports: [DatePipe, RouterLink, StatusBadge, Pager, FilterChips],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Payments</h1>
        <div class="muted">Razorpay transactions. No card data is stored by the platform.</div></div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert success">{{ message() }}</div> }
      <app-filter-chips label="Status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />
      <div class="table-wrap">
        <table>
          <thead><tr><th>Created</th><th>Payer</th><th class="num">Amount</th><th>Status</th><th>Razorpay order</th>
            <th>Payment id</th><th class="num">Refund</th><th></th></tr></thead>
          <tbody>
            @for (row of page()?.items ?? []; track row.payment.id) {
              <tr>
                <td>{{ row.payment.createdAt | date: 'd MMM y, HH:mm' }}</td>
                <td><a [routerLink]="['/users', row.payer.id]">{{ row.payer.fullName }}</a></td>
                <td class="num">{{ inr(row.payment.amount) }}</td>
                <td><app-status [status]="row.payment.status" />
                  @if (row.payment.failureReason) { <div class="small muted">{{ row.payment.failureReason }}</div> }</td>
                <td class="small">{{ row.payment.providerOrderId }}</td>
                <td class="small">{{ row.payment.providerPaymentId || '—' }}</td>
                <td class="num">{{ inr(row.payment.refundAmount) }}</td>
                <td>
                  @if (row.payment.status === 'REFUND_PENDING') {
                    <button class="btn small" (click)="retry(row)">Retry refund</button>
                  }
                </td>
              </tr>
            } @empty { <tr><td colspan="8" class="empty">No payments</td></tr> }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
    </div>
  `,
})
export class PaymentsPage implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly inr = inr;
  protected readonly status = signal('');
  protected readonly page = signal<Page<AdminPayment> | null>(null);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly statuses = statusOptions(['CREATED', 'PAID', 'FAILED', 'REFUND_PENDING', 'REFUNDED']);

  ngOnInit(): void {
    this.go(0);
  }

  go(page: number): void {
    this.api.payments({ status: this.status(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  retry(row: AdminPayment): void {
    this.api.retryRefund(row.payment.id).subscribe({
      next: () => { this.message.set('Refund retry started. Refresh in a moment.'); this.go(this.page()?.page ?? 0); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
