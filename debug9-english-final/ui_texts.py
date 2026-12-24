import re
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
texts = re.findall(r'text="([^"]+)"', text)
print("\n".join(texts[:50]))
print("---count", len(texts))
print("persian", sum(1 for x in texts if re.search(r"[\u0600-\u06FF]", x)))
