#!/usr/bin/env bash
# Release checks on the running emulator (API 34): the monkey on the preview build, the Baseline
# Profile, the start-up benchmark and a journey through the minified build. Every part runs even
# when an earlier one failed; the script fails if any did. A part during which Google Play services
# ended the app runs once more (see play-services.py).
set -u

results=build/release-checks
mkdir -p "$results"
profiles=app/src/main/generated/baselineProfiles
failed=()
# The log is read after each part, which can run for minutes: a buffer big enough to keep it all.
timeout 30 adb logcat -G 16M || true

# A few minutes after the emulator starts, the Play Store updates Google Play services, and the
# update stops every app that uses Play services, the app being measured too. Nothing here needs the
# Play Store, so it is turned off first, and Play services keeps the version the emulator came with.
echo "Play services: $(timeout 30 adb shell dumpsys package com.google.android.gms | grep -m1 -o 'versionName=[^ ]*')"
timeout 30 adb shell pm disable-user --user 0 com.android.vending || echo "::warning title=Release checks::The Play Store could not be turned off"

# The test clips and photo in the gallery, where a camera would leave them.
seed() {
  local movies="/sdcard/Movies/FRAMEFLOW test" pictures="/sdcard/Pictures/FRAMEFLOW test"
  adb shell mkdir -p "'$movies'" "'$pictures'" || return 1
  adb push app/src/androidTest/assets/clip-a.mp4 app/src/androidTest/assets/clip-b.mp4 "$movies/" || return 1
  adb push app/src/androidTest/assets/photo.jpg "$pictures/" || return 1
  for file in "$movies/clip-a.mp4" "$movies/clip-b.mp4" "$pictures/photo.jpg"; do
    adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "'file://$file'" > /dev/null
  done
  for _ in $(seq 30); do
    listed=$(adb shell content query --uri content://media/external/video/media --projection _display_name)
    if grep -q "clip-a.mp4" <<< "$listed" && grep -q "clip-b.mp4" <<< "$listed"; then return 0; fi
    sleep 1
  done
  echo "The clips did not reach the gallery: $listed"
  return 1
}

# Random taps and swipes on the preview build; any crash or "not responding" fails.
monkey() {
  local package=com.frameflow.studio.preview
  adb install -r app/build/outputs/apk/preview/app-preview.apk || return 1
  for permission in READ_MEDIA_VIDEO READ_MEDIA_IMAGES READ_MEDIA_AUDIO POST_NOTIFICATIONS RECORD_AUDIO; do
    adb shell pm grant "$package" "android.permission.$permission"
  done
  adb logcat -c
  adb shell monkey -p "$package" -s 7 --throttle 120 --pct-syskeys 0 -v 3000 > build/monkey.txt 2>&1
  tail -40 build/monkey.txt
  adb logcat -d | grep -E "frameflow|AndroidRuntime|FATAL" | tail -300
  adb uninstall "$package" > /dev/null
  ! grep -qE "// CRASH|// NOT RESPONDING" build/monkey.txt
}

# A clean slate for the next instrumented run: no results or log lines of an earlier one.
fresh() {
  rm -rf baselineprofile/build/outputs/androidTest-results
  rm -f "$results/tests.txt"
  timeout 30 adb logcat -c || true
}

# Each instrumented test of the last run, the failure of each that failed, and the phone's crashes.
results() {
  (python3 -I - baselineprofile/build/outputs/androidTest-results <<'PY' || true
import glob, sys, xml.etree.ElementTree as ET
for path in glob.glob(sys.argv[1] + "/**/*.xml", recursive=True):
    for case in ET.parse(path).getroot().iter("testcase"):
        problems = case.findall("failure") + case.findall("error")
        state = "failed" if problems else "skipped" if case.find("skipped") is not None else "passed"
        print(f"Release test {case.get('classname', '').rsplit('.', 1)[-1]}.{case.get('name')}: {state} ({case.get('time')} s)")
        for problem in problems:
            print((problem.text or problem.get("message") or "")[:4000])
PY
  ) | tee "$results/tests.txt"
  timeout 60 adb logcat -d | grep -E -A 25 "FATAL EXCEPTION|Fatal signal" | head -150 || true
  # What a journey that found nothing saw (FfJourney): the screen, the app's process, its last end,
  # Play services' last update and the phone's last log lines.
  timeout 60 adb logcat -d -v time -s FfJourney:W | cut -c1-700 | tail -480 || true
  # How the app's last processes ended, as the system recorded it: one that died with no crash
  # logged says why here. The runs stop the app between iterations, so most say "force stop".
  timeout 60 adb shell dumpsys activity exit-info com.frameflow.studio | python3 -I -c '
import re, sys
for record in re.split(r"ApplicationExitInfo #\d+:", sys.stdin.read())[1:7]:
    print("Exit: " + " ".join(record.split())[:900])
' || true
  timeout 60 adb logcat -d -v time 'Zygote:I' '*:S' | grep -E "Process [0-9]+ exited" | grep -v "signal 9 " | tail -20 || true
}

# Whether the last run shows [test] (Class.method) passed: a skipped test proved nothing.
ran() {
  grep -q "^Release test $1: passed" "$results/tests.txt" && return 0
  echo "$1 did not pass: $(grep "^Release test $1:" "$results/tests.txt" || echo "no result")"
  return 1
}

# Makes the profile on this emulator and prints it, packed, for committing.
profile() {
  fresh
  ./gradlew :app:generateBaselineProfile --stacktrace
  local status=$?
  results
  [ $status -eq 0 ] || return 1
  local name file marker
  for name in baseline-prof startup-prof; do
    file="$profiles/$name.txt"
    if [ ! -f "$file" ]; then
      echo "No $file"
      [ "$name" = startup-prof ] && continue
      return 1
    fi
    if git cat-file -e "HEAD:$file" 2> /dev/null; then git show "HEAD:$file" | sort > "$results/$name.old"; else : > "$results/$name.old"; fi
    sort "$file" > "$results/$name.new"
    echo "profile rules ($name): $(wc -l < "$file"), added $(comm -13 "$results/$name.old" "$results/$name.new" | wc -l), removed $(comm -23 "$results/$name.old" "$results/$name.new" | wc -l)"
    marker=$([ "$name" = baseline-prof ] && echo BASELINE || echo STARTUP)
    echo "FRAMEFLOW-$marker-PROFILE-BEGIN"
    gzip -9c "$file" | base64 -w 3000
    echo "FRAMEFLOW-$marker-PROFILE-END"
  done
}

# Cold start to Home without and with the profile, measured on the minified benchmark build.
bench() {
  fresh
  ./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest --stacktrace \
    "-Pandroid.testInstrumentationRunnerArguments.class=com.frameflow.studio.baselineprofile.StartupBenchmark" \
    "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=Macrobenchmark" \
    "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR"
  local status=$?
  results
  python3 -I - <<'PY'
import glob, json
paths = glob.glob("baselineprofile/build/outputs/connected_android_test_additional_output/**/*benchmarkData.json", recursive=True)
for path in paths:
    for benchmark in json.load(open(path)).get("benchmarks", []):
        metric = benchmark.get("metrics", {}).get("timeToInitialDisplayMs")
        if metric:
            print(f"FfDiag startup {benchmark['name']}: median {metric['median']:.0f} ms, min {metric['minimum']:.0f} ms, "
                  f"max {metric['maximum']:.0f} ms (timeToInitialDisplayMs, emulator)")
if not paths:
    print("FfDiag startup: no benchmark results")
PY
  [ $status -eq 0 ] && ran StartupBenchmark.startupWithoutProfile && ran StartupBenchmark.startupWithProfile
}

# A new project made and played in the minified build, as a person would.
journey() {
  fresh
  ./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest --stacktrace \
    "-Pandroid.testInstrumentationRunnerArguments.class=com.frameflow.studio.baselineprofile.MinifiedJourneyTest"
  local status=$?
  results
  [ $status -eq 0 ] && ran MinifiedJourneyTest.makesAVideoProjectAndPlaysIt
}

# Each part, with its processes started and stopped kept in a log while it runs. Play services also
# updates its own modules, which turning the Play Store off does not stop, and ends the app when it
# does: a part that log explains runs once more, and has to pass then.
part() {
  local name=$1 log="$results/part.log" watcher
  shift
  echo "::group::$name"
  timeout 30 adb logcat -c || true
  timeout 5400 adb logcat -v time 'ActivityManager:I' 'DynamiteLoaderV2Impl:W' '*:S' > "$log" 2>&1 &
  watcher=$!
  if "$@"; then
    echo "$name: passed"
  elif python3 -I .github/scripts/play-services.py ended "$log" && \
      echo "::warning title=Release checks::Google Play services ended the app during $name; it runs once more" && "$@"; then
    echo "$name: passed when run again"
  else
    echo "::error title=Release checks::$name failed"
    failed+=("$name")
  fi
  kill "$watcher" 2>/dev/null || true
  echo "::endgroup::"
}

part "Test media" seed
part "Monkey" monkey
part "Baseline Profile" profile
part "Start-up benchmark" bench
part "Minified journey" journey

if [ ${#failed[@]} -gt 0 ]; then
  echo "Failed: ${failed[*]}"
  exit 1
fi
