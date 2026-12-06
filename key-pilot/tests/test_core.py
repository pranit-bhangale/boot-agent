"""Integration and unit tests for OpenSSL engine and KeyLifecycleController."""

import shutil
from pathlib import Path

import pytest

from config import build_key_config
from core.controller import KeyLifecycleController
from exceptions import KeyNotFoundError, PrerequisiteError
from models import KeyScope, KeyState


HAS_OPENSSL = shutil.which("openssl") is not None


def test_check_prerequisites_missing_openssl(tmp_path: Path, monkeypatch):
    cfg = build_key_config(cli_path=str(tmp_path / "keys"))
    ctrl = KeyLifecycleController(cfg)
    monkeypatch.setattr(shutil, "which", lambda _: None)

    with pytest.raises(PrerequisiteError):
        ctrl.check_prerequisites()


@pytest.mark.skipif(not HAS_OPENSSL, reason="OpenSSL CLI not installed")
def test_full_key_lifecycle(tmp_path: Path):
    key_dir = tmp_path / "keys"
    copy_dir = tmp_path / "copied"

    cfg = build_key_config(
        cli_path=str(key_dir),
        cli_bits=1024,
        cli_dest=str(copy_dir),
    )
    ctrl = KeyLifecycleController(cfg)

    # 1. Initially missing
    initial = ctrl.inspect_status()
    assert initial.state == KeyState.MISSING
    assert not initial.is_valid

    with pytest.raises(KeyNotFoundError):
        ctrl.validate()

    # 2. Generate key pair
    gen_res = ctrl.generate()
    assert gen_res.success
    assert cfg.private_path.is_file()
    assert cfg.public_path.is_file()

    # 3. Validate matching key pair
    val_res = ctrl.validate()
    assert val_res.is_valid
    assert val_res.state == KeyState.VALID
    assert val_res.bits == 1024
    assert val_res.private_md5 == val_res.public_md5
    assert val_res.private_sha256 == val_res.public_sha256

    # 4. Copy public key only
    cp_res = ctrl.copy(KeyScope.PUBLIC, dest_dir=copy_dir)
    assert cp_res.success
    assert (copy_dir / cfg.public_name).is_file()
    assert not (copy_dir / cfg.private_name).exists()

    # 5. Copy both keys
    cp_both = ctrl.copy(KeyScope.BOTH, dest_dir=copy_dir)
    assert cp_both.success
    assert (copy_dir / cfg.private_name).is_file()

    # 6. Remove public key -> partial state
    rm_pub = ctrl.remove(KeyScope.PUBLIC)
    assert rm_pub.success
    assert not cfg.public_path.exists()
    partial = ctrl.inspect_status()
    assert partial.state == KeyState.PARTIAL

    # 7. Remove private key -> missing state
    ctrl.remove(KeyScope.PRIVATE)
    assert ctrl.inspect_status().state == KeyState.MISSING


@pytest.mark.skipif(not HAS_OPENSSL, reason="OpenSSL CLI not installed")
def test_detects_mismatched_key_pair(tmp_path: Path):
    dir_a = tmp_path / "a"
    dir_b = tmp_path / "b"

    ctrl_a = KeyLifecycleController(build_key_config(cli_path=str(dir_a), cli_bits=1024))
    ctrl_b = KeyLifecycleController(build_key_config(cli_path=str(dir_b), cli_bits=1024))

    ctrl_a.generate()
    ctrl_b.generate()

    # Overwrite A's public key with B's public key
    shutil.copy2(ctrl_b.config.public_path, ctrl_a.config.public_path)

    res = ctrl_a.validate()
    assert not res.is_valid
    assert res.state == KeyState.INVALID
    assert res.private_md5 != res.public_md5


def test_dry_run_does_not_write_files(tmp_path: Path):
    key_dir = tmp_path / "dry_keys"
    cfg = build_key_config(cli_path=str(key_dir), cli_bits=2048, dry_run=True)
    ctrl = KeyLifecycleController(cfg)

    res = ctrl.generate()
    assert res.success
    assert not key_dir.exists()
