"""Configuration parsing, path resolution, and environment merging for Service Manager."""

import os
import sys
from pathlib import Path
from typing import Any, Optional

import yaml

from constants import DEFAULT_COOLDOWN, DEFAULT_INTERVAL, DEFAULT_MAX_WAIT
from exceptions import ConfigError
from models import ProjectConfig, ServiceDefinition


def find_config_file(cli_file: Optional[str] = None) -> Path:
    """Find the active service.yaml file from CLI argument or search standard locations."""
    if cli_file:
        path = Path(cli_file).resolve()
        if not path.is_file():
            raise ConfigError(f"Specified configuration file not found: {cli_file}")
        return path

    candidates = [
        Path.cwd() / "service.yaml",
        Path.cwd() / "service.yml",
        Path.cwd() / "services.yaml",
        Path.cwd() / "services.yml",
        Path.cwd().parent / "service.yaml",
        Path.cwd().parent / "service.yml",
        Path.cwd() / "service-manager" / "service.yaml",
    ]

    for p in candidates:
        if p.is_file():
            return p.resolve()

    raise ConfigError(
        "Could not find 'service.yaml' or 'services.yaml' in current or parent directory.\n"
        "Specify the file path explicitly using -f / --file <path>."
    )


def build_project_config(
    cli_file: Optional[str] = None,
    cli_project_name: Optional[str] = None,
    delay: Optional[int] = None,
    max_wait: int = DEFAULT_MAX_WAIT,
    interval: int = DEFAULT_INTERVAL,
    no_color: bool = False,
) -> ProjectConfig:
    """Load, validate, and construct a ProjectConfig object from service.yaml."""
    config_path = find_config_file(cli_file)

    try:
        with open(config_path, "r", encoding="utf-8") as f:
            raw_data = yaml.safe_load(f) or {}
    except Exception as e:
        raise ConfigError(f"Failed to read configuration file '{config_path}': {e}") from e

    if not isinstance(raw_data, dict):
        raise ConfigError(f"Invalid YAML structure in '{config_path}'. Root must be a key-value mapping.")

    # 1. Resolve project_root
    raw_root = raw_data.get("project_root", ".")
    config_dir = config_path.parent
    project_root = (config_dir / raw_root).resolve()

    # 2. Project Name
    project_name = cli_project_name or raw_data.get("project_name") or project_root.name

    # 3. Delay / Cooldown
    resolved_delay = delay if delay is not None else raw_data.get("delay_between_services", DEFAULT_COOLDOWN)
    try:
        delay_sec = int(resolved_delay)
    except (ValueError, TypeError):
        delay_sec = DEFAULT_COOLDOWN

    # 4. Global Env
    raw_global_env = raw_data.get("global_env", {})
    global_env: dict[str, str] = {}
    if isinstance(raw_global_env, dict):
        for k, v in raw_global_env.items():
            global_env[str(k)] = str(v)

    # 5. Services List
    raw_services = raw_data.get("local_services") or raw_data.get("services") or []
    if not isinstance(raw_services, list) or len(raw_services) == 0:
        raise ConfigError(f"No services found in '{config_path}'. Must define 'local_services' or 'services' list.")

    services: list[ServiceDefinition] = []
    seen_names: set[str] = set()

    for idx, item in enumerate(raw_services):
        if not isinstance(item, dict):
            raise ConfigError(f"Service at index {idx} in '{config_path}' must be a dictionary mapping.")

        name = str(item.get("name", "")).strip()
        if not name:
            raise ConfigError(f"Service at index {idx} in '{config_path}' is missing required 'name' field.")
        if name in seen_names:
            raise ConfigError(f"Duplicate service name '{name}' defined in '{config_path}'.")
        seen_names.add(name)

        display_name = str(item.get("display_name", name)).strip()
        raw_dir = item.get("directory", "")
        svc_dir = (project_root / raw_dir).resolve() if raw_dir else project_root

        exec_start = str(item.get("exec_start", "")).strip()
        if not exec_start:
            raise ConfigError(f"Service '{name}' is missing required 'exec_start' command.")

        # Normalize execution command across operating systems
        if sys.platform.startswith("win"):
            if exec_start.startswith("./gradlew"):
                exec_start = exec_start.replace("./gradlew", "gradlew.bat", 1)
            elif exec_start.startswith(".\\gradlew"):
                exec_start = exec_start.replace(".\\gradlew", "gradlew.bat", 1)
        else:
            if exec_start.startswith("gradlew.bat"):
                exec_start = exec_start.replace("gradlew.bat", "./gradlew", 1)

        try:
            port = int(item.get("port", 0))
        except (ValueError, TypeError):
            port = 0

        health_url = str(item.get("health_url", "")).strip()
        
        try:
            startup_timeout = int(item.get("startup_timeout", max_wait))
        except (ValueError, TypeError):
            startup_timeout = max_wait

        is_final_check = bool(item.get("is_final_check", False))

        raw_env = item.get("env", {})
        svc_env: dict[str, str] = {}
        if isinstance(raw_env, dict):
            for ek, ev in raw_env.items():
                svc_env[str(ek)] = str(ev)

        services.append(
            ServiceDefinition(
                name=name,
                display_name=display_name,
                directory=svc_dir,
                exec_start=exec_start,
                port=port,
                health_url=health_url,
                startup_timeout=startup_timeout,
                is_final_check=is_final_check,
                env=svc_env,
            )
        )

    # 6. Endpoints
    raw_endpoints = raw_data.get("endpoints", [])
    endpoints = [str(ep) for ep in raw_endpoints] if isinstance(raw_endpoints, list) else []

    return ProjectConfig(
        project_name=project_name,
        project_root=project_root,
        config_file=config_path,
        delay_between_services=delay_sec,
        global_env=global_env,
        services=services,
        endpoints=endpoints,
        max_wait=max_wait,
        interval=interval,
        no_color=no_color,
    )
