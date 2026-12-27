#!/bin/sh
# Sync OpenWrt router files into android-admin-app/app/src/main/assets/router_bundle/
set -eu

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BUNDLE="$ROOT_DIR/android-admin-app/app/src/main/assets/router_bundle"

rm -rf "$BUNDLE"
mkdir -p "$BUNDLE/db" "$BUNDLE/scripts" "$BUNDLE/api" "$BUNDLE/portal" "$BUNDLE/www_api" "$BUNDLE/compat"

cp "$ROOT_DIR/router/db/schema.sql" "$BUNDLE/db/"
cp "$ROOT_DIR/router/scripts/"*.sh "$BUNDLE/scripts/"
cp "$ROOT_DIR/router/api/api.lua" "$BUNDLE/api/"
cp "$ROOT_DIR/router/portal/"* "$BUNDLE/portal/"
cp "$ROOT_DIR/router/www/api/v1" "$BUNDLE/www_api/v1"
cp "$ROOT_DIR/router/compat/router-models.json" "$BUNDLE/compat/"

echo "Synced router_bundle -> $BUNDLE"
