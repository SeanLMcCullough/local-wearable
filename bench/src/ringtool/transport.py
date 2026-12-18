"""BLE connection to a ring. The only code that writes to one."""

import asyncio
import json
import sys
from collections.abc import AsyncIterator, Callable
from contextlib import AsyncExitStack, asynccontextmanager
from datetime import UTC, datetime
from pathlib import Path

from bleak import BleakClient, BleakScanner
from bleak.backends.device import BLEDevice
from bleak.exc import BleakError

from . import protocol

SERVICE = "000056ff-0000-1000-8000-00805f9b34fb"
WRITE = "000033f3-0000-1000-8000-00805f9b34fb"
NOTIFY = "000033f4-0000-1000-8000-00805f9b34fb"
KEEPALIVE_SECONDS = 10
CONNECT_SECONDS = 30
CONNECT_ATTEMPTS = 6


async def find_ring(address: str | None, timeout: float) -> BLEDevice:
    if address:
        device = await BleakScanner.find_device_by_address(address, timeout=timeout)
        if device:
            return device
    else:
        found = await BleakScanner.discover(timeout=timeout, return_adv=True)
        rings = [
            device
            for device, adv in found.values()
            if (adv.local_name or device.name or "").lower().startswith("anko")
            or SERVICE in adv.service_uuids
        ]
        if len(rings) > 1:
            raise RuntimeError("more than one ring in range; set RING_ADDRESS")
        if rings:
            return rings[0]
    raise RuntimeError("no ring found; make sure no phone app is connected to it")


class Ring:
    """An open connection. Records every frame in both directions to `capture`."""

    def __init__(self, device: BLEDevice, capture: Path):
        # Windows can serve a stale service list after the ring restarts.
        self._client = BleakClient(
            device,
            services=[SERVICE],
            timeout=CONNECT_SECONDS,
            winrt={"use_cached_services": False},
        )
        self._capture_path = capture
        self._frames: asyncio.Queue[bytes] = asyncio.Queue()
        self._write_lock = asyncio.Lock()
        self._keepalive: asyncio.Task | None = None

    async def __aenter__(self) -> "Ring":
        self._capture_path.parent.mkdir(parents=True, exist_ok=True)
        self._capture = self._capture_path.open("a", encoding="utf-8")
        try:
            await self._client.connect()
            service = self._client.services.get_service(SERVICE)
            if service is None:
                raise RuntimeError("device has no 0x56FF service; not a supported ring")
            self._write_char = service.get_characteristic(WRITE)
            notify_char = service.get_characteristic(NOTIFY)
            if self._write_char is None or notify_char is None:
                raise RuntimeError("ring is missing its 33F3/33F4 characteristics")
            await self._client.start_notify(notify_char, self._on_notify)
            self._keepalive = asyncio.create_task(self._keep_alive())
        except BaseException:
            await self.__aexit__()
            raise
        return self

    async def __aexit__(self, *_exc) -> None:
        if self._keepalive:
            self._keepalive.cancel()
        try:
            await self._client.disconnect()
        finally:
            self._capture.close()

    def _record(self, direction: str, data: bytes) -> None:
        entry = {"utc": datetime.now(UTC).isoformat(), "dir": direction, "hex": data.hex()}
        self._capture.write(json.dumps(entry) + "\n")
        self._capture.flush()

    def _on_notify(self, _char, data: bytearray) -> None:
        self._record("rx", bytes(data))
        self._frames.put_nowait(bytes(data))

    async def _keep_alive(self) -> None:
        while True:
            await asyncio.sleep(KEEPALIVE_SECONDS)
            await self.send(protocol.frame(0x3A))

    async def send(self, frame: bytes) -> None:
        protocol.check_write(frame)
        async with self._write_lock:
            self._record("tx", frame)
            await self._client.write_gatt_char(self._write_char, frame, response=True)

    async def collect(
        self,
        quiet: float = 2.0,
        limit: float = 60.0,
        until: Callable[[bytes], bool] = lambda _frame: False,
    ) -> list[bytes]:
        """Gather frames until one matches `until`, `quiet` seconds of silence, or `limit`."""
        frames: list[bytes] = []
        loop = asyncio.get_running_loop()
        deadline = loop.time() + limit
        while (left := deadline - loop.time()) > 0:
            try:
                data = await asyncio.wait_for(self._frames.get(), min(quiet, left))
            except TimeoutError:
                break
            frames.append(data)
            if until(data):
                break
        return frames


@asynccontextmanager
async def open_ring(address: str | None, scan_timeout: float, capture: Path) -> AsyncIterator[Ring]:
    """Find and connect to a ring, retrying because it often drops the link while connecting.

    Only connecting is retried. Once open, errors reach the caller, so no command is repeated.
    """
    async with AsyncExitStack() as stack:
        for attempt in range(1, CONNECT_ATTEMPTS + 1):
            device = await find_ring(address, scan_timeout)
            try:
                ring = await stack.enter_async_context(Ring(device, capture))
                break
            except (BleakError, OSError) as error:
                if attempt == CONNECT_ATTEMPTS:
                    raise
                reason = str(error) or type(error).__name__
                print(f"connect attempt {attempt} failed: {reason}", file=sys.stderr)
        yield ring
