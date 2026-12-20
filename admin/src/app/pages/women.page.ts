import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { ConfirmService } from '../shared/confirm-dialog';
import { AdminWomenVerification, Page } from '../core/models';
import { DocumentLink } from '../shared/document-link';
import { ReasonDialog } from '../shared/reason-dialog';
import { FilterChips, Pager, StatusBadge, WaitingTag, statusOptions } from '../shared/ui';

/**
 * Women-only section review queue. Only approved women can see, offer or book women-only rides,
 * so approve only when the ID clearly shows a woman whose name matches the account.
 */
@Component({
  selector: 'app-women',
  imports: [DatePipe, RouterLink, StatusBadge, WaitingTag, Pager, FilterChips, ReasonDialog, DocumentLink],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Women verification</h1>
        <div class="muted">Approve only when the photo ID shows a woman whose name matches the account.
          Approved users can find, offer and book women-only rides.</div></div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert success">{{ message() }}</div> }
      <app-filter-chips label="Status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />
      <div class="table-wrap">
        <table>
          <thead><tr><th>User</th><th>Phone</th><th>Profile gender</th><th>Submitted</th><th>Status</th>
            <th>Document</th><th></th></tr></thead>
          <tbody>
            @for (w of page()?.items ?? []; track w.id) {
              <tr>
                <td><a [routerLink]="['/users', w.user.id]">{{ w.user.fullName }}</a></td>
                <td>{{ w.phone }}</td>
                <td>{{ w.gender ?? 'Not set' }}</td>
                <td>{{ w.submittedAt | date: 'd MMM, HH:mm' }}
                  @if (w.status === 'PENDING') { <div><app-waiting [since]="w.submittedAt" /></div> }</td>
                <td><app-status [status]="w.status" />
                  @if (w.rejectionReason) { <div class="small muted">{{ w.rejectionReason }}</div> }</td>
                <td><app-document-link [url]="w.documentUrl" label="View ID" /></td>
                <td>
                  <div class="row">
                    @if (w.status !== 'APPROVED') {
                      <button class="btn small primary" (click)="approve(w)">Approve</button>
                    }
                    @if (w.status !== 'REJECTED') {
                      <button class="btn small danger" (click)="startReject(w)">{{ w.status === 'APPROVED' ? 'Revoke' : 'Reject' }}</button>
                    }
                  </div>
                </td>
              </tr>
            } @empty { <tr><td colspan="7" class="empty">Nothing to review</td></tr> }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
      <app-reason-dialog #reject title="Reject women verification" hint="Tell her what to fix so she can upload again."
        [presets]="rejectReasons" action="Reject" (confirmed)="doReject($event)" />
    </div>
  `,
})
export class WomenPage implements OnInit {
  private readonly api = inject(AdminApi);
  private readonly confirmer = inject(ConfirmService);
  protected readonly status = signal('PENDING');
  protected readonly page = signal<Page<AdminWomenVerification> | null>(null);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly statuses = statusOptions(['PENDING', 'APPROVED', 'REJECTED']);
  private readonly rejectDialog = viewChild.required<ReasonDialog>('reject');
  private target: AdminWomenVerification | null = null;

  protected readonly rejectReasons = [
    'The ID photo is blurry or unreadable',
    'The name on the ID does not match your account',
    'The wrong document was uploaded',
    'The ID has expired',
    'The photo on the ID is not clear',
  ];

  ngOnInit(): void {
    this.go(0);
  }

  go(page: number): void {
    this.api.womenVerifications({ status: this.status(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  async approve(w: AdminWomenVerification): Promise<void> {
    if (!(await this.confirmer.ask({ title: 'Verify for women-only rides?', icon: 'female', tone: 'ok', action: 'Verify',
      message: `${w.user.fullName} will be able to find, offer and book women-only rides. Approve only if the ID matches.` }))) return;
    this.api.approveWoman(w.id).subscribe({
      next: () => { this.message.set(`${w.user.fullName} is verified for women-only rides`); this.go(this.page()?.page ?? 0); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  startReject(w: AdminWomenVerification): void {
    this.target = w;
    this.rejectDialog().open();
  }

  doReject(reason: string): void {
    const w = this.target;
    if (!w) return;
    this.api.rejectWoman(w.id, reason).subscribe({
      next: () => { this.message.set(`${w.user.fullName}'s women verification rejected`); this.go(this.page()?.page ?? 0); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
