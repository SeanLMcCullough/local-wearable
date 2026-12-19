"""Command line for one-off ring tasks."""

import argparse
import asyncio
import json
import os
import sys
from datetime import datetime
from pathlib import Path

from bleak.exc import BleakError
from dotenv import find_dotenv, load_dotenv

from . import protocol
from .record import record
from .transport import Ring, open_ring

CAPTURES = Path(__file__).resolve().parents[3] / "docs" / "fixtures" / "private"


def show(frames: list[bytes]) -> None:
    offset = datetime.now().astimezone().utcoffset()
    for data in frames:
        print(json.dumps(protocol.decode(data, offset)))


async def ask(ring: Ring, frame: bytes, **collect) -> None:
    await ring.send(frame)
    show(await ring.collect(**collect))


async def run(args: argparse.Namespace) -> None:
    address = os.environ.get("RING_ADDRESS") or None
    capture = CAPTURES / f"{datetime.now():%Y%m%d-%H%M%S}-{args.command}.jsonl"
    if args.command == "record":
        seconds = args.minutes * 60
        result = await record(
            lambda: open_ring(address, args.scan_timeout, capture),
            args.mode,
            seconds,
            args.spo2_every,
        )
        print(json.dumps(result.summary(seconds), indent=2))
        print(f"capture: {capture}", file=sys.stderr)
        return
    async with open_ring(address, args.scan_timeout, capture) as ring:
        show(await ring.collect())  # status burst sent on subscribe
        match args.command:
            case "timesync":
                await ask(ring, protocol.time_sync(datetime.now().astimezone()))
            case "arm":
                await ask(ring, protocol.time_sync(datetime.now().astimezone()))
                await ask(ring, protocol.auto_logging(True, args.cadence))
            case "history":
                await ask(ring, protocol.day_request(0x10, args.day))
                progress = protocol.HeartRateHistory()
                await ask(
                    ring, protocol.day_request(0x16, args.day), quiet=4, until=progress.is_last
                )
                if not progress.complete:
                    raise RuntimeError("heart rate history was cut short; run this again")
            case "hr":
                try:
                    await ask(ring, protocol.frame(0x14), quiet=args.seconds, limit=args.seconds)
                finally:
                    await ask(ring, protocol.frame(0x15))
            case "measure":
                try:
                    await ask(
                        ring,
                        protocol.measure(args.mode),
                        quiet=args.seconds,
                        limit=args.seconds,
                        until=lambda data: data[0] == 0x28,
                    )
                finally:
                    await ask(ring, protocol.measure("off"))
    print(f"capture: {capture}", file=sys.stderr)


def parser() -> argparse.ArgumentParser:
    root = argparse.ArgumentParser(prog="ringtool", description=__doc__)
    root.add_argument("--scan-timeout", type=float, default=15)
    commands = root.add_subparsers(dest="command", required=True)
    commands.add_parser("status", help="battery, steps and firmware")
    commands.add_parser("timesync", help="set the ring's clock")
    arm = commands.add_parser("arm", help="set the clock and turn on background logging")
    arm.add_argument("--cadence", type=int, default=5, help="minutes between samples")
    history = commands.add_parser("history", help="steps, sleep and heart rate for a day")
    history.add_argument("--day", type=int, choices=range(7), default=0, help="0 is today")
    hr = commands.add_parser("hr", help="live heart rate")
    hr.add_argument("--seconds", type=float, default=30)
    measure = commands.add_parser("measure", help="combined measurement")
    measure.add_argument("mode", choices=[m for m in protocol.MEASURE_MODES if m != "off"])
    measure.add_argument("--seconds", type=float, default=90)
    record_ = commands.add_parser("record", help="record for minutes or hours, then summarise")
    record_.add_argument("mode", choices=["hr", "spo2", "mixed"])
    record_.add_argument("--minutes", type=float, default=10)
    record_.add_argument("--spo2-every", type=float, default=60, help="seconds, for mixed")
    return root


def main() -> None:
    load_dotenv(find_dotenv(usecwd=True))
    try:
        asyncio.run(run(parser().parse_args()))
    except (RuntimeError, BleakError, OSError) as error:
        sys.exit(f"error: {str(error) or type(error).__name__}")
