#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ -x .runtime/jdk/bin/java ]; then JAVA_HOME="$PWD/.runtime/jdk"; fi
export TMPDIR="$PWD/.runtime"
export MAVEN_OPTS="-Duser.home=\"$PWD/.runtime/home\" -Djava.io.tmpdir=\"$PWD/.runtime\""
exec sh .runtime/apache-maven-3.9.11/bin/mvn -o -B "-Dmaven.repo.local=$PWD/.runtime/repo" "$@"
