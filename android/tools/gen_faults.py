"""Write the Afore fault table of the integration as a TSV resource for the Android app.

Usage (from the repository root):
  python -I android/tools/gen_faults.py > android/core/src/main/resources/fortis/faults.tsv
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools"))
import _load_pyfortis  # noqa: E402

_load_pyfortis.load()
from pyfortis.faults import FAULTS  # noqa: E402

print("# register\tbit\tcode\tname  (generated from pyfortis/faults.py by android/tools/gen_faults.py)")
for register, bits in sorted(FAULTS.items()):
    for bit, (code, name) in sorted(bits.items()):
        print(f"{register}\t{bit}\t{code}\t{name}")
