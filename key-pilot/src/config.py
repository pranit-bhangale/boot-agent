"""Configuration discovery, validation, and persistence for Key-Pilot."""

import json
import os
import re
import tempfile
from pathlib import Path
from typing import Any, Optional

from constants import (
    DEFAULT_BITS,
    DEFAULT_CONFIG_FILE,
    DEFAULT_COPY_DEST,
    DEFAULT_KEY_DIR,
    DEFAULT_PRIVATE_KEY,
    DEFAULT_PUBLIC_KEY,
    MAX_BITS,
    MIN_BITS,
)
from exceptions import ConfigurationError
from models import KeyConfig

# Backward-compatible DEFAULTS mapping
DEFAULTS: dict[str, str] = {
    "path": DEFAULT_KEY_DIR,
    "bits": str(DEFAULT_BITS),
    "private": DEFAULT_PRIVATE_KEY,
    "public": DEFAULT_PUBLIC_KEY,
    "dest": DEFAULT_COPY_DEST,
}


def normalize_name(raw: str) -> str:
    """Normalize a string into a safe project identifier."""
    lowered = raw.strip().lower()
    cleaned = re.sub(r"[^a-z0-9]+", "-", lowered)
    return cleaned.strip("-") or "key-pilot"


def detect_project_name(cli_name: Optional[str] = None) -> str:
    """Determine active project name from CLI, env, or working directory."""
    if cli_name and cli_name.strip():
        return cli_name.strip()

    env_name = os.environ.get("KEY_PILOT_PROJECT_NAME") or os.environ.get("COMPOSE_PROJECT_NAME")
    if env_name and env_name.strip():
        return env_name.strip()

    return normalize_name(Path.cwd().name)


def validate_bits(raw_bits: int | str) -> int:
    """Validate RSA key bit length against safety bounds."""
    try:
        bits = int(raw_bits)
    except (ValueError, TypeError) as exc:
        raise ConfigurationError(f"Invalid RSA bit size '{raw_bits}': must be an integer.") from exc

    if bits < MIN_BITS:
        raise ConfigurationError(f"RSA key size must be at least {MIN_BITS} bits (got {bits}).")
    if bits > MAX_BITS:
        raise ConfigurationError(f"RSA key size must not exceed {MAX_BITS} bits (got {bits}).")
    return bits


def validate_filename(name: str, label: str) -> str:
    """Validate key file name is non-empty and does not contain path traversal."""
    cleaned = (name or "").strip()
    if not cleaned:
        raise ConfigurationError(f"{label} filename cannot be empty.")
    if Path(cleaned).name != cleaned:
        raise ConfigurationError(
            f"{label} must be a filename without directory separators (got '{cleaned}'). "
            "Use --path to configure the directory."
        )
    return cleaned


def load_saved_settings(config_file: Optional[Path] = None) -> tuple[dict[str, Any], Optional[Path]]:
    """Load persisted JSON settings if present."""
    candidate = config_file or Path(DEFAULT_CONFIG_FILE)
    if not candidate.is_file():
        return {}, None

    try:
        with open(candidate, "r", encoding="utf-8") as fp:
            data = json.load(fp)
    except Exception as exc:
        raise ConfigurationError(f"Failed to read settings file '{candidate}': {exc}") from exc

    if not isinstance(data, dict):
        raise ConfigurationError(f"Invalid settings file '{candidate}': expected JSON object.")
    return data, candidate


def save_config(config: KeyConfig, config_file: Optional[Path] = None) -> Path:
    """Atomically persist KeyConfig settings to JSON file."""
    target = config_file or config.config_file or Path(DEFAULT_CONFIG_FILE)
    target.parent.mkdir(parents=True, exist_ok=True)
    payload = config.to_dict()

    fd, tmp_path = tempfile.mkstemp(dir=str(target.parent), prefix=".key-pilot-", suffix=".tmp")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as fp:
            json.dump(payload, fp, indent=2)
            fp.write("\n")
        os.replace(tmp_path, target)
    except Exception:
        if os.path.exists(tmp_path):
            os.unlink(tmp_path)
        raise

    config.config_file = target
    return target


def build_key_config(
    cli_path: Optional[str] = None,
    cli_bits: Optional[int | str] = None,
    cli_private: Optional[str] = None,
    cli_public: Optional[str] = None,
    cli_dest: Optional[str] = None,
    cli_project_name: Optional[str] = None,
    cli_config_file: Optional[str] = None,
    no_color: bool = False,
    force: bool = False,
    dry_run: bool = False,
) -> KeyConfig:
    """Assemble and validate KeyConfig from defaults, saved file, env vars, and CLI flags."""
    explicit_cfg = Path(cli_config_file) if cli_config_file else None
    if explicit_cfg and not explicit_cfg.is_file():
        raise ConfigurationError(f"Specified config file not found: {cli_config_file}")

    saved, active_cfg_file = load_saved_settings(explicit_cfg)

    raw_path = (
        cli_path
        or os.environ.get("KEY_PILOT_PATH")
        or saved.get("path")
        or DEFAULT_KEY_DIR
    )
    raw_bits = (
        cli_bits
        if cli_bits is not None
        else (os.environ.get("KEY_PILOT_BITS") or saved.get("bits") or DEFAULT_BITS)
    )
    raw_private = (
        cli_private
        or os.environ.get("KEY_PILOT_PRIVATE")
        or saved.get("private")
        or DEFAULT_PRIVATE_KEY
    )
    raw_public = (
        cli_public
        or os.environ.get("KEY_PILOT_PUBLIC")
        or saved.get("public")
        or DEFAULT_PUBLIC_KEY
    )
    raw_dest = (
        cli_dest
        or os.environ.get("KEY_PILOT_DEST")
        or saved.get("dest")
        or DEFAULT_COPY_DEST
    )

    bits = validate_bits(raw_bits)
    private_name = validate_filename(str(raw_private), "Private key")
    public_name = validate_filename(str(raw_public), "Public key")

    if private_name == public_name:
        raise ConfigurationError("Private key filename and public key filename must be different.")

    if not str(raw_path).strip():
        raise ConfigurationError("Key folder path cannot be empty.")

    return KeyConfig(
        project_name=detect_project_name(cli_project_name),
        key_dir=Path(str(raw_path).strip()),
        bits=bits,
        private_name=private_name,
        public_name=public_name,
        dest_dir=Path(str(raw_dest).strip() or DEFAULT_COPY_DEST),
        config_file=active_cfg_file,
        no_color=no_color,
        force=force,
        dry_run=dry_run,
    )
