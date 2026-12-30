"""Audit CTC client runs. Pass --preview DIR to also write cropped WebP comparison sheets.

Example: python -B tools/multiblocks/scene_review.py build/client-scenes/<fusion> build/client-scenes/<base>
Returns non-zero on incomplete captures or missing probe results. Visual review is separate.
"""
import argparse
import csv
from statistics import median, quantiles
from pathlib import Path
from PIL import Image, ImageChops

SHOTS = ("separator", "tower", "projection", "tower-projection",
         "separator-glass", "tower-glass", "separator-top", "tower-top", "separator-bays", "tower-bays")


FIELDS = {"separator": (520, 385, 880, 495), "tower": (674, 417, 790, 564)}
STATES = {"active": "running=true particles=ALL", "off": "running=false particles=ALL",
          "minimal": "running=true particles=MINIMAL"}


def verify_fields(folder, report):
    # Same camera and resolution. Limit the comparison to the gap, avoiding animated casing lights.
    for kind, box in FIELDS.items():
        frames = {}
        for state, expected in STATES.items():
            name = f"{kind}-{state}"
            if f"test recipe synced {name} {expected} masters=1 " not in report:
                raise ValueError(f"Invalid field state in {folder}/{name}")
            with Image.open(folder / f"{name}.png") as frame:
                frames[state] = frame.convert("RGB").crop(box)

        def bright_changes(a, b):
            diff = ImageChops.difference(frames[a], frames[b]).convert("L")
            return sum(diff.histogram()[80:])

        enabled = bright_changes("active", "off")
        minimal = bright_changes("minimal", "off")
        print(kind, "high-contrast pixels vs idle in chamber, active/minimal:", enabled, minimal)
        if enabled < 80 or bright_changes("active", "minimal") < 80 or minimal * 5 >= enabled:
            raise ValueError(f"Missing or unfiltered field in {folder}/{kind}")
    if "test recipe synced twins-active running=true particles=ALL masters=2 " not in report:
        raise ValueError(f"Missing two-machine capture in {folder}")


def timing(folder, report):
    if "synchronous world draw" not in report:
        return
    groups = [[] for _ in range(8)]
    plan = ("ALL", "MINIMAL", "MINIMAL", "ALL", "MINIMAL", "ALL", "ALL", "MINIMAL")
    with (folder / "frames.csv").open(encoding="utf-8", newline="") as source:
        for row in csv.DictReader(source):
            i, ms = int(row["pass"]), int(row["draw_ns"]) / 1e6
            if not 0 <= i < len(plan) or row["particles"] != plan[i] or ms <= 0:
                raise ValueError(f"Invalid draw sample in {folder}")
            groups[i].append(ms)
    if any(len(g) < 10 for g in groups):
        raise ValueError(f"Insufficient sampled frames in {folder}")
    for state in ("ALL", "MINIMAL"):
        batches = [group for group, label in zip(groups, plan) if label == state]
        values = [v for group in batches for v in group]
        p95 = quantiles(values, n=20, method="inclusive")[-1]
        print(state, len(values), f"draw ms p50={median(values):.4f} p95={p95:.4f}",
              "pass medians", [round(median(batch), 4) for batch in batches])


CYCLE = ("loose", "installed", "released")


def verify_cycle(folder, report, kind):
    block = "electromagnetic_controller" if kind == "separator" else "plasma_controller"
    formed = "electromagnetic_separator" if kind == "separator" else "plasma_refining_tower"
    poses, panels = [], []
    lines = report.splitlines()
    for state in CYCLE:
        name = f"{kind}-{state}"
        line = next(line for line in lines if line.startswith(f"{name} at ("))
        camera, anchor = line.split(" anchor ")
        poses.append(camera.removeprefix(name))
        expected = formed if state == "installed" else block
        if f"Block{{crust_to_cosmos:{expected}}}" not in anchor:
            raise ValueError(f"Wrong controller state at {folder}/{name}")
        with Image.open(folder / f"{name}.png") as image:
            panels.append(image.convert("RGB").crop((163, 230, 1275, 660)))
    if len(set(poses)) != 1 or report.count(f"loose console {kind.upper()} at ") != 2 \
            or report.count(f"formed console {kind.upper()} ports at ") != 2:
        raise ValueError(f"Incomplete lifecycle probe for {folder}/{kind}")
    if ImageChops.difference(panels[0], panels[2]).getbbox() or not ImageChops.difference(panels[0], panels[1]).getbbox():
        raise ValueError(f"Panel did not change on assembly and restore on teardown for {folder}/{kind}")
    print(kind, "loose and released console RGB identical, assembled console changed")


def lifecycle(path, folder):
    # Columns: separator, tower. Rows: loose components, formed, dismantled.
    box = (125, 178, 1315, 728)
    sheet = Image.new("RGB", (2386, 1662), "#19232b")
    for column, kind in enumerate(FIELDS):
        for row, name in enumerate(CYCLE):
            with Image.open(folder / f"{kind}-{name}.png") as frame:
                sheet.paste(frame.crop(box), (column * 1196, row * 556))
    sheet.save(path, quality=95, method=5)
    print(path, sheet.size)


