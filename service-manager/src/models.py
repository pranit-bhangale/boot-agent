"""Data models and value objects for Service Manager."""

from dataclasses import dataclass, field
from enum import Enum
from pathlib import Path
from typing import Optional


class ServiceState(str, Enum):
    """Normalized service status states."""
    HEALTHY = "healthy"
    RUNNING = "running"
    STARTING = "starting"
    STOPPED = "stopped"
    UNHEALTHY = "unhealthy"
    FAILED = "failed"
    UNKNOWN = "unknown"

    @property
    def is_healthy(self) -> bool:
        """True if state is confirmed healthy."""
        return self == ServiceState.HEALTHY

    @property
    def is_active(self) -> bool:
        """True if service process is currently active or healthy."""
        return self in (ServiceState.HEALTHY, ServiceState.RUNNING, ServiceState.STARTING)

    @property
    def is_terminal_failure(self) -> bool:
        """True if state indicates a failure requiring diagnosis."""
        return self in (ServiceState.FAILED, ServiceState.UNHEALTHY)


@dataclass(frozen=True)
class ServiceDefinition:
    """Parsed definition of a service in service.yaml."""
    name: str
    display_name: str
    directory: Path
    exec_start: str
    port: int
    health_url: str = ""
    startup_timeout: int = 90
    is_final_check: bool = False
    env: dict[str, str] = field(default_factory=dict)


@dataclass
class ServiceHealth:
    """Current runtime state, health, and process statistics for a service."""
    service: str
    state: ServiceState = ServiceState.STOPPED
    pid: Optional[int] = None
    port: int = 0
    port_open: bool = False
    health_status: str = "none"
    uptime_seconds: float = 0.0
    log_file: Optional[Path] = None
    exit_code: Optional[int] = None
    raw_info: str = ""


@dataclass
class ProjectConfig:
    """Active Service Manager project configuration settings."""
    project_name: str
    project_root: Path
    config_file: Path
    delay_between_services: int = 10
    global_env: dict[str, str] = field(default_factory=dict)
    services: list[ServiceDefinition] = field(default_factory=list)
    endpoints: list[str] = field(default_factory=list)
    max_wait: int = 90
    interval: int = 2
    no_color: bool = False

    @property
    def service_names(self) -> list[str]:
        """List of all registered service names in defined order."""
        return [s.name for s in self.services]

    def get_service(self, name: str) -> Optional[ServiceDefinition]:
        """Find service definition by name."""
        for s in self.services:
            if s.name == name:
                return s
        return None

    @property
    def state_dir(self) -> Path:
        """Path to state directory for storing PIDs."""
        return self.project_root / ".service-manager"

    @property
    def state_file(self) -> Path:
        """Path to JSON file storing active service PIDs."""
        base_name = self.config_file.stem
        return self.state_dir / f"{base_name}.pids.json"

    @property
    def logs_dir(self) -> Path:
        """Path to local logs directory."""
        return self.project_root / "logs"
