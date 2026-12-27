#!/usr/bin/env python3
"""Merge resource aplikasi + library seperti resource merger AGP:
prioritas app > material > appcompat > library lain; values
digabung per nama, declare-styleable digabung union attr-nya."""
import json, os, shutil
import xml.etree.ElementTree as ET

meta = [d for d in json.load(open("build-manual/deps-meta.json")) if d["res"]]
order = {"material": 0, "appcompat": 1, "appcompat-resources": 2}
meta.sort(key=lambda d: (order.get(d["artifact"], 3), d["artifact"]))
sources = [("app", "app/src/main/res")] + [(d["artifact"], d["res"]) for d in meta]
out = "build-manual/merged-res"
if os.path.isdir(out):
    shutil.rmtree(out)
os.makedirs(out)
seen_files = set()
values = {}
for _name, src in sources:
    for root, _dirs, files in os.walk(src):
        for f in files:
            full = os.path.join(root, f)
            rel = os.path.relpath(full, src)
            if rel.startswith("values") and f.endswith(".xml"):
                tree = ET.parse(full)
                bucket = values.setdefault(rel, {})
                for el in tree.getroot():
                    key = (el.tag, el.get("name"))
                    if el.tag == "declare-styleable" and key in bucket:
                        have = {c.get("name") for c in bucket[key]}
                        for child in el:
                            if child.get("name") not in have:
                                bucket[key].append(child)
                    elif key not in bucket:
                        bucket[key] = el
            elif rel not in seen_files:
                seen_files.add(rel)
                dest = os.path.join(out, rel)
                os.makedirs(os.path.dirname(dest), exist_ok=True)
                shutil.copy(full, dest)
for rel, bucket in values.items():
    root = ET.Element("resources")
    for el in bucket.values():
        root.append(el)
    dest = os.path.join(out, rel)
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    ET.ElementTree(root).write(dest, encoding="utf-8", xml_declaration=True)
print("res merged")
