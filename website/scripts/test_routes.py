"""Check route planning for every station pair in the published city files."""
import json
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "site" / "assets" / "data"
ROUTE = ROOT / "site" / "assets" / "js" / "route.js"


def main():
    script = r"""
const fs = require('fs');
const route = require(process.argv[1]);
const files = process.argv.slice(2);
let pairs = 0, ok = 0, missing = 0, bad = 0;
for (const file of files) {
  const network = JSON.parse(fs.readFileSync(file, 'utf8'));
  const names = [...new Set(network.lines.flatMap(line => line.stations))];
  for (const from of names) {
    for (const to of names) {
      pairs++;
      const plan = route.plan(network, from, to);
      if (!plan.ok) { missing++; continue; }
      if (from === to) { if (!plan.same) bad++; else ok++; continue; }
      if (plan.stations[0] !== from || plan.stations[plan.stations.length - 1] !== to) bad++;
      else ok++;
    }
  }
  const sample = route.plan(network, names[0], names[names.length - 1]);
  if (!sample.ok) bad++;
  const back = route.plan(network, names[names.length - 1], names[0]);
  if (!back.ok || back.stops !== sample.stops) bad++;
  if (route.search(network, 'ي').length < 0) bad++;
  if (route.normalize('امام خميني') !== route.normalize('امام خمینی')) bad++;
}
const tehran = JSON.parse(fs.readFileSync(files.find(f => f.endsWith('tehran.json')), 'utf8'));
const middle = route.plan(tehran, 'امام خمینی', 'بهارستان');
if (!middle.ok || middle.stops !== 2 || middle.stations[1] !== 'ملت') bad++;
if (route.plan(tehran, 'constructor', 'ملت').reason !== 'unknown') bad++;
const cross = route.plan(tehran, '۴۵ متری گلشهر', 'تجریش');
if (!cross.ok || cross.transfers < 1) bad++;
console.log(JSON.stringify({pairs, ok, missing, bad, karajToTajrish: cross.ok ? cross.transfers : null}));
if (bad || missing) process.exit(1);
"""
    files = [str(DATA / (city + ".json")) for city in ("tehran", "mashhad", "isfahan", "shiraz", "tabriz")]
    result = subprocess.run(["node", "-e", script, str(ROUTE), *files], check=False, capture_output=True, text=True)
    print(result.stdout)
    if result.returncode:
        print(result.stderr)
        raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
