import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, firstValueFrom, map, shareReplay, finalize } from 'rxjs';

import { API_BASE_URL } from './config';
import { AuthResponse, Me } from './models';

const ACCESS = 'carpool_admin_access';
const REFRESH = 'carpool_admin_refresh';
const USER = 'carpool_admin_user';

/**
 * Admin session. Tokens are kept in sessionStorage, so closing the tab ends the session.
 * Only accounts with role ADMIN may use the dashboard; the backend enforces the same rule.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly userSignal = signal<Me | null>(this.readUser());
  readonly user = this.userSignal.asReadonly();
  readonly loggedIn = computed(() => this.userSignal() !== null);

  private refreshInFlight: Observable<string> | null = null;

  get accessToken(): string | null {
    return sessionStorage.getItem(ACCESS);
  }

  async login(phone: string, password: string): Promise<void> {
    const res = await firstValueFrom(
      this.http.post<AuthResponse>(`${API_BASE_URL}/api/v1/auth/login`, { phone, password }),
    );
    if (res.user.role !== 'ADMIN') {
      // Revoke the session we just created; this account is not an admin.
      this.http.post(`${API_BASE_URL}/api/v1/auth/logout`, { refreshToken: res.refreshToken }).subscribe({ error: () => {} });
      throw new Error('This account does not have admin access.');
    }
    this.store(res);
  }

  /** Shares one refresh call between all requests that got a 401 at the same time. */
  refresh(): Observable<string> {
    if (!this.refreshInFlight) {
      const refreshToken = sessionStorage.getItem(REFRESH);
      this.refreshInFlight = this.http
        .post<AuthResponse>(`${API_BASE_URL}/api/v1/auth/refresh`, { refreshToken })
        .pipe(
          map((res) => {
            if (res.user.role !== 'ADMIN') throw new Error('Not an admin');
            this.store(res);
            return res.accessToken;
          }),
          finalize(() => (this.refreshInFlight = null)),
          shareReplay(1),
        );
    }
    return this.refreshInFlight;
  }

  logout(redirect = true): void {
    const refreshToken = sessionStorage.getItem(REFRESH);
    if (refreshToken) {
      this.http.post(`${API_BASE_URL}/api/v1/auth/logout`, { refreshToken }).subscribe({ error: () => {} });
    }
    sessionStorage.removeItem(ACCESS);
    sessionStorage.removeItem(REFRESH);
    sessionStorage.removeItem(USER);
    this.userSignal.set(null);
    if (redirect) this.router.navigate(['/login']);
  }

  private store(res: AuthResponse): void {
    sessionStorage.setItem(ACCESS, res.accessToken);
    sessionStorage.setItem(REFRESH, res.refreshToken);
    const me: Me = { id: res.user.id, fullName: res.user.fullName, role: res.user.role };
    sessionStorage.setItem(USER, JSON.stringify(me));
    this.userSignal.set(me);
  }

  private readUser(): Me | null {
    try {
      const raw = sessionStorage.getItem(USER);
      return raw ? (JSON.parse(raw) as Me) : null;
    } catch {
      return null;
    }
  }
}
