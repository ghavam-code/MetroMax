import re
import sys
from pathlib import Path

xml = Path(sys.argv[1]).read_text(encoding="utf-8")
for m in re.finditer(r'content-desc="([^"]+)"', xml):
    print("desc", m.group(1))
for m in re.finditer(r'text="([^"]+)"', xml):
    print("text", m.group(1))
