"""Print the UDID of an installed iOS simulator for the Make targets."""

import json
import subprocess
import sys


def main():
    requested = sys.argv[1]
    result = subprocess.check_output(
        ["xcrun", "simctl", "list", "devices", "available", "--json"],
        text=True,
    )
    candidates = []
    for runtime, devices in json.loads(result)["devices"].items():
        if not runtime.startswith("com.apple.CoreSimulator.SimRuntime.iOS-"):
            continue
        version = tuple(map(int, runtime.split(".iOS-")[1].split("-")))
        for device in devices:
            if requested and requested not in (device["name"], device["udid"]):
                continue
            candidates.append((version, device))

    if not candidates:
        target = f" matching {requested!r}" if requested else ""
        sys.exit(f"No available iOS simulator{target}. Check Xcode's simulator settings.")

    _, device = max(candidates, key=lambda candidate: (
        candidate[1]["state"] == "Booted",
        candidate[0],
        candidate[1]["name"].startswith("iPhone"),
    ))
    print(device["udid"])


if __name__ == "__main__":
    main()
