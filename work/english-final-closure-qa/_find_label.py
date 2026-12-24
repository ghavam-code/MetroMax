"""Print launcher nodes whose text mentions MetroMax or the Persian name. Temporary."""
import re
import sys

xml = open(sys.argv[1], encoding="utf-8").read()
for match in re.finditer(
    r'(?:text|content-desc)="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',
    xml,
):
    text = match.group(1)
    if "Metro" in text or "مترو" in text or "metro" in text.lower():
        print(repr(text), match.group(2), match.group(3), match.group(4), match.group(5))
