#!/usr/bin/env bash
# Build + test the backend with the pinned user-space toolchain.
set -euo pipefail
ROOT="/home/z/my-project"
export JAVA_HOME="$ROOT/.tools/jdk25"
export PATH="$JAVA_HOME/bin:$PATH"
MVN="$ROOT/.tools/maven/bin/mvn"
REPO="-Dmaven.repo.local=$ROOT/.tools/m2"
cd "$ROOT/backend"
"$MVN" -q $REPO "$@" 2>&1
