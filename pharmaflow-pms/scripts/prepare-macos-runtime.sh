#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MONOREPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
BACKEND_DIR="$MONOREPO_ROOT/backend"
RESOURCES_DIR="$MONOREPO_ROOT/frontend/src-tauri/resources"
JRE_DIR="$RESOURCES_DIR/jre"

JAVA_HOME_25="${PHARMAFLOW_JAVA_HOME:-$(/usr/libexec/java_home -v 25 2>/dev/null || true)}"
if [ -z "$JAVA_HOME_25" ] || [ ! -x "$JAVA_HOME_25/bin/jlink" ]; then
  echo "ERROR: OpenJDK 25 with jlink/jdeps is required." >&2
  exit 1
fi
echo "==> Using OpenJDK 25: $JAVA_HOME_25"

echo "==> Building PharmaFlow production Spring Boot JAR..."
(
  cd "$BACKEND_DIR"
  JAVA_HOME="$JAVA_HOME_25" ./mvnw clean package -DskipTests
)

JAR_PATH="$(find "$BACKEND_DIR/target" -maxdepth 1 -name 'pharmaflow-*.jar' ! -name '*.original' | head -n 1)"
if [ -z "$JAR_PATH" ] || [ ! -f "$JAR_PATH" ]; then
  echo "ERROR: Spring Boot JAR not found in $BACKEND_DIR/target" >&2
  exit 1
fi

echo "==> Analyzing JDK module dependencies with jdeps..."
UNPACK_DIR="$(mktemp -d)"
trap 'rm -rf "$UNPACK_DIR"' EXIT
(
  cd "$UNPACK_DIR"
  "$JAVA_HOME_25/bin/jar" -xf "$JAR_PATH"
)

JDEPS_MODULES="$("$JAVA_HOME_25/bin/jdeps" \
  --ignore-missing-deps \
  -q \
  --recursive \
  --multi-release 25 \
  --print-module-deps \
  --class-path "$UNPACK_DIR/BOOT-INF/lib/*" \
  "$UNPACK_DIR/BOOT-INF/classes")"

EXTRA_MODULES="jdk.crypto.ec,java.naming,java.xml,jdk.zipfs,java.management,java.sql,java.desktop,java.net.http"
ALL_MODULES="$(printf '%s,%s\n' "$JDEPS_MODULES" "$EXTRA_MODULES" | tr ',' '\n' | sed '/^$/d' | sort -u | paste -sd, -)"

mkdir -p "$RESOURCES_DIR"
rm -rf "$JRE_DIR"

echo "==> Creating stripped minimal Java 25 runtime via jlink..."
chmod -R u+w "$JRE_DIR" 2>/dev/null || true
rm -rf "$JRE_DIR"
rm -rf "$MONOREPO_ROOT/frontend/src-tauri/target"/*/release/resources/jre 2>/dev/null || true
"$JAVA_HOME_25/bin/jlink" \
  --add-modules "$ALL_MODULES" \
  --strip-debug \
  --no-man-pages \
  --no-header-files \
  --compress=zip-6 \
  --output "$JRE_DIR"

chmod -R u+w "$JRE_DIR"
cp "$JAR_PATH" "$RESOURCES_DIR/pharmaflow-backend.jar"

echo "==> Stripped JRE summary:"
du -sh "$JRE_DIR" "$RESOURCES_DIR/pharmaflow-backend.jar"
"$JRE_DIR/bin/java" -version
