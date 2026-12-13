"""Live log follower with dual streaming and interactive service picker."""

import datetime
import os
import sys
import threading
import time
from pathlib import Path
from typing import Optional

from core.controller import LifecycleController
from exceptions import ServiceNotFoundError
from models import ProjectConfig
from ui.console import PilotConsole
from ui.prompts import prompt_service_selection

# Predefined colors for multi-service log prefixing
SERVICE_COLORS = [
    "cyan", "magenta", "yellow", "green", "blue", "bright_cyan", "bright_magenta", "bright_yellow", "bright_green"
]


def stream_single_service_log(
    log_file: Path,
    service_name: str,
    tail_lines: int = 100,
    save_file: Optional[Path] = None,
) -> None:
    """Follow and stream a single service log file in real-time."""
    if not log_file.is_file():
        # Wait a moment for file creation if just started
        for _ in range(10):
            if log_file.is_file():
                break
            time.sleep(0.5)

    if not log_file.is_file():
        sys.stdout.write(f"(Log file not created yet: {log_file})\n")
        sys.stdout.flush()
        return

    save_fp = open(save_file, "a", encoding="utf-8") if save_file else None

    try:
        with open(log_file, "r", encoding="utf-8", errors="replace") as f:
            # Seek to end minus tail lines
            lines = f.readlines()
            for line in lines[-tail_lines:]:
                sys.stdout.write(line)
                if save_fp:
                    save_fp.write(line)
            sys.stdout.flush()
            if save_fp:
                save_fp.flush()

            # Follow mode
            while True:
                line = f.readline()
                if line:
                    sys.stdout.write(line)
                    sys.stdout.flush()
                    if save_fp:
                        save_fp.write(line)
                        save_fp.flush()
                else:
                    time.sleep(0.1)
    except (KeyboardInterrupt, EOFError):
        pass
    finally:
        if save_fp:
            save_fp.close()


def stream_multi_service_logs(
    config: ProjectConfig,
    tail_lines: int = 30,
    save_file: Optional[Path] = None,
) -> None:
    """Interleave live log lines from all defined services with color badges."""
    stop_event = threading.Event()
    save_fp = open(save_file, "a", encoding="utf-8") if save_file else None
    print_lock = threading.Lock()

    def tail_worker(svc_name: str, color: str) -> None:
        log_file = config.logs_dir / f"{svc_name}.log"
        last_pos = 0

        # Wait for file to exist
        while not stop_event.is_set() and not log_file.is_file():
            time.sleep(0.5)

        if not log_file.is_file():
            return

        try:
            with open(log_file, "r", encoding="utf-8", errors="replace") as f:
                # Read initial tail
                lines = f.readlines()
                for line in lines[-tail_lines:]:
                    with print_lock:
                        sys.stdout.write(f"\033[36m[{svc_name}]\033[0m {line}")
                        sys.stdout.flush()
                        if save_fp:
                            save_fp.write(f"[{svc_name}] {line}")
                last_pos = f.tell()

                while not stop_event.is_set():
                    line = f.readline()
                    if line:
                        with print_lock:
                            sys.stdout.write(f"\033[36m[{svc_name}]\033[0m {line}")
                            sys.stdout.flush()
                            if save_fp:
                                save_fp.write(f"[{svc_name}] {line}")
                                save_fp.flush()
                    else:
                        time.sleep(0.15)
        except Exception:
            pass

    threads: list[threading.Thread] = []
    for idx, svc in enumerate(config.services):
        c = SERVICE_COLORS[idx % len(SERVICE_COLORS)]
        t = threading.Thread(target=tail_worker, args=(svc.name, c), daemon=True)
        t.start()
        threads.append(t)

    try:
        while True:
            time.sleep(0.5)
    except (KeyboardInterrupt, EOFError):
        stop_event.set()
    finally:
        stop_event.set()
        if save_fp:
            save_fp.close()


def stream_live_logs(
    config: ProjectConfig,
    controller: LifecycleController,
    console: PilotConsole,
    service: Optional[str] = None,
    tail_lines: int = 100,
    save_to_file: bool = False,
) -> None:
    """Stream live logs for a specific service or all services."""
    all_service_names = config.service_names

    # If no service given and running in interactive TTY, prompt user
    if not service and sys.stdin.isatty():
        chosen = prompt_service_selection(console, all_service_names)
        service = chosen or None

    if service:
        if service not in all_service_names:
            raise ServiceNotFoundError(service, all_service_names)

    config.logs_dir.mkdir(parents=True, exist_ok=True)

    save_path: Optional[Path] = None
    if save_to_file:
        file_name = f"{service}.stream.log" if service else "all_services.stream.log"
        save_path = config.logs_dir / file_name

    if service:
        console.major_section(f"📜 Live Logs: {service}")
        console.info(f"Streaming live logs for '{service}' (Press Ctrl+C to stop)...")
    else:
        console.major_section("📜 Live Logs: All Services")
        console.info("Streaming interleaved logs for all services (Press Ctrl+C to stop)...")

    if save_path:
        console.success(f"Also mirroring logs to: {save_path}")

    console.print()

    if service:
        log_file = config.logs_dir / f"{service}.log"
        stream_single_service_log(log_file, service, tail_lines=tail_lines, save_file=save_path)
    else:
        stream_multi_service_logs(config, tail_lines=min(25, tail_lines), save_file=save_path)
