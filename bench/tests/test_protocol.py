from datetime import UTC, datetime, timedelta, timezone

import pytest

from ringtool import protocol

AEST = timedelta(hours=10)
# 2026-01-02 03:04:05 as the ring stores it (local wall clock) and in UTC at +10:00.
RING_TS = int(datetime(2026, 1, 2, 3, 4, 5, tzinfo=UTC).timestamp())
RING_TS_BYTES = RING_TS.to_bytes(4, "little")
UTC_TEXT = "2026-01-01T17:04:05+00:00"


def rx(data: bytes) -> bytes:
    return data.ljust(20, b"\0")


@pytest.mark.parametrize("opcode", sorted(set(range(256)) - protocol.WRITE_ALLOWLIST))
def test_other_opcodes_cannot_be_written(opcode):
    with pytest.raises(protocol.ForbiddenWrite):
        protocol.frame(opcode)


def test_unbond_cannot_be_written():
    with pytest.raises(protocol.ForbiddenWrite):
        protocol.frame(0x4B, b"\x05")
    protocol.frame(0x4B, b"\x01")


def test_short_frames_cannot_be_written():
    with pytest.raises(protocol.ForbiddenWrite):
        protocol.check_write(b"\x01")


def test_time_sync_sends_local_wall_clock():
    now = datetime(2026, 1, 2, 3, 4, 5, tzinfo=timezone(AEST))
    assert protocol.time_sync(now) == rx(b"\x01" + RING_TS_BYTES + b"\x0a")


def test_time_sync_negative_offset():
    now = datetime(2026, 1, 2, 3, 4, 5, tzinfo=timezone(timedelta(hours=-5)))
    assert protocol.time_sync(now) == rx(b"\x01" + RING_TS_BYTES + b"\xfb")


@pytest.mark.parametrize("tz", [None, timezone(timedelta(hours=9, minutes=30))])
def test_time_sync_rejects_naive_and_part_hour(tz):
    with pytest.raises(ValueError):
        protocol.time_sync(datetime(2026, 1, 2, tzinfo=tz))


def test_auto_logging():
    assert protocol.auto_logging(True, 5) == rx(bytes.fromhex("190000173b010501"))


def test_decode_status_omits_mac():
    data = rx(bytes.fromhex("0c7200020000000001010056 00".replace(" ", "")))
    assert protocol.decode(data, AEST) == {
        "kind": "status",
        "firmware": "00010056V114",
        "tail": "00" * 7,
    }


def test_decode_activity():
    data = b"\x03" + RING_TS_BYTES + b"".join(n.to_bytes(4, "little") for n in (1234, 900, 45))
    assert protocol.decode(rx(data), AEST) == {
        "kind": "activity",
        "utc": UTC_TEXT,
        "steps": 1234,
        "distance_m": 900,
        "kcal": 45,
    }


def test_decode_sleep_keeps_unrecognised_stages():
    data = b"\x11" + RING_TS_BYTES + bytes([0x00, 0x28, 0x63, 0x42]) + bytes(11)
    decoded = protocol.decode(data, AEST)
    assert decoded["utc"] == UTC_TEXT
    assert decoded["stages"][:4] == ["awake", "light", "deep", "0x42"]


def test_decode_hr_history_block():
    data = b"\x16\xa0" + RING_TS_BYTES + b"\x03\x00" + bytes(range(60, 72))
    assert protocol.decode(data, AEST) == {
        "kind": "hr_block",
        "utc": UTC_TEXT,
        "index": 3,
        "values": list(range(60, 72)),
    }


def test_heart_rate_history_needs_everything_announced():
    header, segment, block = (
        rx(bytes.fromhex(h)) for h in ("16f0000000000200", "16aa010000000001", "16a0")
    )
    history = protocol.HeartRateHistory()
    assert [history.is_last(f) for f in (header, segment, block, segment)] == [False] * 4
    assert not history.complete
    assert history.is_last(block)
    assert history.complete


def test_heart_rate_history_of_an_empty_day():
    header, end = rx(bytes.fromhex("16f0000000000200")), rx(bytes.fromhex("16ff"))
    empty = protocol.HeartRateHistory()
    assert empty.is_last(end) and empty.complete
    cut_short = protocol.HeartRateHistory()
    assert not cut_short.is_last(header)
    assert cut_short.is_last(end) and not cut_short.complete


def test_decode_measurement():
    decoded = protocol.decode(rx(bytes.fromhex("245069406305")), AEST)
    assert (decoded["bpm"], decoded["spo2"], decoded["fatigue"]) == (80, 99, 5)
    assert (decoded["systolic_estimate"], decoded["diastolic_estimate"]) == (105, 64)


@pytest.mark.parametrize("data", [b"", b"\x0b", rx(b"\xee\x01")])
def test_unknown_or_malformed_frames_are_passed_through(data):
    assert protocol.decode(data, AEST) == {"kind": "unknown", "hex": data.hex()}
