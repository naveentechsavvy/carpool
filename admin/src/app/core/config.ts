/**
 * Backend URL, worked out from where the dashboard is opened:
 * - https://admin.drivind.com (production) talks to https://api.drivind.com
 * - anything else (local development) talks to http://localhost:8081
 * CARPOOL_CORS_ORIGINS on the backend must include this dashboard's origin.
 */
export const API_BASE_URL = apiBaseUrl();

function apiBaseUrl(): string {
  const { protocol, hostname } = window.location;
  return hostname.startsWith('admin.') ? `${protocol}//api.${hostname.slice('admin.'.length)}` : 'http://localhost:8081';
}

/** Branding is configured in one place: this file and src/styles/_brand.scss. */
export const APP_NAME = 'DriVIND';

/** The wordmark is drawn in three colours: "Dri" in the brand colour, "V" in maroon and "IND" (India) in saffron. */
export const APP_NAME_PRIMARY = 'Dri';
export const APP_NAME_V = 'V';
export const APP_NAME_ACCENT = 'IND';
