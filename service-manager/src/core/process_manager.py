"""Background process lifecycle management, PID persistence, and port cleanup."""

import json
import os
import subprocess
import sys
import time
from pathlib import Path
from typing import Optional

from core.health import get_port_owners, test_tcp_port
from models import ProjectConfig, ServiceDefinition
from utils.logger import get_logger
from utils.process import is_pid_alive, kill_process_tree

logger = get_logger("service-manager.process_manager")


class ProcessManager:
    """Manages spawning background service processes, tracking PIDs, and clean shutdown."""

    def __init__(self, config: ProjectConfig) -> None:
        self.config = config
        self.config.state_dir.mkdir(parents=True, exist_ok=True)
        self.config.logs_dir.mkdir(parents=True, exist_ok=True)

    def load_pids(self) -> dict[str, int]:
        """Load currently tracked service PIDs from disk."""
        if not self.config.state_file.is_file():
            return {}
        try:
            with open(self.config.state_file, "r", encoding="utf-8") as f:
                data = json.load(f)
                return {k: int(v) for k, v in data.items() if isinstance(v, (int, str)) and str(v).isdigit()}
        except Exception:
            return {}

    def save_pids(self, pids: dict[str, int]) -> None:
        """Persist tracked service PIDs to disk."""
        try:
            with open(self.config.state_file, "w", encoding="utf-8") as f:
                json.dump(pids, f, indent=2)
        except Exception:
            pass

    def get_service_pid(self, service_name: str) -> Optional[int]:
        """Get PID for a service, verifying if it is still alive."""
        pids = self.load_pids()
        pid = pids.get(service_name)
        if pid and is_pid_alive(pid):
            return pid
        return None

    def start_service_process(self, service: ServiceDefinition) -> int:
        """Launch service as a detached background process and record its PID."""
        # 1. Merge environment variables
        env = os.environ.copy()
        env.update(self.config.global_env)
        env.update(service.env)
        # Ensure UTF-8 IO
        env["PYTHONIOENCODING"] = "utf-8"

        # 2. Prepare log file
        log_file = self.config.logs_dir / f"{service.name}.log"
        log_fp = open(log_file, "a", encoding="utf-8", buffering=1)

        # 3. Spawn process detached
        if sys.platform.startswith("win"):
            # Use CREATE_NEW_PROCESS_GROUP
            creationflags = subprocess.CREATE_NEW_PROCESS_GROUP
            proc = subprocess.Popen(
                service.exec_start,
                cwd=str(service.directory),
                env=env,
                stdout=log_fp,
                stderr=subprocess.STDOUT,
                shell=True,
                creationflags=creationflags,
            )
        else:
            proc = subprocess.Popen(
                service.exec_start,
                cwd=str(service.directory),
                env=env,
                stdout=log_fp,
                stderr=subprocess.STDOUT,
                shell=True,
                preexec_fn=os.setsid,
            )

        pid = proc.pid
        logger.info("Launched service '%s' with PID %d (exec: %s)", service.name, pid, service.exec_start)
        # Update state
        pids = self.load_pids()
        pids[service.name] = pid
        self.save_pids(pids)

        return pid

    def stop_service_process(self, service: ServiceDefinition, timeout_seconds: int = 15) -> bool:
        """Gracefully stop a service process, kill its process tree, and release bound ports."""
        pids = self.load_pids()
        pid = pids.get(service.name)

        if pid and is_pid_alive(pid):
            kill_process_tree(pid)

        # Check for port listeners and terminate any residual port owners
        if service.port > 0 and test_tcp_port(service.port):
            for owner_pid in get_port_owners(service.port):
                kill_process_tree(owner_pid)

        # Wait for port to be released
        if service.port > 0:
            start_wait = time.time()
            while test_tcp_port(service.port) and (time.time() - start_wait < timeout_seconds):
                time.sleep(0.3)

        # Clean state
        if service.name in pids:
            del pids[service.name]
            self.save_pids(pids)

        return not (service.port > 0 and test_tcp_port(service.port))

    def clean_logs(self, service_name: Optional[str] = None) -> None:
        """Purge log file(s)."""
        if service_name:
            log_file = self.config.logs_dir / f"{service_name}.log"
            if log_file.is_file():
                try:
                    log_file.unlink()
                except Exception:
                    pass
        else:
            if self.config.logs_dir.is_dir():
                for f in self.config.logs_dir.glob("*.log"):
                    try:
                        f.unlink()
                    except Exception:
                        pass
