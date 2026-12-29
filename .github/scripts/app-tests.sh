#!/usr/bin/env bash
# Runs the app's own device tests on the running emulator: the whole app, with its real
# navigation, gallery, editor and export. The device log is kept in build/device-results/app.log;
# measurement lines (FfDiag) and a count of StrictMode warnings are printed whether tests pass or not.
# The store screenshots run on their own, so they are left out here.
set -u

results=build/device-results
mkdir -p "$results"

timeout 30 adb logcat -c || true
# StrictMode reports at debug level; everything else from warnings up.
timeout 4000 adb logcat -v time 'StrictMode:D' '*:W' > "$results/app.log" 2>&1 &
logcat=$!

timeout 3600 ./gradlew :app:connectedDebugAndroidTest --stacktrace \
  "-Pandroid.testInstrumentationRunnerArguments.notClass=com.frameflow.studio.device.StoreScreenshotsDeviceTest"
status=$?
kill "$logcat" 2>/dev/null || true
[ $status -eq 0 ] || echo "::error title=App device tests::App device tests failed"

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
exit $status
