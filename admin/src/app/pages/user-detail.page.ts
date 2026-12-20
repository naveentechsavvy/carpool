import { DatePipe } from '@angular/common';
import { Component, ElementRef, OnInit, inject, input, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { AdminUserDetail } from '../core/models';
import { DocumentLink } from '../shared/document-link';
import { ReasonDialog } from '../shared/reason-dialog';
import { StatusBadge } from '../shared/ui';

@Component({
  selector: 'app-user-detail',
  imports: [DatePipe, FormsModule, RouterLink, StatusBadge, ReasonDialog, DocumentLink],
  template: `
    <div class="page">
      <a routerLink="/users" class="small">← All users</a>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert success">{{ message() }}</div> }
      @if (detail(); as d) {
        <div class="page-header">
          <div>
            <h1>{{ d.user.fullName }}</h1>
            <div class="row"><app-status [status]="d.user.role" /><app-status [status]="d.user.status" />
              <span class="muted">Joined {{ d.user.createdAt | date: 'd MMM y' }}</span></div>
          </div>
          @if (d.user.role !== 'ADMIN' && d.user.status !== 'DELETED') {
            <div class="row">
            @if (d.driverVerification) {
              <button class="btn" (click)="giftDialog().nativeElement.showModal()">Give free subscription</button>
            }
            @if (d.user.status === 'SUSPENDED') {
              <button class="btn primary" (click)="activate()">Reactivate account</button>
            } @else {
              <button class="btn danger" (click)="suspendDialog().open()">Suspend account</button>
            }
            <button class="btn danger" (click)="deleteDialog().open()">Delete account</button>
            </div>
          }
        </div>

        <div class="grid grid-2">
          <div class="card">
            <h2>Contact</h2>
            <div>Phone: {{ d.user.phone }}</div>
            <div>Email: {{ d.user.email || '—' }}</div>
            <div>Last login: {{ d.user.lastLoginAt ? (d.user.lastLoginAt | date: 'd MMM y, HH:mm') : '—' }}</div>
            <div>Rating: {{ d.user.ratingCount ? d.user.ratingAvg + ' from ' + d.user.ratingCount + ' reviews' : 'No reviews' }}</div>
          </div>
          <div class="card">
            <h2>Activity</h2>
            <div>Trips as driver: {{ d.tripsAsDriver }}</div>
            <div>Completed rides as passenger: {{ d.completedBookingsAsPassenger }}</div>
            <div>Reports against this user: <strong>{{ d.reportsAgainst }}</strong></div>
          </div>
          <div class="card">
            <h2>Driving licence</h2>
            @if (d.driverVerification; as v) {
              <div class="row"><strong>{{ v.licenceNumber }}</strong><app-status [status]="v.status" /></div>
              <div class="muted">Expires {{ v.licenceExpiry | date: 'd MMM y' }}</div>
              @if (v.rejectionReason) { <div>Reason: {{ v.rejectionReason }}</div> }
              <a routerLink="/driver-verifications" class="small">Review in queue →</a>
            } @else { <div class="muted">Not submitted</div> }
          </div>
          <div class="card">
            <h2>Emergency contacts</h2>
            @for (c of d.emergencyContacts; track c.id) {
              <div>{{ c.name }} · {{ c.phone }} <span class="muted">{{ c.relationship }}</span></div>
            } @empty { <div class="muted">None added</div> }
          </div>
        </div>

        <h2 style="margin-top:24px">Vehicles</h2>
        <div class="table-wrap">
          <table>
            <thead><tr><th>Vehicle</th><th>Registration</th><th>Seats</th><th>Status</th><th>Documents</th></tr></thead>
            <tbody>
              @for (v of d.vehicles; track v.id) {
                <tr>
                  <td>{{ v.color }} {{ v.make }} {{ v.model }} @if (!v.active) { <span class="muted">(removed)</span> }</td>
                  <td>{{ v.registrationNumber }}</td>
                  <td>{{ v.seatCapacity }}</td>
                  <td><app-status [status]="v.verificationStatus" /></td>
                  <td>@for (doc of v.documents; track doc.id) { <app-document-link [url]="doc.contentUrl" [label]="doc.documentType" /> }</td>
                </tr>
              } @empty { <tr><td colspan="5" class="empty">No vehicles</td></tr> }
            </tbody>
          </table>
        </div>
      }
      <app-reason-dialog #suspend title="Suspend account" hint="The user is logged out everywhere and cannot log in."
        [presets]="suspendReasons" action="Suspend" (confirmed)="doSuspend($event)" />
      <app-reason-dialog #remove title="Delete account"
        hint="This can't be undone. The name, phone, email, photo, ID and licence documents, vehicle documents and emergency contacts are erased, and the phone number can sign up again. Past rides and payments stay, shown as 'Deleted user'."
        [presets]="deleteReasons" action="Delete" (confirmed)="doDelete($event)" />
      <dialog #gift>
        <h2>Give free subscription</h2>
        <p class="muted">The driver keeps 100% of their ride money for these days (added after any current plan).</p>
        <div class="row">
          <label class="field">Days <input type="number" min="1" max="366" [(ngModel)]="giftDays" style="width: 110px" /></label>
          <label class="field" style="flex: 1">Note (optional)
            <input [(ngModel)]="giftNote" maxlength="300" placeholder="e.g. launch offer" /></label>
        </div>
        <div class="row" style="justify-content: flex-end; margin-top: 12px">
          <button class="btn" (click)="giftDialog().nativeElement.close()">Cancel</button>
          <button class="btn primary" [disabled]="!(giftDays >= 1 && giftDays <= 366)" (click)="doGift()">Give {{ giftDays }} days</button>
        </div>
      </dialog>
    </div>
  `,
})
export class UserDetailPage implements OnInit {
  readonly id = input.required<string>();
  private readonly api = inject(AdminApi);
  protected readonly detail = signal<AdminUserDetail | null>(null);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly suspendDialog = viewChild.required<ReasonDialog>('suspend');
  protected readonly deleteDialog = viewChild.required<ReasonDialog>('remove');
  protected readonly giftDialog = viewChild.required<ElementRef<HTMLDialogElement>>('gift');
  protected giftDays = 30;
  protected giftNote = '';

  protected readonly suspendReasons = [
    'Reported for unsafe behaviour',
    'Fake or misleading profile',
    'Repeated no-shows or last-minute cancellations',
    'Abusive or offensive messages',
    'Suspected payment fraud',
  ];

  protected readonly deleteReasons = [
    'The user asked to delete their account',
    'Test account',
    'Fake or duplicate account',
  ];

  doDelete(reason: string): void {
    this.api.deleteUser(this.id(), reason).subscribe({
      next: () => { this.message.set('Account deleted. The phone number can sign up again.'); this.load(); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  doGift(): void {
    this.giftDialog().nativeElement.close();
    this.api.giftSubscription(this.id(), this.giftDays, this.giftNote.trim() || undefined).subscribe({
      next: () => this.message.set(`Gave ${this.giftDays} days of free subscription`),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.api.user(this.id()).subscribe({ next: (d) => this.detail.set(d), error: (e) => this.error.set(errorMessage(e)) });
  }

  doSuspend(reason: string): void {
    this.api.suspend(this.id(), reason).subscribe({
      next: () => { this.message.set('Account suspended'); this.load(); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  activate(): void {
    this.api.activate(this.id()).subscribe({
      next: () => { this.message.set('Account reactivated'); this.load(); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
