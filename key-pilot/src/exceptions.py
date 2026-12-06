"""Structured exception hierarchy for Key-Pilot."""

from typing import Optional


class KeyPilotError(Exception):
    """Base exception for all Key-Pilot errors."""

    def __init__(self, message: str, exit_code: int = 1) -> None:
        super().__init__(message)
        self.message = message
        self.exit_code = exit_code


class PrerequisiteError(KeyPilotError):
    """Raised when OpenSSL CLI is missing or unusable."""
    pass


class ConfigurationError(KeyPilotError):
    """Raised when key configuration or settings file is invalid."""
    pass


class KeyNotFoundError(KeyPilotError):
    """Raised when expected private or public key file is missing."""

    def __init__(self, message: str, missing_paths: Optional[list[str]] = None) -> None:
        super().__init__(message, exit_code=2)
        self.missing_paths = missing_paths or []


class KeyGenerationError(KeyPilotError):
    """Raised when RSA key pair generation fails."""
    pass


class KeyValidationError(KeyPilotError):
    """Raised when key pair validation fails or modulus mismatch occurs."""
    pass


class ProcessCancelledError(KeyPilotError):
    """Raised when an operation is cancelled by the user via SIGINT/Ctrl+C."""

    def __init__(self, message: str = "Operation cancelled by user.") -> None:
        super().__init__(message, exit_code=130)
