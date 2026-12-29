#!/usr/bin/env bash
# Runs the app's own device tests on the running emulator: the whole app, with its real
# navigation, gallery, editor and export. The device log is kept in build/device-results/app.log;
# measurement lines (FfDiag) and a count of StrictMode warnings are printed whether tests pass or not.
# The store screenshots run on their own, so they are left out of the main run; with
# SCREENSHOTS=true they run after it, and each PNG is printed into the log, gzipped and in base64
# between FRAMEFLOW-SCREENSHOT-<name>-BEGIN and -END lines, so nothing is uploaded as a zip.
# A test whose process Google Play services ended runs once more (see play-services.py).
set -u

results=build/device-results
mkdir -p "$results"

# A media test class can take the emulator down; wait for it to finish starting again first.
if ! timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'; then
  echo "::error title=Emulator::The emulator did not answer before the app tests"
  exit 1
fi

# How much memory the phone has left, and what holds most of it.
meminfo() { timeout 30 adb shell cat /proc/meminfo | grep -E "^(MemTotal|MemAvailable|SwapFree):" | tr -s ' ' | tr '\n' ' '; }
echo "Memory before the app tests: $(meminfo)"

# How the app's processes ended, as the system keeps it (the last 16 ends of each package, newest
# first), less a test process stopped once its run finished; at most $1 of each when given.
exit_reasons() {
  for package in com.frameflow.studio com.frameflow.studio.test; do
    timeout 60 adb shell dumpsys activity exit-info "$package" | python3 -I -c '
import re, sys
records = [" ".join(record.split()) for record in re.split(r"ApplicationExitInfo #\d+:", sys.stdin.read())[1:]]
ends = [text for text in records if "due to finished inst" not in text]
for text in ends[:int(sys.argv[1])] if sys.argv[1] else ends:
    print(text[:900])
' "${1:-}" | sed "s/^/Exit ($package): /" || true
  done
}

timeout 30 adb logcat -c || true
timeout 30 adb logcat -G 16M || true
# StrictMode reports at debug level, why a process was stopped and how it exited (Zygote) at info
# level; everything else from warnings up.
timeout 4000 adb logcat -v time 'StrictMode:D' 'ActivityManager:I' 'Zygote:I' 'lowmemorykiller:I' 'lmkd:I' '*:W' > "$results/app.log" 2>&1 &
logcat=$!
# The system's own record of each process started, killed or dead, and why.
timeout 4000 adb logcat -b events -v time > "$results/events.log" 2>&1 &
events=$!
# Every process's lines from info level up, read only for a test process that ended unlike a test.
timeout 4000 adb logcat -v threadtime '*:I' > "$results/full.log" 2>&1 &
full=$!
# Each test's start and end, and a stuck test's threads (FfStuck), printed as they happen: a run
# that stops shows where, even when CI ends it before anything else is printed.
timeout 4000 adb logcat -v time 'TestRunner:I' 'FfStuck:W' '*:S' &
live=$!

# The apps stay installed after the run, so the system's record of how each process ended is still there.
timeout 3600 ./gradlew :app:connectedDebugAndroidTest --stacktrace \
  "-Pandroid.testInstrumentationRunnerArguments.notClass=com.frameflow.studio.device.StoreScreenshotsDeviceTest" \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
status=$?
kill "$logcat" "$events" "$full" "$live" 2>/dev/null || true
echo "Memory after the app tests: $(meminfo)"
timeout 60 adb shell dumpsys meminfo | sed -n '/by process:/,/by OOM adjustment:/p' | head -25 || true

grep -h "FfDiag" "$results/app.log" | cut -c1-3500 || true

# Each StrictMode warning, counted by its kind and the first FRAMEFLOW frame in its stack.
python3 -I - "$results/app.log" <<'PY' || true
import collections, re, sys
counts = collections.Counter()
kind = None
for line in open(sys.argv[1], errors="replace"):
    if "/StrictMode" not in line:
        continue
    header = re.search(r"StrictMode policy violation[^:]*: (\S+)", line)
    if header:
        if kind:
            counts[(kind, "no FRAMEFLOW frame")] += 1
        kind = header.group(1).rsplit(".", 1)[-1]
        continue
    frame = re.search(r"at (com\.frameflow\.studio\.[\w.$]+\([^)]*\))", line)
    if kind and frame:
        counts[(kind, frame.group(1))] += 1
        kind = None
