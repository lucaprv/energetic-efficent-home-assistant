"""End-to-end test: config flow + entities against the fake inverter (needs pytest-homeassistant-custom-component)."""

import pytest

pytest.importorskip("pytest_homeassistant_custom_component")

from fake_inverter import afore_6k  # noqa: E402
from homeassistant import config_entries  # noqa: E402
from homeassistant.data_entry_flow import FlowResultType  # noqa: E402
from homeassistant.helpers import entity_registry as er  # noqa: E402

DOMAIN = "fortis"


@pytest.fixture(autouse=True)
def auto_enable_custom_integrations(enable_custom_integrations):
    yield


@pytest.fixture
async def inverter():
    inv = afore_6k()
    server = await inv.serve("solarman")
    yield inv, server.sockets[0].getsockname()[1]
    server.close()


async def _setup(hass, port, controls=True):
    result = await hass.config_entries.flow.async_init(DOMAIN, context={"source": config_entries.SOURCE_USER})
    assert result["type"] is FlowResultType.MENU
    result = await hass.config_entries.flow.async_configure(result["flow_id"], {"next_step_id": "solarman"})
    assert result["type"] is FlowResultType.FORM
    result = await hass.config_entries.flow.async_configure(
        result["flow_id"],
        {
            "host": "127.0.0.1",
            "port": port,
            "logger_serial": 2712345678,
            "slave": 1,
            "profile": "afore_hybrid_1p.yaml",
            "controls": controls,
        },
    )
    assert result["type"] is FlowResultType.CREATE_ENTRY, result
    await hass.async_block_till_done()
    return result["result"]


async def test_flow_and_entities(hass, inverter):
    inv, port = inverter
    entry = await _setup(hass, port)
    assert entry.unique_id == "A62SLP1234567890"
    assert entry.state is config_entries.ConfigEntryState.LOADED

    registry = er.async_get(hass)

    def state(key):
        entity_id = registry.async_get_entity_id(
            {"sensor": "sensor"}.get("sensor"), DOMAIN, f"A62SLP1234567890_{key}"
        ) or next(e.entity_id for e in registry.entities.values() if e.unique_id == f"A62SLP1234567890_{key}")
        return hass.states.get(entity_id), entity_id

    s, _ = state("pv_power")
    assert s.state == "2450" and s.attributes["unit_of_measurement"] == "W"
    s, _ = state("grid_power")
    assert float(s.state) == -350
    s, _ = state("battery_state")
    assert s.state == "Charging"
    s, _ = state("faults")
    assert s.state == "C01 GridLossFault"
    s, _ = state("grid_code")
    assert s.state == "Italy"

    s, ems = state("ems_mode")
    assert s.state == "Self use"
    await hass.services.async_call(
        "select", "select_option", {"entity_id": ems, "option": "Charge first"}, blocking=True
    )
    assert inv.holding[2500] == 1
    assert hass.states.get(ems).state == "Charge first"

    _, sw = state("timed_ac_charge_enable")
    await hass.services.async_call("switch", "turn_on", {"entity_id": sw}, blocking=True)
    assert inv.holding[207] == 0b11001

    _, t = state("ac_charge_1_start")
    await hass.services.async_call("time", "set_value", {"entity_id": t, "time": "04:15:00"}, blocking=True)
    assert inv.holding[2509] == 4 << 8 | 15

    _, n = state("ac_charge_power")
    await hass.services.async_call("number", "set_value", {"entity_id": n, "value": 80}, blocking=True)
    assert inv.holding[2504] == 800

    assert await hass.config_entries.async_unload(entry.entry_id)


async def test_read_only_has_no_controls(hass, inverter):
    _, port = inverter
    entry = await _setup(hass, port, controls=False)
    registry = er.async_get(hass)
    platforms = {e.domain for e in registry.entities.values() if e.config_entry_id == entry.entry_id}
    assert platforms == {"sensor"}


async def test_cannot_connect(hass):
    result = await hass.config_entries.flow.async_init(DOMAIN, context={"source": config_entries.SOURCE_USER})
    result = await hass.config_entries.flow.async_configure(result["flow_id"], {"next_step_id": "modbus_tcp"})
    result = await hass.config_entries.flow.async_configure(
        result["flow_id"],
        {"host": "127.0.0.1", "port": 1, "slave": 1, "profile": "afore_hybrid_1p.yaml", "controls": False},
    )
    assert result["type"] is FlowResultType.FORM
    assert result["errors"] == {"base": "cannot_connect"}
