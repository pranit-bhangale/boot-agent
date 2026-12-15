"""Unit tests for service-manager configuration loading and validation."""

import pytest
from pathlib import Path
from config import build_project_config


def test_build_project_config_default():
    config = build_project_config("service.yaml")
    assert config.project_name == "boot-agent"
    assert len(config.services) == 4
    assert config.delay_between_services == 10

    # Verify exact sequential startup order
    expected_order = [
        "boot-authorization",
        "boot-mcp",
        "boot-analytics",
        "boot-ai",
    ]
    actual_order = [s.name for s in config.services]
    assert actual_order == expected_order

    # Verify ports
    ports = {s.name: s.port for s in config.services}
    assert ports["boot-authorization"] == 9000
    assert ports["boot-mcp"] == 8081
    assert ports["boot-analytics"] == 8082
    assert ports["boot-ai"] == 8080
