"""Master lifecycle controller orchestrating start, stop, restart, and status."""

from pathlib import Path
from typing import Optional

from core.health import HealthMonitor, get_diagnostic_logs, test_tcp_port
from core.process_manager import ProcessManager
from exceptions import ServiceNotFoundError
from models import ProjectConfig, ServiceDefinition, ServiceHealth, ServiceState
from utils.logger import get_logger

logger = get_logger("service-manager.controller")


class LifecycleController:
    """Master controller orchestrating sequential startup and teardown of local microservices."""

    def __init__(self, config: ProjectConfig) -> None:
        self.config = config
        self.process_manager = ProcessManager(config)
        self.health = HealthMonitor(config)
        logger.debug("LifecycleController initialized with %d services", len(config.services))

    def get_service_or_raise(self, name: str) -> ServiceDefinition:
        """Retrieve service definition or raise ServiceNotFoundError."""
        svc = self.config.get_service(name)
        if not svc:
            logger.error("Service '%s' not found in configuration", name)
            raise ServiceNotFoundError(name, self.config.service_names)
        return svc

    def get_status(self) -> dict[str, ServiceHealth]:
        """Poll health and runtime state for all services."""
        pids = self.process_manager.load_pids()
        logger.debug("Polling health status with active PIDs: %s", pids)
        return self.health.poll_all(pids)

    def stop_service(self, name: str) -> bool:
        """Stop a single service by name."""
        svc = self.get_service_or_raise(name)
        logger.info("Stopping single service: %s (port: %s)", svc.name, svc.port)
        return self.process_manager.stop_service_process(svc)

    def stop_all(self) -> None:
        """Stop all services in reverse order (9 -> ... -> 1)."""
        logger.info("Stopping all services in reverse sequential order")
        for svc in reversed(self.config.services):
            logger.info("Terminating process tree for service: %s", svc.name)
            self.process_manager.stop_service_process(svc)

    def get_diagnostic_logs_for(self, service_name: str, lines: int = 25) -> str:
        """Retrieve last log lines for a failed service."""
        log_file = self.config.logs_dir / f"{service_name}.log"
        return get_diagnostic_logs(log_file, tail_lines=lines)
