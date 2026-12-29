#!/usr/bin/env bash
# Runs the device tests of core:media and core:ai on the running emulator one class at a time, so
# that a class which takes the emulator down is named in the log, and so that nothing waits forever
# on a device that has gone. Every class's results are kept in build/device-results for the next step.
set -u

results=build/device-results
mkdir -p "$results"

status=0
for module in media ai; do
classes=$(grep -rl --include='*Test.kt' '@Test' "core/$module/src/androidTest/kotlin" | sed 's#.*/kotlin/##; s#\.kt$##; s#/#.#g' | sort)
for class in $classes; do
  name=${class##*.}
  echo "::group::$name"
  # Each class's log starts empty, so a line one class logged is not shown again under the next.
  timeout 30 adb logcat -c || true
  # The device log is streamed to a file while the class runs, so it survives an emulator crash.
  timeout 1300 adb logcat -v time '*:W' > "$results/$name.log" 2>&1 &
  logcat=$!
  if timeout 1200 ./gradlew ":core:$module:connectedDebugAndroidTest" --stacktrace \
      "-Pandroid.testInstrumentationRunnerArguments.class=$class"; then
    echo "$name passed"
  else
    status=1
    echo "::error title=$name::Device tests failed"
    tail -n 300 "$results/$name.log"
  fi
  kill "$logcat" 2>/dev/null || true
  # Lines a test logged to explain itself or to report a measurement, shown whether it passed or not.
  grep -h "FfDiag" "$results/$name.log" | cut -c1-3500 || true
  # Why an engine of the phone failed, which the tests only see as a failure.
  grep -h -A 12 "/SubjectCutter" "$results/$name.log" | cut -c1-600 | head -40 || true
  cp -r "core/$module/build/outputs/androidTest-results/connected" "$results/$name" 2>/dev/null || true
  echo "::endgroup::"
  if ! timeout 30 adb shell true > /dev/null 2>&1; then
    echo "::error title=Emulator::The emulator stopped answering during $name"
    exit 1
  fi
done
done
exit $status
