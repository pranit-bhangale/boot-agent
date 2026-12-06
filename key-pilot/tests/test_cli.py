"""Unit tests for Key-Pilot CLI argument parsing and command routing."""

from pathlib import Path

from cli import main, parse_contextual_args


def test_parse_help():
    parsed, extra = parse_contextual_args(["help"])
    assert parsed.command == "help"
    assert extra == []


def test_parse_generate_with_flags_before_and_after():
    parsed, extra = parse_contextual_args([
        "--path", "./custom-keys",
        "generate",
        "-b", "4096",
        "--force",
        "--no-color",
    ])
    assert parsed.command == "generate"
    assert parsed.key_dir == "./custom-keys"
    assert parsed.bits == "4096"
    assert parsed.force is True
    assert parsed.no_color is True
    assert extra == []


def test_parse_copy_contextual_dest():
    parsed, extra = parse_contextual_args(["copy", "public", "-d", "./out-dir", "--dry-run"])
    assert parsed.command == "copy"
    assert parsed.dest_dir == "./out-dir"
    assert parsed.dry_run is True
    assert "public" in extra


def test_cli_help_exit_zero():
    assert main(["help", "--no-color"]) == 0


def test_cli_unknown_command_returns_nonzero():
    assert main(["nonexistent-cmd", "--no-color"]) == 1


def test_cli_pick_command(tmp_path: Path):
    rc = main(["pick", "both", "--path", str(tmp_path), "--no-color"])
    assert rc == 0
