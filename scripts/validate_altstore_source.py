#!/usr/bin/env python3
"""Validate the VibeVault AltStore / SideStore source feed schema and URLs."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

from altstore_source import (
    DEFAULT_REPO,
    AltStoreSourceError,
    default_source_path,
    validate_source_file,
)


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Validate docs/altstore-source.json for AltStore and SideStore."
    )
    parser.add_argument(
        "path",
        nargs="?",
        default=str(default_source_path()),
        help="Source JSON path",
    )
    parser.add_argument("--repo", default=DEFAULT_REPO, help="GitHub owner/name")
    parser.add_argument(
        "--live",
        action="store_true",
        help="Download the IPA and icon and verify size, SHA-256, version, and URLs",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    path = Path(args.path)
    try:
        source = validate_source_file(path, repo=args.repo, live=args.live)
    except AltStoreSourceError as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 1

    latest = source["apps"][0]["versions"][0]
    print(f"AltStore source is valid: {path}")
    print(f"downloadURL={latest['downloadURL']}")
    print(f"version={latest['version']} size={latest['size']} sha256={latest['sha256']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
