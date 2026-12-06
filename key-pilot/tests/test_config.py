"""Unit tests for Key-Pilot configuration loading, validation, and persistence."""

import pytest
from pathlib import Path

from config import build_key_config, save_config, validate_bits, validate_filename
from constants import DEFAULT_BITS, MIN_BITS
from exceptions import ConfigurationError


def test_build_default_config(tmp_path: Path, monkeypatch):
    monkeypatch.chdir(tmp_path)
    cfg = build_key_config()
    assert cfg.bits == DEFAULT_BITS
    assert cfg.key_dir == Path("./key")
    assert cfg.private_name == "private_key.pem"
    assert cfg.public_name == "public_key.pem"
    assert cfg.dest_dir == Path("./key_copy")


def test_env_overrides(tmp_path: Path, monkeypatch):
    monkeypatch.chdir(tmp_path)
    monkeypatch.setenv("KEY_PILOT_PATH", str(tmp_path / "env_keys"))
    monkeypatch.setenv("KEY_PILOT_BITS", "4096")
    monkeypatch.setenv("KEY_PILOT_PRIVATE", "svc_priv.pem")
    monkeypatch.setenv("KEY_PILOT_PUBLIC", "svc_pub.pem")

    cfg = build_key_config()
    assert cfg.key_dir == tmp_path / "env_keys"
    assert cfg.bits == 4096
    assert cfg.private_name == "svc_priv.pem"
    assert cfg.public_name == "svc_pub.pem"


def test_save_and_reload_config(tmp_path: Path):
    cfg_file = tmp_path / ".key-pilot.json"
    cfg = build_key_config(cli_path=str(tmp_path / "mykeys"), cli_bits=3072)
    save_config(cfg, cfg_file)

    reloaded = build_key_config(cli_config_file=str(cfg_file))
    assert reloaded.bits == 3072
    assert reloaded.key_dir == tmp_path / "mykeys"


def test_validate_bits_bounds():
    assert validate_bits(MIN_BITS) == MIN_BITS
    assert validate_bits("2048") == 2048

    with pytest.raises(ConfigurationError):
        validate_bits(256)
    with pytest.raises(ConfigurationError):
        validate_bits("not-an-int")


def test_validate_filename_rejects_traversal():
    assert validate_filename("private_key.pem", "Private key") == "private_key.pem"
    with pytest.raises(ConfigurationError):
        validate_filename("", "Private key")
    with pytest.raises(ConfigurationError):
        validate_filename("sub/private_key.pem", "Private key")


def test_rejects_identical_private_and_public_names(tmp_path: Path, monkeypatch):
    monkeypatch.chdir(tmp_path)
    with pytest.raises(ConfigurationError):
        build_key_config(cli_private="same.pem", cli_public="same.pem")
