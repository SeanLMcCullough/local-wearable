"""Record for minutes or hours, to learn what a detailed sleep recording could rely on."""

import asyncio
import sys
from dataclasses import dataclass, field
from statistics import median

from bleak.exc import BleakError

from . import protocol

SPO2_SECONDS = 45
"""Longer than any reading has taken, so the ring must have given up."""
RECONNECT_SECONDS = 2


@dataclass
class Recording:
    """What arrived. Times are seconds since the start."""

    spo2: list[tuple[float, int]] = field(default_factory=list)
    heart_rate: list[tuple[float, int]] = field(default_factory=list)
    heart_rate_during_spo2: int = 0
    failed_spo2: int = 0
    drops: int = 0
    battery: list[int] = field(default_factory=list)

    def add(self, data: bytes, at: float, measuring: bool) -> None:
        match data[0]:
            case 0x0B:
                self.battery.append(data[1])
            case 0x14 if data[5]:
                self.heart_rate.append((at, data[5]))
                self.heart_rate_during_spo2 += measuring
            case 0x24 if data[4]:
                self.spo2.append((at, data[4]))

    def summary(self, seconds: float) -> dict:
        def spacing(samples: list[tuple[float, int]]) -> dict:
            times = [0.0, *(at for at, _ in samples), seconds]
            gaps = [b - a for a, b in zip(times, times[1:], strict=False)]
            return {
                "count": len(samples),
                "typical_gap_s": round(median(gaps), 1),
                "longest_gap_s": round(max(gaps), 1),
            }

        return {
            "minutes": round(seconds / 60, 1),
            "spo2": spacing(self.spo2) | {"failed": self.failed_spo2},
            "heart_rate": spacing(self.heart_rate) | {"during_spo2": self.heart_rate_during_spo2},
            "dropped_connections": self.drops,
            "battery": self.battery[:1] + self.battery[-1:],
        }


async def record(connect, mode: str, seconds: float, spo2_every: float) -> Recording:
    """Record until `seconds` have passed, reconnecting as needed. `connect` opens a ring."""
    result = Recording()
    clock = asyncio.get_running_loop().time
    start = clock()

    def left() -> float:
        return seconds - (clock() - start)

    async def listen(ring, limit: float, measuring: bool = False) -> bool:
        """Take in frames for up to `limit` seconds. True if a measurement finished."""
        done = False

        def take(data: bytes) -> bool:
            nonlocal done
            result.add(data, clock() - start, measuring)
            done = measuring and data[0] == 0x28
            return done

        limit = max(0.0, min(limit, left()))
        await ring.collect(quiet=limit, limit=limit, until=take)
        return done

    while left() > 0:
        try:
            async with connect() as ring:
                await listen(ring, 2)
                try:
                    if mode != "spo2":
                        await ring.send(protocol.frame(0x14))
                    while left() > 0:
                        if mode != "spo2":
                            await listen(ring, spo2_every if mode == "mixed" else left())
                        if mode != "hr" and left() > 0:
                            await ring.send(protocol.measure("spo2"))
                            if not await listen(ring, SPO2_SECONDS, measuring=True) and left() > 0:
                                result.failed_spo2 += 1
                                await ring.send(protocol.measure("off"))
                finally:
                    await ring.send(protocol.measure("off"))
                    if mode != "spo2":
                        await ring.send(protocol.frame(0x15))
        except (BleakError, OSError, RuntimeError) as error:
            result.drops += 1
            print(f"lost the ring: {str(error) or type(error).__name__}", file=sys.stderr)
            await asyncio.sleep(min(RECONNECT_SECONDS, max(0, left())))
    return result