if kind:
    counts[(kind, "no FRAMEFLOW frame")] += 1
print(f"StrictMode: {sum(counts.values())} warnings")
for (violation, where), count in counts.most_common():
    print(f"StrictMode: {count} x {violation} at {where}")
PY

cp -r app/build/outputs/androidTest-results/connected "$results/app" 2>/dev/null || true

# Each test's result, so a run that passes shows what it ran, and each crash with its stack.
# No result at all fails the run: the tests did not run.
python3 -I - "$results/app" "$results/app.log" app/build/outputs/connected_android_test_additional_output <<'PY' || { echo "::error title=App device tests::No app test ran"; status=1; }
import glob, os, re, sys, xml.etree.ElementTree as ET
cases = []
for path in glob.glob(sys.argv[1] + "/**/*.xml", recursive=True):
    for case in ET.parse(path).getroot().iter("testcase"):
        state = "failed" if case.find("failure") is not None or case.find("error") is not None else "skipped" if case.find("skipped") is not None else "passed"
        cases.append((case.get("classname", "").rsplit(".", 1)[-1], case.get("name"), state, case.get("time")))
        # The orchestrator keeps what a test process that crashed wrote, in a file of its own.
        text = " ".join((problem.text or problem.get("message") or "") for problem in case.findall("failure") + case.findall("error"))
        if "process crashed" in text:
            name = f"{case.get('classname')}#{case.get('name')}.txt"
            for found in [p for root in (sys.argv[3], sys.argv[1]) for p in glob.glob(root + "/**/" + glob.escape(name), recursive=True)]:
                print(f"{name}:")
                print("\n".join(open(found, errors="replace").read().splitlines()[-80:]))
print(f"App tests: {len(cases)} results")
for name, test, state, seconds in sorted(cases):
    print(f"App test {name}.{test}: {state} ({seconds} s)")
lines = open(sys.argv[2], errors="replace").read().splitlines()
for index, line in enumerate(lines):
    if "FATAL EXCEPTION" in line or "FATAL SIGNAL" in line.upper():
        print("\n".join(lines[index:index + 40]))
# A test process the system stopped (low memory, a native crash, no answer) leaves no Java stack.
for line in lines:
    stopped = re.search(r"Killing \d+:com\.frameflow|lowmemorykiller|lmkd|ANR in com\.frameflow|Low on memory|Start proc \d+:com\.frameflow|Process com\.frameflow\S* \(pid \d+\) has died", line)
    if stopped and "finished inst" not in line:
        print("Stopped: " + line[:600])
# How each FRAMEFLOW process exited, as Zygote saw it, unless it was stopped as tests are (SIGKILL).
started = set(re.findall(r"Start proc (\d+):com\.frameflow", "\n".join(lines)))
for line in lines:
    exited = re.search(r"Process (\d+) exited (.*)", line)
    if exited and exited.group(1) in started and "signal 9 " not in exited.group(2):
        print("Exited: " + line[:600])
sys.exit(0 if cases else 1)
PY

# A test process that ended unlike a test (see ExitReasonListener), or whose test failed: its own
# last log lines, the app's included (the app runs in the test's process), less the thread stacks
# already printed as they were logged.
python3 -I - "$results/app.log" "$results/full.log" <<'PY' || true
import re, sys
log = open(sys.argv[1], errors="replace").read()
ended = sorted(set(re.findall(r"earlier process (\d+) ", log)))
failed = sorted(set(re.findall(r"TestRunner\(\s*(\d+)\): failed:", log)) - set(ended))
if ended or failed:
    lines = open(sys.argv[2], errors="replace").read().splitlines()
    for pid in ended + failed:
        own = [line for line in lines if re.match(r"\S+ \S+\s+" + pid + r"\s", line) and " FfStuck" not in line]
        print(f"Process {pid}: its last {min(len(own), 200)} of {len(own)} log lines")
        for line in own[-200:]:
            print(f"Process {pid} | " + line[:500])
