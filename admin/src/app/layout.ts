import { Component, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './core/auth.service';
import { APP_NAME } from './core/config';
import { ConfirmHost } from './shared/confirm-dialog';
import { Icon } from './shared/icon';

/** Sidebar navigation + content area. The sidebar collapses into a menu button on narrow screens. */
@Component({
  selector: 'app-layout',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon, ConfirmHost],
  template: `
    <div class="shell">
      @if (menuOpen()) { <div class="scrim" (click)="menuOpen.set(false)"></div> }
      <aside [class.open]="menuOpen()">
        <div class="brand">
          <span class="logo"><img src="logo.png" alt="" width="44" height="44" /></span>
          <div><div class="name"><span class="logotype" role="img" aria-label="DriVIND"><span class="lt" aria-hidden="true">Dr<span class="lt-i">ı<span class="lt-dot"></span></span><svg class="lt-v" viewBox="0 0 100 92"><path d="M0 0H30L50 50L70 0H100L50 92Z"/></svg><span class="lt-ind"><span class="f-s">I</span><span class="f-w">N</span><span class="f-g">D</span></span></span></span></div><div class="sub">Admin console</div></div>
        </div>
        <nav>
          @for (item of nav; track item.path) {
            @if (item.section) { <div class="section">{{ item.section }}</div> }
            <a [routerLink]="item.path" routerLinkActive="active" (click)="menuOpen.set(false)">
              <app-icon [name]="item.icon" [size]="18" />
              <span>{{ item.label }}</span>
            </a>
          }
        </nav>
        <div class="me">
          <div class="avatar">{{ initials() }}</div>
          <div class="who">
            <div class="who-name">{{ auth.user()?.fullName }}</div>
            <div class="who-role">Administrator</div>
          </div>
          <button class="icon-btn" title="Log out" aria-label="Log out" (click)="auth.logout()">
            <app-icon name="logout" [size]="18" />
          </button>
        </div>
      </aside>
      <div class="content">
        <header class="topbar">
          <button class="icon-btn" aria-label="Open menu" (click)="menuOpen.set(true)"><app-icon name="menu" /></button>
          <span class="name"><span class="logotype" role="img" aria-label="DriVIND"><span class="lt" aria-hidden="true">Dr<span class="lt-i">ı<span class="lt-dot"></span></span><svg class="lt-v" viewBox="0 0 100 92"><path d="M0 0H30L50 50L70 0H100L50 92Z"/></svg><span class="lt-ind"><span class="f-s">I</span><span class="f-w">N</span><span class="f-g">D</span></span></span></span> Admin</span>
        </header>
        <main><router-outlet /></main>
        <app-confirm-host />
      </div>
    </div>
  `,
  styles: `
    .shell { display: flex; min-height: 100vh; }
    aside {
      width: 256px; flex-shrink: 0; background: var(--surface); border-right: 1px solid var(--border);
      display: flex; flex-direction: column; position: sticky; top: 0; height: 100vh; z-index: 30;
    }
    .brand { display: flex; align-items: center; gap: 12px; padding: 20px 18px 18px; margin: 0 12px;
      border-bottom: 1px solid var(--border); }
    /* The logo file has a white border; zoom in slightly so the artwork fills the tile. */
    .logo { width: 44px; height: 44px; border-radius: 12px; overflow: hidden; flex-shrink: 0;
      box-shadow: 0 2px 10px rgba(37, 99, 235, .22); }
    .logo img { width: 100%; height: 100%; object-fit: cover; transform: scale(1.12); display: block; }
    .name { font-weight: 800; font-size: 15px; color: var(--text); letter-spacing: -0.015em; }
    .sub { font-size: 12px; color: var(--text-muted); font-weight: 500; }
    /* Scrolls only when the window is very short; the scrollbar stays hidden until hovered. */
    nav { flex: 1; overflow-y: auto; padding: 6px 12px 12px; display: flex; flex-direction: column; gap: 1px;
      scrollbar-width: thin; scrollbar-color: transparent transparent; }
    nav:hover { scrollbar-color: var(--border) transparent; }
    .section { font-size: 10.5px; font-weight: 700; text-transform: uppercase; letter-spacing: 0.1em;
      color: var(--text-muted); opacity: .8; margin: 14px 12px 4px; }
    nav a { position: relative; display: flex; align-items: center; gap: 12px; padding: 9px 12px; border-radius: 10px;
      color: var(--text-muted); font-weight: 550; font-size: 13.5px; transition: background .15s, color .15s; }
    nav a:hover { background: var(--surface-2); color: var(--text); text-decoration: none; }
    nav a.active { background: var(--brand-soft); color: var(--brand-strong); font-weight: 700; }
    nav a.active::before { content: ''; position: absolute; left: -12px; top: 8px; bottom: 8px; width: 3px;
      border-radius: 0 3px 3px 0; background: var(--brand); }
    .me { display: flex; align-items: center; gap: 10px; margin: 8px 12px 12px; padding: 10px 12px;
      border-radius: 12px; background: var(--surface-2); }
    .avatar { width: 34px; height: 34px; border-radius: 50%; background: var(--brand-soft); color: var(--brand-strong);
      display: grid; place-items: center; font-weight: 700; font-size: 13px; flex-shrink: 0; }
    .who { flex: 1; min-width: 0; }
    .who-name { font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .who-role { font-size: 12px; color: var(--text-muted); }
    .icon-btn { border: none; background: none; color: var(--text-muted); padding: 6px; border-radius: 8px; cursor: pointer; }
    .icon-btn:hover { background: var(--surface-2); color: var(--text); }
    /* A faint blue glow at the top of every page. */
    .content { flex: 1; min-width: 0;
      background: radial-gradient(1100px 320px at 30% -120px, var(--brand-soft), transparent 70%) no-repeat, var(--bg); }
    .topbar { display: none; }
    .scrim { display: none; }
    @media (max-width: 900px) {
      aside { position: fixed; left: -260px; transition: left 0.2s; box-shadow: var(--shadow-hover); }
      aside.open { left: 0; }
      .scrim { display: block; position: fixed; inset: 0; background: rgba(15,23,42,.45); z-index: 25; }
      .topbar { display: flex; gap: 8px; align-items: center; padding: 8px 12px; background: var(--surface);
        border-bottom: 1px solid var(--border); position: sticky; top: 0; z-index: 20; }
    }
  `,
})
export class Layout {
  protected readonly auth = inject(AuthService);
  protected readonly appName = APP_NAME;
  protected readonly menuOpen = signal(false);
  protected readonly nav: { path: string; label: string; icon: string; section?: string }[] = [
    { path: '/dashboard', label: 'Dashboard', icon: 'dashboard' },
    { path: '/users', label: 'Users', icon: 'people', section: 'People' },
    { path: '/driver-verifications', label: 'Driver verification', icon: 'licence' },
    { path: '/vehicles', label: 'Vehicle verification', icon: 'car' },
    { path: '/women-verifications', label: 'Women verification', icon: 'female' },
    { path: '/trips', label: 'Trips', icon: 'route', section: 'Operations' },
    { path: '/bookings', label: 'Bookings', icon: 'seat' },
    { path: '/payments', label: 'Payments', icon: 'payment' },
    { path: '/plans', label: 'Plans & payouts', icon: 'wallet' },
    { path: '/offers', label: 'Offers', icon: 'ticket' },
    { path: '/sos', label: 'SOS alerts', icon: 'sos', section: 'Safety' },
    { path: '/reports', label: 'Reports & complaints', icon: 'flag' },
    { path: '/activity', label: 'Platform activity', icon: 'history' },
  ];

  protected initials(): string {
    const name = this.auth.user()?.fullName ?? 'A';
    return name.split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0].toUpperCase()).join('');
  }
}
