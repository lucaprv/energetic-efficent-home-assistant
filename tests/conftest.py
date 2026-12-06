import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "tools"))

import _load_pyfortis  # noqa: E402

_load_pyfortis.load()

import pytest  # noqa: E402


@pytest.fixture(autouse=True)
def _allow_local_sockets(request):
    """pytest-homeassistant-custom-component blocks sockets; the fake inverter needs localhost TCP."""
    try:
        import pytest_socket  # noqa: F401
    except ImportError:
        yield
        return
    request.getfixturevalue("socket_enabled")
    yield
