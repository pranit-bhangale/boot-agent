"""TCP port and HTTP Actuator health monitoring probes."""

import re
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Callable, Optional

from constants import DIAGNOSTIC_LOG_TAIL
from models import ProjectConfig, ServiceDefinition, ServiceHealth, ServiceState
from utils.process import is_pid_alive


def test_tcp_port(port: int, host: str = "127.0.0.1", timeout: float = 0.5) -> bool:
    """Test if a TCP port is currently open and listening."""
    if not port or port <= 0:
        return False
    s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    s.settimeout(timeout)
    try:
        return s.connect_ex((host, port)) == 0
    except Exception:
        return False
    finally:
        s.close()


def test_http_health(url: str, timeout: float = 2.5) -> tuple[bool, str]:
    """Test an HTTP/HTTPS health endpoint (e.g. Spring Boot /actuator/health)."""
    if not url:
        return False, "no url configured"
    try:
        req = urllib.request.Request(
            url,
            headers={"User-Agent": "service-manager-health/1.0", "Accept": "application/json, text/plain, */*"},
        )
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            code = resp.getcode()
            body = resp.read(512).decode("utf-8", errors="ignore")
            # Spring Boot actuator response typically includes "status":"UP"
            if code == 200:
                if '"status":"UP"' in body or '"UP"' in body or not body.strip().startswith("{"):
                    return True, "UP (200)"
                return True, f"HTTP {code}"
            return False, f"HTTP {code}"
    except urllib.error.HTTPError as e:
        return False, f"HTTP {e.code}"
    except Exception as e:
        err_msg = str(e)
        if "10061" in err_msg or "refused" in err_msg.lower():
            return False, "connection refused"
        if "10013" in err_msg or "forbidden" in err_msg.lower():
            return False, "down"
        return False, "unreachable"


def get_port_owners(port: int) -> list[int]:
    """Find all process IDs currently listening on a given port."""
    if not port or port <= 0:
        return []
    owners: list[int] = []

    if sys.platform.startswith("win"):
        try:
            output = subprocess.check_output(
                ["netstat.exe", "-ano", "-p", "tcp"],
                text=True,
                stderr=subprocess.DEVNULL,
            )
            # Find lines like: TCP    0.0.0.0:8080    0.0.0.0:0    LISTENING    1234
            pattern = re.compile(rf":{port}\s+.*LISTENING\s+(\d+)", re.IGNORECASE)
            for line in output.splitlines():
                m = pattern.search(line)
                if m:
                    pid = int(m.group(1))
                    if pid > 4 and pid not in owners:
                        owners.append(pid)
        except Exception:
            pass
    else:
        try:
            output = subprocess.check_output(["lsof", "-i", f":{port}", "-t"], text=True, stderr=subprocess.DEVNULL)
            for line in output.splitlines():
                if line.strip().isdigit():
                    pid = int(line.strip())
                    if pid not in owners:
                        owners.append(pid)
        except Exception:
            pass

    return owners


def get_diagnostic_logs(log_file: Optional[Path], tail_lines: int = DIAGNOSTIC_LOG_TAIL) -> str:
    """Read the trailing lines of a service log file for failure diagnosis."""
    if not log_file or not log_file.is_file():
        return "(no log file found)"
    try:
        with open(log_file, "r", encoding="utf-8", errors="replace") as f:
            lines = f.readlines()
            return "".join(lines[-tail_lines:]).strip()
    except Exception as e:
        return f"(error reading log file: {e})"


class HealthMonitor:
    """Monitors service health and polls TCP and HTTP states."""

    def __init__(self, config: ProjectConfig) -> None:
        self.config = config

    def check_service_health(self, service: ServiceDefinition, pid: Optional[int]) -> ServiceHealth:
        """Inspect runtime state for a single service."""
        log_file = self.config.logs_dir / f"{service.name}.log"
        port_open = test_tcp_port(service.port) if service.port > 0 else False
        alive = is_pid_alive(pid) if pid else False

        health_ok = False
        health_status = "down"
        if port_open:
            if service.health_url:
                health_ok, health_status = test_http_health(service.health_url)
            else:
                health_ok = True
                health_status = "port open"
        elif alive:
            health_status = "starting..."

        if health_ok:
            state = ServiceState.HEALTHY
        elif port_open:
            state = ServiceState.STARTING
        elif alive:
            state = ServiceState.STARTING
        else:
            state = ServiceState.STOPPED

        return ServiceHealth(
            service=service.name,
            state=state,
            pid=pid if alive else None,
            port=service.port,
            port_open=port_open,
            health_status=health_status,
            log_file=log_file if log_file.exists() else None,
        )

    def poll_all(self, pids: dict[str, int]) -> dict[str, ServiceHealth]:
        """Poll health states for all defined services."""
        results: dict[str, ServiceHealth] = {}
        for svc in self.config.services:
            pid = pids.get(svc.name)
            results[svc.name] = self.check_service_health(svc, pid)
        return results

    def wait_for_healthy(
        self,
        service: ServiceDefinition,
        pid: int,
        timeout: Optional[int] = None,
        status_callback: Optional[Callable[[str, str], None]] = None,
    ) -> tuple[bool, str]:
        """Poll service until confirmed healthy or timeout occurs."""
        max_time = timeout or service.startup_timeout or self.config.max_wait
        start = time.time()
        interval = self.config.interval

        while time.time() - start < max_time:
            # Check if process is still running
            if not is_pid_alive(pid):
                return False, "process exited unexpectedly"

            # Check HTTP health
            if service.health_url:
                is_up, reason = test_http_health(service.health_url)
                if is_up:
                    return True, "healthy"
                port_up = test_tcp_port(service.port) if service.port > 0 else False
                phase = "port open, waiting for HTTP health" if port_up else "booting..."
                if status_callback:
                    elapsed = int(time.time() - start)
                    status_callback(phase, f"{elapsed}s/{max_time}s")
            elif service.port > 0:
                if test_tcp_port(service.port):
                    return True, "healthy"
                if status_callback:
                    elapsed = int(time.time() - start)
                    status_callback("waiting for port to open", f"{elapsed}s/{max_time}s")
            else:
                # No port or health url, just check process alive
                if is_pid_alive(pid):
                    return True, "running"

            time.sleep(interval)

        return False, "startup timeout"
