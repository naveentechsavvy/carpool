# DriVIND web front door: Caddy (automatic HTTPS) serving the admin dashboard and the website,
# and passing api.drivind.com through to the backend. Build context: the repository root.

FROM node:22-alpine AS admin
WORKDIR /admin
COPY admin/package.json admin/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY admin/ ./
RUN npx ng build --configuration production

FROM caddy:2-alpine
COPY deploy/Caddyfile /etc/caddy/Caddyfile
COPY --from=admin /admin/dist/carpooling-admin/browser /srv/admin
COPY website/ /srv/website
RUN rm -f /srv/website/README.md
