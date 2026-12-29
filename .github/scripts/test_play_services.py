"""Tests for play-services.py: telling a test process that Google Play services ended from one that failed."""
import contextlib
import importlib.util
import io
import os
import tempfile
import unittest

_HERE = os.path.dirname(os.path.abspath(__file__))
_SPEC = importlib.util.spec_from_file_location("play_services", os.path.join(_HERE, "play-services.py"))
play = importlib.util.module_from_spec(_SPEC)
_SPEC.loader.exec_module(play)

AI_STUDIO = "com.frameflow.studio.device.AiStudioDeviceTest#everyFeatureShowsAStatusAndAnAvailableOneOpens"
TEMPLATE = "com.frameflow.studio.device.TemplateDeviceTest#firstVideoTemplateFilledWithTheClipsOpensInTheEditor"

# Lines as `adb logcat -v threadtime` writes them (run 90, Android 16): the listing run's process
# starts every test at once; the AI Studio test's own process is then killed by Play services'
# module loader, and the template test's process fails on its own.
THREADTIME = """\
12-29 15:13:17.100  4253  4270 I TestRunner: started: everyFeatureShowsAStatusAndAnAvailableOneOpens(com.frameflow.studio.device.AiStudioDeviceTest)
12-29 15:13:17.101  4253  4270 I TestRunner: finished: everyFeatureShowsAStatusAndAnAvailableOneOpens(com.frameflow.studio.device.AiStudioDeviceTest)
12-29 15:13:18.300   501   520 I ActivityManager: Start proc 4305:com.frameflow.studio/u0a230 for added application com.frameflow.studio
12-29 15:13:19.311  4305  4322 I TestRunner: started: everyFeatureShowsAStatusAndAnAvailableOneOpens(com.frameflow.studio.device.AiStudioDeviceTest)
12-29 15:13:22.209  4305  4446 I DynamiteModule: Selected remote version of com.google.android.gms.mlkit_subject_segmentation, version >= 264934001
12-29 15:13:22.564  4305  4457 W DynamiteLoaderV2Impl: Module config changed, forcing restart due to module mlkit_subject_segmentation
12-29 15:13:22.682  4305  4457 I Process : Sending signal. PID: 4305 SIG: 9
12-29 15:13:22.700  2210  2231 W DynamiteLoaderV2Impl: Module config changed, forcing restart due to module vision.face
12-29 15:14:33.000  5155  5170 I TestRunner: started: firstVideoTemplateFilledWithTheClipsOpensInTheEditor(com.frameflow.studio.device.TemplateDeviceTest)
12-29 15:14:43.891  5155  5170 E TestRunner: failed: firstVideoTemplateFilledWithTheClipsOpensInTheEditor(com.frameflow.studio.device.TemplateDeviceTest)
"""

# Lines as `adb logcat -v time` writes them (run 90's release checks): a Play services update stops
# every app that uses its code, ours and Google's own.
TIME = """\
12-29 15:13:10.100 I/ActivityManager(  501): Start proc 11889:com.frameflow.studio/u0a191 for next-top-activity {com.frameflow.studio/com.frameflow.studio.MainActivity}
12-29 15:13:17.846 E/ActivityManager(  501): java.lang.SecurityException: Package com.google.android.gms is currently frozen!
12-29 15:13:17.953 I/ActivityManager(  501): Killing 11889:com.frameflow.studio/u0a191 (adj 0): stop com.google.android.gms due to start failure
12-29 15:13:19.267 I/ActivityManager(  501): Killing 12006:com.google.android.googlequicksearchbox:search/u0a132 (adj 100): stop com.google.android.gms due to start failure
"""


def results(directory, cases):
    """An orchestrator result file in [directory] holding [cases]: (classname, name, failure text or None)."""
    rows = []
    for classname, name, failure in cases:
        body = f"<failure>{failure}</failure>" if failure else ""
        rows.append(f'<testcase name="{name}" classname="{classname}" time="1.0">{body}</testcase>')
    with open(os.path.join(directory, "TEST-test(AVD) - 16-_app-.xml"), "w") as out:
        out.write(f'<?xml version="1.0"?><testsuite tests="{len(cases)}">{"".join(rows)}</testsuite>')


