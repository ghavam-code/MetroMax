"""Print visible text and content-desc bounds from a uiautomator dump."""
import re
import sys

path = sys.argv[1]
text = open(path, encoding="utf-8").read()
for match in re.finditer(
    r'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', text
):
    if match.group(1).strip():
        print("TEXT", match.group(1), *match.groups()[1:])
for match in re.finditer(
    r'content-desc="([^"]+)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', text
):
    print("DESC", match.group(1), *match.groups()[1:])
