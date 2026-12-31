#!/usr/bin/env bash
# Runs the device tests of core:media and core:ai on the running emulator one class at a time, so
# that a class which takes the emulator down is named in the log, and so that nothing waits forever
# on a device that has gone. Every class's results are kept in build/device-results for the next step.
# A class whose process Google Play services ended runs once more (see play-services.py).
set -u

results=build/device-results
mkdir -p "$results"

status=0
run_class() {
  timeout 1200 ./gradlew ":core:$module:connectedDebugAndroidTest" --stacktrace \
    "-Pandroid.testInstrumentationRunnerArguments.class=$class"
}
for module in media ai; do
classes=$(grep -rl --include='*Test.kt' '@Test' "core/$module/src/androidTest/kotlin" | sed 's#.*/kotlin/##; s#\.kt$##; s#/#.#g' | sort)
for class in $classes; do
  name=${class##*.}
  echo "::group::$name"
  # Each class's log starts empty, so a line one class logged is not shown again under the next.
  timeout 30 adb logcat -c || true
  # The device log is streamed to a file while the class runs, so it survives an emulator crash;
  # with each process started or stopped, and each test started, to tell who ended a test process.
  timeout 2600 adb logcat -v time 'ActivityManager:I' 'TestRunner:I' '*:W' > "$results/$name.log" 2>&1 &
  logcat=$!
  if run_class; then
    echo "$name passed"
  # On the Play Store emulators, Play services updates itself and its modules while the tests run,
  # and ends the processes that use them; such a class has to pass when run once more.
  elif python3 -I .github/scripts/play-services.py ended "$results/$name.log" && \
      echo "::warning title=$name::Google Play services ended its process; it runs once more" && run_class; then
    echo "$name passed when run again"
  else
    status=1
    echo "::error title=$name::Device tests failed"
    tail -n 300 "$results/$name.log"
    # Which test was running, and which processes came and went: another app's noise can fill the lines above.
    echo "$name, its tests and processes:"
    grep -h "TestRunner\|ActivityManager" "$results/$name.log" | tail -n 80 || true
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
