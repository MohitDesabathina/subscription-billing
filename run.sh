#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ -x .runtime/jdk/bin/java ]; then JAVA_HOME="$PWD/.runtime/jdk"; fi
exec "$JAVA_HOME/bin/java" -Djava.io.tmpdir="$PWD/.runtime" -jar target/billing-1.0.jar
