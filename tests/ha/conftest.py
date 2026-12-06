import sys
from pathlib import Path

# Import the repository's custom_components package before Home Assistant mounts its
# test config dir (which ships an empty custom_components package of its own).
sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
import custom_components  # noqa: E402,F401