PY

# When Play services was last updated: an update ends the processes that use its code.
timeout 30 adb shell dumpsys package com.google.android.gms | grep -E "versionName=|lastUpdateTime=" | sort -u | sed 's/^ */Play services: /' || true

# How each FRAMEFLOW process ended, as the system tells it, and its events (start, kill, death, crash).
grep -E "am_(proc_start|proc_died|kill|crash|anr|wtf)|killinfo" "$results/events.log" | grep -i "frameflow" | cut -c1-400 | sed 's/^/Event: /' || true
exit_reasons

# The orchestrator's own record of a test process that crashed, where the phone keeps it.
crashed=$(timeout 60 adb shell "find /sdcard /data/local/tmp -name '*#*.txt' -exec grep -l -i 'process crashed' {} + 2>/dev/null" | tr -d '\r')
for file in $crashed; do
  echo "On the phone, $file:"
  timeout 30 adb shell "tail -n 60 '$file'" || true
done

# On the Play Store emulators, Google Play services updates itself and its modules while the tests
# run, and ends the app's process when it does. When that explains every failed test, those tests
# run once more, and have to pass (or skip, as they may) then; the warning names them.
if [ $status -ne 0 ] && again=$(python3 -I .github/scripts/play-services.py again "$results/app" "$results/full.log"); then
  echo "::warning title=App device tests::Google Play services ended the process of $again; it runs once more"
  rm -rf app/build/outputs/androidTest-results/connected
  timeout 30 adb logcat -c || true
  timeout 2000 adb logcat -v threadtime '*:I' > "$results/again.log" 2>&1 &
  again_log=$!
  timeout 1500 ./gradlew :app:connectedDebugAndroidTest --stacktrace \
    "-Pandroid.testInstrumentationRunnerArguments.class=$again" \
    -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
  again_status=$?
  kill "$again_log" 2>/dev/null || true
  cp -r app/build/outputs/androidTest-results/connected "$results/app-again" 2>/dev/null || true
  if python3 -I - "$results/app-again" "$again" <<'PY' && [ $again_status -eq 0 ]; then
import glob, sys, xml.etree.ElementTree as ET
results = {}
for path in glob.glob(sys.argv[1] + "/**/*.xml", recursive=True):
    for case in ET.parse(path).getroot().iter("testcase"):
        problems = case.findall("failure") + case.findall("error")
        state = "failed" if problems else "skipped" if case.find("skipped") is not None else "passed"
        results[f"{case.get('classname')}#{case.get('name')}"] = state
        print(f"App test {case.get('classname', '').rsplit('.', 1)[-1]}.{case.get('name')}, run again: {state} ({case.get('time')} s)")
        for problem in problems:
            print((problem.text or problem.get("message") or "")[:4000])
sys.exit(0 if all(results.get(test) in ("passed", "skipped") for test in sys.argv[2].split(",")) else 1)
PY
    status=0
  else
    python3 -I .github/scripts/play-services.py ended "$results/again.log" || true
  fi
fi
[ $status -eq 0 ] || echo "::error title=App device tests::App device tests failed"

