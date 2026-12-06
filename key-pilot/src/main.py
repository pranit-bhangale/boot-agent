#!/usr/bin/env python3
"""Compatibility entry point forwarding to cli.main."""

import sys
from pathlib import Path

_src_dir = str(Path(__file__).parent.resolve())
if _src_dir not in sys.path:
    sys.path.insert(0, _src_dir)

from cli import main

if __name__ == "__main__":
    sys.exit(main())
