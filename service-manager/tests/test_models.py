"""Unit tests for service-manager data models."""

from pathlib import Path
from models import ServiceState, ServiceDefinition, ServiceHealth


def test_service_state():
    assert ServiceState.HEALTHY.is_healthy
    assert ServiceState.HEALTHY.is_active
    assert ServiceState.RUNNING.is_active
    assert ServiceState.STARTING.is_active
    assert not ServiceState.STOPPED.is_active
    assert ServiceState.FAILED.is_terminal_failure
    assert ServiceState.UNHEALTHY.is_terminal_failure


def test_service_definition():
    svc = ServiceDefinition(
        name="test-svc",
        display_name="Test Service",
        directory=Path("services/test"),
        exec_start="cmd.exe",
        port=8080,
    )
    assert svc.name == "test-svc"
    assert svc.port == 8080
    assert svc.startup_timeout == 90
