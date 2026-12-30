"""python -B tools/multiblocks/test_perf_report.py — synthetic inputs only, no world or log access."""
from contextlib import redirect_stderr
from io import StringIO
from pathlib import Path
import unittest
from unittest.mock import patch

import perf_report as report


def fixture(side):
    client = side == "client"
    lines = ["Fusion loaded true, Sodium loaded true" if client else "All 2 required tests passed"]
    for machine in report.MACHINES:
        for metric in report.METRICS[side]:
            lines.append(f"CTC_PERF machine={machine} metric={metric} warmup=12 samples=42 calls=1 "
                         "ns_p50=100 ns_p95=135 bytes_p50=0 bytes_p95=1 " +
                         ("misses_min=0 misses_max=1 exact_faces=true" if client else "anchor=1,-2,3"))
    return "\n".join(lines)


def read(text, side, protocol=None):
    with patch.object(Path, "read_text", return_value=text), patch.object(Path, "exists", return_value=False):
        return report.read_run(Path("probe"), side, protocol if protocol is not None else {})


class ReportTests(unittest.TestCase):
    def test_complete(self):
        self.assertEqual(len(read(fixture("server"), "server")), 16)
        self.assertEqual(len(read(fixture("client"), "client")), 6)

    def test_incomplete_duplicate_or_invalid(self):
        server, client = fixture("server"), fixture("client")
        for text in [server.rsplit("\n", 1)[0], server + "\n" + server.splitlines()[-1],
                     server.replace("All 2", "All 1"), server + "\nBUILD FAILED",
                     server.replace("ns_p50=100", "ns_p50=nan")]:
            with self.assertRaises(ValueError):
                read(text, "server")
        for text in [client.replace("exact_faces=true", "exact_faces=false"), client.replace("Sodium loaded true", "Sodium loaded false")]:
            with self.assertRaises(ValueError):
                read(text, "client")

    def test_different_protocols(self):
        server = fixture("server")
        for key in ("anchor=1", "samples=4", "warmup=1", "calls=1"):
            protocol = {}
            read(server, "server", protocol)
            with self.assertRaises(ValueError):
                read(server.replace(key, key[:-1] + "9"), "server", protocol)

    def test_same_file_on_both_sides(self):
        args = "perf_report --base-server one --new-server ./one --base-client b --new-client n".split()
        output = StringIO()
        with patch("sys.argv", args), patch.object(report, "read_run", return_value={}), redirect_stderr(output):
            with self.assertRaises(SystemExit) as caught:
                report.main()
        self.assertEqual(caught.exception.code, 2)
        self.assertIn("duplicate new server path", output.getvalue())


if __name__ == "__main__":
    unittest.main()
