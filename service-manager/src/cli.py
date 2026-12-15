"""Command-line interface, contextual argument parsing, and command dispatch."""

import argparse
import logging
import sys
from pathlib import Path
from typing import Optional, Sequence

# Ensure this package's src directory is prioritized in sys.path
_src_dir = str(Path(__file__).parent.resolve())
sys.path = [p for p in sys.path if not p.lower().endswith(("compose-pilot\\src", "compose-pilot/src"))]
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

from rich.markup import escape as rich_escape

from config import build_project_config
from constants import DEFAULT_COOLDOWN, DEFAULT_INTERVAL, DEFAULT_MAX_WAIT
from core.controller import LifecycleController
from exceptions import (
    ConfigError,
    HealthCheckTimeoutError,
    ProcessCancelledError,
    ServiceManagerError,
    ServiceNotFoundError,
)
from ui.console import PilotConsole
from ui.dashboard import launch_dashboard
from ui.interactive_start import run_interactive_deployment
from ui.logs import stream_live_logs
from ui.prompts import prompt_stop_scope
from ui.tables import (
    render_config_table,
    render_endpoints_table,
    render_health_table,
)
from utils.logger import get_logger, setup_logging


def create_parser() -> argparse.ArgumentParser:
    """Construct command-line argument parser."""
    parser = argparse.ArgumentParser(
        prog="service-manager",
        description="Production Sequential Service Controller with health barriers, live TUI, and reverse stop.",
        add_help=False,
    )

    parser.add_argument(
        "-f", "--file",
        dest="config_file",
        help="Specify an alternate service configuration file (default: service.yaml)",
    )
    parser.add_argument(
        "-p", "--project-name",
        dest="project_name",
        help="Specify an alternate project name",
    )
    parser.add_argument(
        "--delay",
        type=int,
        dest="delay",
        help=f"Cooldown seconds between consecutive service starts (default: {DEFAULT_COOLDOWN}s)",
    )
    parser.add_argument(
        "--max-wait",
        type=int,
        default=DEFAULT_MAX_WAIT,
        help=f"Max seconds to wait for service health (default: {DEFAULT_MAX_WAIT}s)",
    )
    parser.add_argument(
        "--interval",
        type=int,
        default=DEFAULT_INTERVAL,
        help=f"Polling interval for health check (default: {DEFAULT_INTERVAL}s)",
    )
    parser.add_argument(
        "--no-color",
        action="store_true",
        help="Disable ANSI color codes and emojis (auto-detected in non-TTY)",
    )
    parser.add_argument(
        "-v", "--verbose",
        action="store_true",
        help="Enable verbose output and logging",
    )
    parser.add_argument(
        "--debug",
        action="store_true",
        help="Enable detailed debug logging to console and disk",
    )
    parser.add_argument(
        "-h", "--help",
        action="store_true",
        help="Show help message and exit",
    )

    return parser


def parse_contextual_args(raw_argv: Sequence[str]) -> tuple[argparse.Namespace, list[str]]:
    """Handle flags both before and after subcommands (matching Compose-Pilot behavior)."""
    preprocessed: list[str] = []
    i = 0
    detected_command: Optional[str] = None
    positional_args: list[str] = []

    while i < len(raw_argv):
        arg = raw_argv[i]
        if not arg.startswith("-"):
            if detected_command is None:
                detected_command = arg
            else:
                positional_args.append(arg)
            preprocessed.append(arg)
            i += 1
            continue

        if arg == "-f" and detected_command in ("stop", "clean"):
            preprocessed.append("--force")
            i += 1
            continue

        preprocessed.append(arg)
        i += 1

    parser = create_parser()
    parsed, unknown = parser.parse_known_args(preprocessed)

    command = None
    extra: list[str] = []

    for item in unknown:
        if not item.startswith("-") and command is None:
            command = item
        else:
            extra.append(item)

    parsed.command = command
    return parsed, extra


