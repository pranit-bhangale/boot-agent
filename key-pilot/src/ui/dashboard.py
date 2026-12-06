"""Interactive real-time Terminal UI (TUI) dashboard for Key-Pilot."""

import datetime
import os
import sys
import time
from typing import Optional

from rich import box
from rich.layout import Layout
from rich.live import Live
from rich.panel import Panel
from rich.table import Table
from rich.text import Text

from constants import SPINNER_FRAMES, Symbols
from core.controller import KeyLifecycleController
from models import KeyConfig, KeyState, ValidationResult
from ui.console import PilotConsole
from ui.prompts import (
    prompt_copy_dest,
    prompt_key_scope,
    prompt_overwrite_confirmation,
    prompt_remove_confirmation,
    prompt_settings_interactive,
)


class DashboardApp:
    """Live interactive terminal dashboard for RSA key lifecycle management."""

    def __init__(self, config: KeyConfig, controller: KeyLifecycleController) -> None:
        self.config = config
        self.controller = controller
        self.console = PilotConsole(no_color=config.no_color)
        self.running = True
        self.frame_idx = 0
        self.status_message = "Ready. Press a hotkey to manage RSA keys."
        self.status_style = "green"
        self._last_status_cache: Optional[ValidationResult] = None
        self._last_poll_time = 0.0
        self._openssl_version: str = "checking..."

    def get_key_pressed(self) -> Optional[str]:
        """Non-blocking keyboard read supporting Windows and Unix."""
        if sys.platform.startswith("win") or os.name == "nt":
            try:
                import msvcrt
                if msvcrt.kbhit():
                    ch = msvcrt.getch()
                    if ch in (b"\x00", b"\xe0"):
                        msvcrt.getch()
                        return None
                    return ch.decode("utf-8", errors="ignore").lower()
            except Exception:
                return None
            return None
        else:
            try:
                import select
                dr, _, _ = select.select([sys.stdin], [], [], 0)
                if dr:
                    return sys.stdin.read(1).lower()
            except Exception:
                return None
            return None

    def _poll_status(self) -> ValidationResult:
        """Poll key pair status every 2 seconds or return cached inspection."""
        now = time.time()
        if now - self._last_poll_time > 2.0 or self._last_status_cache is None:
            try:
                if self._openssl_version == "checking...":
                    try:
                        self._openssl_version = self.controller.check_prerequisites()
                    except Exception as exc:
                        self._openssl_version = f"Unavailable ({exc})"
                self._last_status_cache = self.controller.inspect_status()
                self._last_poll_time = now
            except Exception as exc:
                self.status_message = f"Inspection error: {exc}"
                self.status_style = "red"
        assert self._last_status_cache is not None
        return self._last_status_cache

    def _render_header(self) -> Panel:
        now_str = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        title_text = Text()
        title_text.append(f"{Symbols.KEY} KEY-PILOT LIVE DASHBOARD ", style="bold cyan")
        title_text.append(f"[{self.config.project_name}]", style="bold yellow")

        sub_text = Text()
        sub_text.append(
            f"Dir: {self.config.resolved_key_dir}  •  RSA-{self.config.bits}  •  {self._openssl_version}  •  {now_str}",
            style="dim",
        )

        return Panel(
            Text.assemble(title_text, "\n", sub_text),
            border_style="cyan",
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _render_body(self, res: ValidationResult) -> Panel:
        table = Table(
            box=box.SIMPLE_HEAD,
            header_style="bold cyan",
            expand=True,
            show_edge=False,
            padding=(0, 1),
        )
        table.add_column("Key Role", style="bold white", min_width=13)
        table.add_column("File Path", style="cyan", min_width=24)
        table.add_column("Status", justify="center", width=13)
        table.add_column("Bits", justify="right", width=7)
        table.add_column("Mode", justify="center", width=7)
        table.add_column("Size", justify="right", width=9)
        table.add_column("MD5 Modulus", style="dim", min_width=20)

        for info in (res.private_info, res.public_info):
            role = "Private Key" if info.role == "private" else "Public Key"
            if not info.exists:
                st = Text(f"{Symbols.DOT} MISSING", style="dim")
            elif info.error:
                st = Text(f"{Symbols.CROSS} ERROR", style="bold red")
            else:
                st = Text(f"{Symbols.CHECK} PRESENT", style="bold green")

            size_str = f"{info.size_bytes} B" if info.size_bytes else "-"
            table.add_row(
                role,
                str(info.path),
                st,
                str(info.bits) if info.bits else "-",
                info.permissions,
                size_str,
                info.md5_modulus or "-",
            )

        pair_summary = Text()
        pair_summary.append("\n Pair Verification: ", style="bold")
        if res.state == KeyState.VALID:
            pair_summary.append(f"{Symbols.CHECK} {res.summary}", style="bold green")
        elif res.state == KeyState.INVALID:
            pair_summary.append(f"{Symbols.CROSS} {res.summary}", style="bold red")
        elif res.state == KeyState.PARTIAL:
            pair_summary.append(f"{Symbols.WARNING} {res.summary}", style="bold yellow")
        elif res.state == KeyState.MISSING:
            pair_summary.append(f"{Symbols.DOT} {res.summary}", style="dim")
        else:
            pair_summary.append(f"{Symbols.CROSS} {res.summary}", style="bold red")

        if res.private_sha256:
            pair_summary.append(f"\n SHA-256 Modulus : {res.private_sha256}", style="dim cyan")

        content = Table.grid(expand=True)
        content.add_row(table)
        content.add_row(pair_summary)

        border = "green" if res.state == KeyState.VALID else ("red" if res.state.is_error else "cyan")
        return Panel(content, title="RSA Key Pair Inventory & Health", border_style=border, box=box.ROUNDED)

    def _render_footer(self) -> Panel:
        hotkeys = Text()
        hotkeys.append("[g] ", style="bold yellow")
        hotkeys.append("Generate  ", style="white")
        hotkeys.append("[v] ", style="bold yellow")
        hotkeys.append("Validate  ", style="white")
        hotkeys.append("[c] ", style="bold yellow")
        hotkeys.append("Copy  ", style="white")
        hotkeys.append("[r] ", style="bold yellow")
        hotkeys.append("Remove  ", style="white")
        hotkeys.append("[s] ", style="bold yellow")
        hotkeys.append("Settings  ", style="white")
        hotkeys.append("[h] ", style="bold yellow")
        hotkeys.append("Refresh  ", style="white")
        hotkeys.append("[q] ", style="bold yellow")
        hotkeys.append("Quit", style="white")

        msg = Text()
        msg.append("Action Status: ", style="bold")
        msg.append(self.status_message, style=self.status_style)

        return Panel(
            Text.assemble(msg, "\n", hotkeys),
            border_style="dim cyan",
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _build_layout(self, res: ValidationResult) -> Layout:
        layout = Layout()
        layout.split_column(
            Layout(name="header", size=4),
            Layout(name="body"),
            Layout(name="footer", size=4),
        )
        layout["header"].update(self._render_header())
        layout["body"].update(self._render_body(res))
        layout["footer"].update(self._render_footer())
        return layout

    def _handle_hotkey(self, key: str, live: Live) -> None:
        if key in ("q", "\x03", "\x1b"):
            self.running = False
            self.status_message = "Exiting dashboard..."
            return

        if key == "h":
            self._last_poll_time = 0.0
            self.status_message = "Refreshed key inspection."
            self.status_style = "cyan"
            return

        if key == "v":
            self._last_poll_time = 0.0
            res = self._poll_status()
            if res.is_valid:
                self.status_message = res.summary
                self.status_style = "bold green"
            else:
                self.status_message = res.summary
                self.status_style = "bold red" if res.state.is_error else "yellow"
            return

        # Interactive operations pause Live screen cleanly to allow input() prompts
        live.stop()
        try:
            if key == "g":
                existing = self.controller.existing_paths()
                if existing and not prompt_overwrite_confirmation(self.console, existing):
                    self.status_message = "Key generation cancelled."
                    self.status_style = "yellow"
                else:
                    self.controller.generate()
                    val = self.controller.validate()
                    self.status_message = f"Generated RSA-{self.config.bits} pair ({val.private_md5[:12]}...)"
                    self.status_style = "bold green"
            elif key == "c":
                scope = prompt_key_scope(self.console, "Copy RSA Keys")
                if not scope:
                    self.status_message = "Copy cancelled."
                    self.status_style = "yellow"
                else:
                    dest = prompt_copy_dest(self.console, str(self.config.dest_dir))
                    if dest:
                        res = self.controller.copy(scope, dest_dir=dest)
                        self.status_message = "; ".join(res.messages)
                        self.status_style = "bold green" if res.success else "yellow"
                    else:
                        self.status_message = "Copy cancelled."
                        self.status_style = "yellow"
            elif key == "r":
                scope = prompt_key_scope(self.console, "Remove RSA Keys")
                if not scope:
                    self.status_message = "Remove cancelled."
                    self.status_style = "yellow"
                else:
                    targets = self.controller.pick_paths(scope)
                    if prompt_remove_confirmation(self.console, targets):
                        res = self.controller.remove(scope)
                        self.status_message = "; ".join(res.messages)
                        self.status_style = "cyan"
                    else:
                        self.status_message = "Remove cancelled."
                        self.status_style = "yellow"
            elif key == "s":
                if prompt_settings_interactive(self.console, self.config):
                    self.status_message = f"Settings updated (dir={self.config.key_dir}, bits={self.config.bits})"
                    self.status_style = "bold green"
                else:
                    self.status_message = "Settings update cancelled."
                    self.status_style = "yellow"
        except Exception as exc:
            self.status_message = f"Action failed: {exc}"
            self.status_style = "bold red"
        finally:
            self._last_poll_time = 0.0
            live.start()

    def run(self) -> None:
        """Run the interactive live dashboard loop."""
        initial = self._poll_status()
        with Live(self._build_layout(initial), refresh_per_second=4, screen=True) as live:
            while self.running:
                key = self.get_key_pressed()
                if key:
                    self._handle_hotkey(key, live)
                    if not self.running:
                        break

                status = self._poll_status()
                live.update(self._build_layout(status))
                self.frame_idx += 1
                time.sleep(0.25)


def launch_dashboard(config: KeyConfig, controller: KeyLifecycleController) -> None:
    """Entry point for launching the interactive TUI dashboard."""
    app = DashboardApp(config, controller)
    app.run()
