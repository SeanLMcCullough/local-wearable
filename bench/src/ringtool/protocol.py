"""Frame encoding and decoding. Pure functions, no I/O. See docs/protocol.md."""

from datetime import UTC, datetime, timedelta

FRAME_LEN = 20

WRITE_ALLOWLIST = frozenset(
    {
        0x01, 0x02, 0x03, 0x0C, 0x10, 0x14, 0x15, 0x16, 0x19,
        0x1A, 0x20, 0x21, 0x23, 0x33, 0x3A, 0x48, 0x4B,
    }
)  # fmt: skip
BIND = 0x4B
BIND_ACTION_UNBOND = 0x05

MEASURE_MODES = {"off": 0, "bp": 1, "spo2": 2, "stress": 4}
SLEEP_STAGES = {0x00: "awake", 0x28: "light", 0x63: "deep"}


class ForbiddenWrite(ValueError):
    """The frame is not one we allow ourselves to send to a ring."""


def check_write(frame: bytes) -> None:
    """Every write must pass this. Extending the allowlist needs human approval."""
    if len(frame) != FRAME_LEN:
        raise ForbiddenWrite(f"frame must be {FRAME_LEN} bytes, got {len(frame)}")
    if frame[0] not in WRITE_ALLOWLIST:
        raise ForbiddenWrite(f"opcode 0x{frame[0]:02x} is not allowlisted")
    if frame[0] == BIND and frame[1] == BIND_ACTION_UNBOND:
        raise ForbiddenWrite("unbond is not allowed")


def frame(opcode: int, payload: bytes = b"") -> bytes:
    result = bytes([opcode]) + payload
    if len(result) > FRAME_LEN:
        raise ValueError("payload too long")
    result = result.ljust(FRAME_LEN, b"\0")
    check_write(result)
    return result


def time_sync(now: datetime) -> bytes:
    offset = now.utcoffset()
    if offset is None:
        raise ValueError("now must be timezone-aware")
    hours, remainder = divmod(int(offset.total_seconds()), 3600)
    if remainder:
        raise ValueError("part-hour UTC offsets are untested on this ring")
    local_epoch = int(now.timestamp()) + hours * 3600
    return frame(0x01, local_epoch.to_bytes(4, "little") + hours.to_bytes(1, "little", signed=True))


def auto_logging(enabled: bool, cadence_min: int) -> bytes:
    """Log around the clock: the payload starts with the window 00:00 to 23:59."""
    if not 1 <= cadence_min <= 60:
        raise ValueError("cadence must be 1 to 60 minutes")
    return frame(0x19, bytes([0, 0, 23, 59, int(enabled), cadence_min, 1]))


def day_request(opcode: int, day: int) -> bytes:
    if opcode not in (0x10, 0x16):
        raise ValueError("not a history opcode")
    if not 0 <= day <= 6:
        raise ValueError("day must be 0 (today) to 6")
    return frame(opcode, bytes([day]))


def measure(mode: str) -> bytes:
    return frame(0x23, bytes([MEASURE_MODES[mode]]))


def ring_time_to_utc(ring_ts: int, utc_offset: timedelta) -> datetime:
    """Ring clocks count local wall-clock seconds. Use the offset from the last time sync."""
    return datetime.fromtimestamp(ring_ts, UTC) - utc_offset


class HeartRateHistory:
    """Tracks whether everything the ring announced in a `16` reply has arrived."""

    def __init__(self) -> None:
        self._segments_due: int | None = None
        self._blocks_due = 0
        self.refused = False

    @property
    def complete(self) -> bool:
        return self.refused or (self._segments_due == 0 and self._blocks_due == 0)

    def is_last(self, data: bytes) -> bool:
        """Feed every frame through this. True means stop reading."""
        if data[0] == 0x96:
            self.refused = True
        elif data[0] == 0x16 and data[1] == 0xF0:
            self._segments_due = int.from_bytes(data[6:8], "little")
        elif data[0] == 0x16 and data[1] == 0xAA and self._segments_due is not None:
            self._segments_due -= 1
            self._blocks_due += data[7]
        elif data[0] == 0x16 and data[1] == 0xA0:
            self._blocks_due -= 1
        ended = data[:2] == b"\x16\xff"
        if ended and self._segments_due is None:
            self._segments_due = 0  # a day without readings is just an end frame
        return self.complete or ended


PLAUSIBLE_BPM = range(25, 241)
"""Anything outside this is the ring having no reading. It fills empty slots with 0 or 0xFF."""


def heart_rate(values: list[int]) -> int | None:
    """The median of a heart rate block's samples, or None if the ring got no reading."""
    real = sorted(v for v in values if v in PLAUSIBLE_BPM)
    return real[len(real) // 2] if real else None


def _u32(data: bytes, at: int) -> int:
    return int.from_bytes(data[at : at + 4], "little")


def decode(data: bytes, utc_offset: timedelta) -> dict:
    """Decode a notification. Frames we don't understand come back as kind 'unknown'."""

    def at(index: int) -> str:
        return ring_time_to_utc(_u32(data, index), utc_offset).isoformat()

    unknown = {"kind": "unknown", "hex": data.hex()}
    if len(data) != FRAME_LEN:
        return unknown
    match data[0]:
        case 0x03:
            return {
                "kind": "activity",
                "utc": at(1),
                "steps": _u32(data, 5),
                "distance_m": _u32(data, 9),
                "kcal": _u32(data, 13),
            }
        case 0x0B:
            return {"kind": "battery", "percent": data[1]}
        case 0x0C:
            version, cid, did = (int.from_bytes(data[i : i + 2], "little") for i in (1, 9, 11))
            firmware = f"{cid:04X}{did:04X}V{version}"
            return {"kind": "status", "firmware": firmware, "tail": data[13:].hex()}
        case 0x10:
            return {"kind": "steps", "utc": at(1), "per_minute": list(data[5:20])}
        case 0x11:
            stages = [SLEEP_STAGES.get(b, f"0x{b:02x}") for b in data[5:20]]
            return {"kind": "sleep", "utc": at(1), "stages": stages}
        case 0x14:
            return {"kind": "heart_rate", "utc": at(1), "bpm": data[5]}
        case 0x16 if data[1] == 0xF0:
            return {"kind": "hr_header", "segments": int.from_bytes(data[6:8], "little")}
        case 0x16 if data[1] == 0xAA:
            return {"kind": "hr_segment", "index": data[2], "utc": at(3), "blocks": data[7]}
        case 0x16 if data[1] == 0xA0:
            return {
                "kind": "hr_block",
                "utc": at(2),
                "index": int.from_bytes(data[6:8], "little"),
                "values": list(data[8:20]),
            }
        case 0x16 if data[1] == 0xFF:
            return {"kind": "hr_end"}
        case 0x24 if not any(data[1:]):
            return {"kind": "measuring"}
        case 0x24:
            return {
                "kind": "measurement",
                "bpm": data[1],
                "systolic_estimate": data[2],
                "diastolic_estimate": data[3],
                "spo2": data[4],
                "fatigue": data[5],
                "stress": data[6],
                "hrv_ms": data[8],
            }
        case 0x28:
            return {"kind": "measurement_done"}
        case 0x90 | 0x96:
            return {"kind": "refused", "opcode": f"0x{data[0] & 0x7F:02x}"}
    return unknown