class EndedByPlayServicesTest(unittest.TestCase):
    def test_a_forced_restart_by_its_module_loader_counts_for_the_app_process(self):
        ended = play.ended_by_play_services(THREADTIME.splitlines())
        self.assertIn("4305", ended)
        self.assertIn("forcing restart", ended["4305"])

    def test_a_stop_while_play_services_updates_counts(self):
        ended = play.ended_by_play_services(TIME.splitlines())
        self.assertEqual(["11889"], list(ended))
        self.assertIn("stop com.google.android.gms", ended["11889"])

    def test_other_apps_and_processes_that_did_not_die_do_not_count(self):
        ended = play.ended_by_play_services((THREADTIME + TIME).splitlines())
        self.assertEqual({"4305", "11889"}, set(ended))

    def test_a_test_apk_of_a_module_is_one_of_ours(self):
        lines = [
            "12-29 15:13:01.000 I/ActivityManager(  501): Start proc 3900:com.frameflow.studio.core.ai.test/u0a231 for added application com.frameflow.studio.core.ai.test",
            "12-29 15:13:02.564 W/DynamiteLoaderV2Impl( 3900): Module config changed, forcing restart due to module mlkit_subject_segmentation",
            "12-29 15:13:03.000 W/DynamiteLoaderV2Impl( 2210): Module config changed, forcing restart due to module vision.face",
        ]
        self.assertEqual(["3900"], list(play.ended_by_play_services(lines)))

    def test_the_time_format_names_the_process_of_a_forced_restart_too(self):
        lines = [
            "12-29 15:13:19.311 I/TestRunner( 4305): started: x(y.Z)",
            "12-29 15:13:22.564 W/DynamiteLoaderV2Impl( 4305): Module config changed, forcing restart due to module m",
        ]
        self.assertEqual(["4305"], list(play.ended_by_play_services(lines)))


class ToRunAgainTest(unittest.TestCase):
    def test_a_failed_test_whose_process_play_services_ended_is_run_again(self):
        with tempfile.TemporaryDirectory() as directory:
            results(directory, [
                ("com.frameflow.studio.device.AiStudioDeviceTest", "everyFeatureShowsAStatusAndAnAvailableOneOpens", "Test instrumentation process crashed."),
                ("com.frameflow.studio.device.NavigationDeviceTest", "everyTabOpens", None),
            ])
            again, unexplained = play.to_run_again(directory, THREADTIME.splitlines())
        self.assertEqual([AI_STUDIO], again)
        self.assertEqual([], unexplained)

    def test_a_failure_play_services_did_not_cause_is_unexplained(self):
        with tempfile.TemporaryDirectory() as directory:
            results(directory, [
                ("com.frameflow.studio.device.AiStudioDeviceTest", "everyFeatureShowsAStatusAndAnAvailableOneOpens", "Test instrumentation process crashed."),
                ("com.frameflow.studio.device.TemplateDeviceTest", "firstVideoTemplateFilledWithTheClipsOpensInTheEditor", "stage stayed black"),
            ])
            again, unexplained = play.to_run_again(directory, THREADTIME.splitlines())
        self.assertEqual([AI_STUDIO], again)
        self.assertEqual([TEMPLATE], unexplained)

    def test_the_command_names_the_tests_to_run_again_only_when_play_services_explains_every_failure(self):
        with tempfile.TemporaryDirectory() as directory:
            log = os.path.join(directory, "full.log")
            with open(log, "w") as out:
                out.write(THREADTIME)
            os.mkdir(os.path.join(directory, "only"))
            results(os.path.join(directory, "only"), [
                ("com.frameflow.studio.device.AiStudioDeviceTest", "everyFeatureShowsAStatusAndAnAvailableOneOpens", "Test instrumentation process crashed."),
            ])
            os.mkdir(os.path.join(directory, "both"))
            results(os.path.join(directory, "both"), [
                ("com.frameflow.studio.device.AiStudioDeviceTest", "everyFeatureShowsAStatusAndAnAvailableOneOpens", "Test instrumentation process crashed."),
                ("com.frameflow.studio.device.TemplateDeviceTest", "firstVideoTemplateFilledWithTheClipsOpensInTheEditor", "stage stayed black"),
            ])
            only, both = io.StringIO(), io.StringIO()
            with contextlib.redirect_stdout(only), contextlib.redirect_stderr(io.StringIO()):
                only_status = play.main(["again", os.path.join(directory, "only"), log])
            with contextlib.redirect_stdout(both), contextlib.redirect_stderr(io.StringIO()):
                both_status = play.main(["again", os.path.join(directory, "both"), log])
        self.assertEqual((0, AI_STUDIO), (only_status, only.getvalue().strip()))
        self.assertEqual((1, ""), (both_status, both.getvalue().strip()))

    def test_the_command_says_whether_play_services_ended_the_app_in_a_log(self):
        with tempfile.TemporaryDirectory() as directory:
            ended, quiet = os.path.join(directory, "ended.log"), os.path.join(directory, "quiet.log")
            with open(ended, "w") as out:
                out.write(TIME)
            with open(quiet, "w") as out:
                out.write(TIME.splitlines()[3] + "\n")
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(0, play.main(["ended", ended]))
                self.assertEqual(1, play.main(["ended", quiet]))


if __name__ == "__main__":
    unittest.main()
