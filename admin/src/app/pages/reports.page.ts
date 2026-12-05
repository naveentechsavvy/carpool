import { DatePipe } from '@angular/common';
import { Component, ElementRef, OnInit, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { Page, Report } from '../core/models';
import { FilterChips, Pager, StatusBadge, statusOptions } from '../shared/ui';

@Component({
  selector: 'app-reports',
  imports: [DatePipe, RouterLink, FormsModule, StatusBadge, Pager, FilterChips],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Reports & complaints</h1><div class="muted">Reports users made about other users</div></div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      <app-filter-chips label="Status" [options]="statuses" [value]="status()" (selected)="status.set($event); go(0)" />
      <div class="table-wrap">
        <table>
          <thead><tr><th>Date</th><th>Reported user</th><th>Reported by</th><th>Category</th><th>Description</th>
            <th>Status</th><th></th></tr></thead>
          <tbody>
            @for (r of page()?.items ?? []; track r.id) {
              <tr>
                <td>{{ r.createdAt | date: 'd MMM y' }}</td>
                <td><a [routerLink]="['/users', r.reportedUser.id]">{{ r.reportedUser.fullName }}</a></td>
                <td><a [routerLink]="['/users', r.reporter.id]">{{ r.reporter.fullName }}</a></td>
                <td>{{ r.category.replaceAll('_', ' ') }}</td>
                <td style="max-width: 360px">{{ r.description }}
                  @if (r.adminNotes) { <div class="small muted">Notes: {{ r.adminNotes }}</div> }</td>
                <td><app-status [status]="r.status" /></td>
                <td><button class="btn small" (click)="edit(r)">Update</button></td>
              </tr>
            } @empty { <tr><td colspan="7" class="empty">No reports</td></tr> }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }

      <dialog #dlg>
        <h2>Update report</h2>
        <label class="field">Status
          <select [(ngModel)]="editStatus">
            <option value="OPEN">Open</option><option value="IN_REVIEW">In review</option>
            <option value="RESOLVED">Resolved</option><option value="DISMISSED">Dismissed</option>
          </select>
        </label>
        <label class="field" style="margin-top: 10px">Internal notes
          <textarea [(ngModel)]="editNotes" maxlength="2000"></textarea>
        </label>
        <p class="small muted">To act on the user (e.g. suspend), open their profile from the table.</p>
        <div class="row" style="justify-content: flex-end">
          <button class="btn" (click)="dlg.close()">Cancel</button>
          <button class="btn primary" (click)="save(); dlg.close()">Save</button>
        </div>
      </dialog>
    </div>
  `,
})
export class ReportsPage implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly status = signal('OPEN');
  protected readonly page = signal<Page<Report> | null>(null);
  protected readonly error = signal('');
  protected readonly statuses = statusOptions(['OPEN', 'IN_REVIEW', 'RESOLVED', 'DISMISSED']);
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');
  private target: Report | null = null;
  protected editStatus = 'IN_REVIEW';
  protected editNotes = '';

  ngOnInit(): void {
    this.go(0);
  }

  go(page: number): void {
    this.api.reports({ status: this.status(), page, size: 20 }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  edit(r: Report): void {
    this.target = r;
    this.editStatus = r.status === 'OPEN' ? 'IN_REVIEW' : r.status;
    this.editNotes = r.adminNotes ?? '';
    this.dlg().nativeElement.showModal();
  }

  save(): void {
    if (!this.target) return;
    this.api.updateReport(this.target.id, this.editStatus, this.editNotes).subscribe({
      next: () => this.go(this.page()?.page ?? 0),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
