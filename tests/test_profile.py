import datetime as dt

import pytest
from pyfortis.profile import Item, ProfileError, load_profile, parse_profile


@pytest.fixture(scope="module")
def profile():
    return load_profile("afore_hybrid_1p.yaml")


def test_profile_loads(profile):
    keys = profile.by_key
    assert profile.inverter_types == (200, 299)
    assert keys["pv_power"].address == 553 and keys["pv_power"].count == 2
    assert keys["ems_mode"].code == 0x03 and keys["ems_mode"].write_code == 0x06
    assert keys["battery_power_command"].write_code == 0x10
    assert keys["grid_code"].lookup[18] == "Italy"
    assert set(profile.identity) >= {"serial_number", "inverter_type", "rated_power"}


def test_addresses_match_register_table(profile):
    """Spot checks against the v1.4 hybrid register table."""
    expected = {
        "grid_voltage": (4, 507),
        "grid_power": (4, 535),
        "load_power": (4, 547),
        "battery_soc": (4, 2002),
        "battery_power": (4, 2007),
        "running_state": (4, 2500),
        "total_production": (4, 1026),
        "total_battery_charge": (4, 2011),
        "eps_power": (4, 1513),
        "ems_mode": (3, 2500),
        "ac_charge_1_start": (3, 2509),
        "forbid_discharge_4_end": (3, 2540),
        "battery_min_soc": (3, 3006),
        "ongrid_min_soc": (3, 3036),
        "eps_enable": (3, 206),
    }
    for key, (code, address) in expected.items():
        item = profile.by_key[key]
        assert (item.code, item.address) == (code, address), key


def test_plan_respects_limits(profile):
    for block in profile.plan():
        assert block.count <= profile.max_size
        for item in block.items:
            assert block.address <= item.address and item.end <= block.address + block.count
            assert item.code == block.code


def test_decode_types():
    assert Item("a", "a", 0, type="s16", scale=0.01).decode([0xFE00]) == -5.12
    assert Item("a", "a", 0, type="s32").decode([0xFFFF, 0xFEA2]) == -350
    assert Item("a", "a", 0, type="u32", count=2, scale=0.1).decode([0, 123]) == 12.3
    assert Item("a", "a", 0, type="hm").decode([0x021E]) == dt.time(2, 30)
    assert Item("a", "a", 0, type="ascii", count=2).decode([0x4146, 0x3600]) == "AF6"
    assert Item("a", "a", 0, lookup={1: "x"}).decode([2]) == "Unknown (2)"


def test_encode():
    assert Item("a", "a", 0, type="s32", count=2, platform="number").encode(-1000) == [0xFFFF, 0xFC18]
    assert Item("a", "a", 0, scale=0.1, platform="number").encode(55) == [550]
    assert Item("a", "a", 0, type="hm", platform="time").encode(dt.time(23, 5)) == [0x1705]
    bit = Item("a", "a", 206, type="u32", count=2, bit=4, platform="switch")
    assert bit.encode(True, [0, 0b1001]) == [0, 0b11001]
    assert bit.encode(False, [1, 0b11001]) == [1, 0b1001]
    with pytest.raises(ValueError):
        Item("a", "a", 0, platform="number").encode(-1)
    with pytest.raises(ValueError):
        Item("a", "a", 0, lookup={0: "x"}, platform="select").encode("nope")


def test_invalid_profiles():
    with pytest.raises(ProfileError):
        parse_profile({"groups": [{"items": [{"key": "a", "name": "a", "address": 1, "type": "f32"}]}]})
    with pytest.raises(ProfileError):
        parse_profile(
            {"groups": [{"items": [{"key": "a", "name": "a", "address": 1}, {"key": "a", "name": "b", "address": 2}]}]}
        )
    with pytest.raises(ProfileError):
        parse_profile({"groups": [{"items": [{"key": "a", "name": "a", "address": 1, "platform": "switch"}]}]})
