"""Interactive terminal menus and safety confirmation dialogs."""

import sys
from typing import Optional

from ui.console import PilotConsole


def prompt_stop_scope(console: PilotConsole, project_name: str) -> str:
    """Display interactive menu for selecting stop teardown action.
    
    Returns:
        'stop': Just stop running service processes (keep logs)
        'logs': Stop processes and delete/clean log files
        'cancel': Abort stop operation
    """
    console.major_section(f"🛑 Stop Project [{project_name}]")
    console.minor_section("Select teardown action:")
    console.print("  [info]1)[/info] Stop all services (keep log files) [default]")
    console.print("  [info]2)[/info] Stop all services and purge log files")
    console.print("  [info]3)[/info] Cancel")
    console.print()

    try:
        choice = input("Select option [1-3] (default: 1): ").strip()
    except (EOFError, KeyboardInterrupt):
        return "cancel"

    if choice in ("1", ""):
        return "stop"
    elif choice == "2":
        return "logs"
    else:
        return "cancel"


def prompt_service_selection(console: PilotConsole, services: list[str]) -> Optional[str]:
    """Display numbered list of services for interactive log tailing."""
    console.minor_section("Select a service to view live logs:")
    for idx, s in enumerate(services, 1):
        console.print(f"  [info]{idx:>2})[/info] {s:<24}")
    all_idx = len(services) + 1
    console.print(f"  [info]{all_idx:>2})[/info] all services (interleaved)")
    console.print()

    try:
        val = input(f"Select service [1-{all_idx}]: ").strip()
        if not val:
            return ""
        num = int(val)
        if 1 <= num <= len(services):
            return services[num - 1]
        elif num == all_idx:
            return ""
        else:
            console.warning("Invalid choice. Streaming logs for all services...")
            return ""
    except (ValueError, EOFError, KeyboardInterrupt):
        return ""
