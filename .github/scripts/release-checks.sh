#!/usr/bin/env bash
# Release checks on the running emulator (API 34): the monkey on the preview build, the Baseline
# Profile, the start-up benchmark and a journey through the minified build. Every part runs even
# when an earlier one failed; the script fails if any did.
set -u

results=build/release-checks
mkdir -p "$results"
profiles=app/src/main/generated/baselineProfiles
failed=()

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

# Makes the profile on this emulator and prints it, packed, for committing.
profile() {
  ./gradlew :app:generateBaselineProfile --stacktrace || return 1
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
  ./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest --stacktrace \
    "-Pandroid.testInstrumentationRunnerArguments.class=com.frameflow.studio.baselineprofile.StartupBenchmark" \
    "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=Macrobenchmark" \
    "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR"
  local status=$?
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
  return $status
}

# A new project made and played in the minified build, as a person would.
journey() {
  ./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest --stacktrace \
    "-Pandroid.testInstrumentationRunnerArguments.class=com.frameflow.studio.baselineprofile.MinifiedJourneyTest"
}

part() {
  local name=$1
  shift
  echo "::group::$name"
  if "$@"; then
    echo "$name: passed"
  else
    echo "::error title=Release checks::$name failed"
    failed+=("$name")
  fi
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
