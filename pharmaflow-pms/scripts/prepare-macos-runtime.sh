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

echo "==> Building NepalPharma production Spring Boot JAR (with Spring AOT)..."
(
  cd "$BACKEND_DIR"
  JAVA_HOME="$JAVA_HOME_25" ./mvnw clean compile spring-boot:process-aot package -DskipTests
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

COMPACT_FLAG=()
if "$JRE_DIR/bin/java" -XX:+UseCompactObjectHeaders -version >/dev/null 2>&1; then
  COMPACT_FLAG=(-XX:+UseCompactObjectHeaders)
fi

echo "==> Generating base Class Data Sharing (CDS) archives in jlink JRE..."
"$JRE_DIR/bin/java" -XX:+UseSerialGC -Xshare:dump >/dev/null 2>&1 || true
if [ ${#COMPACT_FLAG[@]} -gt 0 ]; then
  "$JRE_DIR/bin/java" "${COMPACT_FLAG[@]}" -XX:+UseSerialGC -Xshare:dump >/dev/null 2>&1 || true
fi

echo "==> Generating AppCDS archive (pharmaflow.jsa) for fast low-RAM startup..."
APPCDS_PATH="$RESOURCES_DIR/pharmaflow.jsa"
rm -f "$APPCDS_PATH"

TRAIN_DB_URL="${PHARMAFLOW_APPCDS_DB_URL:-}"
TRAIN_DB_USER="${PHARMAFLOW_APPCDS_DB_USER:-${USER:-postgres}}"
if [ -z "$TRAIN_DB_URL" ] && command -v pg_isready >/dev/null 2>&1; then
  if pg_isready -h 127.0.0.1 -p 5432 >/dev/null 2>&1; then
    TRAIN_DB_URL="jdbc:postgresql://127.0.0.1:5432/pharmaflow_test"
  elif pg_isready -h 127.0.0.1 -p 15432 >/dev/null 2>&1; then
    TRAIN_DB_URL="jdbc:postgresql://127.0.0.1:15432/pharmaflow"
    TRAIN_DB_USER="pharmaflow"
  fi
fi

if [ -n "$TRAIN_DB_URL" ]; then
  "$JRE_DIR/bin/java" \
    "${COMPACT_FLAG[@]}" \
    -Xms128m -Xmx384m -XX:MaxMetaspaceSize=160m -Xss256k -XX:+UseSerialGC \
    -XX:ArchiveClassesAtExit="$APPCDS_PATH" \
    -Dspring.context.exit=onRefresh \
    -Dspring.aot.enabled=true \
    -Dspring.profiles.active=desktop \
    -Dspring.flyway.enabled=false \
    -Dspring.jpa.hibernate.ddl-auto=none \
    -Dspring.datasource.url="$TRAIN_DB_URL" \
    -Dspring.datasource.username="$TRAIN_DB_USER" \
    -Dspring.datasource.password="" \
    -jar "$RESOURCES_DIR/pharmaflow-backend.jar" >/dev/null 2>&1 || true
fi

if [ ! -s "$APPCDS_PATH" ]; then
  echo "WARNING: Database-backed AppCDS training skipped/failed; generating baseline ArchiveClassesAtExit archive..."
  "$JRE_DIR/bin/java" \
    "${COMPACT_FLAG[@]}" \
    -Xms128m -Xmx384m -XX:MaxMetaspaceSize=160m -Xss256k -XX:+UseSerialGC \
    -XX:ArchiveClassesAtExit="$APPCDS_PATH" \
    -version >/dev/null 2>&1 || true
fi

echo "==> Stripped JRE & AppCDS summary:"
du -sh "$JRE_DIR" "$RESOURCES_DIR/pharmaflow-backend.jar" "$APPCDS_PATH"
"$JRE_DIR/bin/java" -version
