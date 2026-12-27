#!/usr/bin/env python3
"""Cek statis anti-regresi crash pohon view v4.0.4 (v4.1.1).

Gagal bila:
- konstruktor CardLayout kembali memakai super.addView(inner, params)
  2-argumen (delegasi virtual ke override -> inner menambah dirinya);
- override addView CardLayout tidak lagi lewat attach();
- jalur view dipakai ulang (content/webHost/overlay/lock/wallpaper/
  WebView browser) kembali addView langsung tanpa attach();
- guard render reentrant / invariant verifyViewTree hilang.

Jalankan: python3 tests/check-view-tree.py
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAIN = open(os.path.join(
    ROOT, "app/src/main/java/id/jek/museng/MainActivity.java"),
    encoding="utf-8").read()

failures = []


def need(pattern, msg):
    if not re.search(pattern, MAIN):
        failures.append(msg)


def forbid(pattern, msg):
    if re.search(pattern, MAIN):
        failures.append(msg)


# Akar crash: konstruktor harus super 3-argumen.
need(r"super\.addView\(inner, -1,",
     "konstruktor CardLayout tidak memakai super.addView(inner, -1, ...)")
forbid(r"super\.addView\(inner, new",
       "konstruktor CardLayout kembali super.addView(inner, params) 2-argumen")

# Override addView CardLayout lewat attach().
need(r"public void addView\(View child\) \{ attach\(inner, child\); \}",
     "override addView(View) CardLayout tidak lewat attach()")

# Jalur view dipakai ulang lewat attach(), bukan addView langsung.
for pat, msg in [
    (r"content\.addView\(", "content.addView langsung (harus attach)"),
    (r"webHost\.addView\(", "webHost.addView langsung (harus attach)"),
    (r"rootFrame\.addView\(", "rootFrame.addView langsung (harus attach)"),
    (r"col\.addView\(wv", "col.addView(wv) langsung (harus attach)"),
    (r"host\.addView\(accountCard", "host.addView(accountCard) langsung"),
]:
    forbid(pat, msg)

# Guard render + invariant.
need(r"private boolean rendering;", "guard render reentrant hilang")
need(r"renderQueued = true;", "antrean render reentrant hilang")
need(r"verifyViewTree\(\);", "invariant verifyViewTree tidak dipanggil")
need(r"ViewTreeGuard\.isAncestorOrSelf", "cek ancestor attach hilang")
need(r"attach/siklus-ditolak", "penolakan siklus tidak dicatat CrashLog")

if failures:
    for f in failures:
        print("FAIL " + f)
    print("CHECK_VIEW_TREE_FAILED (%d)" % len(failures))
    sys.exit(1)
print("CHECK_VIEW_TREE_OK")
