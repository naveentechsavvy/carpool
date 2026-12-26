import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';

import { errorMessage } from '../core/admin-api.service';
import { AuthService } from '../core/auth.service';
import { APP_NAME } from '../core/config';

@Component({
  selector: 'app-login',
  imports: [FormsModule],
  template: `
    <div class="wrap">
      <form class="card" (ngSubmit)="submit()">
        <h1><span class="logotype" role="img" aria-label="DriVIND"><span class="lt" aria-hidden="true">Dr<span class="lt-i">ı<span class="lt-dot"></span></span><svg class="lt-v" viewBox="0 0 100 92"><path d="M0 0H30L50 50L70 0H100L50 92Z"/></svg><span class="lt-ind"><span class="f-s">I</span><span class="f-w">N</span><span class="f-g">D</span></span></span></span></h1>
        <p class="muted">Admin dashboard. Only administrator accounts can sign in.</p>
        @if (error()) {
          <div class="alert error" role="alert">{{ error() }}</div>
        }
        <label class="field">Mobile number
          <input name="phone" [(ngModel)]="phone" autocomplete="username" placeholder="+919000000000" required />
        </label>
        <label class="field">Password
          <input name="password" type="password" [(ngModel)]="password" autocomplete="current-password" required />
        </label>
        <button class="btn primary" type="submit" [disabled]="busy() || !phone || !password">
          {{ busy() ? 'Signing in…' : 'Sign in' }}
        </button>
      </form>
    </div>
  `,
  styles: `
    .wrap { min-height: 100vh; display: grid; place-items: center; padding: 16px; }
    form { width: min(380px, 100%); display: flex; flex-direction: column; gap: 14px; padding: 28px; }
    h1 { color: var(--brand); }
    .btn { justify-content: center; }
  `,
})
export class LoginPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly appName = APP_NAME;
  protected phone = '';
  protected password = '';
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  async submit(): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.auth.login(this.phone.trim(), this.password);
      await this.router.navigate(['/dashboard']);
    } catch (e) {
      this.error.set(errorMessage(e));
    } finally {
      this.busy.set(false);
    }
  }
}
