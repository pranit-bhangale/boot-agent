"""Command-line interface, contextual argument parsing, and command dispatch."""

import argparse
import logging
import sys
from pathlib import Path
from typing import Optional, Sequence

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

from rich.markup import escape as rich_escape

from config import build_key_config, save_config
from constants import DEFAULT_BITS, DEFAULT_COPY_DEST, DEFAULT_KEY_DIR
from core.controller import KeyLifecycleController
from exceptions import ConfigurationError, KeyPilotError, ProcessCancelledError
from models import KeyScope
from ui.console import PilotConsole
from ui.dashboard import launch_dashboard
from ui.interactive_generate import run_interactive_generation
from ui.prompts import (
    prompt_copy_dest,
    prompt_key_scope,
    prompt_overwrite_confirmation,
    prompt_remove_confirmation,
    prompt_settings_interactive,
)
from ui.tables import render_config_table, render_status_table, render_validation_table
from utils.logger import setup_logging


def create_parser() -> argparse.ArgumentParser:
    """Construct command-line argument parser."""
    parser = argparse.ArgumentParser(
        prog="key-pilot",
        description="Production RSA Key Lifecycle Controller with OpenSSL generation, validation, Rich CLI, and TUI.",
        add_help=False,
    )

    parser.add_argument(
        "--path", "--dir", "--key-dir",
        dest="key_dir",
        help=f"Target folder for RSA keys (default: {DEFAULT_KEY_DIR})",
    )
    parser.add_argument(
        "-b", "--bits",
        dest="bits",
        help=f"RSA key size in bits (default: {DEFAULT_BITS})",
    )
    parser.add_argument(
        "--private",
        dest="private_name",
        help="Private key filename (default: private_key.pem)",
    )
    parser.add_argument(
        "--public",
        dest="public_name",
        help="Public key filename (default: public_key.pem)",
    )
    parser.add_argument(
        "-d", "--dest",
        dest="dest_dir",
        help=f"Destination folder for copy command (default: {DEFAULT_COPY_DEST})",
    )
    parser.add_argument(
        "-p", "--project-name",
        dest="project_name",
        help="Specify an alternate project name",
    )
    parser.add_argument(
        "--config",
        dest="config_file",
        help="Specify an alternate JSON settings file (default: .key-pilot.json if present)",
    )
    parser.add_argument(
        "-f", "--force", "-y", "--yes",
        dest="force",
        action="store_true",
        help="Skip interactive confirmation prompts (overwrite / remove)",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Preview key operations without modifying files",
    )
    parser.add_argument(
        "--save",
        action="store_true",
        help="Persist settings to .key-pilot.json",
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
    """Allow global and action flags both before and after subcommands."""
    parser = create_parser()
    parsed, unknown = parser.parse_known_args(list(raw_argv))

    command: Optional[str] = None
    extra: list[str] = []

    for item in unknown:
        if not item.startswith("-") and command is None:
            command = item
        else:
            extra.append(item)

    parsed.command = command
    return parsed, extra


def print_usage(console: PilotConsole, controller: Optional[KeyLifecycleController] = None) -> None:
    """Print comprehensive usage guide matching Compose-Pilot and Service-Manager."""
    proj_name = controller.config.project_name if controller else "key-pilot"

    console.print()
    if console.color_enabled:
        console.print(f"[bold]Production RSA Key Lifecycle Controller [{rich_escape(proj_name)}][/bold]")
        console.print("Usage: key-pilot [OPTIONS] [COMMAND] [ARGS...]\n", markup=False)
        console.print("[info]Global Options:[/info]")
    else:
        console.print(f"Production RSA Key Lifecycle Controller [{proj_name}]", markup=False)
        console.print("Usage: key-pilot [OPTIONS] [COMMAND] [ARGS...]\n", markup=False)
        console.print("Global Options:", markup=False)

    global_opts = [
        ("    --path <dir>", f"Target RSA key directory (default: {DEFAULT_KEY_DIR})"),
        ("-b, --bits <size>", f"RSA key bit length (default: {DEFAULT_BITS}, min: 512)"),
        ("    --private <filename>", "Private key filename (default: private_key.pem)"),
        ("    --public <filename>", "Public key filename (default: public_key.pem)"),
        ("-d, --dest <dir>", f"Copy destination directory (default: {DEFAULT_COPY_DEST})"),
        ("-p, --project-name <name>", "Specify an alternate project name"),
        ("-f, --force", "Skip confirmation prompts for overwrite or removal"),
        ("    --dry-run", "Preview operations without modifying key files"),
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
        ("generate [--force]", "Generate RSA key pair with live progress UI & validate"),
        ("validate, verify", "Cryptographically validate private/public key modulus match"),
        ("copy [both|private|public]", "Copy key(s) safely to destination folder (-d <dest>)"),
        ("remove [both|private|public]", "Remove key(s) with safety confirmation (-f to skip)"),
        ("status, ps", "Show key file metadata, permissions, bits, and fingerprints"),
        ("pick <both|private|public>", "Display resolved key file path(s) for selection scope"),
        ("config, settings [--save]", "Inspect or interactively update Key-Pilot configuration"),
        ("ui, dashboard, tui", "Launch full-terminal real-time interactive dashboard"),
        ("help", "Show this help message"),
    ]

    for cmd, desc in commands:
        console.print(f"  {cmd:<28} {desc}", markup=False)

    console.print()

    if controller:
        cfg = controller.config
        if console.color_enabled:
            console.print("[info]Active Configuration:[/info]")
        else:
            console.print("Active Configuration:", markup=False)
        console.print(f"  • Folder   : {cfg.resolved_key_dir}", markup=False)
        console.print(f"  • Bits     : RSA-{cfg.bits}", markup=False)
        console.print(f"  • Private  : {cfg.private_path} ({'present' if cfg.private_path.is_file() else 'missing'})", markup=False)
        console.print(f"  • Public   : {cfg.public_path} ({'present' if cfg.public_path.is_file() else 'missing'})", markup=False)
        console.print()


def _resolve_scope(
    console: PilotConsole,
    extra_args: Sequence[str],
    action_label: str,
    allow_prompt: bool = True,
) -> Optional[KeyScope]:
    """Extract key scope from positional args or prompt interactively."""
    for arg in extra_args:
        if not arg.startswith("-"):
            try:
                return KeyScope.parse(arg)
            except ValueError as exc:
                raise ConfigurationError(str(exc)) from exc

    if allow_prompt and sys.stdin.isatty():
        return prompt_key_scope(console, action_label)

    return None


def main(argv: Optional[Sequence[str]] = None) -> int:
    """CLI entry point and command router."""
    if argv is None:
        argv = sys.argv[1:]

    parsed, extra_args = parse_contextual_args(argv)
    command = parsed.command

    if not command or command in ("help", "--help", "-h"):
        command = "help"
    elif parsed.help:
        if command in (
            "generate", "gen", "create",
            "validate", "verify", "check",
            "copy", "cp", "export",
            "remove", "rm", "delete", "clean",
            "pick", "status", "ps", "info", "config", "settings",
        ):
            if "--help" not in extra_args and "-h" not in extra_args:
                extra_args.append("--help")
        else:
            command = "help"

    console = PilotConsole(no_color=parsed.no_color)

    if command == "help":
        controller = None
        try:
            cfg = build_key_config(
                cli_path=parsed.key_dir,
                cli_bits=parsed.bits,
                cli_private=parsed.private_name,
                cli_public=parsed.public_name,
                cli_dest=parsed.dest_dir,
                cli_project_name=parsed.project_name,
                cli_config_file=parsed.config_file,
                no_color=parsed.no_color,
                force=parsed.force,
                dry_run=parsed.dry_run,
            )
            controller = KeyLifecycleController(cfg)
        except Exception:
            pass
        print_usage(console, controller)
        return 0

    try:
        config = build_key_config(
            cli_path=parsed.key_dir,
            cli_bits=parsed.bits,
            cli_private=parsed.private_name,
            cli_public=parsed.public_name,
            cli_dest=parsed.dest_dir,
            cli_project_name=parsed.project_name,
            cli_config_file=parsed.config_file,
            no_color=parsed.no_color,
            force=parsed.force,
            dry_run=parsed.dry_run,
        )
    except KeyPilotError as exc:
        console.error(exc.message)
        return exc.exit_code

    log_level = logging.DEBUG if parsed.debug else (logging.INFO if parsed.verbose else logging.INFO)
    logger = setup_logging(
        log_file=config.logs_dir / "key-pilot.log",
        level=log_level,
        console_output=parsed.debug,
        app_name="key-pilot",
    )
    logger.debug("Active config: dir=%s bits=%s", config.resolved_key_dir, config.bits)
    logger.info("Executing command '%s' with args: %s", command, extra_args)

    controller = KeyLifecycleController(config)

    try:
        if command in ("generate", "gen", "create"):
            if any(a in ("-h", "--help", "help") for a in extra_args):
                console.print("\nUsage: key-pilot generate [--path <dir>] [--bits <size>] [--force] [--dry-run]\n", markup=False)
                return 0

            existing = controller.existing_paths()
            if existing and not config.force and not config.dry_run and sys.stdin.isatty():
                if not prompt_overwrite_confirmation(console, existing):
                    console.warning("Key generation cancelled.")
                    return 0

            return run_interactive_generation(config, controller)

        elif command in ("validate", "verify", "check"):
            if any(a in ("-h", "--help", "help") for a in extra_args):
                console.print("\nUsage: key-pilot validate [--path <dir>] [--private <file>] [--public <file>]\n", markup=False)
                return 0

            console.major_section(f"{console.symbols.SHIELD} Validating RSA Key Pair [{config.project_name}]")
            res = controller.validate()
            render_status_table(console, res)
            render_validation_table(console, res)
            console.print()
            if res.is_valid:
                console.success(res.summary)
                return 0
            console.error(res.summary)
            return 1

        elif command in ("copy", "cp", "export"):
            if any(a in ("-h", "--help", "help") for a in extra_args):
                console.print("\nUsage: key-pilot copy <both|private|public> [-d|--dest <dir>] [-f|--force]\n", markup=False)
                return 0

            scope = _resolve_scope(console, extra_args, "Copy RSA Keys")
            if not scope:
                console.error("Missing key scope. Usage: key-pilot copy <both|private|public> [-d <dest_dir>]")
                return 1

            dest = parsed.dest_dir
            if not dest and sys.stdin.isatty():
                dest = prompt_copy_dest(console, str(config.dest_dir))
                if not dest:
                    console.warning("Copy cancelled.")
                    return 0

            console.major_section(f"{console.symbols.PACKAGE} Copying RSA Keys ({scope.value})")
            res = controller.copy(scope, dest_dir=dest)
            for msg in res.messages:
                if msg.startswith("Missing"):
                    console.warning(msg)
                else:
                    console.success(msg)
            return 0 if res.success else 1

        elif command in ("remove", "rm", "delete", "clean"):
            if any(a in ("-h", "--help", "help") for a in extra_args):
                console.print("\nUsage: key-pilot remove <both|private|public> [-f|--force]\n", markup=False)
                return 0

            scope = _resolve_scope(console, extra_args, "Remove RSA Keys")
            if not scope:
                console.error("Missing key scope. Usage: key-pilot remove <both|private|public> [-f]")
                return 1

            targets = controller.pick_paths(scope)
            if not config.force and not config.dry_run:
                if not sys.stdin.isatty():
                    console.error("Refusing to remove keys in non-interactive mode without --force / -f.")
                    return 1
                if not prompt_remove_confirmation(console, targets):
                    console.warning("Removal cancelled.")
                    return 0

            console.major_section(f"{console.symbols.TRASH} Removing RSA Keys ({scope.value})")
            res = controller.remove(scope)
            for msg in res.messages:
                if msg.startswith("Not found"):
                    console.warning(msg)
                else:
                    console.success(msg)
            return 0

        elif command == "pick":
            if any(a in ("-h", "--help", "help") for a in extra_args):
                console.print("\nUsage: key-pilot pick <both|private|public>\n", markup=False)
                return 0

            scope = _resolve_scope(console, extra_args, "Select RSA Keys")
            if not scope:
                console.error("Missing key scope. Usage: key-pilot pick <both|private|public>")
                return 1

            console.major_section(f"{console.symbols.SEARCH} Selected Key Paths ({scope.value})")
            for role, path in controller.get_selected_paths(scope):
                state_label = "present" if path.is_file() else "missing"
                console.print(f"  {role:<8}: {path} ({state_label})", markup=False)
            return 0

        elif command in ("status", "ps", "info"):
            console.major_section(f"{console.symbols.CHART} Key-Pilot Status [{config.project_name}]")
            openssl_ver = None
            try:
                openssl_ver = controller.check_prerequisites()
            except KeyPilotError as exc:
                console.warning(exc.message)

            res = controller.inspect_status()
            render_status_table(console, res)
            render_validation_table(console, res)
            if openssl_ver:
                console.print()
                console.tip("OpenSSL Engine", openssl_ver)
            return 0

        elif command in ("config", "settings"):
            if any(a in ("-h", "--help", "help") for a in extra_args):
                console.print("\nUsage: key-pilot config [--save]\n       key-pilot settings [--path <dir>] [--bits <size>] [--save]\n", markup=False)
                return 0

            updated = False
            if command == "settings" and sys.stdin.isatty() and not any(
                (parsed.key_dir, parsed.bits, parsed.private_name, parsed.public_name, parsed.dest_dir)
            ):
                updated = prompt_settings_interactive(console, config)
                if not updated:
                    console.warning("Settings update cancelled.")
                    return 0

            if parsed.save or (command == "settings" and updated):
                saved_path = save_config(config)
                console.success(f"Settings saved to {saved_path}")

            openssl_ver = None
            try:
                openssl_ver = controller.check_prerequisites()
            except KeyPilotError:
                pass

            console.major_section(f"{console.symbols.CLIPBOARD} Key-Pilot Configuration")
            render_config_table(console, config, openssl_version=openssl_ver)
            return 0

        elif command in ("ui", "dashboard", "tui"):
            launch_dashboard(config, controller)
            return 0

        else:
            console.error(f"Unknown command: {command}")
            print_usage(console, controller)
            return 1

    except KeyPilotError as exc:
        console.error(exc.message)
        return exc.exit_code

    except ProcessCancelledError:
        console.print("\n[dim]Operation cancelled by user.[/dim]")
        return 130

    except KeyboardInterrupt:
        console.print("\n[dim]Interrupted by user.[/dim]")
        return 130


if __name__ == "__main__":
    sys.exit(main())
