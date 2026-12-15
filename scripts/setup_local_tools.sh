#!/usr/bin/env bash
# M COLLECTION ERP — local toolchain bootstrap (user-space, no root required).
# Installs JDK 25, Maven 3.9.9 and portable PostgreSQL 17.12 under .tools/ and
# starts a local PostgreSQL instance on port 55432 for integration testing.
# Idempotent: skips steps whose artifacts already exist.
set -euo pipefail
ROOT="/home/z/my-project"
TOOL="$ROOT/.tools"
DL="$TOOL/dl"
mkdir -p "$TOOL"

# ---- JDK 25 (Temurin) ----
if [ ! -x "$TOOL/jdk25/bin/java" ]; then
  mkdir -p "$TOOL/jdk25"
  tar -xzf "$DL/jdk25.tar.gz" -C "$TOOL/jdk25" --strip-components=1
fi
"$TOOL/jdk25/bin/java" -version

# ---- Maven 3.9.9 ----
if [ ! -x "$TOOL/maven/bin/mvn" ]; then
  mkdir -p "$TOOL/maven"
  tar -xzf "$DL/maven.tar.gz" -C "$TOOL/maven" --strip-components=1
fi
JAVA_HOME="$TOOL/jdk25" "$TOOL/maven/bin/mvn" -version | head -3

# ---- Portable PostgreSQL 17.12 (from Zonky binaries jar) ----
if [ ! -x "$TOOL/pg17/bin/postgres" ]; then
  mkdir -p "$TOOL/pg17x"
  python3 - "$DL/pg17.jar" "$TOOL/pg17x" <<'PY'
import sys, zipfile
zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])
PY
  (cd "$TOOL/pg17x" && tar -xJf *.txz && mv . -T "$TOOL/pg17" 2>/dev/null || true)
  # txz extraction lands directly in pg17x; move contents into pg17
  if [ ! -x "$TOOL/pg17/bin/postgres" ]; then
    rm -rf "$TOOL/pg17"; mv "$TOOL/pg17x" "$TOOL/pg17"
  fi
fi
"$TOOL/pg17/bin/postgres" --version

# ---- Local database cluster ----
PGDATA="$TOOL/pgdata"
if [ ! -f "$PGDATA/PG_VERSION" ]; then
  echo "erp" > "$TOOL/pgpw"
  chmod 600 "$TOOL/pgpw"
  "$TOOL/pg17/bin/initdb" -D "$PGDATA" -U erp -A scram-sha-256 --pwfile="$TOOL/pgpw" -E UTF8 >/dev/null
  rm -f "$TOOL/pgpw"
fi
PORT=55432
if ! "$TOOL/pg17/bin/pg_ctl" -D "$PGDATA" status >/dev/null 2>&1; then
  "$TOOL/pg17/bin/pg_ctl" -D "$PGDATA" -l "$TOOL/pg.log" -o "-p $PORT -c listen_addresses=127.0.0.1" start
fi
sleep 1
if [ ! -f "$DL/postgresql-jdbc.jar" ]; then
  curl -sL --max-time 120 -o "$DL/postgresql-jdbc.jar" "https://repo.maven.apache.org/maven2/org/postgresql/postgresql/42.7.7/postgresql-42.7.7.jar"
fi
"$TOOL/jdk25/bin/java" -cp "$DL/postgresql-jdbc.jar" "$ROOT/scripts/DbAdmin.java" create
echo "LOCAL TOOLCHAIN READY"
