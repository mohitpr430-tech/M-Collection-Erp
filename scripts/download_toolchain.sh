#!/usr/bin/env bash
# Re-download the user-space toolchain archives into .tools/dl (paced, with retries).
set -u
DL="/home/z/my-project/.tools/dl"
mkdir -p "$DL"
cd "$DL" || exit 1

fetch() { # $1=url $2=outfile $3=min_bytes
  [ -f "$2" ] && [ "$(stat -c%s "$2" 2>/dev/null || echo 0)" -gt "$3" ] && { echo "SKIP $2"; return 0; }
  for i in 1 2 3 4; do
    curl -sL --max-time 900 -o "$2" "$1" && \
    [ "$(stat -c%s "$2" 2>/dev/null || echo 0)" -gt "$3" ] && { echo "OK $2 ($(stat -c%s "$2") bytes)"; return 0; }
    echo "retry($i) $2"; sleep 20
  done
  echo "FAILED $2"; return 1
}

# Temurin JDK 25 (linux x64) via Adoptium API
fetch "https://api.adoptium.net/v3/binary/latest/25/ga/linux/x64/jdk/hotspot/normal/eclipse" jdk25.tar.gz 200000000
sleep 10
# Maven 3.9.9
fetch "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.9/apache-maven-3.9.9-bin.tar.gz" maven.tar.gz 8000000
sleep 10
# Zonky portable PostgreSQL 17 binaries (jar containing txz)
fetch "https://repo.maven.apache.org/maven2/io/zonky/test/postgres/embedded-postgres-binaries-linux-amd64/17.12.0/embedded-postgres-binaries-linux-amd64-17.12.0.jar" pg17.jar 20000000
sleep 10
# JDBC driver for DbAdmin
fetch "https://repo.maven.apache.org/maven2/org/postgresql/postgresql/42.7.7/postgresql-42.7.7.jar" postgresql-jdbc.jar 900000
echo "--- DL COMPLETE ---"
ls -la "$DL"
