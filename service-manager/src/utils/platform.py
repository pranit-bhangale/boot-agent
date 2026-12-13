"""Terminal platform utilities: color capability detection and dimensions."""

import os
import shutil
import sys


def supports_color() -> bool:
    """Detect if the active standard output terminal supports ANSI color escape sequences."""
    # Explicit NO_COLOR standard (https://no-color.org/)
    if "NO_COLOR" in os.environ:
        return False

    # Explicit FORCE_COLOR override
    if "FORCE_COLOR" in os.environ and os.environ["FORCE_COLOR"] not in ("0", "false"):
        return True

    # Non-TTY output (e.g. redirected to a file or piped)
    if not hasattr(sys.stdout, "isatty") or not sys.stdout.isatty():
        return False

    # Windows Console check
    if sys.platform.startswith("win"):
        # Modern Windows Terminal or ConEmu / ANSICON
        if any(key in os.environ for key in ("WT_SESSION", "ANSICON", "ConEmuANSI", "TERM_PROGRAM")):
            return True
        # Windows 10+ virtual terminal processing
        try:
            import ctypes
            kernel32 = ctypes.windll.kernel32
            handle = kernel32.GetStdHandle(-11)  # STD_OUTPUT_HANDLE
            mode = ctypes.c_ulong()
            if kernel32.GetConsoleMode(handle, ctypes.byref(mode)):
                # ENABLE_VIRTUAL_TERMINAL_PROCESSING is 0x0004
                return (mode.value & 0x0004) != 0 or bool(kernel32.SetConsoleMode(handle, mode.value | 0x0004))
        except Exception:
            return True
        return True

    # POSIX TERM check
    term = os.environ.get("TERM", "").lower()
    if term in ("dumb", ""):
        return False

    return True


def get_terminal_width(default: int = 100) -> int:
    """Return current terminal column width safely."""
    try:
        cols, _ = shutil.get_terminal_size((default, 24))
        return max(40, cols)
    except Exception:
        return default