def print_usage(console: PilotConsole, controller: Optional[LifecycleController] = None) -> None:
    """Print comprehensive usage guide matching Compose-Pilot interface with discovered services."""
    proj_name = controller.config.project_name if controller else "service-manager"

    console.print()
    if console.color_enabled:
        console.print(f"[bold]Production Sequential Service Controller [{rich_escape(proj_name)}][/bold]")
        console.print("Usage: service-manager [OPTIONS] [COMMAND] [ARGS...]\n", markup=False)
        console.print("[info]Global Options:[/info]")
    else:
        console.print(f"Production Sequential Service Controller [{proj_name}]", markup=False)
        console.print("Usage: service-manager [OPTIONS] [COMMAND] [ARGS...]\n", markup=False)
        console.print("Global Options:", markup=False)

    global_opts = [
        ("-f, --file <file>", "Specify alternate service file (default: service.yaml)"),
        ("-p, --project-name <name>", "Specify alternate project name"),
        ("    --delay <seconds>", "Cooldown seconds between consecutive service starts (default: 10s)"),
        ("    --max-wait <seconds>", "Max seconds to wait for service health (default: 90s)"),
        ("    --interval <seconds>", "Polling interval for health checks (default: 2s)"),
        ("    --no-color", "Disable ANSI color codes and emojis"),
    ]

    for opt, desc in global_opts:
        console.print(f"  {opt:<28} {desc}", markup=False)

    console.print()
    if console.color_enabled:
        console.print("[info]Lifecycle Commands:[/info]")
    else:
        console.print("Lifecycle Commands:", markup=False)

    commands = [
        ("start [service]", "Start all services in YAML order or a specific service (live TUI)"),
        ("stop [service]", "Stop all services in reverse order or a specific service"),
        ("stop [service] -f", "Force stop without interactive confirmation"),
        ("restart [service]", "Restart all services or a specific service"),
        ("status, ps", "Show service status, PIDs, health checks, and active endpoints"),
        ("logs, live-logs [svc] [n]", "Follow live logs (interactive picker if svc omitted, n=lines)"),
        ("config, validate", "Validate and display resolved services from service.yaml"),
        ("ui, dashboard, tui", "Launch full-terminal real-time interactive dashboard"),
        ("help", "Show this help message"),
    ]

    for cmd, desc in commands:
        console.print(f"  {cmd:<28} {desc}", markup=False)

    console.print()

    if controller:
        try:
            services = controller.config.services
            if services:
                if console.color_enabled:
                    console.print("[info]Configured Services in Sequence (1 -> N):[/info]")
                else:
                    console.print("Configured Services in Sequence (1 -> N):", markup=False)
                for idx, s in enumerate(services, 1):
                    port_str = f"(port: {s.port})" if s.port > 0 else "(no port)"
                    console.print(f"  {idx}. {s.name:<22} {port_str}", markup=False)
                console.print()
        except Exception:
            pass


