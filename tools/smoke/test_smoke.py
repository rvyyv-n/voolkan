"""Offline regression fixtures. Run with python3 -B tools/smoke/test_smoke.py."""
import json
import os
import subprocess
import sys
from pathlib import Path
from tempfile import TemporaryDirectory
from types import SimpleNamespace
import unittest

from PIL import Image, ImageDraw

from compare import MATCH, change, compare, matched, new_errors, visual
from report import render
from evidence import capture, metrics, read_run, validate_gameplay, validate_scenes, validation_errors

SIZE = (320, 180)


class EvidenceTests(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.out = Path(tmp.name)

    def test_entire_interval(self):
        raw = [100_000_000, 40_000_000] + [1_000_000] * 998
        result = metrics(raw)
        self.assertEqual(1000, result["frames"])
        self.assertAlmostEqual(1000 / 1.138, result["fps"])
        self.assertEqual(10, result["low01"])
        self.assertAlmostEqual(1000 / 14.8, result["low1"])
        self.assertEqual(1, result["p99"])
        self.assertEqual((2, 1), (result["over33"], result["over50"]))
        self.assertEqual(99, metrics([t * 1_000_000 for t in range(1, 101)])["p99"])
        for bad in ([], [0], [-1], [1.0]):
            with self.assertRaises(ValueError):
                metrics(bad)

    def test_missing_or_unfocused(self):
        args = SimpleNamespace(validation=False, world="HudTest")
        with self.assertRaises(FileNotFoundError):
            read_run(self.out, args, *SIZE)
        for field, value in [("focused", False), ("width", 0), ("fpsLimit", 120), ("scale", 75)]:
            data = dict(width=320, height=180, focused=True, chunks=16, scale=100, hud=True,
                        vsync=False, fpsLimit=260, validation=False)
            data[field] = value
            (self.out / "evidence.json").write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError, field):
                read_run(self.out, args, *SIZE)

    def test_no_movement(self):
        with self.assertRaises(ValueError):
            validate_gameplay(dict(dayTime=6000, rain=False, newChunk=True, steps=340,
                                   before="air", after="gold_block", serverArrival=[13.5, 140, 1.5]))

    def test_invalid_capture(self):
        path = self.out / "shot.png"
        with self.assertRaises(FileNotFoundError):
            capture(path, SIZE)
        path.write_bytes(b"no png")
        with self.assertRaises(OSError):
            capture(path, SIZE)
        image = Image.new("RGB", SIZE, "black")
        ImageDraw.Draw(image).rectangle((10, 10, 120, 25), fill="white")
        image.save(path)
        with self.assertRaisesRegex(ValueError, "Blank"):
            capture(path, SIZE)
        with self.assertRaisesRegex(ValueError, "size"):
            capture(path, (1920, 1080))
        path.write_bytes(path.read_bytes()[:-20])
        with self.assertRaises((OSError, SyntaxError)):
            capture(path, SIZE)

    def test_block_must_be_visible(self):
        frame = Image.new("RGB", SIZE, "gray")
        draw = ImageDraw.Draw(frame)
        draw.rectangle((40, 100, 110, 145), fill="blue")
        frame.save(self.out / "stationary.png")
        draw.rectangle((40, 100, 110, 145), fill="green")
        frame.save(self.out / "flight.png")
        frame.save(self.out / "block.png")
        with self.assertRaisesRegex(ValueError, "Gold"):
            validate_scenes(self.out, SIZE)
        draw.rectangle((140, 80, 180, 110), fill="gold")
        frame.save(self.out / "block.png")
        validate_scenes(self.out, SIZE)

    def test_mask_uses_only_reference_motion(self):
        base = Image.new("RGB", SIZE, "gray")
        motion = base.copy()
        ImageDraw.Draw(motion).rectangle((15, 85, 50, 120), fill="blue")
        hud = motion.copy()
        ImageDraw.Draw(hud).rectangle((0, 0, 100, 15), fill="red")
        changed = hud.copy()
        ImageDraw.Draw(changed).rectangle((80, 80, 105, 110), fill="white")
        result = visual(self.out, "still", [base, motion, base, hud, base, changed])
        self.assertEqual([0, 0], result["changedPct"][:2])
        self.assertTrue(result["flag"])
        self.assertTrue((self.out / "still-diff-3.png").is_file())

    def test_existing_report_is_read_only(self):
        file = self.out / "report.html"
        file.write_text("reference")
        with self.assertRaises(FileExistsError):
            render(self.out, {})
        for target in [self.out, self.out / "nested"]:
            with self.assertRaisesRegex(ValueError, "new output"):
                compare([self.out], target)
        self.assertEqual(file.read_text(), "reference")

    def test_timeout_reaps_only_owned_descendants(self):
        # Stand in for the display, wrapper and detached client, without a GPU.
        for name, script in {
            "Xvfb": "echo 77\nexec sleep 15",
            "gradlew": "sleep 15 &\necho $! > child\nwait",
        }.items():
            path = self.out / name
            path.write_text("#!/bin/sh\n" + script + "\n")
            path.chmod(0o700)
        env = os.environ | {"PATH": str(self.out) + os.pathsep + os.environ["PATH"]}
        cmd = [sys.executable, "-B", Path(__file__).with_name("run.py").resolve(),
               "--display", "xvfb", "--seconds", "1"]
        with subprocess.Popen(["sleep", "15"]) as sibling:
            try:
                result = subprocess.run(cmd, env=env, cwd=self.out, capture_output=True, text=True, timeout=12)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("hard timeout", result.stderr)
                self.assertIsNone(sibling.poll())
                self.assertFalse(Path("/proc", (self.out / "child").read_text().strip()).exists())
            finally:
                sibling.terminate()


class ComparisonTests(unittest.TestCase):
    def test_provisional_limits(self):
        for key, limit in dict(fps=95, low1=90, p99=110, vramMB=200).items():
            result = change([99, 100, 101, 1, limit, 500], key)
            self.assertEqual(limit, result["candidate"])
            self.assertTrue(result["flag"])
            self.assertTrue(result["withinSpread"])
            self.assertFalse(change([100] * 6, key)["flag"])
        self.assertTrue(change([100] * 5 + [None], "vramMB")["unavailable"])

    def test_matching(self):
        runs = [dict.fromkeys(MATCH, 1) | dict(run=i, launchMs=i, display="wayland", build=i // 3)
                for i in range(6)]
        matched(runs)
        for bad in (runs[:3], runs[:3] * 2):
            with self.assertRaises(ValueError):
                matched(bad)
        for key in ("snapshot", "driver", "width", "build", "validation", "probe", "display"):
            with self.assertRaises(ValueError):
                matched(runs[:5] + [runs[5] | {key: "changed"}])

    def test_validation_coverage(self):
        log = "Validation Warning [ VUID-ignored ]\n\x1b[31mValidation Error [ VUID-test-12 ]"
        self.assertEqual(["VUID-test-12"], validation_errors(log))
        runs = [dict(validation=True, validationErrors=["VUID-old"])] * 5 + [
            dict(validation=True, validationErrors=validation_errors(log))]
        self.assertEqual(["VUID-test-12"], new_errors(runs))
        runs[0] = dict(validation=False, validationErrors=None)
        self.assertIsNone(new_errors(runs))


if __name__ == "__main__":
    unittest.main()
