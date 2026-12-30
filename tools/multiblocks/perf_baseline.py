"""Materialize the 0.6.2 source + today's test-only probes, without checking out a branch.

python -X utf8 -B tools/multiblocks/perf_baseline.py --create
Prints the new isolated project directory. No build, installation or world access.
Missing source revision or copy errors return nonzero. Never reuses a directory.
"""
import argparse
import io
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[2]
BASE = "031eeb3f12c21f2b76ebebe866957a383706a4e6"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--create", action="store_true", required=True)
    parser.parse_args()
    build = ROOT / "build"
    if build.resolve() != build:
        parser.error("unexpected build directory")
    files = subprocess.check_output(["git", "archive", "--format=zip", BASE, "--", "src", "gradle",
                                     "gradle.properties", "build.gradle", "settings.gradle",
                                     "gradlew", "gradlew.bat"], cwd=ROOT)
    build.mkdir(exist_ok=True)
    out = Path(tempfile.mkdtemp(prefix="b62-", dir=build))
    with zipfile.ZipFile(io.BytesIO(files)) as archive:
        archive.extractall(out)
    tools = out / "tools"
    tools.mkdir()
    for name in ("isolated_client.gradle", "isolated_gametest.gradle"):
        shutil.copyfile(ROOT / "tools" / name, tools / name)
    for name in ("machine_perf", "client_scene"):
        shutil.copytree(ROOT / "tools" / name, tools / name)
    print(out)


if __name__ == "__main__":
    main()
