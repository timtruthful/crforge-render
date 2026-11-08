#!/usr/bin/env python3
"""The viewer never waits on the sound's bake, by Gradle's own plan for `:harness:runWindow`: a bake
that fails or cannot run leaves the viewer playing the sound baked before, or silent. Needs a JDK and
the crforge fork (CRFORGE_FORK, or ../crforge-fork). Run: python3 -I tools/audio/test_viewer_without_bake.py"""

import os
import shutil
import subprocess
import unittest

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def fork():
    return os.environ.get("CRFORGE_FORK") or os.path.join(ROOT, "..", "crforge-fork")


class Viewer(unittest.TestCase):
    def test_the_viewer_carries_the_sound_and_does_not_wait_on_its_bake(self):
        if not os.path.isdir(os.path.join(fork(), "presentation-api")):
            self.skipTest("no crforge fork at %s: name it with CRFORGE_FORK" % fork())
        if not os.environ.get("JAVA_HOME") and shutil.which("java") is None:
            self.skipTest("no JDK: set JAVA_HOME")
        done = subprocess.run(
            [
                os.path.join(ROOT, "gradlew"),
                "--no-daemon",
                "--console=plain",
                "-Pcrforge.fork=" + fork(),
                "--dry-run",
                ":harness:runWindow",
            ],
            cwd=ROOT,
            capture_output=True,
            text=True,
            timeout=600,
            check=False,
        )
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        plan = [line.split()[0] for line in done.stdout.splitlines() if line.endswith(" SKIPPED")]
        self.assertIn(":harness:runWindow", plan)
        self.assertIn(":audio:jar", plan)
        self.assertNotIn(":audio:bake", plan)


if __name__ == "__main__":
    unittest.main()
