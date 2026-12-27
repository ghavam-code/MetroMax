import re
from pathlib import Path

xml = Path("work/poi-brt-final-qa/09-device/ui-menu-restored.xml").read_text(encoding="utf-8")
for label in ("روشن", "خودکار (مثل گوشی)", "تاریک"):
    m = re.search(rf'content-desc="{re.escape(label)}"[^>]*', xml)
    # selected is on parent; search nearby selected
    idx = xml.find(f'content-desc="{label}"')
    window = xml[max(0, idx - 400) : idx + 200]
    print(label, "selected_nearby", 'selected="true"' in window)
