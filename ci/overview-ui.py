#!/usr/bin/env python3
"""Read only the current test hierarchy and return coordinates or boolean, never UI content."""
import re
import sys
import xml.etree.ElementTree as ET

kind, want = sys.argv[1:]
try:
    root = ET.parse(sys.stdin).getroot()
except ET.ParseError:
    sys.exit(1)
matches = []
for node in root.iter("node"):
    if node.get("package") != "app.truefind.android":
        continue
    labels = [node.get("text", "").strip(), node.get("content-desc", "").strip()]
    if want not in labels and not any(label.startswith(want + " (") for label in labels):
        continue
    bounds = [int(n) for n in re.findall(r"\d+", node.get("bounds", ""))]
    if len(bounds) == 4 and bounds[0] < bounds[2] and bounds[1] < bounds[3]:
        matches.append((node, bounds))

if kind == "absent":
    sys.exit(bool(matches))
if kind == "contains":
    sys.exit(not matches)
if kind == "selected":
    sys.exit(not any(node.get("selected") == "true" for node, _ in matches))
for node, (left, top, right, bottom) in matches:
    if node.get("clickable") != "true":
        continue
    if kind == "bounds":
        print(left, top, right, bottom)
    elif kind == "position":
        print((left + right) // 2, (top + bottom) // 2)
    else:
        sys.exit(1)
    sys.exit(0)
sys.exit(1)