if [ "${SCREENSHOTS:-false}" = "true" ]; then
  shots=build/device-results/screenshots

  # Takes the store screenshots once, with the device log in $1 and the run's result in $2. Leaves
  # the run's exit status in shot_status, and the number of PNGs it made, now in $shots, in shot_count.
  take_screenshots() {
    rm -rf app/build/outputs/connected_android_test_additional_output app/build/outputs/androidTest-results/connected "$shots"
    timeout 30 adb logcat -c || true
    # Info level, for why a process was stopped (play-services.py) and what the players did.
    timeout 1500 adb logcat -v threadtime '*:I' > "$1" 2>&1 &
    local shot_logcat=$!
    timeout 1200 ./gradlew :app:connectedDebugAndroidTest --stacktrace \
      "-Pandroid.testInstrumentationRunnerArguments.class=com.frameflow.studio.device.StoreScreenshotsDeviceTest" \
      "-Pandroid.testInstrumentationRunnerArguments.screenshots=true"
    shot_status=$?
    kill "$shot_logcat" 2>/dev/null || true
    # The run's own result, so a failure is printed with the others, and its measurement lines.
    cp -r app/build/outputs/androidTest-results/connected "$2" 2>/dev/null || true
    grep -h "FfDiag" "$1" | cut -c1-3500 | sed 's/^/Screenshots: /' || true
    mkdir -p "$shots"
    find app/build/outputs/connected_android_test_additional_output -name 'store-*.png' -exec cp {} "$shots/" \; 2>/dev/null
    # Where the test storage keeps them on the phone, in case Gradle did not copy them back.
    if [ -z "$(ls "$shots")" ]; then
      timeout 60 adb pull /sdcard/googletest/test_outputfiles "$shots/device" > /dev/null 2>&1 || true
      find "$shots/device" -name 'store-*.png' -exec cp {} "$shots/" \; 2>/dev/null
    fi
    shot_count=$(find "$shots" -maxdepth 1 -name 'store-*.png' | wc -l)
  }

  # Why a screenshots run failed, from its device log $1 and its result $2: the failure, what the
  # orchestrator kept of a test process that crashed, a Java or native crash, the preview players,
  # why the system stopped one of the app's processes, and how the app's processes last ended.
  screenshot_trouble() {
    python3 -I - "$2" "$1" app/build/outputs/connected_android_test_additional_output <<'PY' || true
import glob, re, sys, xml.etree.ElementTree as ET
for path in glob.glob(sys.argv[1] + "/**/*.xml", recursive=True):
    for case in ET.parse(path).getroot().iter("testcase"):
        for problem in case.findall("failure") + case.findall("error"):
            text = problem.text or problem.get("message") or ""
            print("Screenshots failed: " + text[:3000])
            if "process crashed" in text:
                name = f"{case.get('classname')}#{case.get('name')}.txt"
                for found in [p for root in (sys.argv[3], sys.argv[1]) for p in glob.glob(root + "/**/" + glob.escape(name), recursive=True)]:
                    print(f"{name}:")
                    print("\n".join(open(found, errors="replace").read().splitlines()[-80:]))
TELLING = re.compile(
    r"\s(E AndroidRuntime|F \S+)\s*:|FfPreview|ANR in com\.frameflow|Low on memory|lowmemorykiller|lmkd"
    r"|Killing \d+:com\.frameflow|Process com\.frameflow\S* \(pid \d+\) has died|Start proc \d+:com\.frameflow"
)
lines = open(sys.argv[2], errors="replace").read().splitlines()
shown = [line for line in lines if TELLING.search(line) and "finished inst" not in line]
for line in shown[-250:]:
    print("Screenshots log: " + line[:500])
PY
    exit_reasons 2
  }

  take_screenshots "$results/screenshots.log" "$results/screenshot-results"
  if [ $shot_status -ne 0 ] || [ "$shot_count" -ne 4 ]; then
    screenshot_trouble "$results/screenshots.log" "$results/screenshot-results"
    # As for the tests above: when Google Play services ended the app's process, they run once more.
    if python3 -I .github/scripts/play-services.py again "$results/screenshot-results" "$results/screenshots.log" > /dev/null; then
      echo "::warning title=Store screenshots::Google Play services ended the app's process while the store screenshots were taken; they are taken once more"
      take_screenshots "$results/screenshots-again.log" "$results/screenshot-results-again"
      if [ $shot_status -ne 0 ] || [ "$shot_count" -ne 4 ]; then
        screenshot_trouble "$results/screenshots-again.log" "$results/screenshot-results-again"
      fi
    fi
  fi
  for png in "$shots"/store-*.png; do
    [ -f "$png" ] || continue
    name=$(basename "$png" .png)
    echo "FRAMEFLOW-SCREENSHOT-$name-BEGIN"
    # Lines of 3,000 characters keep every log line short.
    gzip -9c "$png" | base64 -w 3000
    echo "FRAMEFLOW-SCREENSHOT-$name-END"
  done
  echo "Store screenshots: $shot_count"
  if [ $shot_status -ne 0 ] || [ "$shot_count" -ne 4 ]; then
    echo "::error title=Store screenshots::The store screenshots test made $shot_count of 4 screenshots"
    status=1
  fi
fi
exit $status
