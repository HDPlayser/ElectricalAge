import json
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import unittest


class PlcProbeTest(unittest.TestCase):
    def test_round_trip(self):
        with tempfile.TemporaryDirectory() as d:
            folder = Path(d) / "eln-probes"
            source = Path(d) / "unit.js"
            data = dict(at=[0, 1, 2, 3], side="ZP", revision="rev1", source="digital(A, false);")

            def run(actions, *args):
                script = Path(__file__).with_name("plc_probe.py")
                with subprocess.Popen([sys.executable, script, "--game", d, *args], stdout=subprocess.PIPE) as proc:
                    for action in actions:
                        req = folder / "plc-request.json"
                        deadline = time.monotonic() + 5
                        while not req.exists() and proc.poll() is None and time.monotonic() < deadline:
                            time.sleep(.01)
                        r = json.loads(req.read_text())
                        self.assertEqual(r["action"], action)
                        if action == "apply":
                            self.assertEqual(r["revision"], data["revision"])
                            data.update(source=r["source"], revision="rev2")
                        response = folder / "plc-response.json"
                        response.write_text(json.dumps(dict(data, id=r["id"])))
                        req.unlink()
                    return json.loads(proc.communicate(timeout=5)[0])

            run(["list"], "list")
            run(["read"], "checkout", "0", "1", "2", "3", "ZP", source)
            self.assertEqual(source.read_text(), "digital(A, false);")
            source.write_text("digital(A, true);")
            run(["check"], "check", source)
            result = run(["apply", "read"], "apply", source)
            self.assertTrue(result["verified"])
            self.assertEqual(json.loads(Path(result["backup"]).read_text())["source"], "digital(A, false);")
            self.assertEqual(data["source"], source.read_text())


if __name__ == "__main__":
    unittest.main()
