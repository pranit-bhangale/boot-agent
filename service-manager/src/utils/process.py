"""Process helpers for Windows and Unix."""

import os
import subprocess
import sys
from typing import Optional


def run_command(
    cmd: list[str] | str,
    cwd: Optional[str] = None,
    env: Optional[dict[str, str]] = None,
    timeout: Optional[int] = None,
    shell: bool = False,
) -> tuple[int, str, str]:
    """Execute a synchronous subprocess and capture stdout/stderr safely."""
    proc = subprocess.Popen(
        cmd,
        cwd=cwd,
        env=env,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        encoding="utf-8",
        errors="replace",
        shell=shell,
    )
    try:
        stdout, stderr = proc.communicate(timeout=timeout)
        return proc.returncode, stdout, stderr
    except subprocess.TimeoutExpired:
        proc.kill()
        stdout, stderr = proc.communicate()
        return -1, stdout, stderr + "\nProcess timed out."


def kill_process_tree(pid: int) -> bool:
    """Forcefully kill a process and all its child processes cross-platform."""
    if pid <= 4:
        return False

    if sys.platform.startswith("win"):
        try:
            # taskkill /PID <pid> /T (tree) /F (force)
            res = subprocess.run(
                ["taskkill.exe", "/PID", str(pid), "/T", "/F"],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                check=False,
            )
            return res.returncode == 0
        except Exception:
            return False
    else:
        try:
            import signal
            # Kill process group
            pgid = os.getpgid(pid)
            os.killpg(pgid, signal.SIGTERM)
            return True
        except ProcessLookupError:
            return True
        except Exception:
            try:
                os.kill(pid, 9)
                return True
            except Exception:
                return False


def is_pid_alive(pid: int) -> bool:
    """Check if process with given PID is currently active."""
    if not pid or pid <= 4:
        return False

    if sys.platform.startswith("win"):
        try:
            import ctypes
            kernel32 = ctypes.windll.kernel32
            handle = kernel32.OpenProcess(0x1000, False, pid)  # PROCESS_QUERY_LIMITED_INFORMATION
            if not handle:
                return False
            exit_code = ctypes.c_ulong()
            success = kernel32.GetExitCodeProcess(handle, ctypes.byref(exit_code))
            kernel32.CloseHandle(handle)
            return bool(success and exit_code.value == 259)  # STILL_ACTIVE = 259
        except Exception:
            return False
    else:
        try:
            os.kill(pid, 0)
            return True
        except (ProcessLookupError, PermissionError):
            return False
