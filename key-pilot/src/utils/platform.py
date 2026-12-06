"""Platform compatibility, permissions, and terminal capability detection."""

import os
import shutil
import stat
import sys
from pathlib import Path


def is_windows() -> bool:
    """Return True if running on a Windows platform."""
    return sys.platform.startswith("win") or os.name == "nt"


def supports_color() -> bool:
    """Detect if the active standard output terminal supports ANSI color escape sequences."""
    if "NO_COLOR" in os.environ:
        return False

    if "FORCE_COLOR" in os.environ and os.environ["FORCE_COLOR"] not in ("0", "false"):
        return True

    if not hasattr(sys.stdout, "isatty") or not sys.stdout.isatty():
        return False

    if sys.platform.startswith("win"):
        if any(key in os.environ for key in ("WT_SESSION", "ANSICON", "ConEmuANSI", "TERM_PROGRAM")):
            return True
        try:
            import ctypes
            kernel32 = ctypes.windll.kernel32
            handle = kernel32.GetStdHandle(-11)  # STD_OUTPUT_HANDLE
            mode = ctypes.c_ulong()
            if kernel32.GetConsoleMode(handle, ctypes.byref(mode)):
                return (mode.value & 0x0004) != 0 or bool(kernel32.SetConsoleMode(handle, mode.value | 0x0004))
        except Exception:
            return True
        return True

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


def set_private_key_permissions(path: Path) -> str:
    """Restrict private key file permissions (0600 on POSIX) and return permission label."""
    try:
        os.chmod(path, 0o600)
    except Exception:
        pass
    return format_permissions(path)


def format_permissions(path: Path) -> str:
    """Return human-readable file permission mode string."""
    if not path.exists():
        return "-"
    try:
        mode = stat.S_IMODE(path.stat().st_mode)
        if is_windows():
            readonly = not bool(mode & stat.S_IWUSR)
            return "ro" if readonly else f"{oct(mode)[2:]}"
        return oct(mode)[2:].zfill(3)
    except Exception:
        return "-"
