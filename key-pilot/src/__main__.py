"""Module entry point for python -m key_pilot."""

import sys
from pathlib import Path

# Ensure this package's src directory is prioritized in sys.path
_src_dir = str(Path(__file__).parent.resolve())
sys.path = [
    p for p in sys.path
    if not p.lower().endswith((
        "compose-pilot\\src", "compose-pilot/src",
        "service-manager\\src", "service-manager/src",
    ))
]
if _src_dir in sys.path:
    sys.path.remove(_src_dir)
sys.path.insert(0, _src_dir)

# Ensure Windows console uses UTF-8 code page (65001)
if sys.platform == "win32":
    try:
        import ctypes
        ctypes.windll.kernel32.SetConsoleOutputCP(65001)
        ctypes.windll.kernel32.SetConsoleCP(65001)
    except Exception:
        pass
    for _stream in (sys.stdout, sys.stderr, sys.stdin):
        if hasattr(_stream, "reconfigure"):
            try:
                _stream.reconfigure(encoding="utf-8", errors="replace")
            except Exception:
                pass

from cli import main

if __name__ == "__main__":
    sys.exit(main())
