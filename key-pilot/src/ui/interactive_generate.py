"""Interactive real-time Terminal UI for Key-Pilot RSA key generation lifecycle."""

import datetime
import time
from typing import Optional

from rich import box
from rich.console import Group
from rich.live import Live
from rich.panel import Panel
from rich.table import Table
from rich.text import Text

from constants import RECOMMENDED_MIN_BITS, SPINNER_FRAMES, Symbols
from core.controller import KeyLifecycleController
from exceptions import KeyPilotError, ProcessCancelledError
from models import KeyConfig, ValidationResult
from ui.console import PilotConsole
from ui.tables import render_status_table, render_validation_table
from utils.platform import get_terminal_width


class InteractiveKeyGenerator:
    """Manages live Rich progress UI during `key-pilot generate`."""

    STEPS = [
        ("prereq", "Verify OpenSSL Engine"),
        ("priv", "Generate RSA Private Key"),
        ("pub", "Extract RSA Public Key"),
        ("verify", "Verify Modulus & Fingerprints"),
    ]

    def __init__(self, config: KeyConfig, controller: KeyLifecycleController) -> None:
        self.config = config
        self.controller = controller
        self.console = PilotConsole(no_color=config.no_color)
        self.start_time = time.time()
        self.frame_idx = 0
        self.active_phase = "Initializing..."
        self.phase_number = 1
        self.total_phases = len(self.STEPS)
        self.overall_percent = 0
        self.events: list[str] = []
        self.is_success = False
        self.has_error = False
        self.step_data: dict[str, dict[str, str]] = {
            key: {"status": "pending", "detail": "Queued"}
            for key, _ in self.STEPS
        }

    def add_event(self, text: str) -> None:
        """Append a timestamped event to the live activity feed."""
        now_str = datetime.datetime.now().strftime("%H:%M:%S")
        self.events.append(f"[{now_str}] {text}")
        if len(self.events) > 15:
            self.events.pop(0)

    def _render_header(self, term_w: int = 100) -> Panel:
        now_str = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        title_text = Text()
        title_text.append(f"{Symbols.KEY} KEY-PILOT RSA KEY GENERATION ", style="bold cyan")
        title_text.append(f"[{self.config.project_name}]", style="bold yellow")

        sub_text = Text()
        sub_text.append(
            f"Folder: {self.config.resolved_key_dir}  •  RSA-{self.config.bits}  •  Time: {now_str}",
            style="dim",
        )

        border_style = "bold green" if self.is_success else ("bold red" if self.has_error else "cyan")
        return Panel(
            Text.assemble(title_text, "\n", sub_text),
            border_style=border_style,
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _render_progress_bar(self, term_w: int = 100) -> Panel:
        elapsed = time.time() - self.start_time
        spinner = SPINNER_FRAMES[self.frame_idx % len(SPINNER_FRAMES)]
        pct = self.overall_percent
        bar_width = max(10, min(32, term_w - 65))
        filled = int(bar_width * (pct / 100))
        unfilled = bar_width - filled

        if self.config.no_color:
            bar_char = "#" * filled
            unfilled_char = "-" * unfilled
        else:
            bar_char = "\u2501" * filled
            unfilled_char = "\u2500" * unfilled

        done_steps = sum(1 for v in self.step_data.values() if v["status"] == "done")

        progress_text = Text()
        progress_text.append(f" Phase [{self.phase_number}/{self.total_phases}]: ", style="bold")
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
        progress_text.append(
            f"  ({done_steps}/{self.total_phases} Steps)  •  Elapsed: {elapsed:.1f}s",
            style="dim cyan",
        )

        border_style = "bold green" if self.is_success else ("bold red" if self.has_error else "blue")
        return Panel(
            progress_text,
            title="Generation Progress",
            border_style=border_style,
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _render_steps_table(self) -> Panel:
        table = Table(
            box=box.SIMPLE_HEAD,
            header_style="bold cyan",
            expand=True,
            show_edge=False,
            padding=(0, 1),
        )
        table.add_column("#", width=3, justify="right", style="dim")
        table.add_column("Pipeline Stage", min_width=26, style="bold white")
        table.add_column("Status", width=14, justify="center")
        table.add_column("Detail", min_width=28, style="dim white")

        spinner = SPINNER_FRAMES[self.frame_idx % len(SPINNER_FRAMES)]

        for idx, (key, title) in enumerate(self.STEPS, 1):
            info = self.step_data[key]
            st = info["status"]
            detail = info["detail"]

            if st == "done":
                status_text = Text(f"{Symbols.CHECK} DONE", style="bold green")
            elif st == "running":
                status_text = Text(f"{spinner} RUNNING", style="bold yellow")
            elif st == "failed":
                status_text = Text(f"{Symbols.CROSS} FAILED", style="bold red")
            else:
                status_text = Text(f"{Symbols.DOT} PENDING", style="dim")

            table.add_row(str(idx), title, status_text, detail)

        return Panel(
            table,
            title="Cryptographic Pipeline",
            border_style="cyan",
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _render_activity_feed(self) -> Panel:
        feed_text = Text()
        if not self.events:
            feed_text.append("  Waiting for pipeline events...", style="dim")
        else:
            for i, ev in enumerate(self.events[-6:]):
                end_char = "\n" if i < len(self.events[-6:]) - 1 else ""
                if Symbols.CHECK in ev or "VALID" in ev:
                    feed_text.append(f"  {ev}{end_char}", style="green")
                elif Symbols.CROSS in ev or "ERROR" in ev or "FAILED" in ev:
                    feed_text.append(f"  {ev}{end_char}", style="bold red")
                else:
                    feed_text.append(f"  {ev}{end_char}", style="dim")

        return Panel(
            feed_text,
            title=f"{Symbols.SCROLL} Live Activity Feed",
            border_style="dim cyan",
            box=box.ROUNDED,
            padding=(0, 1),
        )

    def _render_view(self) -> Group:
        self.frame_idx += 1
        term_w = get_terminal_width()
        return Group(
            self._render_header(term_w),
            self._render_progress_bar(term_w),
            self._render_steps_table(),
            self._render_activity_feed(),
        )

    def execute(self) -> int:
        """Run interactive RSA key generation pipeline with live status updates."""
        validation_res: Optional[ValidationResult] = None
        try:
            if self.config.bits < RECOMMENDED_MIN_BITS:
                self.add_event(
                    f"Warning: {self.config.bits}-bit RSA is below recommended {RECOMMENDED_MIN_BITS}-bit strength"
                )

            self.add_event(f"Target key directory: {self.config.resolved_key_dir}")

            with Live(self._render_view(), refresh_per_second=6, transient=False) as live:
                # Step 1: OpenSSL prerequisite
                self.phase_number = 1
                self.active_phase = "Verifying OpenSSL Engine"
                self.step_data["prereq"] = {"status": "running", "detail": "Checking OpenSSL CLI..."}
                self.overall_percent = 15
                live.update(self._render_view())

                openssl_ver = self.controller.check_prerequisites()
                self.step_data["prereq"] = {"status": "done", "detail": openssl_ver}
                self.add_event(f"{Symbols.CHECK} OpenSSL ready: {openssl_ver}")

                if self.config.dry_run:
                    self.step_data["priv"] = {"status": "done", "detail": "[dry-run] Skipped"}
                    self.step_data["pub"] = {"status": "done", "detail": "[dry-run] Skipped"}
                    self.step_data["verify"] = {"status": "done", "detail": "[dry-run] Skipped"}
                    self.overall_percent = 100
                    self.is_success = True
                    self.active_phase = "Dry-Run Complete"
                    self.add_event(f"{Symbols.CHECK} Dry-run simulated RSA-{self.config.bits} key generation")
                    live.update(self._render_view())
                    return 0

                # Step 2: Private Key
                self.phase_number = 2
                self.active_phase = f"Generating RSA-{self.config.bits} Private Key"
                self.step_data["priv"] = {
                    "status": "running",
                    "detail": f"Writing {self.config.private_path}...",
                }
                self.overall_percent = 40
                live.update(self._render_view())

                self.controller.engine.generate_private_key(self.config.private_path, self.config.bits)
                self.step_data["priv"] = {
                    "status": "done",
                    "detail": str(self.config.private_path),
                }
                self.add_event(f"{Symbols.CHECK} Private key generated ({self.config.bits}-bit)")

                # Step 3: Public Key
                self.phase_number = 3
                self.active_phase = "Extracting RSA Public Key"
                self.step_data["pub"] = {
                    "status": "running",
                    "detail": f"Writing {self.config.public_path}...",
                }
                self.overall_percent = 70
                live.update(self._render_view())

                self.controller.engine.extract_public_key(self.config.private_path, self.config.public_path)
                self.step_data["pub"] = {
                    "status": "done",
                    "detail": str(self.config.public_path),
                }
                self.add_event(f"{Symbols.CHECK} Public key derived from private key")

                # Step 4: Cryptographic Modulus Verification
                self.phase_number = 4
                self.active_phase = "Verifying Cryptographic Modulus Match"
                self.step_data["verify"] = {"status": "running", "detail": "Computing MD5 & SHA-256..."}
                self.overall_percent = 90
                live.update(self._render_view())

                validation_res = self.controller.validate()
                if not validation_res.is_valid:
                    self.step_data["verify"] = {"status": "failed", "detail": "Modulus mismatch"}
                    self.has_error = True
                    self.add_event(f"{Symbols.CROSS} Modulus verification failed")
                    live.update(self._render_view())
                    return 1

                self.step_data["verify"] = {
                    "status": "done",
                    "detail": f"MD5 {validation_res.private_md5[:12]}... (VALID)",
                }
                self.overall_percent = 100
                self.is_success = True
                self.active_phase = "RSA Key Pair Ready & Verified"
                self.add_event(f"{Symbols.CHECK} Cryptographic verification passed (VALID)")
                live.update(self._render_view())

            if validation_res:
                elapsed = time.time() - self.start_time
                self.console.print()
                self.console.success(
                    f"RSA-{self.config.bits} key pair generated and verified in {elapsed:.1f}s"
                )
                self.console.print()
                render_status_table(self.console, validation_res)
                render_validation_table(self.console, validation_res)
                self.console.print()
                self.console.tip("Inspect Status", "key-pilot status")
                self.console.tip("Copy Public Key", f"key-pilot copy public -d {self.config.dest_dir}")
                self.console.tip("TUI Dashboard", "key-pilot ui")
                self.console.print()

            return 0

        except ProcessCancelledError:
            self.console.print("\n[dim yellow]Key generation aborted by user.[/dim yellow]")
            return 130
        except KeyPilotError as exc:
            self.console.error(exc.message)
            return exc.exit_code
        except KeyboardInterrupt:
            self.console.print("\n[dim yellow]Key generation interrupted.[/dim yellow]")
            return 130


def run_interactive_generation(config: KeyConfig, controller: KeyLifecycleController) -> int:
    """Launch the interactive RSA key generation workflow."""
    generator = InteractiveKeyGenerator(config, controller)
    return generator.execute()
