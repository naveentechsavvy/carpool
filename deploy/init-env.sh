#!/usr/bin/env bash
# Creates deploy/.env from .env.example with strong random secrets. Run once on the server.
set -euo pipefail
cd "$(dirname "$0")"

if [ -f .env ]; then
  echo ".env already exists: not overwriting it (it holds your live secrets)." >&2
  exit 1
fi

secret() { openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c "${1:-40}"; }

cp .env.example .env
for key in CARPOOL_DB_PASSWORD CARPOOL_VALKEY_PASSWORD CARPOOL_MINIO_ROOT_PASSWORD CARPOOL_ADMIN_PASSWORD; do
  sed -i "s|^${key}=__GENERATED__|${key}=$(secret 32)|" .env
done
sed -i "s|^CARPOOL_JWT_SECRET=__GENERATED__|CARPOOL_JWT_SECRET=$(secret 64)|" .env
chmod 600 .env
mkdir -p backups

echo "Created deploy/.env with random secrets."
echo "Now fill in the lines marked FILL IN:  nano .env"
echo "Your first admin password is the CARPOOL_ADMIN_PASSWORD line in that file."
