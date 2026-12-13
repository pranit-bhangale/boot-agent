"""Structured Python logging configuration and logger factory for Service Manager."""

import logging
import os
import sys
from pathlib import Path
from typing import Optional

DEFAULT_LOG_FORMAT = "%(asctime)s [%(levelname)s] [%(name)s]: %(message)s"
DEFAULT_DATE_FORMAT = "%Y-%m-%d %H:%M:%S"

_ROOT_LOGGER_INITIALIZED = False


def setup_logging(
    log_file: Optional[Path] = None,
    level: int = logging.INFO,
    console_output: bool = False,
    app_name: str = "service-manager",
) -> logging.Logger:
    """Configure root and application loggers with file and optional console handlers."""
    global _ROOT_LOGGER_INITIALIZED

    # Environment variable LOG_LEVEL override
    env_level = os.environ.get("LOG_LEVEL", "").upper()
    if env_level in ("DEBUG", "INFO", "WARNING", "WARN", "ERROR", "CRITICAL"):
        level = getattr(logging, "WARNING" if env_level == "WARN" else env_level)

    root_logger = logging.getLogger(app_name)
    root_logger.setLevel(level)

    # Clear existing handlers to prevent duplicate logs on re-init
    if root_logger.hasHandlers():
        root_logger.handlers.clear()

    formatter = logging.Formatter(DEFAULT_LOG_FORMAT, datefmt=DEFAULT_DATE_FORMAT)

    # 1. File Handler (writes to logs/service-manager.log)
    if log_file:
        try:
            log_file.parent.mkdir(parents=True, exist_ok=True)
            file_handler = logging.FileHandler(str(log_file), encoding="utf-8")
            file_handler.setLevel(level)
            file_handler.setFormatter(formatter)
            root_logger.addHandler(file_handler)
        except Exception:
            pass

    # 2. Console Handler (for verbose / debug mode or when console_output=True)
    if console_output:
        console_handler = logging.StreamHandler(sys.stderr)
        console_handler.setLevel(level)
        console_handler.setFormatter(formatter)
        root_logger.addHandler(console_handler)

    _ROOT_LOGGER_INITIALIZED = True
    return root_logger


def get_logger(name: str = "service-manager") -> logging.Logger:
    """Retrieve a namespaced logger."""
    return logging.getLogger(name)
