#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
build="$(mktemp -d)"
trap 'rm -rf "$build"' EXIT
javac -d "$build" tests/java/android/os/SystemClock.java android/app/src/main/java/com/odilia/dialer/AutoSession.java tests/java/com/odilia/dialer/AutoSessionTest.java
java -cp "$build" com.odilia.dialer.AutoSessionTest
