"""Constants, glyphs, spinner frames, and default configuration values."""

from typing import Final, Sequence

DEFAULT_KEY_DIR: Final[str] = "./key"
DEFAULT_BITS: Final[int] = 2048
MIN_BITS: Final[int] = 512
RECOMMENDED_MIN_BITS: Final[int] = 2048
MAX_BITS: Final[int] = 16384
DEFAULT_PRIVATE_KEY: Final[str] = "private_key.pem"
DEFAULT_PUBLIC_KEY: Final[str] = "public_key.pem"
DEFAULT_COPY_DEST: Final[str] = "./key_copy"
DEFAULT_CONFIG_FILE: Final[str] = ".key-pilot.json"

SUPPORTED_KEY_BITS: Final[tuple[int, ...]] = (1024, 2048, 3072, 4096)

SPINNER_FRAMES: Final[Sequence[str]] = (
    "⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"
)


class Symbols:
    """UTF-8 symbols and glyphs for terminal output."""
    CHECK = "✓"
    CROSS = "✗"
    WARNING = "⚠"
    WAIT = "⏳"
    KEY = "🔑"
    LOCK = "🔒"
    UNLOCK = "🔓"
    SHIELD = "🛡️"
    ROCKET = "🚀"
    RECYCLE = "🔄"
    CHART = "📊"
    PACKAGE = "📦"
    BROOM = "🧹"
    TRASH = "🗑️"
    SPARKLES = "✨"
    SCROLL = "📜"
    BULB = "💡"
    CLIPBOARD = "📋"
    SEARCH = "🔍"
    GEAR = "⚙️"
    FOLDER = "📁"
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
    KEY = "[KEY]"
    LOCK = "[PRIV]"
    UNLOCK = "[PUB]"
    SHIELD = "[VALID]"
    ROCKET = "[GEN]"
    RECYCLE = "[ROTATE]"
    CHART = "[STATUS]"
    PACKAGE = "[COPY]"
    BROOM = "[CLEAN]"
    TRASH = "[DELETE]"
    SPARKLES = "[DONE]"
    SCROLL = "[LOGS]"
    BULB = "[INFO]"
    CLIPBOARD = "[CONFIG]"
    SEARCH = "[CHECK]"
    GEAR = "[SETTINGS]"
    FOLDER = "[DIR]"
    DOT = "*"
    ARROW = "->"
    BLOCK_FULL = "="
    BLOCK_EMPTY = "-"
