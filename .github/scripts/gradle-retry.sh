#!/usr/bin/env bash
# Runs Gradle with the arguments given. When it failed on a download (Maven Central answers 429
# when many jobs fetch at once, run 81), it waits and runs again: three tries in all. Any other
# failure ends it at once.
set -u
mkdir -p build
status=1
for attempt in 1 2 3; do
  ./gradlew "$@" 2>&1 | tee build/gradle-attempt.log
  status=${PIPESTATUS[0]}
  [ "$status" -eq 0 ] && exit 0
  grep -qE "status code 429|Too Many Requests|Could not (GET|HEAD) " build/gradle-attempt.log || exit "$status"
  if [ "$attempt" -lt 3 ]; then
    echo "::warning title=Gradle::A download failed; trying again"
    sleep $((attempt * 60))
  fi
done
exit "$status"
