"""Interactive terminal menus, configuration prompts, and safety confirmations."""

from pathlib import Path
from typing import Optional

from config import validate_bits, validate_filename
from constants import MIN_BITS
from exceptions import ConfigurationError
from models import KeyConfig, KeyScope
from ui.console import PilotConsole


def prompt_key_scope(console: PilotConsole, action_label: str) -> Optional[KeyScope]:
    """Display interactive menu for selecting key scope (both, private, public)."""
    console.major_section(f"{console.symbols.KEY} {action_label}")
    console.minor_section("Select target key(s):")
    console.print("  [info]1)[/info] both     (private + public keys) [default]")
    console.print("  [info]2)[/info] private  (private key only)")
    console.print("  [info]3)[/info] public   (public key only)")
    console.print("  [info]4)[/info] cancel")
    console.print()

    try:
        choice = input("Select option [1-4] (default: 1): ").strip().lower()
    except (EOFError, KeyboardInterrupt):
        return None

    if choice in ("", "1", "both"):
        return KeyScope.BOTH
    if choice in ("2", "private"):
        return KeyScope.PRIVATE
    if choice in ("3", "public"):
        return KeyScope.PUBLIC
    return None


def prompt_copy_dest(console: PilotConsole, default_dest: str) -> Optional[str]:
    """Prompt user for destination directory when copying keys."""
    try:
        val = input(f"Copy destination folder [{default_dest}]: ").strip()
        return val or default_dest
    except (EOFError, KeyboardInterrupt):
        return None


def prompt_overwrite_confirmation(console: PilotConsole, existing_paths: list[Path]) -> bool:
    """Confirm before overwriting existing RSA key files."""
    console.major_section(f"{console.symbols.WARNING} Existing Keys Detected")
    console.print("[warning]Generating a new key pair will overwrite the following file(s):[/warning]")
    for p in existing_paths:
        console.print(f"  • {p}", markup=False)
    console.print()

    try:
        answer = input("Overwrite existing key file(s)? [y/N]: ").strip().lower()
        return answer in ("y", "yes")
    except (EOFError, KeyboardInterrupt):
        return False


def prompt_remove_confirmation(console: PilotConsole, target_paths: list[Path]) -> bool:
    """Display destructive warning and prompt user before deleting key files."""
    console.major_section(f"{console.symbols.WARNING} Remove Key Confirmation")
    console.print("[warning]The following key file(s) will be PERMANENTLY DELETED:[/warning]")
    for p in target_paths:
        status = "exists" if p.is_file() else "not found"
        console.print(f"  • {p} ({status})", markup=False)
    console.print()

    try:
        answer = input("Are you sure you want to delete these key file(s)? [y/N]: ").strip().lower()
        return answer in ("y", "yes")
    except (EOFError, KeyboardInterrupt):
        return False


def prompt_settings_interactive(console: PilotConsole, config: KeyConfig) -> bool:
    """Interactively update KeyConfig settings with validation. Returns True if updated."""
    console.major_section(f"{console.symbols.GEAR} Key-Pilot Settings")
    console.print("[muted]Press Enter to keep the current value shown in brackets.[/muted]\n")

    try:
        raw_path = input(f"Key folder path [{config.key_dir}]: ").strip()
        if raw_path:
            config.key_dir = Path(raw_path)

        while True:
            raw_bits = input(f"RSA key bits (>= {MIN_BITS}) [{config.bits}]: ").strip()
            if not raw_bits:
                break
            try:
                config.bits = validate_bits(raw_bits)
                break
            except ConfigurationError as exc:
                console.warning(str(exc))

        while True:
            raw_priv = input(f"Private key filename [{config.private_name}]: ").strip()
            if not raw_priv:
                break
            try:
                candidate = validate_filename(raw_priv, "Private key")
                if candidate == config.public_name:
                    console.warning("Private key filename must differ from public key filename.")
                    continue
                config.private_name = candidate
                break
            except ConfigurationError as exc:
                console.warning(str(exc))

        while True:
            raw_pub = input(f"Public key filename [{config.public_name}]: ").strip()
            if not raw_pub:
                break
            try:
                candidate = validate_filename(raw_pub, "Public key")
                if candidate == config.private_name:
                    console.warning("Public key filename must differ from private key filename.")
                    continue
                config.public_name = candidate
                break
            except ConfigurationError as exc:
                console.warning(str(exc))

        raw_dest = input(f"Default copy destination [{config.dest_dir}]: ").strip()
        if raw_dest:
            config.dest_dir = Path(raw_dest)

        return True
    except (EOFError, KeyboardInterrupt):
        return False
