#!/usr/bin/env bash
# Paced downloads from Maven Central to respect rate limits.
set -u
DL="/home/z/my-project/.tools/dl"
cd "$DL" || exit 1
fetch() { # $1=repo path $2=outfile
  for i in 1 2 3; do
    curl -sL --max-time 180 -o "$2" "https://repo.maven.apache.org/maven2/$1" && \
    [ "$(stat -c%s "$2")" -gt 10000 ] && { echo "OK $2"; return 0; }
    echo "retry $2"; sleep 45
  done
  echo "FAILED $2"; return 1
}
sleep 20
fetch "org/flywaydb/flyway-core/12.4.0/flyway-core-12.4.0.jar" flyway-core.jar; sleep 15
fetch "org/flywaydb/flyway-database-postgresql/12.4.0/flyway-database-postgresql-12.4.0.jar" flyway-pg.jar; sleep 15
fetch "com/google/code/gson/gson/2.11.0/gson-2.11.0.jar" gson.jar; sleep 15
fetch "com/fasterxml/jackson/core/jackson-core/2.20.1/jackson-core-2.20.1.jar" jackson-core.jar; sleep 15
fetch "com/fasterxml/jackson/core/jackson-annotations/2.20.1/jackson-annotations-2.20.1.jar" jackson-annotations.jar; sleep 15
fetch "com/google/errorprone/error_prone_annotations/2.41.0/error_prone_annotations-2.41.0.jar" error-prone.jar
ls -la flyway-core.jar flyway-pg.jar gson.jar jackson-core.jar jackson-annotations.jar error-prone.jar
