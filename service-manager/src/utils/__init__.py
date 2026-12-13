"""Utilities package for Service Manager."""

from utils.logger import get_logger, setup_logging
from utils.platform import get_terminal_width, supports_color
from utils.process import is_pid_alive, kill_process_tree, run_command

__all__ = [
    "get_logger",
    "setup_logging",
    "supports_color",
    "get_terminal_width",
    "run_command",
    "kill_process_tree",
    "is_pid_alive",
]
