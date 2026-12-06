"""Import custom_components/fortis/pyfortis as a top-level package without Home Assistant.

The integration folder also contains modules named like stdlib modules (select.py, time.py),
so it must not be put on sys.path.
"""

import importlib.util
import sys
from pathlib import Path

PACKAGE_DIR = Path(__file__).resolve().parent.parent / "custom_components" / "fortis" / "pyfortis"


def load() -> None:
    if "pyfortis" in sys.modules:
        return
    spec = importlib.util.spec_from_file_location(
        "pyfortis", PACKAGE_DIR / "__init__.py", submodule_search_locations=[str(PACKAGE_DIR)]
    )
    module = importlib.util.module_from_spec(spec)
    sys.modules["pyfortis"] = module
    spec.loader.exec_module(module)
