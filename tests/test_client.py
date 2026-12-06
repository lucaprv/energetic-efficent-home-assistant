import datetime as dt

import pytest
from fake_inverter import afore_6k
from pyfortis import FortisClient, create_transport, load_profile


async def _client(kind: str, inv, **kwargs):
    server = await inv.serve(kind)
    port = server.sockets[0].getsockname()[1]
    options = {"host": "127.0.0.1", "port": port, "timeout": 2, "retries": 1}
    if kind == "solarman":
        options["logger_serial"] = inv.logger_serial
    return server, FortisClient(create_transport(kind, **options), load_profile("afore_hybrid_1p.yaml"), **kwargs)


@pytest.mark.parametrize("kind", ["solarman", "modbus_tcp", "rtu_over_tcp"])
async def test_identify_and_poll(kind):
    inv = afore_6k()
    inv.send_heartbeat_first = kind == "solarman"
    server, client = await _client(kind, inv)
    try:
        ident = await client.identify()
        assert ident.serial == "A62SLP1234567890"
        assert ident.inverter_type == 201 and ident.kind == "single-phase hybrid"
        assert ident.rated_power == 6000
        assert ident.firmware["master"] == "102.03"
        data = await client.poll(force=True)
        assert data["pv_power"] == 2450
        assert data["pv1_voltage"] == 382.0
        assert data["grid_voltage"] == 231.5
        assert data["inverter_current"] == -5.12
        assert data["grid_power"] == -350
        assert data["battery_power"] == -1229
        assert data["battery_current"] == -23.5
        assert data["battery_state"] == "Charging"
        assert data["running_state"] == "On grid"
        assert data["today_production"] == 12.3
        assert data["total_production"] == 4567.8
        assert data["inverter_temperature"] == -1.5
        assert data["grid_code"] == "Italy"
        assert data["faults"] == ["C01 GridLossFault"]
        assert data["ems_mode"] == "Self use"
        assert data["battery_charge_discharge"] is False
        assert data["eps_enable"] is True and data["timed_ac_charge_enable"] is False
        assert data["ac_charge_1_start"] == dt.time(2, 30)
        assert data["ac_charge_power"] == 50.0
    finally:
        await client.close()
        server.close()


async def test_writes():
    inv = afore_6k()
    server, client = await _client("solarman", inv)
    try:
        await client.identify()
        assert await client.write("ems_mode", "Charge first") == "Charge first"
        assert inv.writes[-1] == (2500, [1])
        assert await client.write("timed_ac_charge_enable", True) is True
        assert inv.writes[-1] == (206, [0, 0b11001])  # bits 0 and 3 preserved
        assert await client.write("battery_power_command", -2000) == -2000
        assert inv.writes[-1] == (2502, [0xFFFF, 0xF830])
        assert await client.write("ac_charge_1_end", dt.time(5, 45)) == dt.time(5, 45)
        assert await client.write("battery_charge_discharge", True) is True
        assert inv.holding[2501] == 0xAA
        await client.write("restart", None)
        assert inv.writes[-1] == (527, [0, 8])
        with pytest.raises(ValueError):
            await client.write("feed_in_limit", 7000)  # above rated power
        with pytest.raises(ValueError):
            await client.write("grid_power", 1)
    finally:
        await client.close()
        server.close()


async def test_read_only_mode_skips_controls():
    inv = afore_6k()
    server, client = await _client("modbus_tcp", inv, controls=False)
    try:
        data = await client.poll(force=True)
        assert "ems_mode" not in data and "pv_power" in data
        with pytest.raises(ValueError):
            await client.write("ems_mode", "Self use")
    finally:
        await client.close()
        server.close()


async def test_block_fallback_on_illegal_address():
    inv = afore_6k()
    inv.reject = {2541}  # reserved register inside the EMS block
    server, client = await _client("modbus_tcp", inv)
    try:
        data = await client.poll(force=True)
        assert data["ems_mode"] == "Self use"
        assert data["forced_charge_max_soc"] == 0.0
    finally:
        await client.close()
        server.close()


async def test_wrong_logger_serial_times_out():
    inv = afore_6k()
    server = await inv.serve("solarman")
    port = server.sockets[0].getsockname()[1]
    client = FortisClient(
        create_transport("solarman", host="127.0.0.1", port=port, logger_serial=1, timeout=0.5, retries=0),
        load_profile("afore_hybrid_1p.yaml"),
    )
    try:
        with pytest.raises(TimeoutError):
            await client.identify()
    finally:
        await client.close()
        server.close()