def main(argv: Optional[Sequence[str]] = None) -> int:
    """CLI entry point and command router."""
    if argv is None:
        argv = sys.argv[1:]

    parsed, extra_args = parse_contextual_args(argv)

    command = parsed.command
    if not command or command in ("help", "--help", "-h"):
        if parsed.help or not command or command in ("help", "--help", "-h"):
            command = "help"
        else:
            command = "start"
    elif parsed.help:
        if command in ("start", "stop", "restart", "logs", "live-logs", "status", "ps"):
            if "--help" not in extra_args and "-h" not in extra_args:
                extra_args.append("--help")
        else:
            command = "help"

    console = PilotConsole(no_color=parsed.no_color)

    # Show help immediately without failing if configuration file is not present
    if command == "help":
        controller = None
        try:
            config = build_project_config(
                cli_file=parsed.config_file,
                cli_project_name=parsed.project_name,
                delay=parsed.delay,
                max_wait=parsed.max_wait,
                interval=parsed.interval,
                no_color=parsed.no_color,
            )
            controller = LifecycleController(config)
        except Exception:
            pass
        print_usage(console, controller)
        return 0

    # Build Project Configuration
    try:
        config = build_project_config(
            cli_file=parsed.config_file,
            cli_project_name=parsed.project_name,
            delay=parsed.delay,
            max_wait=parsed.max_wait,
            interval=parsed.interval,
            no_color=parsed.no_color,
        )
    except ConfigError as e:
        console.error(str(e))
        return 1

    # Initialize Python Logger
    log_level = logging.DEBUG if parsed.debug else (logging.INFO if parsed.verbose else logging.INFO)
    logger = setup_logging(
        log_file=config.logs_dir / "service-manager.log",
        level=log_level,
        console_output=parsed.debug,
        app_name="service-manager",
    )
    logger.debug("Active configuration loaded: project=%s, services=%d", config.project_name, len(config.services))
    logger.info("Executing command '%s' with args: %s", command, extra_args)

    controller = LifecycleController(config)

    if command == "help":
        print_usage(console, controller)
        return 0

    try:
        if command == "start":
            target_svc = None
            for a in extra_args:
                if not a.startswith("-") and target_svc is None:
                    target_svc = a

            if target_svc:
                controller.get_service_or_raise(target_svc)

            return run_interactive_deployment(
                config,
                controller,
                target_services=[target_svc] if target_svc else None,
            )

        elif command == "stop":
            target_svc = None
            force = any(a in ("-f", "--force", "force", "-y", "--yes") for a in extra_args)

            for a in extra_args:
                if not a.startswith("-") and target_svc is None:
                    target_svc = a

            if target_svc:
                controller.get_service_or_raise(target_svc)
                console.major_section(f"🛑 Stopping Service: {target_svc}")
                controller.stop_service(target_svc)
                console.print()
                console.success(f"Service '{target_svc}' stopped successfully")
                return 0

            # Stopping all services
            if not force and sys.stdin.isatty():
                action = prompt_stop_scope(console, config.project_name)
                if action == "cancel":
                    console.print()
                    console.warning("Stop operation cancelled.")
                    return 0
                elif action == "logs":
                    console.major_section(f"🛑 Stopping [{config.project_name}] & Purging Logs")
                    controller.stop_all()
                    controller.process_manager.clean_logs()
                    console.print()
                    console.success("All service processes stopped and log files purged.")
                    return 0

            console.major_section(f"🛑 Stopping All Services [{config.project_name}]")
            controller.stop_all()
            console.print()
            console.success("All service processes stopped successfully (reverse teardown complete).")
            return 0

        elif command == "restart":
            target_svc = extra_args[0] if extra_args and not extra_args[0].startswith("-") else None
            if target_svc:
                controller.get_service_or_raise(target_svc)
                console.major_section(f"🔄 Restarting Service: {target_svc}")
                controller.stop_service(target_svc)
                return run_interactive_deployment(config, controller, target_services=[target_svc])
            else:
                console.major_section(f"🔄 Restarting All Services [{config.project_name}]")
                controller.stop_all()
                return run_interactive_deployment(config, controller)

        elif command in ("status", "ps"):
            console.major_section(f"📊 Status [{config.project_name}]")
            health_map = controller.get_status()
            render_health_table(console, health_map, config.services)
            render_endpoints_table(console, config.project_name, config.endpoints)
            return 0

        elif command in ("logs", "live-logs", "live_logs"):
            if any(a in ("-h", "--help", "help") for a in extra_args):
                console.print("\nUsage: service-manager logs [service] [lines] [--save]\n", markup=False)
                return 0

            target_svc = None
            lines = 100
            save_flag = False

            for arg in extra_args:
                if arg in ("--save", "-s"):
                    save_flag = True
                elif arg.isdigit():
                    lines = int(arg)
                elif not arg.startswith("-") and not target_svc:
                    target_svc = arg

            stream_live_logs(
                config=config,
                controller=controller,
                console=console,
                service=target_svc,
                tail_lines=lines,
                save_to_file=save_flag,
            )
            return 0

        elif command in ("config", "validate"):
            console.major_section("📋 Resolved Services & Execution Sequence")
            render_config_table(console, config)
            render_endpoints_table(console, config.project_name, config.endpoints)
            return 0

        elif command in ("ui", "dashboard", "tui"):
            launch_dashboard(config, controller)
            return 0

        else:
            console.error(f"Unknown command: {command}")
            print_usage(console, controller)
            return 1

    except HealthCheckTimeoutError as e:
        console.print()
        console.error(f"Service failed health check: {e.service_name}\n")
        diag = controller.get_diagnostic_logs_for(e.service_name, lines=25)
        console.minor_section(f"🔍 Recent logs for {e.service_name} (last 25 lines):")
        console.print(diag)
        console.print()
        console.print("To follow live logs:")
        console.print(f"[cyan]service-manager logs {e.service_name}[/cyan]\n")
        return 1

    except ServiceManagerError as e:
        console.error(e.message)
        return e.exit_code

    except ProcessCancelledError:
        console.print("\n[dim]Operation cancelled by user.[/dim]")
        return 130

    except KeyboardInterrupt:
        console.print("\n[dim]Interrupted by user.[/dim]")
        return 130

    return 0


if __name__ == "__main__":
    sys.exit(main())
