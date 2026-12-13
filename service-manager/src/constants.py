"""Constants, glyphs, spinner frames, and default configuration values."""

from typing import Final, Sequence

DEFAULT_MAX_WAIT: Final[int] = 90
DEFAULT_INTERVAL: Final[int] = 2
DEFAULT_COOLDOWN: Final[int] = 10
DEFAULT_LOG_TAIL: Final[int] = 100
DIAGNOSTIC_LOG_TAIL: Final[int] = 25

SPINNER_FRAMES: Final[Sequence[str]] = (
    "⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"
)


class Symbols:
    """UTF-8 symbols and glyphs for terminal output."""
    CHECK = "✓"
    CROSS = "✗"
    WARNING = "⚠"
    WAIT = "⏳"
    ROCKET = "🚀"
    HAMMER = "🔨"
    RECYCLE = "🔄"
    CHART = "📊"
    GLOBE = "🌐"
    PACKAGE = "📦"
    BROOM = "🧹"
    STOP = "🛑"
    TRASH = "🗑️"
    SPARKLES = "✨"
    SCROLL = "📜"
    BULB = "💡"
    CLIPBOARD = "📋"
    SEARCH = "🔍"
    DOT = "●"
    ARROW = "▶"
    BLOCK_FULL = "█"
    BLOCK_EMPTY = "░"


class PlainSymbols:
    """ASCII fallback glyphs for non-color or non-interactive terminals."""
    CHECK = "[OK]"
    CROSS = "[FAIL]"
    WARNING = "[WARN]"
    WAIT = "[WAIT]"
    ROCKET = "[START]"
    HAMMER = "[BUILD]"
    RECYCLE = "[RESTART]"
    CHART = "[STATUS]"
    GLOBE = "[ENDPOINTS]"
    PACKAGE = "[SVC]"
    BROOM = "[CLEAN]"
    STOP = "[STOP]"
    TRASH = "[DELETE]"
    SPARKLES = "[DONE]"
    SCROLL = "[LOGS]"
    BULB = "[INFO]"
    CLIPBOARD = "[CONFIG]"
    SEARCH = "[CHECK]"
    DOT = "*"
    ARROW = "->"
    BLOCK_FULL = "="
    BLOCK_EMPTY = "-"
