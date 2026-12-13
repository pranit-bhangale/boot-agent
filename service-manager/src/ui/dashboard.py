"""Interactive real-time Terminal UI (TUI) dashboard with live status cards and hotkeys."""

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
from core.controller import LifecycleController
from models import ProjectConfig, ServiceHealth, ServiceState


class DashboardApp:
    """Live interactive terminal dashboard for Service Manager lifecycle control."""

    def __init__(self, config: ProjectConfig, controller: LifecycleController) -> None:
        self.config = config
        self.controller = controller
        self.running = True
        self.frame_idx = 0
        self.status_message = "Ready. Press a hotkey: [q] Quit  [r] Refresh  [s] Status"
        self.status_style = "green"
        self._last_health_cache: dict[str, ServiceHealth] = {}
        self._last_poll_time = 0.0

    def get_key_pressed(self) -> Optional[str]:
        """Non-blocking keyboard read supporting Windows and Unix."""
        if sys.platform.startswith("win") or os.name == "nt":
            import msvcrt
            if msvcrt.kbhit():
                try:
                    ch = msvcrt.getch()
                    if ch in (b"\x00", b"\xe0"):
                        msvcrt.getch()
                        return None
                    return ch.decode("utf-8", errors="ignore").lower()
                except Exception:
                    return None
            return None
        else:
            import select
            dr, _, _ = select.select([sys.stdin], [], [], 0)
            if dr:
                try:
                    return sys.stdin.read(1).lower()
                except Exception:
                    return None
            return None

    def _poll_status(self) -> dict[str, ServiceHealth]:
        """Poll container/service status every 2 seconds or return cached result."""
        now = time.time()
        if now - self._last_poll_time > 2.0 or not self._last_health_cache:
            self._last_health_cache = self.controller.get_status()
            self._last_poll_time = now
        return self._last_health_cache

    def _render_header(self) -> Panel:
        """Render top summary banner."""
        now_str = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        title_text = Text()
        title_text.append(f"{Symbols.ROCKET} SERVICE MANAGER LIVE DASHBOARD ", style="bold cyan")
        title_text.append(f"[{self.config.project_name}]", style="bold yellow")
        sub_text = Text(f"Config: {self.config.config_file.name}  •  Root: {self.config.project_root.name}  •  {now_str}", style="dim")
        return Panel(
            Text.assemble(title_text, "\n", sub_text),
            border_style="cyan",
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _render_services_table(self, health_map: dict[str, ServiceHealth]) -> Table:
        """Render table of services."""
        table = Table(
            box=box.SIMPLE_HEAD,
            header_style="bold cyan",
            expand=True,
            show_edge=False,
            padding=(0, 1),
        )
        table.add_column("Service", style="bold white", min_width=20)
        table.add_column("Port", justify="right", style="cyan", width=8)
        table.add_column("PID", justify="right", style="dim", width=8)
        table.add_column("State", justify="center", width=14)
        table.add_column("Health / Endpoint", style="dim white")

        for svc in self.config.services:
            h = health_map.get(svc.name)
            port_str = str(svc.port) if svc.port > 0 else "-"
            pid_str = str(h.pid) if (h and h.pid) else "-"

            if h and h.state == ServiceState.HEALTHY:
                st = Text(f"{Symbols.CHECK} HEALTHY", style="bold green")
            elif h and h.state == ServiceState.STARTING:
                st = Text(f"{Symbols.WAIT} STARTING", style="bold yellow")
            else:
                st = Text(f"{Symbols.DOT} STOPPED", style="dim")

            detail = h.health_status if h else "-"
            table.add_row(svc.display_name or svc.name, port_str, pid_str, st, detail)

        return table

    def _render_footer(self) -> Panel:
        """Render hotkeys bar."""
        help_text = Text()
        help_text.append("[Q] ", style="bold yellow")
        help_text.append("Quit   ", style="white")
        help_text.append("[R] ", style="bold yellow")
        help_text.append("Force Refresh   ", style="white")
        help_text.append(f" •  {self.status_message}", style=self.status_style)
        return Panel(help_text, border_style="dim cyan", box=box.ROUNDED, padding=(0, 1))

    def render(self) -> Layout:
        """Build full layout."""
        self.frame_idx += 1
        health_map = self._poll_status()

        layout = Layout()
        layout.split_column(
            Layout(name="header", size=4),
            Layout(name="body"),
            Layout(name="footer", size=3),
        )
        layout["header"].update(self._render_header())
        layout["body"].update(Panel(self._render_services_table(health_map), title="Services", border_style="cyan"))
        layout["footer"].update(self._render_footer())
        return layout

    def run(self) -> None:
        """Run dashboard event loop."""
        with Live(self.render(), refresh_per_second=4, screen=True) as live:
            while self.running:
                key = self.get_key_pressed()
                if key in ("q", "\x03", "\x1b"):
                    self.running = False
                    break
                elif key == "r":
                    self._last_poll_time = 0.0
                    self.status_message = "Status refreshed!"
                    self.status_style = "bold green"

                live.update(self.render())
                time.sleep(0.25)


def launch_dashboard(config: ProjectConfig, controller: LifecycleController) -> None:
    """Launch full terminal dashboard app."""
    app = DashboardApp(config, controller)
    app.run()
