import { Component, ElementRef, input, output, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';

/** Modal that asks for a reason before a moderation action (reject, suspend, cancel). */
@Component({
  selector: 'app-reason-dialog',
  imports: [FormsModule],
  template: `
    <dialog #dlg>
      <h2>{{ title() }}</h2>
      <p class="muted">{{ hint() }}</p>
      <textarea [(ngModel)]="textValue" maxlength="500" placeholder="Reason (shown to the user)"></textarea>
      <div class="row" style="justify-content: flex-end; margin-top: 12px">
        <button class="btn" (click)="dlg.close()">Cancel</button>
        <button class="btn primary" [disabled]="textValue.trim().length < 3" (click)="submit()">{{ action() }}</button>
      </div>
    </dialog>
  `,
})
export class ReasonDialog {
  readonly title = input('Reason');
  readonly hint = input('');
  readonly action = input('Confirm');
  readonly confirmed = output<string>();
  textValue = '';
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');

  open(): void {
    this.textValue = '';
    this.dlg().nativeElement.showModal();
  }

  submit(): void {
    const reason = this.textValue.trim();
    this.dlg().nativeElement.close();
    this.confirmed.emit(reason);
  }
}
