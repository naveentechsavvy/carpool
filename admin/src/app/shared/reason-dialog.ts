import { Component, ElementRef, input, output, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';

/**
 * Modal that asks for a reason before a moderation action (reject, suspend, cancel).
 * Common reasons can be picked as chips (one or more), and a comment can be added or written instead.
 * The user receives the picked reasons and the comment together, as shown in the preview.
 */
@Component({
  selector: 'app-reason-dialog',
  imports: [FormsModule],
  template: `
    <dialog #dlg>
      <h2>{{ title() }}</h2>
      @if (hint()) { <p class="muted hint">{{ hint() }}</p> }

      @if (presets().length) {
        <div class="section-label">Choose a reason</div>
        <div class="chips" role="group" aria-label="Common reasons">
          @for (p of presets(); track p) {
            <button type="button" class="chip" [class.on]="picked().includes(p)" [attr.aria-pressed]="picked().includes(p)"
              (click)="toggle(p)">
              @if (picked().includes(p)) { <span aria-hidden="true">✓</span> }
              {{ p }}
            </button>
          }
        </div>
        <div class="section-label">Add a comment <span class="muted">(optional)</span></div>
      }
      <textarea [(ngModel)]="textValue" maxlength="300" rows="3"
        [placeholder]="presets().length ? 'Anything else the user should know' : 'Reason (shown to the user)'"></textarea>

      @if (reason(); as r) {
        <div class="preview">
          <div class="section-label">The user will see</div>
          <div>{{ r }}</div>
        </div>
      }

      <div class="row" style="justify-content: flex-end; margin-top: 14px">
        <button class="btn" (click)="dlg.close()">Cancel</button>
        <button class="btn primary" [disabled]="reason().length < 3" (click)="submit()">{{ action() }}</button>
      </div>
    </dialog>
  `,
  styles: `
    dialog { width: min(560px, 92vw); }
    .hint { margin-top: 4px; }
    .section-label { font-size: 11px; font-weight: 700; letter-spacing: .06em; text-transform: uppercase;
      color: var(--text-muted); margin: 14px 0 8px; }
    .section-label .muted { text-transform: none; letter-spacing: 0; font-weight: 500; }
    .chips { display: flex; flex-wrap: wrap; gap: 8px; }
    .chip { display: inline-flex; align-items: center; gap: 6px; font: inherit; font-size: 13px; font-weight: 500;
      padding: 7px 12px; border-radius: 999px; border: 1px solid var(--border); background: var(--surface);
      color: var(--text); cursor: pointer; text-align: left; }
    .chip:hover { border-color: var(--brand); }
    .chip.on { background: var(--brand-soft); border-color: var(--brand); color: var(--brand); font-weight: 600; }
    textarea { width: 100%; box-sizing: border-box; }
    .preview { margin-top: 12px; padding: 10px 12px; border-radius: var(--radius-sm); background: var(--surface-2);
      font-size: 13.5px; }
    .preview .section-label { margin-top: 0; margin-bottom: 4px; }`,
})
export class ReasonDialog {
  readonly title = input('Reason');
  readonly hint = input('');
  readonly action = input('Confirm');
  /** Common reasons offered as chips. */
  readonly presets = input<string[]>([]);
  readonly confirmed = output<string>();
  textValue = '';
  protected readonly picked = signal<string[]>([]);
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');

  open(): void {
    this.textValue = '';
    this.picked.set([]);
    this.dlg().nativeElement.showModal();
  }

  protected toggle(p: string): void {
    this.picked.update((list) => (list.includes(p) ? list.filter((x) => x !== p) : [...list, p]));
  }

  /** Picked reasons (in the order they are listed) followed by the comment, as one message. */
  protected reason(): string {
    const chosen = this.presets().filter((p) => this.picked().includes(p));
    const parts = [...chosen, this.textValue.trim()].filter((s) => s.length > 0);
    return parts.map((s) => (/[.!?]$/.test(s) ? s : s + '.')).join(' ').slice(0, 500);
  }

  submit(): void {
    const reason = this.reason();
    this.dlg().nativeElement.close();
    this.confirmed.emit(reason);
  }
}
