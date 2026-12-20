import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { ConfirmService } from '../shared/confirm-dialog';
import { AdminDriverVerification, Page } from '../core/models';
import { DocumentLink } from '../shared/document-link';
import { Icon } from '../shared/icon';
import { ReasonDialog } from '../shared/reason-dialog';
import { FilterChips, Pager, StatusBadge, WaitingTag, statusOptions } from '../shared/ui';

/** Driving licence review queue. A user is shown as "verified" in the apps only after approval here. */
@Component({
  selector: 'app-drivers',
  imports: [DatePipe, RouterLink, StatusBadge, WaitingTag, Pager, FilterChips, ReasonDialog, DocumentLink, Icon],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Driver verification</h1>
        <div class="muted">Check the licence photo against the number, name and expiry before approving.</div></div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert success">{{ message() }}</div> }
      <app-filter-chips label="Status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />
      <div class="table-wrap">
        <table>
          <thead><tr><th>Driver</th><th>Phone</th><th>Licence no.</th><th>Expiry</th><th>Submitted</th><th>Covers</th><th>Status</th>
            <th>Document</th><th></th></tr></thead>
          <tbody>
            @for (d of page()?.items ?? []; track d.id) {
              <tr>
                <td><a [routerLink]="['/users', d.user.id]">{{ d.user.fullName }}</a></td>
                <td>{{ d.phone }}</td>
                <td>{{ d.licenceNumber }}</td>
                <td>{{ d.licenceExpiry | date: 'd MMM y' }}</td>
                <td>{{ d.submittedAt | date: 'd MMM, HH:mm' }}
                  @if (d.status === 'PENDING' || d.bikeStatus === 'PENDING') { <div><app-waiting [since]="d.submittedAt" /></div> }</td>
                <td>
                  @if (d.coversCar) { <div>🚗 Car</div> }
                  @if (d.bikeStatus !== 'NONE') {
                    <div>🏍️ Bike @if (d.bikeStatus !== 'APPROVED') { <app-status [status]="d.bikeStatus" /> }</div>
                  }
                </td>
                <td><app-status [status]="d.status" />
                  @if (d.rejectionReason) { <div class="small muted">{{ d.rejectionReason }}</div> }</td>
                <td>
                  <app-document-link [url]="d.documentUrl" label="View licence" />
                  <button class="text-btn danger" (click)="startRemove(d)" title="Remove this licence">
                    <app-icon name="trash" [size]="14" /> Remove
                  </button>
                </td>
                <td>
                  @if (d.status !== 'APPROVED') {
                    <div class="row">
                      <button class="btn small primary" (click)="approve(d)">Approve</button>
                      @if (d.status !== 'REJECTED') { <button class="btn small danger" (click)="startReject(d, false)">Reject</button> }
                    </div>
                  } @else if (d.bikeStatus === 'PENDING') {
                    <div class="row">
                      <button class="btn small primary" (click)="approveBike(d)">Approve bike</button>
                      <button class="btn small danger" (click)="startReject(d, true)">Reject bike</button>
                    </div>
                  }
                </td>
              </tr>
            } @empty { <tr><td colspan="9" class="empty">Nothing to review</td></tr> }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
      <app-reason-dialog #reject [title]="bikeMode ? 'Reject bike riding' : 'Reject driving licence'"
        [hint]="bikeMode ? 'For example: the licence does not cover two-wheelers (MCWG).' : 'Tell the driver what to fix so they can resubmit.'"
        [presets]="bikeMode ? bikeReasons : licenceReasons" action="Reject" (confirmed)="doReject($event)" />
      <app-reason-dialog #remove [title]="removeTitle()"
        hint="The licence is deleted and the user gets a notification asking them to upload it again. Until a new licence is approved, they can't offer rides."
        [presets]="removeReasons" action="Remove and notify" (confirmed)="doRemove($event)" />
    </div>
  `,
  styles: `
    .text-btn { display: inline-flex; align-items: center; gap: 4px; border: none; background: none; padding: 0;
      margin-top: 6px; font: inherit; font-size: 12.5px; font-weight: 600; cursor: pointer; color: var(--danger); }
    .text-btn:hover { text-decoration: underline; }`,
})
export class DriversPage implements OnInit {
  private readonly api = inject(AdminApi);
  private readonly confirmer = inject(ConfirmService);
  protected readonly status = signal('PENDING');
  protected readonly page = signal<Page<AdminDriverVerification> | null>(null);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly statuses = statusOptions(['PENDING', 'APPROVED', 'REJECTED']);
  private readonly rejectDialog = viewChild.required<ReasonDialog>('reject');
  private target: AdminDriverVerification | null = null;
  protected bikeMode = false;

  protected readonly licenceReasons = [
    'The licence photo is blurry or unreadable',
    'The licence has expired',
    'The licence number does not match the photo',
    'The name on the licence does not match your account',
    'The wrong document was uploaded',
  ];

  protected readonly bikeReasons = [
    'The licence does not cover two-wheelers (MCWG)',
    'The licence photo is blurry or unreadable',
    'The licence has expired',
  ];

  ngOnInit(): void {
    this.go(0);
  }

  go(page: number): void {
    this.api.driverVerifications({ status: this.status(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  async approveBike(d: AdminDriverVerification): Promise<void> {
    if (!(await this.confirmer.ask({ title: 'Approve bike riding?', icon: 'licence', tone: 'ok', action: 'Approve bike',
      message: `Check that ${d.user.fullName}'s licence covers two-wheelers (MCWG). They can then offer bike rides with a verified bike.` }))) return;
    this.api.approveBike(d.id).subscribe({
      next: () => { this.message.set(`Bike riding approved for ${d.user.fullName}`); this.go(this.page()?.page ?? 0); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  async approve(d: AdminDriverVerification): Promise<void> {
    if (!(await this.confirmer.ask({ title: 'Approve driving licence?', icon: 'licence', tone: 'ok', action: 'Approve',
      message: `${d.user.fullName} will be shown as a verified driver once a vehicle is approved too.` }))) return;
    this.api.approveDriver(d.id).subscribe({
      next: () => { this.message.set(`${d.user.fullName}'s licence approved`); this.go(this.page()?.page ?? 0); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  startReject(d: AdminDriverVerification, bike: boolean): void {
    this.target = d;
    this.bikeMode = bike;
    this.rejectDialog().open();
  }

  private readonly removeDialog = viewChild.required<ReasonDialog>('remove');
  private removing: AdminDriverVerification | null = null;
  protected readonly removeTitle = signal('Remove licence');

  protected readonly removeReasons = [
    'This is not your driving licence',
    'The wrong document was uploaded',
    'The licence photo is blurry or unreadable',
    'The licence number does not match the photo',
    'Please upload the front side of your original licence',
  ];

  startRemove(d: AdminDriverVerification): void {
    this.removing = d;
    this.removeTitle.set(`Remove ${d.user.fullName}'s licence?`);
    this.removeDialog().open();
  }

  doRemove(reason: string): void {
    const d = this.removing;
    if (!d) return;
    this.error.set('');
    this.api.removeDriverLicence(d.id, reason).subscribe({
      next: () => {
        this.message.set(`${d.user.fullName}'s licence removed. They were asked to upload it again.`);
        this.go(this.page()?.page ?? 0);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  doReject(reason: string): void {
    const d = this.target;
    if (!d) return;
    const call = this.bikeMode ? this.api.rejectBike(d.id, reason) : this.api.rejectDriver(d.id, reason);
    call.subscribe({
      next: () => {
        this.message.set(this.bikeMode ? `Bike riding not approved for ${d.user.fullName}` : `${d.user.fullName}'s licence rejected`);
        this.go(this.page()?.page ?? 0);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
