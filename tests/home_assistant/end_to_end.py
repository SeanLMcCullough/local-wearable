"""Exercises the integration on a fresh server. Run by scripts/test-home-assistant.sh."""

import asyncio
import datetime as dt
import itertools
import time
from pathlib import Path

import aiohttp
from aiohttp import web

URL = "http://localhost:8123"
CLIENT = URL + "/"
RING_A, RING_B = "02:00:00:00:00:0A", "02:00:00:00:00:0B"


async def until(check, what, seconds=60):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            if result := await check():
                return result
        except aiohttp.ClientError:
            pass
        await asyncio.sleep(0.3)
    raise AssertionError(f"timed out waiting for {what}")


async def get_token(http, code):
    data = {"grant_type": "authorization_code", "code": code, "client_id": CLIENT}
    async with http.post(f"{URL}/auth/token", data=data) as response:
        return (await response.json())["access_token"]


async def first(items):
    return items[0] if items else None


async def log_in(http, username):
    flow = {"client_id": CLIENT, "handler": ["homeassistant", None], "redirect_uri": CLIENT}
    async with http.post(f"{URL}/auth/login_flow", json=flow) as response:
        flow_id = (await response.json())["flow_id"]
    form = {"client_id": CLIENT, "username": username, "password": "throwaway-password"}
    async with http.post(f"{URL}/auth/login_flow/{flow_id}", json=form) as response:
        return await get_token(http, (await response.json())["result"])


async def pretend_phone(http, token):
    """Register a phone that keeps the notifications it gets. Returns them, and its name."""
    messages = []

    async def push(request):
        messages.append(await request.json())
        limits = {"successful": 1, "errors": 0, "maximum": 500}
        resets = "2100-01-01T00:00:00.000Z"
        return web.json_response({"rateLimits": {**limits, "resetsAt": resets}}, status=201)

    app = web.Application()
    app.router.add_post("/push", push)
    runner = web.AppRunner(app)
    await runner.setup()
    await web.TCPSite(runner, "127.0.0.1", 9123).start()
    phone = {
        "app_id": "test", "app_name": "Test", "app_version": "1", "device_name": "Test phone",
        "manufacturer": "Test", "model": "Test", "os_name": "Test", "supports_encryption": False,
        "os_version": "1", "device_id": "test",
        "app_data": {"push_url": "http://127.0.0.1:9123/push", "push_token": "x"},
    }  # fmt: skip
    headers = {"Authorization": f"Bearer {token}"}
    path = f"{URL}/api/mobile_app/registrations"
    async with http.post(path, json=phone, headers=headers) as response:
        assert response.status == 201, await response.text()
    return messages, phone["device_name"]


class Socket:
    def __init__(self, socket):
        self.socket, self.ids = socket, itertools.count(1)

    async def call(self, type_, **data):
        id_ = next(self.ids)
        await self.socket.send_json({"id": id_, "type": type_, **data})
        while True:
            reply = await self.socket.receive_json()
            if reply["id"] == id_:
                assert reply["success"], reply
                return reply["result"]


