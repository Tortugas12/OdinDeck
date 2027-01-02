#!/usr/bin/env bash
# Every check, the same locally and in CI: the rule guard's tests, then this project's own checks.
set -euo pipefail
cd "$(dirname "$0")/.."
python3 -m unittest discover -q -s scripts/guard
version="$(tr -d '[:space:]' < VERSION)"
grep -q "versionName = \"$version\"" android/app/build.gradle.kts ||
  { echo "ERROR: VERSION is $version, but android/app/build.gradle.kts says something else."; exit 1; }
./gradlew :app:ktlintCheck :app:detekt :app:testDebugUnitTest :plugin-api:ktlintCheck :plugin-api:detekt :plugin-api:testDebugUnitTest :viture-beast-plugin:ktlintCheck :viture-beast-plugin:detekt :viture-beast-plugin:testDebugUnitTest :app:lintDebug --stacktrace
./gradlew :app:assembleDebug :viture-beast-plugin:assembleDebug :app:assembleRelease :viture-beast-plugin:assembleRelease --stacktrace
echo "All checks passed."