def verify(folder, fusion, previous=False):
    report = (folder / "complete.txt").read_text("utf-8")
    if (folder / "failure.txt").exists() or f"Fusion loaded {str(fusion).lower()}" not in report:
        raise ValueError(f"Unexpected client result in {folder}")
    expected = "47 distinct tiles/face" if fusion else "static base sprites"
    if expected not in report or "boundaries passed" not in report:
        raise ValueError(f"Missing surface probe in {folder}")
    if "Sodium loaded true" in report and "After resource reload: CTC surfaces:" not in report:
        raise ValueError(f"Missing reload check in {folder}")
    shots = list(SHOTS)
    if not previous:
        shots.extend(f"{kind}-{state}" for kind in FIELDS for state in (*STATES, *CYCLE))
        shots.extend(("separator-ports", "tower-ports", "twins-active"))
    for name in shots:
        with Image.open(folder / f"{name}.png") as shot:
            if shot.size != (1440, 900):
                raise ValueError(f"Expected 1440x900, got {shot.size} at {folder}/{name}")
            if f"\n{name} at (" not in report:
                raise ValueError(f"Unexpected capture {folder}/{name}")
            shot.verify()
    if not previous:
        expected_probes = 2 if "Sodium loaded true" in report else 1
        if report.count("4219 panel neighbours, occlusion, removal and core boundaries passed") != expected_probes:
            raise ValueError(f"Incomplete mixed-panel probe in {folder}")
        for kind in FIELDS:
            verify_cycle(folder, report, kind)
            for setting in ("bays", "ports"):
                prefix = f"formed console {kind.upper()} {setting} at "
                if not any(line.startswith(prefix) and line.endswith("6 fronts and 3 caps passed")
                           for line in report.splitlines()):
                    raise ValueError(f"Missing console check for {kind}-{setting} in {folder}")
            if f"test recipe synced {kind}-ports running=true particles=ALL masters=1 fov=70 " not in report:
                raise ValueError(f"Invalid state after port swap at {kind} in {folder}")
        verify_fields(folder, report)
        timing(folder, report)
    print(folder.name, len(shots), "screenshots", expected)
    return [line for line in report.splitlines() if line.startswith(("separator at (", "tower at ("))]


def join(path, left, right, vertical=False):
    with Image.open(left[0]) as a, Image.open(right[0]) as b:
        a, b = a.crop(left[1]), b.crop(right[1])
        dx, dy = (0, a.height + 6) if vertical else (a.width + 6, 0)
        result = Image.new("RGB", (dx + b.width, dy + b.height), "#19232b")
        result.paste(a, (0, 0))
        result.paste(b, (dx, dy))
        result.save(path, quality=93, method=5)
        print(path, result.size)


def comparison(path, previous, current):
    # Preserve the relative crops and the original pixels in each version.
    image = Image.new("RGB", (1532, 1706), "#19232b")
    for y, folder in ((0, previous), (856, current)):
        for x, kind, box in ((0, "separator", (257, 45, 1183, 895)), (932, "tower", (420, 45, 1020, 895))):
            with Image.open(folder / f"{kind}.png") as frame:
                image.paste(frame.crop(box), (x, y))
    image.save(path, quality=93, method=5)
    print(path, image.size)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("fusion", type=Path)
    parser.add_argument("base", type=Path)
    parser.add_argument("--preview", type=Path)
    parser.add_argument("--control", type=Path, help="same renderer as Fusion run, with only Fusion removed")
    parser.add_argument("--previous", type=Path, help="optional original Fusion scene without field shots")
    args = parser.parse_args()
    cameras = verify(args.fusion, True)
    verify(args.base, False)
    if args.previous and verify(args.previous, True, previous=True) != cameras:
        raise ValueError("Camera coordinates or controller states differ between versions")
    control = args.control or args.base
    if args.control:
        if verify(control, False) != cameras:
            raise ValueError("Control must match both cameras and controllers")
        def renderer(folder):
            return "Sodium loaded true" in (folder / "complete.txt").read_text("utf-8")
        if renderer(control) != renderer(args.fusion):
            raise ValueError("Control must use the same renderer")
    if out := args.preview:
        out.mkdir(parents=True, exist_ok=True)
        for name, left, right in (("formed", "separator", "tower"), ("projection", "projection", "tower-projection")):
            join(out / f"{name}.webp",
                 (args.fusion / f"{left}.png", (220, 0, 1220, 900)),
                 (args.fusion / f"{right}.png", (380, 0, 1060, 900)))
        lifecycle(out / "lifecycle.webp", args.fusion)
        if args.control:
            comparison(out / "linked.webp", control, args.fusion)
            for kind in FIELDS:
                for ending in ("ports", "bays", "glass", *CYCLE):
                    prefix = f"{kind}-{ending} at ("
                    def pose(folder):
                        lines = (folder / "complete.txt").read_text("utf-8").splitlines()
                        return next(line for line in lines if line.startswith(prefix))
                    if pose(control) != pose(args.fusion):
                        raise ValueError(f"Control camera mismatch at {kind}-{ending}")
            face = (125, 178, 1315, 728)
            join(out / "console.webp", (control / "separator-bays.png", face),
                 (args.fusion / "separator-bays.png", face), vertical=True)
        ports = (125, 145, 1315, 745)
        join(out / "ports.webp", (args.fusion / "separator-ports.png", ports),
             (args.fusion / "tower-ports.png", ports), vertical=True)
        if args.previous:
            comparison(out / "compare.webp", args.previous, args.fusion)
        with Image.open(args.fusion / "twins-active.png") as frame:
            frame.crop((118, 95, 1308, 818)).convert("RGB").save(out / "active.webp", quality=95, method=5)
        join(out / "chambers.webp", (args.fusion / "separator-active.png", (388, 275, 1012, 603)),
             (args.fusion / "tower-active.png", (557, 321, 903, 649)))
        window = (200, 125, 1240, 775)
        join(out / "windows.webp", (control / "separator-glass.png", window),
             (args.fusion / "separator-glass.png", window))


if __name__ == "__main__":
    main()
