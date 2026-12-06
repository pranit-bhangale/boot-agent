"""OpenSSL execution wrapper for RSA key generation, inspection, and validation."""

import datetime
import hashlib
import os
import re
import shutil
import subprocess
import tempfile
from pathlib import Path
from typing import Optional

from constants import MIN_BITS
from exceptions import (
    KeyGenerationError,
    KeyNotFoundError,
    KeyValidationError,
    PrerequisiteError,
)
from models import KeyFileInfo
from utils.logger import get_logger
from utils.platform import format_permissions, set_private_key_permissions
from utils.process import ProcessManager, run_command

logger = get_logger("key-pilot.openssl")


class OpenSSLEngine:
    """Encapsulates all OpenSSL CLI invocations and cryptographic inspections."""

    def check_openssl(self) -> str:
        """Verify OpenSSL CLI is available and return version string."""
        openssl_bin = shutil.which("openssl")
        if not openssl_bin:
            raise PrerequisiteError(
                "OpenSSL CLI ('openssl') was not found on PATH. "
                "Please install OpenSSL and ensure it is accessible from your terminal."
            )

        try:
            res = run_command([openssl_bin, "version"], check=True)
            version_str = res.stdout.strip() or "OpenSSL (unknown version)"
            logger.debug("Detected OpenSSL: %s (%s)", version_str, openssl_bin)
            return version_str
        except subprocess.CalledProcessError as exc:
            err = (exc.stderr or exc.output or "").strip()
            raise PrerequisiteError(f"OpenSSL CLI failed to run: {err or exc}") from exc

    def _run_openssl(self, args: list[str]) -> str:
        """Run an OpenSSL subcommand and return stdout."""
        cmd = ["openssl", *args]
        logger.debug("Executing: %s", " ".join(cmd))
        try:
            res = run_command(cmd, check=True)
            return res.stdout
        except FileNotFoundError as exc:
            raise PrerequisiteError("OpenSSL CLI ('openssl') not found on PATH.") from exc
        except subprocess.CalledProcessError as exc:
            stderr = (exc.stderr or "").strip()
            stdout = (exc.stdout or "").strip()
            detail = stderr or stdout or f"exit code {exc.returncode}"
            raise RuntimeError(detail) from exc

    def generate_private_key(self, private_path: Path, bits: int) -> None:
        """Atomically generate an RSA private key with restrictive permissions."""
        if bits < MIN_BITS:
            raise KeyGenerationError(f"RSA bits must be >= {MIN_BITS} (got {bits}).")

        private_path.parent.mkdir(parents=True, exist_ok=True)
        mgr = ProcessManager.get()
        fd, tmp_name = tempfile.mkstemp(
            dir=str(private_path.parent),
            prefix=f".{private_path.stem}-",
            suffix=".tmp",
        )
        os.close(fd)
        tmp_path = Path(tmp_name)
        mgr.register_temp_file(tmp_path)

        try:
            self._run_openssl([
                "genpkey",
                "-algorithm", "RSA",
                "-pkeyopt", f"rsa_keygen_bits:{bits}",
                "-out", str(tmp_path),
            ])
            set_private_key_permissions(tmp_path)
            os.replace(tmp_path, private_path)
            set_private_key_permissions(private_path)
            logger.info("Generated RSA-%d private key at %s", bits, private_path)
        except Exception as exc:
            tmp_path.unlink(missing_ok=True)
            if isinstance(exc, PrerequisiteError):
                raise
            raise KeyGenerationError(f"Failed to generate private key: {exc}") from exc

    def extract_public_key(self, private_path: Path, public_path: Path) -> None:
        """Atomically derive RSA public key from private key."""
        if not private_path.is_file():
            raise KeyNotFoundError(
                f"Private key not found: {private_path}",
                missing_paths=[str(private_path)],
            )

        public_path.parent.mkdir(parents=True, exist_ok=True)
        mgr = ProcessManager.get()
        fd, tmp_name = tempfile.mkstemp(
            dir=str(public_path.parent),
            prefix=f".{public_path.stem}-",
            suffix=".tmp",
        )
        os.close(fd)
        tmp_path = Path(tmp_name)
        mgr.register_temp_file(tmp_path)

        try:
            self._run_openssl([
                "rsa",
                "-pubout",
                "-in", str(private_path),
                "-out", str(tmp_path),
            ])
            os.replace(tmp_path, public_path)
            logger.info("Generated RSA public key at %s", public_path)
        except Exception as exc:
            tmp_path.unlink(missing_ok=True)
            if isinstance(exc, PrerequisiteError):
                raise
            raise KeyGenerationError(f"Failed to derive public key: {exc}") from exc

    def get_modulus_output(self, key_path: Path, is_public: bool) -> str:
        """Extract raw OpenSSL modulus line for a private or public RSA key."""
        if not key_path.is_file():
            raise KeyNotFoundError(
                f"Missing {'public' if is_public else 'private'} key: {key_path}",
                missing_paths=[str(key_path)],
            )

        args = ["rsa"]
        if is_public:
            args.append("-pubin")
        args.extend(["-in", str(key_path), "-noout", "-modulus"])

        try:
            return self._run_openssl(args)
        except PrerequisiteError:
            raise
        except Exception as exc:
            raise KeyValidationError(
                f"Invalid {'public' if is_public else 'private'} key '{key_path}': {exc}"
            ) from exc

    def get_key_bits(self, key_path: Path, is_public: bool) -> Optional[int]:
        """Inspect RSA modulus bit strength from a PEM key file."""
        if not key_path.is_file():
            return None

        args = ["rsa"]
        if is_public:
            args.append("-pubin")
        args.extend(["-in", str(key_path), "-noout", "-text"])

        try:
            out = self._run_openssl(args)
            match = re.search(r"\((\d+)\s+bit", out)
            if match:
                return int(match.group(1))
        except Exception:
            pass
        return None

    @staticmethod
    def hash_modulus(modulus_output: str) -> tuple[str, str]:
        """Compute MD5 and SHA-256 digests of normalized OpenSSL modulus output."""
        encoded = modulus_output.encode("utf-8")
        md5_hex = hashlib.md5(encoded).hexdigest()
        sha256_hex = hashlib.sha256(encoded).hexdigest()
        return md5_hex, sha256_hex

    def inspect_key_file(self, key_path: Path, role: str) -> KeyFileInfo:
        """Collect filesystem and cryptographic metadata for a PEM key file."""
        is_public = role == "public"
        if not key_path.is_file():
            return KeyFileInfo(role=role, path=key_path, exists=False)

        stat_res = key_path.stat()
        mtime = datetime.datetime.fromtimestamp(stat_res.st_mtime).strftime("%Y-%m-%d %H:%M:%S")
        perms = format_permissions(key_path)

        try:
            modulus = self.get_modulus_output(key_path, is_public=is_public)
            md5_hex, sha256_hex = self.hash_modulus(modulus)
            bits = self.get_key_bits(key_path, is_public=is_public)
            return KeyFileInfo(
                role=role,
                path=key_path,
                exists=True,
                size_bytes=stat_res.st_size,
                permissions=perms,
                bits=bits,
                md5_modulus=md5_hex,
                sha256_modulus=sha256_hex,
                modified_at=mtime,
            )
        except Exception as exc:
            return KeyFileInfo(
                role=role,
                path=key_path,
                exists=True,
                size_bytes=stat_res.st_size,
                permissions=perms,
                modified_at=mtime,
                error=str(exc),
            )
