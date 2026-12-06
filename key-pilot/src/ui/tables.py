"""Formatted Rich table renderers for key status, validation, and configuration."""

from typing import Optional

from rich import box
from rich.markup import escape as rich_escape
from rich.table import Table

from models import KeyConfig, KeyState, ValidationResult
from ui.console import PilotConsole


def _format_size(size_bytes: int) -> str:
    if size_bytes <= 0:
        return "-"
    if size_bytes < 1024:
        return f"{size_bytes} B"
    return f"{size_bytes / 1024:.1f} KB"


def render_status_table(console: PilotConsole, result: ValidationResult) -> None:
    """Render formatted RSA key files status table."""
    table = Table(
        title="RSA Key Pair Files & Metadata",
        header_style="bold cyan",
        box=box.ROUNDED,
        show_edge=True,
        show_header=True,
    )
    table.add_column("Key Role", style="bold white", min_width=12)
    table.add_column("File Path", style="cyan", min_width=24)
    table.add_column("Status", justify="center", min_width=12)
    table.add_column("Bits", justify="right", width=7)
    table.add_column("Mode", justify="center", width=7)
    table.add_column("Size", justify="right", width=9)
    table.add_column("MD5 Modulus", style="dim", min_width=18)

    for info in (result.private_info, result.public_info):
        role_label = "Private Key" if info.role == "private" else "Public Key"
        if not info.exists:
            status_str = f"[bold red]{console.symbols.CROSS} Missing[/bold red]"
        elif info.error:
            status_str = f"[bold red]{console.symbols.CROSS} Invalid[/bold red]"
        else:
            status_str = f"[bold green]{console.symbols.CHECK} Present[/bold green]"

        bits_str = str(info.bits) if info.bits else "-"
        md5_str = info.md5_modulus or "-"
        table.add_row(
            role_label,
            rich_escape(str(info.path)),
            status_str,
            bits_str,
            info.permissions,
            _format_size(info.size_bytes),
            md5_str,
        )

    console.print(table)


def render_validation_table(console: PilotConsole, result: ValidationResult) -> None:
    """Render cryptographic modulus verification summary table."""
    table = Table(
        title="Cryptographic Modulus Verification",
        header_style="bold cyan",
        box=box.ROUNDED,
        show_edge=True,
        show_header=True,
    )
    table.add_column("Property", style="bold white", min_width=18)
    table.add_column("Value", min_width=36)

    bits_val = f"RSA-{result.bits}" if result.bits else "Unknown"
    table.add_row("Algorithm / Strength", bits_val)
    table.add_row("Private MD5", result.private_md5 or "-")
    table.add_row("Public MD5", result.public_md5 or "-")
    table.add_row("Private SHA-256", (result.private_sha256[:32] + "...") if result.private_sha256 else "-")
    table.add_row("Public SHA-256", (result.public_sha256[:32] + "...") if result.public_sha256 else "-")

    if result.state == KeyState.VALID:
        outcome = f"[bold green]{console.symbols.CHECK} VALID - Keys cryptographically match[/bold green]"
    elif result.state == KeyState.INVALID:
        outcome = f"[bold red]{console.symbols.CROSS} INVALID - Modulus mismatch[/bold red]"
    elif result.state == KeyState.PARTIAL:
        outcome = f"[bold yellow]{console.symbols.WARNING} PARTIAL - Incomplete pair[/bold yellow]"
    elif result.state == KeyState.MISSING:
        outcome = f"[dim]{console.symbols.DOT} MISSING - No key pair found[/dim]"
    else:
        outcome = f"[bold red]{console.symbols.CROSS} ERROR - {rich_escape(result.summary)}[/bold red]"

    table.add_row("Verification Outcome", outcome)
    console.print(table)


def render_config_table(
    console: PilotConsole,
    config: KeyConfig,
    openssl_version: Optional[str] = None,
) -> None:
    """Render resolved Key-Pilot configuration table."""
    table = Table(
        title="Resolved Key-Pilot Configuration",
        header_style="bold cyan",
        box=box.ROUNDED,
        show_edge=True,
        show_header=True,
    )
    table.add_column("Setting", style="bold white", min_width=20)
    table.add_column("Resolved Value", style="cyan", min_width=32)

    table.add_row("Project Name", rich_escape(config.project_name))
    table.add_row("Key Directory (--path)", rich_escape(str(config.resolved_key_dir)))
    table.add_row("RSA Key Bits (--bits)", str(config.bits))
    table.add_row("Private Key File", rich_escape(str(config.private_path)))
    table.add_row("Public Key File", rich_escape(str(config.public_path)))
    table.add_row("Copy Destination (--dest)", rich_escape(str(config.resolved_dest_dir)))
    table.add_row("Settings File", rich_escape(str(config.config_file)) if config.config_file else "(defaults / env)")
    if openssl_version:
        table.add_row("OpenSSL Engine", rich_escape(openssl_version))

    console.print(table)
