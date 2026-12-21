#!/usr/bin/env python3
"""Generate the in-app compatibility inventory from the V5 feature matrix."""

import argparse
import json
import re
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "docs" / "FEATURE_MATRIX.md"
DESTINATION = ROOT / "android" / "app" / "src" / "main" / "assets" / "feature_matrix.json"


def clean(value: str) -> str:
    value = re.sub(r"`([^`]*)`", r"\1", value.strip())
    value = re.sub(r"\s+", " ", value)
    return value


def parse_matrix() -> list[dict[str, str]]:
    rows: list[dict[str, str]] = []
    for line in SOURCE.read_text(encoding="utf-8").splitlines():
        if not line.startswith("| ") or re.match(r"\|\s*ID\s*\|", line):
            continue
        cells = [cell.strip() for cell in line.strip().strip("|").split("|")]
        if len(cells) != 7 or not re.fullmatch(r"[A-Z]+\d{2}", cells[0]):
            continue
        status = re.search(r"`([A-Z_]+)`", cells[2])
        feature_id = cells[0]
        title = re.sub(r"^`[A-Z]+\d{2}`\s*", "", cells[1])
        rows.append({
            "id": feature_id,
            "title": clean(title),
            "status": status.group(1) if status else "NOT_TESTED",
            "scope": clean(cells[3]),
            "requirements": clean(cells[4]),
            "limitation": clean(cells[5]),
            "evidence": clean(cells[6]),
        })
    ids = [row["id"] for row in rows]
    if len(rows) != 83 or len(set(ids)) != len(ids):
        raise SystemExit(f"Expected 83 unique V5 rows, parsed {len(rows)}")
    return rows


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true", help="fail if the checked-in app asset is stale")
    args = parser.parse_args()
    generated = json.dumps(parse_matrix(), ensure_ascii=False, indent=2) + "\n"
    if args.check:
        if not DESTINATION.exists() or DESTINATION.read_text(encoding="utf-8") != generated:
            raise SystemExit("App feature inventory is stale. Run scripts/generate_feature_inventory.py")
        print("Feature inventory: 83 V5 rows match the app asset")
    else:
        DESTINATION.parent.mkdir(parents=True, exist_ok=True)
        DESTINATION.write_text(generated, encoding="utf-8")
        print(f"Wrote {len(parse_matrix())} feature rows to {DESTINATION}")


if __name__ == "__main__":
    main()
