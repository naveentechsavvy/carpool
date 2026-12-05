import { Routes } from '@angular/router';

import { authGuard } from './core/auth.guard';
import { Layout } from './layout';
import { LoginPage } from './pages/login.page';

export const routes: Routes = [
  { path: 'login', component: LoginPage, title: 'Admin login' },
  {
    path: '',
    component: Layout,
    canActivate: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      { path: 'dashboard', title: 'Dashboard', loadComponent: () => import('./pages/dashboard.page').then((m) => m.DashboardPage) },
      { path: 'users', title: 'Users', loadComponent: () => import('./pages/users.page').then((m) => m.UsersPage) },
      { path: 'users/:id', title: 'User', loadComponent: () => import('./pages/user-detail.page').then((m) => m.UserDetailPage) },
      { path: 'driver-verifications', title: 'Driver verification', loadComponent: () => import('./pages/drivers.page').then((m) => m.DriversPage) },
      { path: 'women-verifications', title: 'Women verification', loadComponent: () => import('./pages/women.page').then((m) => m.WomenPage) },
      { path: 'vehicles', title: 'Vehicles', loadComponent: () => import('./pages/vehicles.page').then((m) => m.VehiclesPage) },
      { path: 'trips', title: 'Trips', loadComponent: () => import('./pages/trips.page').then((m) => m.TripsPage) },
      { path: 'bookings', title: 'Bookings', loadComponent: () => import('./pages/bookings.page').then((m) => m.BookingsPage) },
      { path: 'reports', title: 'Reports', loadComponent: () => import('./pages/reports.page').then((m) => m.ReportsPage) },
      { path: 'payments', title: 'Payments', loadComponent: () => import('./pages/payments.page').then((m) => m.PaymentsPage) },
      { path: 'plans', title: 'Plans & payouts', loadComponent: () => import('./pages/plans.page').then((m) => m.PlansPage) },
      { path: 'offers', title: 'Offers', loadComponent: () => import('./pages/offers.page').then((m) => m.OffersPage) },
      { path: 'sos', title: 'SOS alerts', loadComponent: () => import('./pages/sos.page').then((m) => m.SosPage) },
      { path: 'activity', title: 'Activity', loadComponent: () => import('./pages/activity.page').then((m) => m.ActivityPage) },
    ],
  },
  { path: '**', redirectTo: '' },
];
