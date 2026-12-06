"""Master RSA key lifecycle controller orchestrating generate, validate, copy, remove, and status."""

import shutil
from pathlib import Path
from typing import Optional

from core.openssl import OpenSSLEngine
from exceptions import KeyNotFoundError, KeyValidationError
from models import (
    KeyConfig,
    KeyFileInfo,
    KeyScope,
    KeyState,
    OperationResult,
    ValidationResult,
)
from utils.logger import get_logger
from utils.platform import set_private_key_permissions

logger = get_logger("key-pilot.controller")


class KeyLifecycleController:
    """Coordinates all RSA key lifecycle operations cleanly without UI coupling."""

    def __init__(self, config: KeyConfig, engine: Optional[OpenSSLEngine] = None) -> None:
        self.config = config
        self.engine = engine or OpenSSLEngine()

    def check_prerequisites(self) -> str:
        """Validate OpenSSL availability and return version string."""
        return self.engine.check_openssl()

    def get_selected_paths(self, scope: KeyScope | str) -> list[tuple[str, Path]]:
        """Resolve (role, path) pairs for the requested key scope."""
        parsed = scope if isinstance(scope, KeyScope) else KeyScope.parse(scope)
        priv = self.config.private_path
        pub = self.config.public_path

        if parsed == KeyScope.BOTH:
            return [("private", priv), ("public", pub)]
        if parsed == KeyScope.PRIVATE:
            return [("private", priv)]
        return [("public", pub)]

    def pick_paths(self, scope: KeyScope | str) -> list[Path]:
        """Return resolved Path list for the requested scope."""
        return [p for _, p in self.get_selected_paths(scope)]

    def existing_paths(self, scope: KeyScope | str = KeyScope.BOTH) -> list[Path]:
        """Return currently existing files within the given scope."""
        return [p for _, p in self.get_selected_paths(scope) if p.is_file()]

    def generate(self) -> OperationResult:
        """Generate a new RSA private + public key pair."""
        self.check_prerequisites()
        priv = self.config.private_path
        pub = self.config.public_path

        if self.config.dry_run:
            return OperationResult(
                operation="generate",
                success=True,
                messages=[
                    f"[dry-run] Would generate RSA-{self.config.bits} private key: {priv}",
                    f"[dry-run] Would extract public key: {pub}",
                ],
                affected_paths=[priv, pub],
            )

        self.engine.generate_private_key(priv, self.config.bits)
        self.engine.extract_public_key(priv, pub)

        return OperationResult(
            operation="generate",
            success=True,
            messages=[
                f"Created private key ({self.config.bits}-bit): {priv}",
                f"Created public key: {pub}",
            ],
            affected_paths=[priv, pub],
        )

    def inspect_status(self) -> ValidationResult:
        """Inspect current key pair state without throwing on missing files."""
        priv_path = self.config.private_path
        pub_path = self.config.public_path

        priv_info = self.engine.inspect_key_file(priv_path, "private")
        pub_info = self.engine.inspect_key_file(pub_path, "public")

        if not priv_info.exists and not pub_info.exists:
            return ValidationResult(
                is_valid=False,
                state=KeyState.MISSING,
                private_info=priv_info,
                public_info=pub_info,
                messages=[
                    f"Missing private key: {priv_path}",
                    f"Missing public key : {pub_path}",
                    "MISSING - no key pair found",
                ],
                summary="No RSA key pair found in target directory",
            )

        if not priv_info.exists or not pub_info.exists:
            missing = []
            if not priv_info.exists:
                missing.append(f"Missing private key: {priv_path}")
            if not pub_info.exists:
                missing.append(f"Missing public key: {pub_path}")
            return ValidationResult(
                is_valid=False,
                state=KeyState.PARTIAL,
                private_info=priv_info,
                public_info=pub_info,
                private_md5=priv_info.md5_modulus,
                public_md5=pub_info.md5_modulus,
                private_sha256=priv_info.sha256_modulus,
                public_sha256=pub_info.sha256_modulus,
                bits=priv_info.bits or pub_info.bits,
                messages=missing + ["PARTIAL - incomplete key pair"],
                summary="Incomplete key pair (one key file is missing)",
            )

        if priv_info.error or pub_info.error:
            errs = [e for e in (priv_info.error, pub_info.error) if e]
            return ValidationResult(
                is_valid=False,
                state=KeyState.ERROR,
                private_info=priv_info,
                public_info=pub_info,
                private_md5=priv_info.md5_modulus,
                public_md5=pub_info.md5_modulus,
                private_sha256=priv_info.sha256_modulus,
                public_sha256=pub_info.sha256_modulus,
                bits=priv_info.bits or pub_info.bits,
                messages=errs + ["ERROR - key inspection failed"],
                summary="; ".join(errs),
            )

        is_match = (
            bool(priv_info.md5_modulus)
            and priv_info.md5_modulus == pub_info.md5_modulus
            and priv_info.sha256_modulus == pub_info.sha256_modulus
        )
        state = KeyState.VALID if is_match else KeyState.INVALID
        bits = priv_info.bits or pub_info.bits

        messages = [
            f"private md5 : {priv_info.md5_modulus}",
            f"public  md5 : {pub_info.md5_modulus}",
            f"private sha256: {priv_info.sha256_modulus[:16]}...",
            f"public  sha256: {pub_info.sha256_modulus[:16]}...",
            "VALID - keys match" if is_match else "INVALID - keys do NOT match",
        ]
        summary = (
            f"VALID - RSA-{bits or '?'} key pair modulus matches"
            if is_match
            else "INVALID - private and public key moduli do NOT match"
        )
        return ValidationResult(
            is_valid=is_match,
            state=state,
            private_info=priv_info,
            public_info=pub_info,
            private_md5=priv_info.md5_modulus,
            public_md5=pub_info.md5_modulus,
            private_sha256=priv_info.sha256_modulus,
            public_sha256=pub_info.sha256_modulus,
            bits=bits,
            messages=messages,
            summary=summary,
        )

    def validate(self) -> ValidationResult:
        """Validate existing key pair, raising KeyNotFoundError if either key is missing."""
        self.check_prerequisites()
        result = self.inspect_status()

        missing_paths: list[str] = []
        if not result.private_info.exists:
            missing_paths.append(str(result.private_info.path))
        if not result.public_info.exists:
            missing_paths.append(str(result.public_info.path))

        if missing_paths:
            raise KeyNotFoundError(
                f"Missing key file(s): {', '.join(missing_paths)}",
                missing_paths=missing_paths,
            )

        if result.state == KeyState.ERROR:
            raise KeyValidationError(result.summary or "Key validation failed.")

        logger.info("Validation result: %s", result.summary)
        return result

    def copy(
        self,
        scope: KeyScope | str,
        dest_dir: Optional[Path | str] = None,
        force: Optional[bool] = None,
    ) -> OperationResult:
        """Copy selected key file(s) to target directory."""
        selected = self.get_selected_paths(scope)
        target_dir = Path(dest_dir).expanduser() if dest_dir else self.config.resolved_dest_dir
        overwrite = self.config.force if force is None else force

        missing = [str(p) for _, p in selected if not p.is_file()]
        if len(missing) == len(selected):
            raise KeyNotFoundError(
                f"No matching source keys found to copy: {', '.join(missing)}",
                missing_paths=missing,
            )

        if self.config.dry_run:
            msgs = []
            affected = []
            for _, src in selected:
                dst = target_dir / src.name
                if src.is_file():
                    msgs.append(f"[dry-run] Would copy {src} -> {dst}")
                    affected.append(dst)
                else:
                    msgs.append(f"[dry-run] Missing, would skip: {src}")
            return OperationResult(operation="copy", success=True, messages=msgs, affected_paths=affected)

        target_dir.mkdir(parents=True, exist_ok=True)
        messages: list[str] = []
        affected: list[Path] = []

        for role, src in selected:
            if not src.is_file():
                messages.append(f"Missing, skipped: {src}")
                continue
            dst = target_dir / src.name
            if dst.exists() and not overwrite and src.resolve() == dst.resolve():
                messages.append(f"Skipped (same file): {src}")
                continue
            shutil.copy2(src, dst)
            if role == "private":
                set_private_key_permissions(dst)
            messages.append(f"Copied {src} -> {dst}")
            affected.append(dst)
            logger.info("Copied %s -> %s", src, dst)

        return OperationResult(
            operation="copy",
            success=len(affected) > 0,
            messages=messages,
            affected_paths=affected,
        )

    def remove(self, scope: KeyScope | str) -> OperationResult:
        """Remove selected key file(s) from the active key directory."""
        selected = self.get_selected_paths(scope)
        messages: list[str] = []
        affected: list[Path] = []

        if self.config.dry_run:
            for _, path in selected:
                if path.is_file():
                    messages.append(f"[dry-run] Would remove {path}")
                    affected.append(path)
                else:
                    messages.append(f"[dry-run] Not found: {path}")
            return OperationResult(operation="remove", success=True, messages=messages, affected_paths=affected)

        for _, path in selected:
            if path.is_file():
                path.unlink()
                messages.append(f"Removed {path}")
                affected.append(path)
                logger.info("Removed key file: %s", path)
            else:
                messages.append(f"Not found: {path}")

        return OperationResult(
            operation="remove",
            success=True,
            messages=messages,
            affected_paths=affected,
        )
