"""Data models and value objects for Key-Pilot."""

from dataclasses import dataclass, field
from enum import Enum
from pathlib import Path
from typing import Optional

from constants import (
    DEFAULT_BITS,
    DEFAULT_COPY_DEST,
    DEFAULT_KEY_DIR,
    DEFAULT_PRIVATE_KEY,
    DEFAULT_PUBLIC_KEY,
)


class KeyState(str, Enum):
    """Normalized RSA key pair health states."""
    VALID = "valid"
    INVALID = "invalid"
    PARTIAL = "partial"
    MISSING = "missing"
    ERROR = "error"

    @property
    def is_healthy(self) -> bool:
        """True if key pair exists and cryptographically matches."""
        return self == KeyState.VALID

    @property
    def is_error(self) -> bool:
        """True if state indicates mismatch, corruption, or error."""
        return self in (KeyState.INVALID, KeyState.ERROR)


class KeyScope(str, Enum):
    """Target key selection scope."""
    BOTH = "both"
    PRIVATE = "private"
    PUBLIC = "public"

    @classmethod
    def parse(cls, value: str) -> "KeyScope":
        """Parse string into KeyScope with helpful error."""
        normalized = value.strip().lower()
        for member in cls:
            if member.value == normalized:
                return member
        raise ValueError(f"Invalid key scope '{value}'. Expected one of: both, private, public")


@dataclass
class KeyFileInfo:
    """Inspection metadata for a single PEM key file."""
    role: str  # "private" or "public"
    path: Path
    exists: bool = False
    size_bytes: int = 0
    permissions: str = "-"
    bits: Optional[int] = None
    md5_modulus: str = ""
    sha256_modulus: str = ""
    modified_at: str = "-"
    error: str = ""


@dataclass
class ValidationResult:
    """Cryptographic validation result for an RSA key pair."""
    is_valid: bool
    state: KeyState
    private_info: KeyFileInfo
    public_info: KeyFileInfo
    private_md5: str = ""
    public_md5: str = ""
    private_sha256: str = ""
    public_sha256: str = ""
    bits: Optional[int] = None
    messages: list[str] = field(default_factory=list)
    summary: str = ""


@dataclass
class OperationResult:
    """Outcome summary for key generation, copy, or removal actions."""
    operation: str
    success: bool
    messages: list[str] = field(default_factory=list)
    affected_paths: list[Path] = field(default_factory=list)


@dataclass
class KeyConfig:
    """Active Key-Pilot configuration settings."""
    project_name: str = "key-pilot"
    key_dir: Path = field(default_factory=lambda: Path(DEFAULT_KEY_DIR))
    bits: int = DEFAULT_BITS
    private_name: str = DEFAULT_PRIVATE_KEY
    public_name: str = DEFAULT_PUBLIC_KEY
    dest_dir: Path = field(default_factory=lambda: Path(DEFAULT_COPY_DEST))
    config_file: Optional[Path] = None
    no_color: bool = False
    force: bool = False
    dry_run: bool = False

    @property
    def resolved_key_dir(self) -> Path:
        """Expanded key directory path."""
        return Path(self.key_dir).expanduser()

    @property
    def private_path(self) -> Path:
        """Full path to private key file."""
        return self.resolved_key_dir / self.private_name

    @property
    def public_path(self) -> Path:
        """Full path to public key file."""
        return self.resolved_key_dir / self.public_name

    @property
    def resolved_dest_dir(self) -> Path:
        """Expanded copy destination directory."""
        return Path(self.dest_dir).expanduser()

    @property
    def logs_dir(self) -> Path:
        """Path to local logs directory."""
        return Path("logs")

    def to_dict(self) -> dict[str, str | int]:
        """Serialize persistent configuration fields."""
        return {
            "path": str(self.key_dir),
            "bits": int(self.bits),
            "private": self.private_name,
            "public": self.public_name,
            "dest": str(self.dest_dir),
        }