async def main():
    async with aiohttp.ClientSession() as http:

        async def request(method, path, token=None, **kwargs):
            headers = {"Authorization": f"Bearer {token}"} if token else {}
            async with http.request(method, URL + path, headers=headers, **kwargs) as response:
                text = await response.text()
                is_json = "json" in response.content_type
                return response.status, (await response.json() if is_json else text)

        async def started():
            return (await request("GET", "/api/onboarding"))[0] == 200

        await until(started, "Home Assistant to start", 180)
        person = {"name": "Alex", "username": "alex", "password": "throwaway-password"}
        _, reply = await request(
            "POST", "/api/onboarding/users", json={**person, "client_id": CLIENT, "language": "en"}
        )
        alex = await get_token(http, reply["auth_code"])
        client = {"client_id": CLIENT, "redirect_uri": CLIENT}
        for step, body in (("core_config", {}), ("analytics", {}), ("integration", client)):
            status, reply = await request("POST", f"/api/onboarding/{step}", alex, json=body)
            assert status == 200, (step, reply)

        async with http.ws_connect(f"{URL}/api/websocket") as raw:
            await raw.receive_json()
            await raw.send_json({"type": "auth", "access_token": alex})
            assert (await raw.receive_json())["type"] == "auth_ok"
            ws = Socket(raw)

            user = (await ws.call("config/auth/create", name="Sam", group_ids=["system-users"]))[
                "user"
            ]
            await ws.call(
                "config/auth_provider/homeassistant/create",
                user_id=user["id"], username="sam", password="throwaway-password",
            )  # fmt: skip
            await ws.call("person/create", name="Samantha", user_id=user["id"], device_trackers=[])
            sam = await log_in(http, "sam")

            status, flow = await request(
                "POST", "/api/config/config_entries/flow", alex, json={"handler": "local_wearable"}
            )
            assert flow["type"] == "form", (status, flow)
            path = f"/api/config/config_entries/flow/{flow['flow_id']}"
            _, flow = await request("POST", path, alex, json={})
            assert flow["type"] == "create_entry", flow

            status_path, ingest_path = "/api/local_wearable/status", "/api/local_wearable/ingest"
            assert (await request("GET", status_path))[0] == 401
            assert (await request("GET", status_path, "wrong"))[0] == 401
            assert await request("GET", status_path, alex) == (200, {"owner": "Alex"})
            assert await request("GET", status_path, sam) == (200, {"owner": "Samantha"})
            print("ok  access needs a valid token, and each token maps to its own person")

            now = int(time.time())
            hour = now - now % 3600

            def batch(address, *readings, **ring):
                keys = ("metric", "at", "value")
                return {
                    "ring": {
                        "address": address,
                        "firmware": "V114",
                        "battery": 75,
                        "last_sync": now,
                        **ring,
                    },
                    "readings": [dict(zip(keys, r, strict=True)) for r in readings],
                }

            async def upload(token, body):
                return await request("POST", ingest_path, token, json=body)

            body = batch(
                RING_A,
                ("heart_rate", hour - 3600, 60), ("heart_rate", hour - 3300, 80),
                ("steps", hour - 3600, 10), ("steps", hour - 10800, 5),
                ("blood_oxygen", hour - 3000, 98), ("sleep_stage", hour - 3000, 40),
                ("from_the_future", hour, 1),
            )  # fmt: skip
            assert await upload(alex, body) == (200, {"accepted": 6})
            assert await upload(alex, body) == (200, {"accepted": 6})
            assert await upload(sam, batch(RING_B, ("heart_rate", hour - 60, 55))) == (
                200,
                {"accepted": 1},
            )

            async def state(entity):
                status, body = await request("GET", f"/api/states/sensor.{entity}", alex)
                return body if status == 200 else None

            heart = await until(lambda: state("alex_ring_heart_rate"), "Alex's sensors")
            assert heart["state"] == "80", heart
            measured = dt.datetime.fromisoformat(heart["attributes"]["measured_at"])
            assert measured.timestamp() == hour - 3300
            assert (await state("alex_ring_blood_oxygen"))["state"] == "98"
            assert (await state("alex_ring_battery"))["state"] == "75"
            assert (await state("alex_ring_last_sync"))["state"] not in ("unknown", "unavailable")
            await until(lambda: state("samantha_ring_heart_rate"), "Sam's sensors")
            print("ok  each person gets their own device")

            mine = await ws.call("local_wearable/wearables")
            assert [w["owner"] for w in mine] == ["Alex"], mine
            assert mine[0]["entities"]["heart_rate"] == "sensor.alex_ring_heart_rate"
            assert set(mine[0]["statistics"]) == {"heart_rate", "steps", "blood_oxygen", "sleep"}
            async with http.ws_connect(f"{URL}/api/websocket") as raw_sam:
                await raw_sam.receive_json()
                await raw_sam.send_json({"type": "auth", "access_token": sam})
                await raw_sam.receive_json()
                theirs = await Socket(raw_sam).call("local_wearable/wearables")
            assert [w["owner"] for w in theirs] == ["Samantha"], theirs
            _, page = await request("GET", "/")
            script = page.split("/local_wearable/dashboard.js", 1)[1].split('"', 1)[0]
            status, _ = await request("GET", f"/local_wearable/dashboard.js{script}")
            assert status == 200
            everyone = await ws.call("local_wearable/wearables", everyone=True)
            assert [w["owner"] for w in everyone] == ["Alex", "Samantha"], everyone
            print("ok  the dashboards load, and list one person's ring or everyone's")

            for image in ("icon.png", "icon@2x.png"):
                path = f"/api/brands/integration/local_wearable/{image}"
                async with http.get(URL + path, headers={"Authorization": f"Bearer {alex}"}) as r:
                    assert (r.status, r.content_type) == (200, "image/png"), (r.status, image)
                    expected = Path(f"/config/custom_components/local_wearable/brand/{image}")
                    assert await r.read() == expected.read_bytes(), "served a placeholder"
            print("ok  the integration shows its own logo")

            async def statistics(metric):
                start = dt.datetime.fromtimestamp(hour - 86400, dt.UTC).isoformat()
                id_ = f"local_wearable:alex_{metric}"
                result = await ws.call(
                    "recorder/statistics_during_period",
                    start_time=start, statistic_ids=[id_], period="hour",
                )  # fmt: skip
                return {int(row["start"] / 1000): row for row in result.get(id_, [])}

            async def steps_are(expected):
                rows = await statistics("steps")
                return {at - hour: (r["state"], r["sum"]) for at, r in rows.items()} == expected

            await until(lambda: steps_are({-10800: (5, 5), -3600: (10, 15)}), "step statistics")
            rate = (await statistics("heart_rate"))[hour - 3600]
            assert (rate["min"], rate["mean"], rate["max"]) == (60, 70, 80), rate
            print("ok  history lands in the right hours, and repeats change nothing")

            await upload(alex, batch(RING_A, ("steps", hour - 7200, 100)))
            expected = {-10800: (5, 5), -7200: (100, 105), -3600: (10, 115)}
            await until(lambda: steps_are(expected), "late steps")
            print("ok  late readings fix later totals")

            energy_sensor = "alex_ring_active_energy_today"
            assert (await state(energy_sensor))["state"] == "unknown"
            # The test server's time zone is UTC.
            today = now - now % 86400
            quarters = [("active_energy", today, 40), ("active_energy", today - 900, 500)]
            assert await upload(alex, batch(RING_A, *quarters)) == (200, {"accepted": 2})

            async def energy_is(expected):
                return (await state(energy_sensor))["state"] == expected

            await until(lambda: energy_is("40"), "energy since midnight")
            await upload(alex, batch(RING_A, ("active_energy", today, 0)))
            await until(lambda: energy_is("0"), "a corrected estimate")
            assert (await state(energy_sensor))["attributes"]["unit_of_measurement"] == "kJ"

            async def yesterday_is_charted():
                return (await statistics("active_energy")).get(today - 3600, {}).get("state") == 500

            await until(yesterday_is_charted, "energy statistics")
            assert "active_energy" in (await ws.call("local_wearable/wearables"))[0]["statistics"]
            print("ok  energy counts from midnight, and new estimates replace old ones")

            messages, phone_name = await pretend_phone(http, alex)

            async def find_phone():
                devices = await ws.call("config/device_registry/list")
                return next((d["id"] for d in devices if d["name"] == phone_name), None)

            phone = await until(find_phone, "the phone")
            blueprints = Path("/blueprints/automation/local_wearable")
            for file in sorted(blueprints.glob("*.yaml")):
                text = file.read_text()
                assert f"/blueprints/automation/local_wearable/{file.name}\n" in text, file
                path = f"local_wearable/{file.name}"
                await ws.call("blueprint/save", domain="automation", path=path, yaml=text)

            async def automate(id_, blueprint, **inputs):
                config = {
                    "alias": id_,
                    "use_blueprint": {"path": f"local_wearable/{blueprint}.yaml", "input": inputs},
                }
                path = f"/api/config/automation/config/{id_}"
                status, reply = await request("POST", path, alex, json=config)
                assert status == 200, reply

                async def is_on():
                    path = f"/api/states/automation.{id_}"
                    status, reply = await request("GET", path, alex)
                    return status == 200 and reply["state"] == "on"

                await until(is_on, f"the {id_} automation")

            note = {"title": "{{ this.attributes.friendly_name }}", "message": "Good morning"}
            await automate(
                "sam_is_up", "getting_up",
                asleep="binary_sensor.samantha_ring_asleep",
                earliest="00:00:00", latest="23:59:59",
                get_up_actions=[{"action": "persistent_notification.create", "data": note}],
            )  # fmt: skip
            # Never now, whatever the time is.
            later = dt.datetime.now(dt.UTC) + dt.timedelta(hours=2)
            await automate(
                "sam_is_up_too_early", "getting_up",
                asleep="binary_sensor.samantha_ring_asleep",
                earliest=f"{later:%H:%M:%S}", latest=f"{later + dt.timedelta(hours=1):%H:%M:%S}",
                get_up_actions=[{"action": "persistent_notification.create", "data": note}],
            )  # fmt: skip
            await automate(
                "sleep_summary", "sleep_summary",
                sleep="sensor.alex_ring_sleep_last_night", phone=phone,
            )  # fmt: skip
            for name, below in (("charge_at_80", 80), ("charge_at_30", 30)):
                await automate(
                    name, "charge_reminder",
                    battery="sensor.alex_ring_battery", below=below, phone=phone,
                )  # fmt: skip

            async def got_up():
                notes = await ws.call("persistent_notification/get")
                return [n["title"] for n in notes if n["message"] == "Good morning"]

            # Yesterday evening, which is over whenever this runs, and belongs to today.
            evening = today - 4 * 3600
            night = [
                ("sleep_stage", evening + i * 60, 40) for i in range(150) if i not in range(60, 75)
            ]
            assert (await upload(alex, batch(RING_A, *night)))[0] == 200

            async def slept():
                return (await state("alex_ring_sleep_last_night"))["state"] not in ("unknown", "0")

            await until(slept, "last night's sleep")
            slept_for = await state("alex_ring_sleep_last_night")
            assert float(slept_for["state"]) == 2.25, slept_for
            assert slept_for["attributes"]["unit_of_measurement"] == "h", slept_for
            assert slept_for["attributes"]["minutes_awake"] == 15, slept_for
            woke_up = dt.datetime.fromisoformat(slept_for["attributes"]["woke_up"])
            assert woke_up.timestamp() == evening + 150 * 60

            async def night_is_charted():
                return (await statistics("sleep")).get(today, {}).get("mean") == 2.25

            await until(night_is_charted, "sleep statistics")
            message = await until(lambda: first(messages), "the sleep summary")
            assert message["title"] == "Last night's sleep", message
            expected = "2 h 15 min asleep, from 20:00 to 22:30, with 15 min awake."
            assert message["message"] == expected, message
            messages.clear()
            for name in ("charge_at_30", "charge_at_80"):
                await request(
                    "POST", "/api/services/automation/trigger", alex,
                    json={"entity_id": f"automation.{name}", "skip_condition": False},
                )  # fmt: skip
            message = await until(lambda: first(messages), "a reminder to charge")
            assert (message["title"], message["message"]) == ("Charge your ring", "75% left.")
            assert len(messages) == 1, messages
            print("ok  blueprints sum up the night, and only remind about a low battery")
            print("ok  a night counts on the day it ends, without the time spent awake")

            async def sam_is(expected):
                status, body = await request(
                    "GET", "/api/states/binary_sensor.samantha_ring_asleep", alex
                )
                return status == 200 and body["state"] == expected

            await until(lambda: sam_is("unknown"), "an unknown without any sleep")
            dozing = [("sleep_stage", now - 3000 + i * 60, 40) for i in range(30)]
            await upload(sam, batch(RING_B, *dozing))
            await until(lambda: sam_is("on"), "falling asleep")
            await upload(sam, batch(RING_B, ("steps", now - 600, 90)))
            await until(lambda: sam_is("off"), "getting up")
            await until(got_up, "the morning routine")
            await upload(
                sam, batch(RING_B, *[("sleep_stage", now - 500 + i * 60, 40) for i in range(3)])
            )
            await until(lambda: sam_is("on"), "falling asleep again")
            await upload(sam, batch(RING_B, ("steps", now - 300, 90)))
            await until(lambda: sam_is("off"), "getting up again")
            await asyncio.sleep(2)
            assert await got_up() == ["sam_is_up"], await got_up()
            print("ok  the morning routine runs once a day, and not outside its hours")
            print("ok  knows who is asleep, and notices getting up")

            _, flow = await request(
                "POST", "/api/config/config_entries/flow", alex, json={"handler": "mcp_server"}
            )
            path = f"/api/config/config_entries/flow/{flow['flow_id']}"
            choice = {
                "all_llm_apis": False, "llm_hass_api": ["assist"],
                "require_admin": False, "read_only": False,
            }  # fmt: skip
            _, flow = await request("POST", path, alex, json=choice)
            assert flow["type"] == "create_entry", flow

            async def assistant(method, **params):
                call = {"jsonrpc": "2.0", "id": 1, "method": method, "params": params}
                headers = {
                    "Authorization": f"Bearer {alex}",
                    "Accept": "application/json, text/event-stream",
                }
                async with http.post(f"{URL}/api/mcp", json=call, headers=headers) as response:
                    assert response.status == 200, await response.text()
                    return (await response.json())["result"]

            async def lookup():
                tools = (await assistant("tools/list"))["tools"]
                return next((t for t in tools if t["name"].startswith("local_wearable__")), None)

            assert await lookup() is None, "readings were shared without anyone choosing to"
            await ws.call(
                "homeassistant/expose_entity",
                assistants=["conversation"],
                entity_ids=["sensor.alex_ring_sleep_last_night"],
                should_expose=True,
            )
            tool = await lookup()
            options = tool["inputSchema"]["properties"]
            assert options["person"]["enum"] == ["Alex"], options
            assert options["reading"]["enum"] == ["sleep"], options
            question = {"person": "Alex", "reading": "sleep", "period": "today"}
            reply = await assistant("tools/call", name=tool["name"], arguments=question)
            assert not reply.get("isError"), reply
            assert '"total": 2.2' in reply["content"][0]["text"], reply
            print("ok  an assistant can look up what was shared with it, and nothing else")

            for bad in (
                {},
                {"ring": {"address": "nope"}, "readings": []},
                batch(RING_A, ("steps", hour, -1)),
            ):
                assert (await upload(alex, bad))[0] == 400, bad
            assert (await request("POST", ingest_path, json=body))[0] == 401
            print("ok  bad uploads are refused")

            entry = (await ws.call("config_entries/get", domain="local_wearable"))[0]["entry_id"]
            _, reply = await request(
                "POST", f"/api/config/config_entries/entry/{entry}/reload", alex
            )
            await until(lambda: state("alex_ring_heart_rate"), "sensors after a reload")
            assert (await state("alex_ring_heart_rate"))["state"] == "80", reply
            print("ok  readings survive a reload")

            devices = await ws.call("config/device_registry/list")
            device = next(d for d in devices if d["name"] == "Alex ring")
            await ws.call(
                "config/device_registry/remove_config_entry",
                device_id=device["id"], config_entry_id=entry,
            )  # fmt: skip

            async def gone():
                return not await statistics("steps") and await state("alex_ring_heart_rate") is None

            await until(gone, "deletion")
            assert (await state("samantha_ring_heart_rate"))["state"] == "55"
            print("ok  deleting a device deletes that person's data and nobody else's")

            stale = batch("02:00:00:00:00:0C", ("steps", now - 3 * 86400, 900))
            assert (await upload(sam, stale))[0] == 200
            await until(lambda: state("samantha_ring_steps_today_2"), "an unworn ring")
            assert (await state("samantha_ring_steps_today_2"))["state"] == "unknown"
            print("ok  a ring that hasn't been worn today says unknown, not 0")


asyncio.run(main())
