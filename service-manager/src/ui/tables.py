"""Rich tables for displaying service health status, configurations, and active endpoints."""

from typing import Sequence

from rich import box
from rich.panel import Panel
from rich.table import Table
from rich.text import Text

from constants import Symbols
from models import ProjectConfig, ServiceDefinition, ServiceHealth, ServiceState
from ui.console import PilotConsole


def render_health_table(
    console: PilotConsole,
    health_map: dict[str, ServiceHealth],
    services: Sequence[ServiceDefinition],
) -> None:
    """Render a styled table summarizing service states, ports, PIDs, and health."""
    table = Table(
        title="",
        box=box.ROUNDED if console.color_enabled else box.ASCII,
        header_style="bold cyan" if console.color_enabled else "bold",
        show_edge=True,
        expand=False,
    )

    table.add_column("Service", style="bold white", min_width=22)
    table.add_column("Port", justify="right", style="cyan", min_width=7)
    table.add_column("PID", justify="right", style="dim", min_width=8)
    table.add_column("State", justify="center", min_width=14)
    table.add_column("Health / Actuator", style="dim white", min_width=22)
    table.add_column("Log File", style="dim", min_width=20)

    for svc in services:
        h = health_map.get(svc.name)
        if not h:
            table.add_row(svc.name, str(svc.port) if svc.port else "-", "-", "UNKNOWN", "-", "-")
            continue

        port_str = str(h.port) if h.port > 0 else "-"
        pid_str = str(h.pid) if h.pid else "-"
        log_str = h.log_file.name if h.log_file else f"{svc.name}.log"

        if h.state == ServiceState.HEALTHY:
            state_text = Text()
            state_text.append(f"{Symbols.DOT} ", style="bold green")
            state_text.append("HEALTHY", style="bold green")
        elif h.state == ServiceState.STARTING:
            state_text = Text()
            state_text.append(f"{Symbols.DOT} ", style="bold yellow")
            state_text.append("STARTING", style="bold yellow")
        elif h.state == ServiceState.RUNNING:
            state_text = Text()
            state_text.append(f"{Symbols.DOT} ", style="bold cyan")
            state_text.append("RUNNING", style="bold cyan")
        elif h.state == ServiceState.UNHEALTHY or h.state == ServiceState.FAILED:
            state_text = Text()
            state_text.append(f"{Symbols.DOT} ", style="bold red")
            state_text.append("FAILED", style="bold red")
        else:
            state_text = Text()
            state_text.append(f"{Symbols.DOT} ", style="dim red")
            state_text.append("STOPPED", style="dim red")

        table.add_row(
            svc.display_name or svc.name,
            port_str,
            pid_str,
            state_text,
            h.health_status,
            log_str,
        )

    console.print(table)


def render_endpoints_table(console: PilotConsole, project_name: str, endpoints: Sequence[str]) -> None:
    """Render endpoints table with clickable or styled URL links."""
    if not endpoints:
        return

    table = Table(
        box=box.ROUNDED if console.color_enabled else box.ASCII,
        header_style="bold cyan",
        show_header=True,
        expand=False,
    )
    table.add_column(f"Active Endpoints & Dashboards [{project_name}]", style="cyan")

    for ep in endpoints:
        table.add_row(f"{Symbols.ARROW}  {ep}")

    console.print()
    console.print(table)


def render_config_table(console: PilotConsole, config: ProjectConfig) -> None:
    """Render resolved service definitions and commands table."""
    table = Table(
        box=box.ROUNDED if console.color_enabled else box.ASCII,
        header_style="bold cyan",
        show_header=True,
        expand=False,
    )

    table.add_column("Order", justify="center", style="dim", width=6)
    table.add_column("Service Name", style="bold white", min_width=20)
    table.add_column("Port", justify="right", style="cyan", min_width=6)
    table.add_column("Timeout", justify="right", style="dim", min_width=8)
    table.add_column("Directory", style="dim", min_width=25)
    table.add_column("Start Command", style="yellow", min_width=20)

    for idx, svc in enumerate(config.services, 1):
        rel_dir = str(svc.directory.relative_to(config.project_root)) if str(svc.directory).startswith(str(config.project_root)) else svc.directory.name
        table.add_row(
            str(idx),
            svc.name,
            str(svc.port) if svc.port > 0 else "-",
            f"{svc.startup_timeout}s",
            rel_dir,
            svc.exec_start,
        )

    console.print(table)
