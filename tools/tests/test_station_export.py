"""Discoverable wrapper so `python -m unittest discover -s tests` runs the station-export checker."""
from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path

_PATH = Path(__file__).resolve().parents[1] / "test_check_station_export.py"
_SPEC = importlib.util.spec_from_file_location("metromax_check_station_export_tests", _PATH)
_MOD = importlib.util.module_from_spec(_SPEC)
assert _SPEC.loader is not None
_SPEC.loader.exec_module(_MOD)

CheckStationExportTest = _MOD.CheckStationExportTest


if __name__ == "__main__":
    unittest.main()
