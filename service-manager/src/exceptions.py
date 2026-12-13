"""Custom typed exceptions for Service Manager."""

from typing import Sequence


class ServiceManagerError(Exception):
    """Base exception class for all Service Manager errors."""
    def __init__(self, message: str, exit_code: int = 1) -> None:
        super().__init__(message)
        self.message = message
        self.exit_code = exit_code


class ConfigError(ServiceManagerError):
    """Raised when configuration validation or file parsing fails."""
    pass


class ServiceNotFoundError(ServiceManagerError):
    """Raised when an operation targets an unknown service name."""
    def __init__(self, requested_name: str, available_services: Sequence[str]) -> None:
        available_str = ", ".join(available_services) if available_services else "(none)"
        msg = f"Service '{requested_name}' not found in configuration. Available services: {available_str}"
        super().__init__(msg, exit_code=2)
        self.requested_name = requested_name
        self.available_services = available_services


class HealthCheckTimeoutError(ServiceManagerError):
    """Raised when a service fails to become healthy within the allowed timeout."""
    def __init__(self, service_name: str, timeout_seconds: int, last_error: str = "") -> None:
        msg = f"Service '{service_name}' failed health checks after {timeout_seconds} seconds."
        if last_error:
            msg += f" Last error: {last_error}"
        super().__init__(msg, exit_code=3)
        self.service_name = service_name
        self.timeout_seconds = timeout_seconds
        self.last_error = last_error


class ProcessCancelledError(ServiceManagerError):
    """Raised when an ongoing deployment or command is cancelled by the user."""
    def __init__(self, message: str = "Operation cancelled by user.") -> None:
        super().__init__(message, exit_code=130)


class ServiceStartupError(ServiceManagerError):
    """Raised when a service process exits prematurely or fails to spawn."""
    pass
