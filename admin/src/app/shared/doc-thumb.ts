import { Component, OnDestroy, OnInit, inject, input, signal } from '@angular/core';

import { AdminApi } from '../core/admin-api.service';

/**
 * Shows a protected image (e.g. a vehicle photo) inline. The file is fetched with the admin token,
 * so document URLs are never public. Click to open it full size in a new tab.
 */
@Component({
  selector: 'app-doc-thumb',
  template: `
    @if (src(); as s) {
      <a [href]="s" target="_blank" rel="noopener" title="Open full size"><img [src]="s" [alt]="alt()" /></a>
    } @else if (failed()) {
      <span class="small muted">Photo unavailable</span>
    } @else {
      <span class="ph"></span>
    }`,
  host: { '[style.--thumb-w.px]': 'width()', '[style.--thumb-h.px]': 'height()' },
  styles: `
    :host { display: inline-block; }
    img, .ph { display: block; width: var(--thumb-w, 168px); height: var(--thumb-h, 112px); object-fit: cover;
      border-radius: var(--radius-sm); border: 1px solid var(--border); background: var(--surface-2); }
    a:hover img { box-shadow: var(--shadow-hover); }`,
})
export class DocThumb implements OnInit, OnDestroy {
  readonly url = input.required<string>();
  readonly alt = input('Vehicle photo');
  readonly width = input(168);
  readonly height = input(112);
  private readonly api = inject(AdminApi);
  protected readonly src = signal<string | null>(null);
  protected readonly failed = signal(false);

  ngOnInit(): void {
    this.api.documentUrl(this.url()).subscribe({
      next: (objectUrl) => this.src.set(objectUrl),
      error: () => this.failed.set(true),
    });
  }

  ngOnDestroy(): void {
    const s = this.src();
    if (s) URL.revokeObjectURL(s);
  }
}
