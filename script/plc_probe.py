"""Local Advanced PLC editor bridge. Run from the repository root."""
import argparse
import json
import os
import time
import uuid
from pathlib import Path
from tempfile import NamedTemporaryFile


def request(folder, action, **payload):
    folder.mkdir(parents=True, exist_ok=True)
    inbox = folder / "plc-request.json"
    token = uuid.uuid4().hex
    with NamedTemporaryFile(mode="w", dir=folder, delete=False) as tmp:
        json.dump(dict(payload, id=token, action=action), tmp)
    try:
        # Atomic publication without replacing another editor's pending request.
        if os.name == "nt":
            os.rename(tmp.name, inbox)
        else:
            os.link(tmp.name, inbox)
    except FileExistsError:
        raise SystemExit("PLC request pending. Check the game directory and server ticks.")
    finally:
        Path(tmp.name).unlink(missing_ok=True)
    deadline = time.monotonic() + 10
    while inbox.exists():
        if time.monotonic() > deadline:
            raise SystemExit("Timeout. Request may still execute. Read the PLC before retrying.")
        time.sleep(0.05)
    result = json.loads((folder / "plc-response.json").read_text(encoding="utf-8"))
    if result.pop("id", None) != token:
        raise SystemExit("Another client replaced the response. Read again.")
    if "error" in result:
        raise SystemExit(json.dumps(result))
    return result


def save(path, data):
    with NamedTemporaryFile(mode="w", encoding="utf-8", dir=path.parent, delete=False) as tmp:
        json.dump(data, tmp, indent=2, ensure_ascii=False)
    os.replace(tmp.name, path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--game", type=Path, default=Path("run/client"))
    commands = parser.add_subparsers(dest="action", required=True)
    commands.add_parser("list")
    for action in ("read", "checkout", "check", "apply"):
        cmd = commands.add_parser(action)
        if action in ("read", "checkout"):
            cmd.add_argument("at", nargs=4, type=int, metavar="coordinate")
            cmd.add_argument("side", type=str.upper, choices=["XN", "XP", "YN", "YP", "ZN", "ZP"])
        if action != "read":
            cmd.add_argument("file", type=Path)
        if action == "apply":
            cmd.add_argument("--allow-empty", action="store_true")
    args = parser.parse_args()
    folder = args.game / "eln-probes"
    if args.action == "list":
        result = request(folder, "list")
    elif args.action == "read":
        result = request(folder, "read", at=args.at, side=args.side)
    else:
        path = args.file
        metadata = Path(str(path) + ".plc.json")
        if args.action == "checkout":
            if path.exists() or metadata.exists():
                raise SystemExit("Choose a new file to preserve existing edits.")
            result = request(folder, "read", at=args.at, side=args.side)
            with path.open("x", encoding="utf-8", newline="") as out:
                out.write(result["source"])
            save(metadata, result)
        else:
            base = json.loads(metadata.read_text(encoding="utf-8"))
            target = {key: base[key] for key in ("at", "side", "revision")}
            text = path.read_text(encoding="utf-8-sig")
            if args.action == "apply":
                if not text.strip() and not args.allow_empty:
                    raise SystemExit("Empty program stops the PLC. Use --allow-empty to confirm.")
                backup = Path(str(path) + "." + base["revision"] + ".bak.json")
                save(backup, base)
            result = request(folder, args.action, source=text, **target)
            if args.action == "apply":
                fresh = request(folder, "read", at=base["at"], side=base["side"])
                if fresh["revision"] != result["revision"] or fresh["source"] != text:
                    raise SystemExit("Program changed after apply. Check the live PLC.")
                save(metadata, fresh)
                result["backup"] = str(backup)
                result["verified"] = True
    print(json.dumps(result, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
