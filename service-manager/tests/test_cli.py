"""Unit tests for service-manager CLI argument parsing."""

from cli import parse_contextual_args


def test_parse_help():
    args, extra = parse_contextual_args(["help"])
    assert args.command == "help"


def test_parse_start_all():
    args, extra = parse_contextual_args(["start"])
    assert args.command == "start"
    assert extra == []


def test_parse_start_specific():
    args, extra = parse_contextual_args(["start", "user-service"])
    assert args.command == "start"
    assert "user-service" in extra


def test_parse_stop_force():
    args, extra = parse_contextual_args(["stop", "user-service", "-f"])
    assert args.command == "stop"
    assert "user-service" in extra
    assert "--force" in extra
