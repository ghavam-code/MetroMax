"""Return the live map to a Tehran readable view used for comparable pans."""
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))
env = dict(os.environ, PYTHONIOENCODING="utf-8")
shot = sys.argv[1] if len(sys.argv) > 1 else ""
subprocess.check_call([sys.executable, os.path.join(ROOT, "_map_ready.py")], env=env)
args = [sys.executable, os.path.join(ROOT, "_tehran_view.py")]
if shot:
    args.append(shot)
subprocess.check_call(args, env=env)
