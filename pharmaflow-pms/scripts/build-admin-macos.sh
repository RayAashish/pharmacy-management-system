#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MONOREPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
FRONTEND_DIR="$MONOREPO_ROOT/frontend"
BUNDLE_ROOT="$FRONTEND_DIR/src-tauri/target/universal-apple-darwin/release/bundle"
DMG_DIR="$BUNDLE_ROOT/dmg"

# Preserve existing Pharmacy DMGs so running admin build never wipes NepalPharma.dmg from bundle/dmg
PRESERVE_DIR="$(mktemp -d)"
trap 'rm -rf "$PRESERVE_DIR"' EXIT
for existing in "$DMG_DIR"/NepalPharma_1.0.0*.dmg "$DMG_DIR"/NepalPharma.dmg "$DMG_DIR"/PharmaFlow_1.0.0*.dmg "$DMG_DIR"/PharmaFlow.dmg; do
  if [ -f "$existing" ]; then
    cp -f "$existing" "$PRESERVE_DIR/"
  fi
done

# Detach any leftover DMG mounts before building a fresh Admin DMG
for vol in /Volumes/NepalPharma* /Volumes/PharmaFlow* /Volumes/dmg*; do
  if [ -d "$vol" ]; then
    hdiutil detach "$vol" -force >/dev/null 2>&1 || true
  fi
done

echo "==> Building NepalPharma Control (Super-Admin Frontend, VITE_APP_TARGET=admin)..."
cd "$FRONTEND_DIR"
rm -rf dist

echo "==> Packaging lightweight NepalPharma Control.app & NepalPharma-Admin.dmg (no embedded JVM/PG)..."
CI=true VITE_APP_TARGET=admin pnpm exec tauri build \
  --config src-tauri/tauri.admin.conf.json \
  --target universal-apple-darwin

ADMIN_DMG="$(find "$DMG_DIR" -maxdepth 1 -name 'NepalPharma Control*.dmg' | head -n 1 || true)"
if [ -n "$ADMIN_DMG" ] && [ -f "$ADMIN_DMG" ]; then
  cp -f "$ADMIN_DMG" "$DMG_DIR/NepalPharma-Admin.dmg"
fi
cp -f "$PRESERVE_DIR"/*.dmg "$DMG_DIR/" 2>/dev/null || true

echo "==> Built Admin macOS artifacts:"
ls -lh "$BUNDLE_ROOT/macos/NepalPharma Control.app" || true
ls -lh "$DMG_DIR/"*.dmg || true
