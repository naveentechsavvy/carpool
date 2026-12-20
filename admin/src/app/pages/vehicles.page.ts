import { Component, OnInit, inject, signal, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { ConfirmService } from '../shared/confirm-dialog';
import { AdminVehicle, Page, VehicleDocument } from '../core/models';
import { DocThumb } from '../shared/doc-thumb';
import { DocumentLink } from '../shared/document-link';
import { Icon } from '../shared/icon';
import { ReasonDialog } from '../shared/reason-dialog';
import { FilterChips, Pager, StatusBadge, WaitingTag, statusOptions } from '../shared/ui';

/**
 * Vehicle verification queue. Approval requires an uploaded registration certificate (enforced by the API).
 * A vehicle without a photo can be approved with a message; the driver then has 7 days to upload one.
 * The photo is shown next to the typed number, with the app's automatic plate check.
 */
@Component({
  selector: 'app-vehicles',
  imports: [DatePipe, RouterLink, StatusBadge, WaitingTag, Pager, FilterChips, ReasonDialog, DocumentLink, DocThumb, Icon],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Vehicle verification</h1>
        <div class="muted">Check that the number plate in the photo and the registration certificate match the
          registration number, make and model.</div></div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert success">{{ message() }}</div> }
      <app-filter-chips label="Status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />

      <div class="list">
        @for (row of page()?.items ?? []; track row.vehicle.id) {
          <article class="card vehicle" [class.needs-review]="row.vehicle.verificationStatus === 'PENDING'">

            <!-- Photo and plate check -->
            <section class="photo">
              @if (photoOf(row); as photo) {
                <app-doc-thumb [url]="photo.contentUrl" [width]="150" [height]="96"
                  [alt]="'Photo of ' + row.vehicle.registrationNumber" />
                <div [class]="'check ' + checkTone(photo)" [title]="photo.plateRead ? 'App read: ' + photo.plateRead : ''">
                  @switch (photo.plateCheck) {
                    @case ('MATCHED') { <app-icon name="check" [size]="14" /> Plate matched }
                    @case ('MISMATCH') { <app-icon name="close" [size]="14" /> Plate mismatch }
                    @default { <app-icon name="photo" [size]="14" /> Check by eye }
                  }
                </div>
                <button class="text-btn danger" (click)="startRemove(row, photo)">
                  <app-icon name="trash" [size]="14" /> Remove photo
                </button>
              } @else {
                <div class="no-photo">
                  <app-icon name="car" [size]="22" />
                  <strong>No photo yet</strong>
                </div>
                @if (row.vehicle.photoDueAt) {
                  <span class="tag warn due" [title]="'If no photo arrives by then, the vehicle goes back to Pending'">
                    Photo due by {{ row.vehicle.photoDueAt | date: 'd MMM' }}
                  </span>
                }
              }
            </section>

            <!-- Details -->
            <section class="details">
              <div class="title-row">
                <span class="plate">{{ row.vehicle.registrationNumber }}</span>
                <h3>{{ row.vehicle.color }} {{ row.vehicle.make }} {{ row.vehicle.model }}
                  @if (row.vehicle.manufactureYear) { <span class="muted year">{{ row.vehicle.manufactureYear }}</span> }
                </h3>
                <app-status [status]="row.vehicle.verificationStatus" />
                @if (row.vehicle.verificationStatus === 'PENDING') { <app-waiting [since]="row.submittedAt" /> }
              </div>

              <div class="facts muted">
                {{ typeLabel(row) }} · {{ row.vehicle.powerType === 'ELECTRIC' ? 'Electric' : 'Fuel' }}
                · {{ row.vehicle.seatCapacity }} seats
              </div>

              <div class="owner">
                <span class="label">Owner</span>
                <a [routerLink]="['/users', row.owner.id]">{{ row.owner.fullName }}</a>
                @if (row.owner.verifiedDriver) {
                  <span class="tag ok"><app-icon name="verified" [size]="13" /> Verified driver</span>
                } @else {
                  <span class="tag warn">Licence not verified</span>
                }
              </div>

              <div class="owner docs">
                <span class="label">Documents</span>
                @for (doc of otherDocs(row); track doc.id) {
                  <span class="doc">
                    <app-icon name="document" [size]="14" />
                    <app-document-link [url]="doc.contentUrl" [label]="docLabel(doc)" />
                    <button class="icon-btn" (click)="startRemove(row, doc)" [title]="'Remove ' + docLabel(doc)"
                      [attr.aria-label]="'Remove ' + docLabel(doc)"><app-icon name="close" [size]="13" /></button>
                  </span>
                } @empty { <span class="small muted">None uploaded</span> }
              </div>

              @if (row.vehicle.rejectionReason) {
                <div class="reason"><strong>Reason:</strong> {{ row.vehicle.rejectionReason }}</div>
              }
            </section>

            <!-- Decision -->
            <section class="actions">
              @if (row.vehicle.verificationStatus !== 'APPROVED') {
                <button class="btn small primary" (click)="approve(row)"><app-icon name="check" [size]="16" /> Approve</button>
                @if (row.vehicle.verificationStatus !== 'REJECTED') {
                  <button class="btn small danger" (click)="startReject(row)"><app-icon name="close" [size]="16" /> Reject</button>
                }
              }
            </section>
          </article>
        } @empty {
          <div class="card empty">Nothing to review</div>
        }
      </div>

      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
      <app-reason-dialog #reject title="Reject vehicle" hint="Explain what is wrong so the owner can fix it."
        [presets]="rejectReasons" action="Reject" (confirmed)="doReject($event)" />
      <app-reason-dialog #approveNoPhoto [title]="approveTitle()"
        hint="This vehicle has no photo yet. You can approve it now if the RC looks right. The driver gets your message and has 7 days to upload a photo showing the number plate; otherwise it goes back to Pending."
        [presets]="approveMessages" action="Approve and notify" (confirmed)="doApproveWithoutPhoto($event)" />
      <app-reason-dialog #remove [title]="removeTitle()" [hint]="removeHint()" [presets]="removeReasons()"
        action="Remove and notify" (confirmed)="doRemove($event)" />
    </div>
  `,
  styles: `
    .list { display: flex; flex-direction: column; gap: 10px; margin-top: 8px; }
    .vehicle { display: grid; grid-template-columns: 150px 1fr 120px; gap: 20px; align-items: start; padding: 14px 16px; }
    .vehicle.needs-review { border-left: 4px solid var(--accent); }

    /* Photo column */
    .photo { display: flex; flex-direction: column; gap: 6px; }
    .check { display: inline-flex; align-items: center; gap: 4px; font-size: 12px; font-weight: 600;
      padding: 3px 8px; border-radius: 999px; width: fit-content; }
    .check.ok { color: var(--ok); background: var(--ok-soft); }
    .check.bad { color: var(--danger); background: var(--danger-soft); }
    .check.muted { color: var(--text-muted); background: var(--surface-2); }
    .no-photo { width: 150px; height: 96px; border: 2px dashed var(--border); border-radius: var(--radius-sm);
      display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 4px;
      color: var(--text-muted); background: var(--surface-2); }
    .no-photo strong { color: var(--danger); font-size: 12.5px; }

    /* Details column */
    .details { display: flex; flex-direction: column; gap: 7px; min-width: 0; }
    .title-row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
    h3 { margin: 0; font-size: 15.5px; font-weight: 700; text-transform: capitalize; flex: 1; min-width: 160px; }
    .year { font-weight: 500; font-size: 13.5px; margin-left: 2px; }
    .plate { font-family: ui-monospace, 'Cascadia Mono', Consolas, monospace; font-size: 13.5px; font-weight: 800;
      letter-spacing: 1.5px; padding: 2px 8px; border: 1.5px solid var(--text); border-radius: 6px;
      background: var(--surface); color: var(--text); }
    .facts { font-size: 13px; }
    .owner { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; font-size: 13.5px; }
    .owner a { font-weight: 700; color: var(--brand); text-decoration: none; }
    .owner a:hover { text-decoration: underline; }
    .label { font-size: 11px; font-weight: 700; letter-spacing: .06em; text-transform: uppercase; color: var(--text-muted);
      width: 78px; flex-shrink: 0; }
    .tag { display: inline-flex; align-items: center; gap: 4px; font-size: 11.5px; font-weight: 600; padding: 2px 8px;
      border-radius: 999px; }
    .tag.ok { color: var(--ok); background: var(--ok-soft); }
    .tag.warn { color: var(--warn); background: var(--warn-soft); }
    .doc { display: inline-flex; align-items: center; gap: 4px; padding: 1px 2px 1px 8px; border: 1px solid var(--border);
      border-radius: 8px; color: var(--brand); }
    .doc app-document-link { margin-right: -8px; }
    .reason { font-size: 12.5px; padding: 6px 10px; border-radius: 8px; background: var(--danger-soft); color: var(--danger); }

    /* Small buttons */
    .text-btn { display: inline-flex; align-items: center; gap: 4px; border: none; background: none; padding: 0;
      font: inherit; font-size: 12px; font-weight: 600; cursor: pointer; width: fit-content; }
    .text-btn.danger { color: var(--danger); }
    .text-btn:hover { text-decoration: underline; }
    .icon-btn { display: inline-grid; place-items: center; width: 22px; height: 22px; border: none; border-radius: 6px;
      background: none; color: var(--text-muted); cursor: pointer; }
    .icon-btn:hover { background: var(--danger-soft); color: var(--danger); }

    /* Decision column */
    .actions { display: flex; flex-direction: column; gap: 8px; }
    .actions .btn { justify-content: center; gap: 4px; width: 100%; }

    @media (max-width: 900px) {
      .vehicle { grid-template-columns: 150px 1fr; }
      .actions { grid-column: 1 / -1; flex-direction: row; }
      .actions .btn { width: auto; flex: 1; }
    }`,
})
export class VehiclesPage implements OnInit {
  private readonly api = inject(AdminApi);
  private readonly confirmer = inject(ConfirmService);
  protected readonly status = signal('PENDING');
  protected readonly page = signal<Page<AdminVehicle> | null>(null);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly statuses = statusOptions(['PENDING', 'APPROVED', 'REJECTED']);
  private readonly rejectDialog = viewChild.required<ReasonDialog>('reject');
  private target: AdminVehicle | null = null;

  ngOnInit(): void {
    this.go(0);
  }

  /** Latest vehicle photo (documents arrive newest first). */
  protected photoOf(row: AdminVehicle): VehicleDocument | undefined {
    return row.vehicle.documents.find((d) => d.documentType === 'PHOTO');
  }

  protected otherDocs(row: AdminVehicle): VehicleDocument[] {
    return row.vehicle.documents.filter((d) => d.documentType !== 'PHOTO');
  }

  protected checkTone(photo: VehicleDocument): string {
    return photo.plateCheck === 'MATCHED' ? 'ok' : photo.plateCheck === 'MISMATCH' ? 'bad' : 'muted';
  }

  protected docLabel(doc: VehicleDocument): string {
    switch (doc.documentType) {
      case 'REGISTRATION': return 'Registration (RC)';
      case 'INSURANCE': return 'Insurance';
      case 'POLLUTION': return 'Pollution (PUC)';
      case 'PHOTO': return 'Vehicle photo';
      default: return doc.documentType;
    }
  }

  protected typeLabel(row: AdminVehicle): string {
    const t = row.vehicle.vehicleType;
    if (t === 'BIKE') return 'Two-wheeler';
    return 'Four-wheeler · ' + t.charAt(0) + t.slice(1).toLowerCase();
  }

  go(page: number): void {
    this.api.vehicles({ status: this.status(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  private readonly approveDialog = viewChild.required<ReasonDialog>('approveNoPhoto');
  private approving: AdminVehicle | null = null;
  protected readonly approveTitle = signal('Approve without a vehicle photo?');

  protected readonly approveMessages = [
    'Please upload a photo of your vehicle showing the number plate',
    'You can start offering rides now',
    'Make sure the number plate is clearly visible',
  ];

  async approve(row: AdminVehicle): Promise<void> {
    this.message.set('');
    if (!row.vehicle.documents.some((d) => d.documentType === 'REGISTRATION')) {
      this.error.set(`${row.vehicle.registrationNumber} has no registration certificate (RC) yet. ` +
        'It can be approved once the owner uploads one. Reject it with a reason to ask them for it.');
      return;
    }
    if (!this.photoOf(row)) {
      this.approving = row;
      this.approveTitle.set(`Approve ${row.vehicle.registrationNumber} without a photo?`);
      this.approveDialog().open();
      return;
    }
    if (!(await this.confirmer.ask({ title: 'Approve vehicle?', icon: 'car', tone: 'ok', action: 'Approve',
      message: `${row.vehicle.registrationNumber} will be marked as verified and can be used for trips.` }))) return;
    this.error.set('');
    this.api.approveVehicle(row.vehicle.id).subscribe({
      next: () => { this.message.set(`${row.vehicle.registrationNumber} approved`); this.go(this.page()?.page ?? 0); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  doApproveWithoutPhoto(message: string): void {
    const row = this.approving;
    if (!row) return;
    this.error.set('');
    this.api.approveVehicle(row.vehicle.id, message).subscribe({
      next: () => {
        this.message.set(`${row.vehicle.registrationNumber} approved. The driver was asked to upload a photo within 7 days.`);
        this.go(this.page()?.page ?? 0);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  startReject(row: AdminVehicle): void {
    this.target = row;
    this.rejectDialog().open();
  }

  private readonly removeDialog = viewChild.required<ReasonDialog>('remove');
  private removing: { row: AdminVehicle; doc: VehicleDocument } | null = null;
  protected readonly removeTitle = signal('Remove document');
  protected readonly removeHint = signal('');
  protected readonly removeReasons = signal<string[]>([]);

  protected readonly rejectReasons = [
    'The number plate is not visible in the vehicle photo',
    'The number plate does not match the registration number',
    'The registration certificate (RC) is unclear or missing',
    'The make, model or colour does not match the RC',
    'The seat count does not match the RC',
    'The document has expired',
  ];

  private static readonly PHOTO_REASONS = [
    'This is not a photo of the vehicle',
    'The number plate is not visible',
    'The photo is blurry or too dark',
    'The number plate does not match the registration number',
  ];

  private static readonly DOCUMENT_REASONS = [
    'The wrong document was uploaded',
    'The document is blurry or unreadable',
    'The document has expired',
    'The details do not match this vehicle',
  ];

  /** Photo and RC are needed for approval: removing one sends an approved vehicle back to Pending. */
  private static readonly REQUIRED = ['PHOTO', 'REGISTRATION'];

  startRemove(row: AdminVehicle, doc: VehicleDocument): void {
    this.removing = { row, doc };
    this.removeReasons.set(doc.documentType === 'PHOTO' ? VehiclesPage.PHOTO_REASONS : VehiclesPage.DOCUMENT_REASONS);
    const backToPending = row.vehicle.verificationStatus === 'APPROVED' && VehiclesPage.REQUIRED.includes(doc.documentType);
    this.removeTitle.set(`Remove ${this.docLabel(doc).toLowerCase()} of ${row.vehicle.registrationNumber}?`);
    this.removeHint.set(
      'Tell the owner what was wrong. They get a notification asking them to upload it again.' +
        (backToPending ? ' The vehicle goes back to Pending until you approve the new one.' : ''),
    );
    this.removeDialog().open();
  }

  doRemove(reason: string): void {
    const target = this.removing;
    if (!target) return;
    this.error.set('');
    this.api.removeVehicleDocument(target.row.vehicle.id, target.doc.id, reason).subscribe({
      next: () => {
        this.message.set(`Removed from ${target.row.vehicle.registrationNumber}. The owner was asked to upload it again.`);
        this.go(this.page()?.page ?? 0);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  doReject(reason: string): void {
    const row = this.target;
    if (!row) return;
    this.api.rejectVehicle(row.vehicle.id, reason).subscribe({
      next: () => { this.message.set(`${row.vehicle.registrationNumber} rejected`); this.go(this.page()?.page ?? 0); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
