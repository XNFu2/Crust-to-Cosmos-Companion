"""Compare isolated CTC probes. Example (run from the companion repository):
python -X utf8 -B tools/multiblocks/perf_report.py --base-server b1.log b2.log --new-server n1.log n2.log --base-client b/complete.txt --new-client n/complete.txt [--csv]

Markdown uses separate medians of per-run percentiles. CSV preserves each probe row.
Exit 2 on invalid evidence. Version identity and host conditions require external verification.
"""
import argparse
import csv
import math
import re
import sys
from pathlib import Path
from statistics import median

MACHINES = ("SEPARATOR", "TOWER")
METRICS = {
    "server": "projection_v061 inspect form dismantle idle match running wired".split(),
    "client": "stable held glass".split(),
}
COUNTS = "warmup samples calls".split()
VALUES = "ns_p50 ns_p95 bytes_p50 bytes_p95".split()
CLIENT = "misses_min misses_max exact_faces".split()


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def read_run(path, side, protocol):
    text = path.read_text(encoding="utf-8-sig")
    client = side == "client"
    if client:
        config = re.findall(r"^Fusion loaded (true|false), Sodium loaded (true|false)$", text, re.M)
        require(config == [("true", "true")], "expected Fusion and Sodium enabled")
        require(not path.with_name("failure.txt").exists(), "adjacent failure.txt")
    else:
        require(re.findall(r"All (\d+) required tests passed", text) == ["2"],
                "missing or ambiguous GameTest pass")
        require(not re.search(r"/(?:ERROR|FATAL)\]|BUILD FAILED|FAILURE:", text), "server errors")
        fixtures = re.findall(r"^CTC fixture dependencies: (.*)$", text, re.M)
        if fixtures:
            require(len(fixtures) == 1 and text.count("BUILD SUCCESSFUL") == 1, "incomplete Gradle log")
        require(protocol.setdefault("fixtures", fixtures) == fixtures, "different fixture configuration")

    expected = {(m, k) for m in MACHINES for k in METRICS[side]}
    rows = {}
    for line in text.splitlines():
        if "CTC_PERF " not in line:
            continue
        parts = line.partition("CTC_PERF ")[2].split()
        row = dict(token.split("=", 1) for token in parts)
        fields = ["machine", "metric"] + COUNTS + VALUES + (CLIENT if client else ["anchor"])
        require(len(parts) == len(row) and row.keys() == set(fields), f"unexpected fields: {line}")
        key = row["machine"], row["metric"]
        require(key in expected and key not in rows, f"unexpected or duplicate {key}")
        counts = tuple(int(row[k]) for k in COUNTS)
        require(min(counts) > 0 and protocol.setdefault(side, counts[:2]) == counts[:2]
                and protocol.setdefault((side, key[1]), counts[2]) == counts[2],
                f"{key} inconsistent warmup/samples/calls {counts}")
        ns, tail, alloc, peak = map(float, (row[k] for k in VALUES))
        require(0 < ns <= tail < math.inf and 0 <= alloc <= peak < math.inf, f"{key} invalid values")
        if client:
            require(row["exact_faces"] == "true" and 0 <= int(row["misses_min"]) <= int(row["misses_max"]),
                    f"{key} invalid faces or misses")
        else:
            require(re.fullmatch(r"-?\d+,-?\d+,-?\d+", row["anchor"]), f"{key} invalid anchor")
            require(protocol.setdefault(("anchor", key[0]), row["anchor"]) == row["anchor"],
                    f"{key} different GameTest position")
        rows[key] = row
    require(rows.keys() == expected, f"missing {sorted(expected - rows.keys())}")
    return rows


def change(a, b):
    if not a:
        return "0.0%" if not b else "N/A"
    return f"{(b / a - 1) * 100:+.1f}%"


def markdown(groups):
    print("各轮分位数分别取中位数。箭头从基线指向新版，负值表示减少。客户端启用 Fusion 和 Sodium，面校验通过。")
    for side, (base, new) in groups.items():
        print(f"\n### {side} ({len(base)} → {len(new)} 轮)\n")
        headers = ["机器", "指标", "P50 ns", "变化", "P95 ns", "变化", "P50 B", "变化"]
        if side == "client":
            headers.append("misses min–max")
        print("| " + " | ".join(headers) + " |")
        print("|" + "---|" * len(headers))
        for machine in MACHINES:
            for metric in METRICS[side]:
                key = machine, metric
                cells = list(key)
                for field in VALUES[:3]:
                    a, b = (median(float(run[key][field]) for run in group) for group in (base, new))
                    cells.extend([f"{a:,.2f} → {b:,.2f}", change(a, b)])
                if side == "client":
                    cells.append(" → ".join(r[key]["misses_min"] + "–" + r[key]["misses_max"]
                                            for r in (base[0], new[0])))
                print("| " + " | ".join(cells) + " |")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for version in ("base", "new"):
        parser.add_argument(f"--{version}-server", nargs="+", type=Path, required=True)
        parser.add_argument(f"--{version}-client", nargs=1, type=Path, required=True)
    parser.add_argument("--csv", action="store_true", help="raw per-run rows instead of Markdown")
    args = vars(parser.parse_args())
    groups, protocol, raw = {}, {}, []
    seen = set()
    for side in METRICS:
        groups[side] = []
        for version in ("base", "new"):
            paths = args[f"{version}_{side}"]
            runs = []
            for i, path in enumerate(paths, 1):
                resolved = path.resolve()
                if resolved in seen:
                    parser.error(f"duplicate {version} {side} path: {path}")
                seen.add(resolved)
                try:
                    rows = read_run(path, side, protocol)
                except (OSError, ValueError) as exc:
                    parser.error(f"{path}: {exc}")
                runs.append(rows)
                raw.extend(dict(group=version, side=side, run=i, source=str(path), **r) for r in rows.values())
            groups[side].append(runs)
    if args["csv"]:
        writer = csv.DictWriter(sys.stdout, "group side run source machine metric".split()
                                + COUNTS + VALUES + CLIENT + ["anchor"], lineterminator="\n")
        writer.writeheader()
        writer.writerows(raw)
    else:
        markdown(groups)


if __name__ == "__main__":
    main()
