import asyncio
from contextlib import asynccontextmanager

from bleak.exc import BleakError

from ringtool import protocol
from ringtool.record import Recording, record

SPO2 = bytes([0x24, 60, 110, 70, 97]).ljust(20, b"\0")
EMPTY = bytes([0x24]).ljust(20, b"\0")
DONE = bytes([0x28]).ljust(20, b"\0")
PULSE = bytes([0x14, 0, 0, 0, 0, 61]).ljust(20, b"\0")
BATTERY = bytes([0x0B, 80]).ljust(20, b"\0")


class FakeRing:
    """Answers at once, and loses the connection after `lasts` blood oxygen readings."""

    def __init__(self, lasts=float("inf")):
        self.sent, self.waiting, self.lasts = [], [BATTERY], lasts

    async def send(self, frame):
        protocol.check_write(frame)
        self.sent.append(frame[:2])
        if frame[:2] == b"\x23\x02":
            self.lasts -= 1
            if self.lasts < 0:
                raise BleakError("gone")
            self.waiting += [EMPTY, SPO2, DONE]
        if frame[0] == 0x14:
            self.waiting.append(PULSE)

    async def collect(self, quiet, limit, until):
        while self.waiting:
            if until(self.waiting.pop(0)):
                return
        await asyncio.sleep(min(limit, 0.01))


def run(mode, *rings):
    queue = list(rings)

    @asynccontextmanager
    async def connect():
        yield queue.pop(0) if len(queue) > 1 else queue[0]

    return asyncio.run(record(connect, mode, seconds=0.2, spo2_every=0.01))


def test_mixed_collects_both_and_stops_the_ring():
    ring = FakeRing()
    result = run("mixed", ring)
    assert result.spo2 and {value for _, value in result.spo2} == {97}
    assert [value for _, value in result.heart_rate] == [61]
    assert result.battery == [80]
    assert ring.sent[-2:] == [b"\x23\x00", b"\x15\x00"]


def test_keeps_going_after_losing_the_ring(monkeypatch):
    monkeypatch.setattr("ringtool.record.RECONNECT_SECONDS", 0)
    second = FakeRing()
    result = run("spo2", FakeRing(lasts=1), second)
    assert result.drops == 1
    assert b"\x23\x02" in second.sent


def test_summary_counts_silence_at_both_ends_as_gaps():
    recording = Recording(spo2=[(20, 97), (40, 96)], battery=[90, 88, 85])
    summary = recording.summary(100)
    assert summary["spo2"] == {
        "count": 2,
        "typical_gap_s": 20,
        "longest_gap_s": 60,
        "failed": 0,
    }
    assert summary["battery"] == [90, 85]
