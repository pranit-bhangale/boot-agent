"""Interactive real-time Terminal UI for Service Manager sequential deployment lifecycle.

Provides a live visual dashboard displaying:
- Current execution phase and service initialization
- Live 10-second cooldown timer between consecutive service starts
- Dynamic progress bar with live percentage and elapsed time
- Real-time service status table (Port, PID, State, Health)
- Rolling activity feed
"""

import datetime
import os
import sys
import time
from typing import Optional, Sequence

from rich import box
from rich.console import Group
from rich.layout import Layout
from rich.live import Live
from rich.panel import Panel
from rich.table import Table
from rich.text import Text

from constants import SPINNER_FRAMES, Symbols
from core.controller import LifecycleController
from core.health import test_http_health, test_tcp_port
from exceptions import HealthCheckTimeoutError, ServiceManagerError
from models import ProjectConfig, ServiceDefinition, ServiceHealth, ServiceState
from ui.console import PilotConsole
from ui.tables import render_endpoints_table, render_health_table
from utils.platform import get_terminal_width
from utils.process import is_pid_alive


class InteractiveDeployer:
    """Manages the full real-time interactive UI during service-manager start."""

    def __init__(
        self,
        config: ProjectConfig,
        controller: LifecycleController,
        target_services: Optional[Sequence[str]] = None,
    ) -> None:
        self.config = config
        self.controller = controller
        self.console = PilotConsole(no_color=config.no_color)
        self.start_time = time.time()
        self.frame_idx = 0
        self.active_phase = "Initializing..."
        self.phase_number = 1
        self.overall_percent = 0
        self.events: list[str] = []
        self.running = True
        self.is_success = False
        self.has_error = False

        # Filter target services or take all in defined order
        if target_services:
            self.services: list[ServiceDefinition] = [
                controller.get_service_or_raise(name) for name in target_services
            ]
        else:
            self.services = list(config.services)

        self.total_phases = len(self.services)
        self.service_statuses: dict[str, dict] = {
            s.name: {
                "def": s,
                "state": ServiceState.STOPPED,
                "port": s.port,
                "pid": None,
                "detail": "queued",
                "start_time": None,
            }
            for s in self.services
        }

    def add_event(self, text: str) -> None:
        """Add a timestamped event message to the live activity feed."""
        now_str = datetime.datetime.now().strftime("%H:%M:%S")
        entry = f"[{now_str}] {text}"
        self.events.append(entry)
        if len(self.events) > 15:
            self.events.pop(0)

    def _render_header(self, term_w: int = 100) -> Panel:
        """Render context-adaptive top summary header banner."""
        now_str = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        title_text = Text()
        title_text.append("🚀 SERVICE-MANAGER LIVE DEPLOYMENT ", style="bold cyan")
        title_text.append(f"[{self.config.project_name}]", style="bold yellow")

        sub_text = Text()
        sub_text.append(f"Config: {self.config.config_file.name}  •  Services: {len(self.services)}  •  Time: {now_str}", style="dim")

        border_style = "bold green" if self.is_success else ("bold red" if self.has_error else "cyan")
        return Panel(
            Text.assemble(title_text, "\n", sub_text),
            border_style=border_style,
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _render_progress_bar(self, term_w: int = 100) -> Panel:
        """Render dynamic progress bar, completion percentage, and active phase."""
        elapsed = time.time() - self.start_time
        spinner = SPINNER_FRAMES[self.frame_idx % len(SPINNER_FRAMES)]

        healthy_count = sum(
            1 for s in self.service_statuses.values()
            if s.get("state") == ServiceState.HEALTHY
        )
        total_services = len(self.services) or 1

        pct = self.overall_percent
        bar_width = max(10, min(30, term_w - 70))
        filled = int(bar_width * (pct / 100))
        unfilled = bar_width - filled
        if getattr(self.config, "no_color", False):
            bar_char = "#" * filled
            unfilled_char = "-" * unfilled
        else:
            bar_char = "\u2501" * filled
            unfilled_char = "\u2500" * unfilled

        progress_text = Text()
        progress_text.append(f" Phase [{min(self.phase_number, self.total_phases)}/{self.total_phases}]: ", style="bold")
        progress_text.append(f"{self.active_phase}  ", style="bold cyan")
        if self.has_error:
            progress_text.append(f"{Symbols.CROSS}\n", style="bold red")
        elif pct >= 100:
            progress_text.append(f"{Symbols.CHECK}\n", style="bold green")
        else:
            progress_text.append(f"{spinner}\n", style="yellow")

        progress_text.append(" [", style="dim")
        progress_text.append(bar_char, style="bold green" if pct == 100 else "cyan")
        progress_text.append(unfilled_char, style="dim white")
        progress_text.append(f"]  {pct}% Complete", style="bold white")
        progress_text.append(f"  ({healthy_count}/{total_services} Healthy)  •  Elapsed: {elapsed:.1f}s", style="dim cyan")

        return Panel(
            progress_text,
            title="Deployment Progress",
            border_style="bold green" if pct == 100 else "cyan",
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _render_services_table(self, term_w: int = 100) -> Panel:
        """Render real-time table of all services being deployed."""
        table = Table(
            box=box.SIMPLE_HEAD,
            header_style="bold cyan",
            expand=True,
            show_edge=False,
            padding=(0, 1),
        )

        table.add_column("#", width=3, justify="right", style="dim")
        table.add_column("Service", min_width=20, style="bold white")
        table.add_column("Port", width=7, justify="right", style="cyan")
        table.add_column("PID", width=8, justify="right", style="dim")
        table.add_column("Status", width=14, justify="center")
        table.add_column("Health / Phase", min_width=25, style="dim white")

        spinner = SPINNER_FRAMES[self.frame_idx % len(SPINNER_FRAMES)]

        for idx, svc in enumerate(self.services, 1):
            st = self.service_statuses.get(svc.name, {})
            state = st.get("state", ServiceState.STOPPED)
            pid = str(st.get("pid")) if st.get("pid") else "-"
            detail = st.get("detail", "")

            if state == ServiceState.HEALTHY:
                status_text = Text()
                status_text.append(f"{Symbols.CHECK} ", style="bold green")
                status_text.append("HEALTHY", style="bold green")
            elif state == ServiceState.STARTING:
                status_text = Text()
                status_text.append(f"{spinner} ", style="bold yellow")
                status_text.append("STARTING", style="bold yellow")
            elif state == ServiceState.FAILED:
                status_text = Text()
                status_text.append(f"{Symbols.CROSS} ", style="bold red")
                status_text.append("FAILED", style="bold red")
            else:
                status_text = Text(f"{Symbols.DOT} STOPPED", style="dim")

            table.add_row(
                str(idx),
                svc.display_name or svc.name,
                str(svc.port) if svc.port > 0 else "-",
                pid,
                status_text,
                detail,
            )

        return Panel(
            table,
            title="Services Execution Matrix",
            border_style="cyan",
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _render_activity_feed(self, term_w: int = 100) -> Panel:
        """Render scrolling activity feed panel."""
        feed_text = Text()
        if not self.events:
            feed_text.append("  (Waiting for deployment events...)", style="dim")
        else:
            for ev in self.events[-8:]:
                feed_text.append(f"  {ev}\n")

        return Panel(
            feed_text,
            title="Real-time Activity Feed",
            border_style="dim cyan",
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def render_layout(self) -> Group:
        """Assemble full live TUI group layout."""
        self.frame_idx += 1
        term_w = get_terminal_width()
        return Group(
            self._render_header(term_w),
            self._render_progress_bar(term_w),
            self._render_services_table(term_w),
            self._render_activity_feed(term_w),
        )

    def run(self) -> int:
        """Run the full interactive deployment sequence with 10-second cooldown."""
        self.add_event(f"Initialized service-manager for project '{self.config.project_name}'")
        self.add_event(f"Total services to orchestrate: {len(self.services)}")

        with Live(self.render_layout(), refresh_per_second=8, transient=False) as live:
            for idx, svc in enumerate(self.services):
                self.phase_number = idx + 1
                self.overall_percent = int((idx / len(self.services)) * 100)
                st = self.service_statuses[svc.name]

                # Step 1: Check if already healthy
                existing_pid = self.controller.process_manager.get_service_pid(svc.name)
                is_running = False
                if svc.port > 0 and test_tcp_port(svc.port):
                    if svc.health_url:
                        is_healthy, _ = test_http_health(svc.health_url)
                        if is_healthy:
                            is_running = True
                    else:
                        is_running = True

                if is_running:
                    st["state"] = ServiceState.HEALTHY
                    st["pid"] = existing_pid
                    st["detail"] = "already running & healthy"
                    self.add_event(f"Service '{svc.name}' is already UP on port {svc.port} - skipping")
                    self.overall_percent = int(((idx + 1) / len(self.services)) * 100)
                    live.update(self.render_layout())
                    continue

                # Step 2: Launch service
                self.active_phase = f"Starting {svc.display_name or svc.name}..."
                st["state"] = ServiceState.STARTING
                st["detail"] = "launching background process..."
                self.add_event(f"Launching {svc.name} (exec: {svc.exec_start})...")
                live.update(self.render_layout())

                try:
                    pid = self.controller.process_manager.start_service_process(svc)
                    st["pid"] = pid
                    self.add_event(f"Spawned {svc.name} with PID {pid}")
                except Exception as e:
                    st["state"] = ServiceState.FAILED
                    st["detail"] = f"spawn error: {e}"
                    self.has_error = True
                    self.add_event(f"Failed to spawn {svc.name}: {e}")
                    live.update(self.render_layout())
                    return 1

                # Step 3: Health barrier
                start_wait = time.time()
                timeout = svc.startup_timeout or self.config.max_wait
                is_healthy = False
                failure_reason = "timeout"

                while time.time() - start_wait < timeout:
                    if not is_pid_alive(pid):
                        failure_reason = "process exited unexpectedly"
                        break

                    port_open = test_tcp_port(svc.port) if svc.port > 0 else False
                    elapsed_wait = int(time.time() - start_wait)

                    if svc.health_url:
                        healthy_check, status_str = test_http_health(svc.health_url)
                        if healthy_check:
                            is_healthy = True
                            st["detail"] = f"UP on port {svc.port} (PID {pid})"
                            break
                        phase_detail = "port open, waiting for HTTP Actuator" if port_open else "booting..."
                        st["detail"] = f"{phase_detail} ({elapsed_wait}s/{timeout}s)"
                    elif svc.port > 0:
                        if port_open:
                            is_healthy = True
                            st["detail"] = f"port {svc.port} open (PID {pid})"
                            break
                        st["detail"] = f"waiting for port {svc.port} ({elapsed_wait}s/{timeout}s)"
                    else:
                        is_healthy = True
                        st["detail"] = f"running (PID {pid})"
                        break

                    live.update(self.render_layout())
                    time.sleep(0.5)

                if not is_healthy:
                    st["state"] = ServiceState.FAILED
                    st["detail"] = f"FAILED: {failure_reason}"
                    self.has_error = True
                    self.add_event(f"Health barrier failed for {svc.name} ({failure_reason})")
                    live.update(self.render_layout())
                    return 1

                st["state"] = ServiceState.HEALTHY
                self.overall_percent = int(((idx + 1) / len(self.services)) * 100)
                self.add_event(f"{Symbols.CHECK} {svc.name} confirmed healthy on port {svc.port} (PID {pid})")
                live.update(self.render_layout())

                # Step 4: 10-Second Cooldown Timer between consecutive service starts
                cooldown = self.config.delay_between_services
                if idx < len(self.services) - 1 and cooldown > 0:
                    next_svc = self.services[idx + 1]
                    self.add_event(f"Cooldown barrier: cooling down {cooldown}s before next service ({next_svc.name})...")
                    cooldown_start = time.time()

                    while time.time() - cooldown_start < cooldown:
                        remaining = max(0.0, cooldown - (time.time() - cooldown_start))
                        filled_cd = int(20 * (1.0 - (remaining / cooldown)))
                        if getattr(self.config, "no_color", False):
                            bar_cd = ("#" * filled_cd) + ("-" * (20 - filled_cd))
                        else:
                            bar_cd = ("\u2588" * filled_cd) + ("\u2591" * (20 - filled_cd))
                        self.active_phase = f"Cooldown: {remaining:.1f}s left [{bar_cd}] -> Next: {next_svc.display_name or next_svc.name}"
                        live.update(self.render_layout())
                        time.sleep(0.1)

                    self.add_event(f"Cooldown completed. Proceeding to {next_svc.name}.")

            # Step 5: Final completion
            self.overall_percent = 100
            self.is_success = True
            self.active_phase = "All services healthy & verified!"
            self.add_event(f"{Symbols.SPARKLES} All {len(self.services)} services started successfully!")
            live.update(self.render_layout())

        # Post-deployment summary outside the live TUI
        self.console.major_section(f"{Symbols.SPARKLES} Deployment Complete: All Services Healthy")
        health_map = self.controller.get_status()
        render_health_table(self.console, health_map, self.services)
        render_endpoints_table(self.console, self.config.project_name, self.config.endpoints)
        return 0


def run_interactive_deployment(
    config: ProjectConfig,
    controller: LifecycleController,
    target_services: Optional[Sequence[str]] = None,
) -> int:
    """Launch the interactive deployment flow matching Compose-Pilot."""
    deployer = InteractiveDeployer(config, controller, target_services=target_services)
    return deployer.run()
