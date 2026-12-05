import { Component, inject, input, signal } from '@angular/core';

import { AdminApi, errorMessage } from '../core/admin-api.service';

/**
 * Opens a protected document (licence, RC, insurance) in a new tab. The file is fetched with
 * the admin token, so document URLs are never public.
 */
@Component({
  selector: 'app-document-link',
  template: `<button class="btn link small" (click)="open()" [disabled]="busy()">{{ busy() ? 'Opening…' : label() }}</button>
    @if (error()) { <span class="small" style="color: var(--danger)">{{ error() }}</span> }`,
  styles: `:host { display: inline-flex; gap: 6px; margin-right: 10px; }`,
})
export class DocumentLink {
  readonly url = input.required<string>();
  readonly label = input('View document');
  private readonly api = inject(AdminApi);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  open(): void {
    // Open the tab synchronously (popup blockers), then point it at the downloaded file.
    const tab = window.open('', '_blank');
    this.busy.set(true);
    this.error.set('');
    this.api.documentUrl(this.url()).subscribe({
      next: (objectUrl) => {
        if (tab) tab.location.href = objectUrl;
        else window.location.href = objectUrl;
        setTimeout(() => URL.revokeObjectURL(objectUrl), 60_000);
        this.busy.set(false);
      },
      error: (e) => {
        tab?.close();
        this.error.set(errorMessage(e));
        this.busy.set(false);
      },
    });
  }
}
