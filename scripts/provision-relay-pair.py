#!/usr/bin/env python3
"""Create out-of-band local relay credentials after an already trusted WatchLink pair."""

from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path

from relay.durable_server import DurableRelayStore


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database", required=True, help="path to the durable relay SQLite database")
    parser.add_argument("--peer-id", required=True)
    parser.add_argument("--galaxy-id", default="galaxy")
    parser.add_argument("--watch-id", default="watch")
    parser.add_argument("--output", required=True, help="new file for one-time credentials, mode 0600")
    args = parser.parse_args()
    output = Path(args.output).expanduser()
    try:
        descriptor = os.open(output, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    except FileExistsError:
        print("credential output already exists; choose a new path", file=sys.stderr)
        return 2
    try:
        store = DurableRelayStore(args.database)
        tokens = store.provision_pair(args.peer_id, [args.galaxy_id, args.watch_id])
        payload = {
            "peer_id": args.peer_id,
            "devices": {
                args.galaxy_id: {"device_id": args.galaxy_id, "bearer_token": tokens[args.galaxy_id]},
                args.watch_id: {"device_id": args.watch_id, "bearer_token": tokens[args.watch_id]},
            },
        }
        with os.fdopen(descriptor, "w", encoding="utf-8") as stream:
            json.dump(payload, stream, indent=2)
            stream.write("\n")
        print(f"Created one-time relay credentials at {output} (0600). Do not commit, upload or send the file.")
        return 0
    except Exception as error:
        try:
            output.unlink()
        except OSError:
            pass
        print(f"relay provisioning failed ({error.__class__.__name__})", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
