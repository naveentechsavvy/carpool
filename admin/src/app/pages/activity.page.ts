import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';

import { AdminApi, errorMessage } from '../core/admin-api.service';
import { AuditLog, Page } from '../core/models';
import { Pager } from '../shared/ui';

@Component({
  selector: 'app-activity',
  imports: [DatePipe, Pager],
  template: `
    <div class="page">
      <div class="page-header"><div><h1>Platform activity</h1>
        <div class="muted">Audit log of admin actions and key platform events</div></div></div>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      <div class="table-wrap">
        <table>
          <thead><tr><th>Time</th><th>Who</th><th>Action</th><th>Target</th><th>Details</th></tr></thead>
          <tbody>
            @for (l of page()?.items ?? []; track l.id) {
              <tr>
                <td>{{ l.createdAt | date: 'd MMM y, HH:mm:ss' }}</td>
                <td>{{ l.actorName }}</td>
                <td><code>{{ l.action }}</code></td>
                <td class="small">{{ l.targetType }} {{ l.targetId }}</td>
                <td class="muted">{{ l.details }}</td>
              </tr>
            } @empty { <tr><td colspan="5" class="empty">No activity yet</td></tr> }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [totalPages]="p.totalPages" [total]="p.totalElements" (changed)="go($event)" /> }
    </div>
  `,
})
export class ActivityPage implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly page = signal<Page<AuditLog> | null>(null);
  protected readonly error = signal('');

  ngOnInit(): void {
    this.go(0);
  }

  go(page: number): void {
    this.api.activity(page).subscribe({ next: (p) => this.page.set(p), error: (e) => this.error.set(errorMessage(e)) });
  }
}
