"""After-optimization phone scenarios that share the live map. No trip."""
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))
PY = sys.executable
ENV = dict(os.environ, PYTHONIOENCODING="utf-8")
PKG = "ir.metromax.debug"
PHASE = "after"


def run(script, *args):
    subprocess.check_call([PY, os.path.join(ROOT, script), *args], env=ENV)


def scenario(name, kind, seconds="8"):
    run("_run_scenario.py", PKG, name, PHASE, kind, seconds)


run("_toggle_layer.py", "نام ایستگاه‌ها")
run("_restore_tehran.py")
scenario("A2-names-off-trains-on", "pan")
run("_toggle_layer.py", "قطارها طبق برنامه")
run("_restore_tehran.py")
scenario("A4-names-off-trains-off", "pan")
scenario("A18-idle-trains-off", "idle")
run("_toggle_layer.py", "نام ایستگاه‌ها")
run("_restore_tehran.py")
scenario("A3-names-on-trains-off", "pan")
run("_toggle_layer.py", "قطارها طبق برنامه")
run("_restore_tehran.py")
scenario("A1-names-on-trains-on", "pan")
scenario("A17-idle-trains-on", "idle")
scenario("A13-fast-pan", "pan")
scenario("A14-slow-pan", "slowpan")
scenario("A15-pinch", "pinch")
print("SUITE_MAP_DONE")
