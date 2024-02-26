#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ -x .runtime/jdk/bin/java ]; then JAVA_HOME="$PWD/.runtime/jdk"; fi
"$JAVA_HOME/bin/java" Setup.java "$@"
exec sh mvnw package -DskipTests
