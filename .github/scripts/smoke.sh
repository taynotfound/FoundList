#!/usr/bin/env bash
# Runs the instrumented tests on the emulator the workflow just booted.
# Kept in a file because android-emulator-runner executes `script:` one line per
# `sh -c`, so a multi-line shell block would not survive.
set -o pipefail

./gradlew connectedDebugAndroidTest
status=$?

if [ "$status" -ne 0 ]; then
  # Gradle hides the assertion, so print the reports it just wrote.
  find app/build/outputs/androidTest-results -name '*.xml' -print -exec cat {} \; || true
fi

exit "$status"
