"""Unit tests for Key-Pilot data models and enums."""

from pathlib import Path

import pytest

from models import KeyConfig, KeyScope, KeyState


def test_key_state_properties():
    assert KeyState.VALID.is_healthy
    assert not KeyState.VALID.is_error
    assert KeyState.INVALID.is_error
    assert KeyState.ERROR.is_error
    assert not KeyState.MISSING.is_healthy


def test_key_scope_parse():
    assert KeyScope.parse("BOTH") == KeyScope.BOTH
    assert KeyScope.parse("private") == KeyScope.PRIVATE
    assert KeyScope.parse(" public ") == KeyScope.PUBLIC

    with pytest.raises(ValueError):
        KeyScope.parse("unknown")


def test_key_config_paths():
    cfg = KeyConfig(
        project_name="banking",
        key_dir=Path("./keys"),
        bits=2048,
        private_name="priv.pem",
        public_name="pub.pem",
        dest_dir=Path("./out"),
    )
    assert cfg.private_path == Path("./keys") / "priv.pem"
    assert cfg.public_path == Path("./keys") / "pub.pem"
    assert cfg.to_dict()["bits"] == 2048
