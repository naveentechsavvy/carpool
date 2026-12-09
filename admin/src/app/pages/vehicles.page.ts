import { Component, OnInit, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { ConfirmService } from '../shared/confirm-dialog';
import { AdminVehicle, Page, VehicleDocument } from '../core/models';
import { DocThumb } from '../shared/doc-thumb';
import { DocumentLink } from '../shared/document-link';
import { ReasonDialog } from '../shared/reason-dialog';
import { FilterChips, Pager, StatusBadge, statusOptions } from '../shared/ui';

/**
 * Vehicle verification queue. Approval requires an uploaded registration certificate and a vehicle photo
 * (enforced by the API). The photo is shown next to the typed number, with the app's automatic plate check.
 */
@Component({
  selector: 'app-vehicles',
  imports: [RouterLink, StatusBadge, Pager, FilterChips, ReasonDialog, DocumentLink, DocThumb],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Vehicle verification</h1>
        <div class="muted">Check that the number plate in the photo and the registration certificate match the
          registration number, make and model.</div></div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert success">{{ message() }}</div> }
      <app-filter-chips label="Status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />
      <div class="table-wrap">
        <table>
          <thead><tr><th>Vehicle</th><th>Registration</th><th>Photo and plate check</th><th>Type</th><th>Seats</th>
            <th>Owner</th><th>Status</th><th>Documents</th><th></th></tr></thead>
          <tbody>
            @for (row of page()?.items ?? []; track row.vehicle.id) {
              <tr>
                <td>{{ row.vehicle.color }} {{ row.vehicle.make }} {{ row.vehicle.model }}
                  @if (row.vehicle.manufactureYear) { <span class="muted">({{ row.vehicle.manufactureYear }})</span> }</td>
                <td><strong>{{ row.vehicle.registrationNumber }}</strong></td>
                <td>
                  @if (photoOf(row); as photo) {
                    <app-doc-thumb [url]="photo.contentUrl" [alt]="'Photo of ' + row.vehicle.registrationNumber" />
                    <div class="small plate">
                      @switch (photo.plateCheck) {
                        @case ('MATCHED') { <span class="ok">✓ Plate matched</span> }
                        @case ('MISMATCH') { <span class="bad">✗ Plate does not match</span> }
                        @default { <span class="muted">Not auto-checked: compare by eye</span> }
                      }
                      @if (photo.plateRead) { <span class="muted">· read {{ photo.plateRead }}</span> }
                    </div>
                  } @else { <span class="bad small">No photo yet</span> }
                </td>
                <td>{{ row.vehicle.vehicleType === 'BIKE' ? 'Two-wheeler' : 'Four-wheeler · ' + row.vehicle.vehicleType }}
                  <div class="small muted">{{ row.vehicle.powerType === 'ELECTRIC' ? '⚡ Electric' : 'Fuel' }}</div></td>
                <td>{{ row.vehicle.seatCapacity }}</td>
                <td><a [routerLink]="['/users', row.owner.id]">{{ row.owner.fullName }}</a></td>
                <td><app-status [status]="row.vehicle.verificationStatus" />
                  @if (row.vehicle.rejectionReason) { <div class="small muted">{{ row.vehicle.rejectionReason }}</div> }</td>
                <td>
                  @for (doc of otherDocs(row); track doc.id) {
                    <app-document-link [url]="doc.contentUrl" [label]="doc.documentType" />
                  } @empty { <span class="muted">None uploaded</span> }
                </td>
                <td>
                  @if (row.vehicle.verificationStatus !== 'APPROVED') {
                    <div class="row">
                      <button class="btn small primary" (click)="approve(row)">Approve</button>
                      @if (row.vehicle.verificationStatus !== 'REJECTED') {
                        <button class="btn small danger" (click)="startReject(row)">Reject</button>
                      }
                    </div>
                  }
                </td>
              </tr>
            } @empty { <tr><td colspan="9" class="empty">Nothing to review</td></tr> }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
      <app-reason-dialog #reject title="Reject vehicle" hint="Explain what is wrong so the owner can fix it."
        action="Reject" (confirmed)="doReject($event)" />
    </div>
  `,
  styles: `
    .plate { margin-top: 6px; max-width: 168px; }
    .ok { color: var(--ok); font-weight: 600; }
    .bad { color: var(--danger); font-weight: 600; }`,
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

  go(page: number): void {
    this.api.vehicles({ status: this.status(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  async approve(row: AdminVehicle): Promise<void> {
    if (!(await this.confirmer.ask({ title: 'Approve vehicle?', icon: 'car', tone: 'ok', action: 'Approve',
      message: `${row.vehicle.registrationNumber} will be marked as verified and can be used for trips.` }))) return;
    this.error.set('');
    this.api.approveVehicle(row.vehicle.id).subscribe({
      next: () => { this.message.set(`${row.vehicle.registrationNumber} approved`); this.go(this.page()?.page ?? 0); },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  startReject(row: AdminVehicle): void {
    this.target = row;
    this.rejectDialog().open();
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
