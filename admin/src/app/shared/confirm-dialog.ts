import { Component, ElementRef, Injectable, effect, inject, signal, viewChild } from '@angular/core';

import { Icon } from './icon';

export interface ConfirmOptions {
  title: string;
  message: string;
  /** Text on the confirm button, e.g. "Approve". */
  action?: string;
  /** 'ok' green (approve), 'danger' red, default blue. */
  tone?: 'ok' | 'danger' | 'primary';
  icon?: string;
}

/** In-app replacement for the browser's confirm() popup. */
@Injectable({ providedIn: 'root' })
export class ConfirmService {
  readonly current = signal<ConfirmOptions | null>(null);
  private resolve: ((ok: boolean) => void) | null = null;

  ask(options: ConfirmOptions): Promise<boolean> {
    this.resolve?.(false);
    this.current.set(options);
    return new Promise((resolve) => (this.resolve = resolve));
  }

  close(ok: boolean): void {
    this.resolve?.(ok);
    this.resolve = null;
    this.current.set(null);
  }
}

/** Rendered once in the layout; shows whatever ConfirmService asks. */
@Component({
  selector: 'app-confirm-host',
  imports: [Icon],
  template: `
    <dialog #dlg (cancel)="$event.preventDefault(); svc.close(false)" (click)="backdrop($event)">
      @if (svc.current(); as c) {
        <div class="body">
          <span class="icon" [class]="'icon tone-' + (c.tone ?? 'primary')">
            <app-icon [name]="c.icon ?? 'check'" [size]="22" />
          </span>
          <div class="text">
            <h2>{{ c.title }}</h2>
            <p>{{ c.message }}</p>
          </div>
        </div>
        <div class="actions">
          <button class="btn" (click)="svc.close(false)">Cancel</button>
          <button class="btn primary" [class.ok]="c.tone === 'ok'" [class.red]="c.tone === 'danger'"
                  (click)="svc.close(true)" autofocus>{{ c.action ?? 'Confirm' }}</button>
        </div>
      }
    </dialog>
  `,
  styles: `
    dialog { padding: 0; width: min(440px, calc(100vw - 32px)); overflow: hidden; }
    dialog[open] { animation: pop .16s ease-out; }
    @keyframes pop { from { opacity: 0; transform: translateY(8px) scale(.98); } to { opacity: 1; transform: none; } }
    .body { display: flex; gap: 16px; padding: 24px 24px 18px; }
    .icon { width: 44px; height: 44px; border-radius: 12px; display: grid; place-items: center; flex-shrink: 0;
      background: var(--brand-soft); color: var(--brand-strong); }
    .icon.tone-ok { background: var(--ok-soft); color: var(--ok); }
    .icon.tone-danger { background: var(--danger-soft); color: var(--danger); }
    h2 { margin: 2px 0 6px; font-size: 17px; }
    p { margin: 0; color: var(--text-muted); line-height: 1.55; }
    .actions { display: flex; justify-content: flex-end; gap: 10px; padding: 14px 24px;
      background: var(--surface-2); border-top: 1px solid var(--border); }
    .btn.primary.ok { background: var(--ok); border-color: var(--ok); color: #fff; }
    .btn.primary.ok:hover { filter: brightness(.92); background: var(--ok); }
    .btn.primary.red { background: var(--danger); border-color: var(--danger); color: #fff; }
    .btn.primary.red:hover { filter: brightness(.92); background: var(--danger); }
  `,
})
export class ConfirmHost {
  protected readonly svc = inject(ConfirmService);
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');

  constructor() {
    effect(() => {
      const el = this.dlg().nativeElement;
      if (this.svc.current()) {
        if (!el.open) el.showModal();
      } else if (el.open) {
        el.close();
      }
    });
  }

  /** Clicking the dimmed area outside the box cancels. */
  backdrop(e: MouseEvent): void {
    if (e.target === this.dlg().nativeElement) this.svc.close(false);
  }
}
