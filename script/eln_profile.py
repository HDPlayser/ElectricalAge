"""Read ELN advanced CSVs from a Minecraft logs directory."""
import argparse
import csv
from collections import defaultdict
from pathlib import Path


def rows(path):
    if path.exists():
        with path.open(encoding="utf-8", newline="") as stream:
            for row in csv.DictReader(stream):
                if None not in row.values():
                    yield row


def report(logs, side, seconds):
    path = logs / f"eln-profile-{side}-advanced.csv"
    latest = max((int(r["epochMs"]) for r in rows(path)), default=0)
    if not latest:
        print(f"{side}: no advanced data")
        return
    windows = {}
    totals = defaultdict(int)
    counts = defaultdict(int)
    peaks = defaultdict(int)
    for r in rows(path):
        epoch = int(r["epochMs"])
        if not latest - seconds * 1000 < epoch <= latest:
            continue
        windows[epoch] = int(r["samples"]), int(r["elapsedNs"])
        key = r["metric"]
        totals[key] += int(r["sum"])
        counts[key] += int(r["count"])
        peaks[key] = max(peaks[key], int(r["max"]))
    n = sum(v[0] for v in windows.values())
    duration = sum(v[1] for v in windows.values()) / 1e9
    print(f"{side} end={latest} {duration:.1f}s {n/duration:.1f}/s "
          f"worst window p99={peaks['p99Ns']/1e6:.2f}ms >50ms={totals['over50ms']}")
    if counts["threadCpuNs"]:
        print(f"Thread CPU {totals['threadCpuNs']/1e7/duration:.1f}% of one core")
    for key in sorted(totals):
        if key.endswith((".drawNs", ".modelLists")) or key in ("p99Ns", "threadCpuNs"):
            continue
        value = totals[key]
        if key == "gpuRenderSpanNs":
            print(f"GPU span {value/counts[key]/1e6:.3f} ms ({counts[key]} results)")
        elif key in ("sectionDraws", "sectionRebuilds", "visibilityPassed", "visibilityRejected"):
            print(f"{key:45} {value/n:8.2f} per frame ({value} total)")
        elif key.endswith("Ns") or key.startswith("mods."):
            print(f"{key:45} {value/n/1e6:8.3f} ms/sample")
        elif counts[key]:
            print(f"{key:45} {value/counts[key]:8.2f} mean ({counts[key]} observations)")
    if side != "client":
        return
    blocks = defaultdict(int)
    for r in rows(logs / "eln-profile-blocks.csv"):
        if int(r["epochMs"]) in windows:
            blocks[(r["family"] + "." + r["id"], r["name"])] += int(r["totalNs"])
    print("ms/frame   shadow   lists/frame  block")
    for (key, name), ns in sorted(blocks.items(), key=lambda item: -item[1])[:15]:
        shadow = totals[key + ".shadow.drawNs"] / n / 1e6
        label = "unknown" if counts[key + ".unknown.drawNs"] else f"{shadow:.3f}"
        lists = sum(totals[key + "." + p + ".modelLists"] for p in ("main", "shadow", "unknown"))
        print(f"{ns/n/1e6:8.3f}  {label:>7}  {lists/n:12.1f}  {key} {name}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("logs", type=Path)
    parser.add_argument("--seconds", type=int, default=30)
    args = parser.parse_args()
    if args.seconds <= 0:
        parser.error("--seconds must be positive")
    for side in ("client", "server"):
        report(args.logs, side, args.seconds)
