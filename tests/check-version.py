#!/usr/bin/env python3
"""Satu sumber versi: AppVersion.java.

Gagal bila README, gradle, build-manual, atau kode Java lain
menyebut versionCode/versionName yang menyimpang. Komentar
historis "(v4.2.1)" di kode bukan versi terpasang dan diabaikan;
yang dikunci adalah literal versi yang dipakai runtime/build.
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def read(rel):
    with open(os.path.join(ROOT, rel), encoding="utf-8") as f:
        return f.read()


def main():
    src = read("app/src/main/java/id/jek/museng/AppVersion.java")
    code = re.search(r"CODE = (\d+)", src).group(1)
    name = re.search(r'NAME = "([^"]+)"', src).group(1)
    failures = []

    readme = read("README.md")
    if not readme.startswith(f"# My Muses v{name}"):
        failures.append(f"README judul bukan v{name}")

    gradle = read("app/build.gradle.kts")
    if "AppVersion.java" not in gradle or re.search(
            r"versionCode = \d+", gradle) or re.search(
            r'versionName = "', gradle):
        failures.append("build.gradle.kts tidak membaca AppVersion.java")

    manual = read("build-manual.sh")
    if "AppVersion.java" not in manual or re.search(
            r"--version-code \d+", manual):
        failures.append("build-manual.sh tidak membaca AppVersion.java")

    # Literal versi runtime di Java selain AppVersion.java.
    java_dir = os.path.join(ROOT, "app/src/main/java/id/jek/museng")
    for fn in sorted(os.listdir(java_dir)):
        if fn == "AppVersion.java" or not fn.endswith(".java"):
            continue
        text = read(os.path.join(
            "app/src/main/java/id/jek/museng", fn))
        for pat in (r'Versi terpasang: [0-9]',
                    r'CURRENT_VERSION = "',
                    r'"My Muses v[0-9]'):
            if re.search(pat, text):
                failures.append(f"{fn}: literal versi runtime {pat}")

    # Versi monoton: tidak mundur dari rilis sebelumnya.
    # Floor lama 434/4.3.4 + reset 1000: skema baru 1000/1.0.0
    # diterima, code mundur/di antara floor-reset ditolak.
    sys.path.insert(0, os.path.join(ROOT, "tests"))
    from manifest_policy import (check_version_monotonic,
                                 parse_version_floor)
    try:
        floor_code, floor_name, reset = parse_version_floor(
            read("tests/version-floor.txt"))
    except ValueError as e:
        failures.append("tests/version-floor.txt rusak: %s" % e)
    else:
        failures.extend(check_version_monotonic(
            code, name, floor_code, floor_name, reset))

    if failures:
        for f in failures:
            print("FAIL versi:", f)
        return 1
    print(f"OK satu sumber versi {name} ({code})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
