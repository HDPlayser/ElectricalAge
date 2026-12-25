"""Read or request an Electrical Age network snapshot using only the local filesystem."""
import argparse
import json
import time
from pathlib import Path
from tempfile import NamedTemporaryFile


def sample(folder, coords, timeout):
    request = folder / "request.txt"
    if coords:
        if request.exists():
            raise SystemExit("Previous request pending. Is the server ticking?")
        folder.mkdir(parents=True, exist_ok=True)
        with NamedTemporaryFile(mode="w", dir=folder, delete=False) as tmp:
            tmp.write(" ".join(map(str, coords)))
        Path(tmp.name).rename(request)
        deadline = time.monotonic() + timeout
        while request.exists():
            if time.monotonic() >= deadline:
                raise SystemExit("Timeout. Check the game directory and unpause the server.")
            time.sleep(0.05)
    data = json.loads((folder / "latest.json").read_text(encoding="utf-8"))
    if "error" in data:
        raise SystemExit(data["error"])
    if coords and data["rootDimXYZ"] != coords:
        raise SystemExit("Snapshot belongs to another request")
    return data


def analyze(data):
    motors = []
    transformers = []
    for component in data["components"]:
        if component["type"] == "Transformer" and "balanceW" in component:
            transformers.append({key: component[key] for key in (
                "owner", "voltageV", "currentA", "secondaryVoltageV", "secondaryCurrentA",
                "primaryPowerW", "secondaryPowerW", "balanceW")})
    for device in data["devices"]:
        m = device["motor"]
        if not m:
            continue
        flags = []
        if any(isinstance(v, str) for v in m.values()):
            flags.append("nonfinite")
        elif abs(m["inputA"]) > m["ratedA"] * 1.01:
            flags.append("overcurrent")
        for shaft in data["shafts"]:
            if any(p["device"] == device["id"] for p in shaft["parts"]):
                if isinstance(shaft["radS"], str) or shaft["radS"] > m["ratedRadS"] * 1.01:
                    flags.append("overspeed")
        motors.append(dict(m, position=device["dimXYZ"], flags=flags, temperatureC=device["temperatureC"]))
    return dict(tick=data["tick"], devices=len(data["devices"]), components=len(data["components"]),
                shafts=[{k: v for k, v in s.items() if k != "parts"} for s in data["shafts"]],
                motors=motors, transformers=transformers)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--game", type=Path, default=Path("run/client"))
    parser.add_argument("--at", type=int, nargs=4, metavar=("DIM", "X", "Y", "Z"))
    parser.add_argument("--samples", type=int, default=1)
    parser.add_argument("--timeout", type=float, default=10)
    parser.add_argument("--full", action="store_true")
    args = parser.parse_args()
    for _ in range(args.samples):
        snapshot = sample(args.game / "eln-probes", args.at, args.timeout)
        print(json.dumps(snapshot if args.full else analyze(snapshot)), flush=True)
