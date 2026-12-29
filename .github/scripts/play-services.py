"""Which FRAMEFLOW processes Google Play services ended, read from the device log.

On the Play Store emulators, Play services updates itself while the tests run, and ends app
processes in two ways that the test runner reports as crashes:
- while it installs its update, the system stops every app that uses its code:
  "ActivityManager: Killing <pid>:com.frameflow.studio/u0a191 (adj 0): stop com.google.android.gms due to ...";
- its module loader, running inside the app's own process, kills that process when the set-up of a
  module it loads changed since the process started:
  "DynamiteLoaderV2Impl: Module config changed, forcing restart due to module mlkit_subject_segmentation".

  again <results> <log>   prints the failed tests whose process Play services ended, as
                          class#method,..., and exits 0 when that explains every failure; otherwise
                          prints nothing and exits 1. What it found goes to stderr.
  ended <log>             exits 0 when Play services ended a FRAMEFLOW process in the log.
"""
import glob
import re
import sys
import xml.etree.ElementTree as ET

APP = r"com\.frameflow\.studio"
# A line's own process: "-v threadtime" ("12-29 15:13:22.564  4305  4457 W Tag: ...") or "-v time" ("W/Tag( 4305): ...").
_THREADTIME_PID = re.compile(r"^\S+\s+\S+\s+(\d+)\s+\d+\s+[VDIWEFA]\s")
_TIME_PID = re.compile(r"^\S+\s+\S+\s+[VDIWEFA]/[^(]*\(\s*(\d+)\):")
# The app's processes and the test APKs' (com.frameflow.studio.test, com.frameflow.studio.core.ai.test).
_STARTED = re.compile(r"Start proc (\d+):" + APP + r"[^/\s]*/")
_TEST_STARTED = re.compile(r"TestRunner\s*(?:\(\s*\d+\))?:\s+started: (\S+)\((\S+)\)")
_STOPPED = re.compile(r"Killing (\d+):" + APP + r"[^/\s]*/\S+ \(adj -?\d+\): stop com\.google\.android\.gms\b")
_RESTART = "Module config changed, forcing restart"


def _pid(line):
    match = _THREADTIME_PID.match(line) or _TIME_PID.match(line)
    return match.group(1) if match else None


def ended_by_play_services(lines):
    """Each FRAMEFLOW process that Play services ended, by pid, with the line that shows it."""
    lines = list(lines)
    ours = set()
    for line in lines:
        started = _STARTED.search(line)
        if started:
            ours.add(started.group(1))
        elif _TEST_STARTED.search(line) and _pid(line):
            # A test runs in the app's own process.
            ours.add(_pid(line))
    ended = {}
    for line in lines:
        stopped = _STOPPED.search(line)
        if stopped:
            ended.setdefault(stopped.group(1), line.strip())
        elif _RESTART in line and _pid(line) in ours:
            ended.setdefault(_pid(line), line.strip())
    return ended


def failed_tests(results):
    """Each failed test in the orchestrator's result files under [results], as class#method."""
    failed = []
    for path in sorted(glob.glob(results + "/**/*.xml", recursive=True)):
        for case in ET.parse(path).getroot().iter("testcase"):
            if case.find("failure") is not None or case.find("error") is not None:
                failed.append(f"{case.get('classname')}#{case.get('name')}")
    return failed


def to_run_again(results, lines):
    """The failed tests whose process Play services ended, and the failed tests it does not explain."""
    lines = list(lines)
    ended = ended_by_play_services(lines)
    pids = {}
    for line in lines:
        started = _TEST_STARTED.search(line)
        if started and _pid(line):
            pids.setdefault(f"{started.group(2)}#{started.group(1)}", set()).add(_pid(line))
    again, unexplained = [], []
    for test in failed_tests(results):
        (again if pids.get(test, set()) & set(ended) else unexplained).append(test)
    return again, unexplained


def _read(path):
    with open(path, errors="replace") as log:
        return log.read().splitlines()


def main(argv):
    if len(argv) == 3 and argv[0] == "again":
        lines = _read(argv[2])
        again, unexplained = to_run_again(argv[1], lines)
        ended = ended_by_play_services(lines)
        for pid, line in ended.items():
            print(f"Play services ended process {pid}: {line[:400]}", file=sys.stderr)
        for test in unexplained:
            print(f"Failed, not by Play services: {test}", file=sys.stderr)
        if again and not unexplained:
            print(",".join(again))
            return 0
        return 1
    if len(argv) == 2 and argv[0] == "ended":
        ended = ended_by_play_services(_read(argv[1]))
        for pid, line in ended.items():
            print(f"Play services ended process {pid}: {line[:400]}")
        return 0 if ended else 1
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
