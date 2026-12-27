#!/usr/bin/env python3
"""Fixture manifest nakal wajib ditolak gate (P0 v4.3.3)."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from manifest_policy import (check_manifest, check_version_monotonic,
                             parse_version_floor, parse_xmltree)

GOOD = """
  E: manifest (line=2)
      E: application (line=26)
          E: activity (line=36)
            A: android:name(0x01010003)=".MainActivity" (Raw: ".MainActivity")
            A: android:exported(0x01010010)=true
              E: intent-filter (line=42)
                  E: action (line=43)
                    A: android:name(0x01010003)="android.intent.action.MAIN" (Raw: "x")
                  E: category (line=44)
                    A: android:name(0x01010003)="android.intent.category.LAUNCHER" (Raw: "x")
          E: service (line=47)
            A: android:name(0x01010003)=".FloatingService" (Raw: ".FloatingService")
            A: android:exported(0x01010010)=false
            A: android:foregroundServiceType(0x01010599)=0x40000000
              E: property (line=51)
                A: android:name(0x01010003)="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" (Raw: "x")
                A: android:value(0x01010024)="Floating bubble" (Raw: "Floating bubble")
          E: service (line=55)
            A: android:name(0x01010003)=".KeepAliveService" (Raw: ".KeepAliveService")
            A: android:exported(0x01010010)=false
            A: android:foregroundServiceType(0x01010599)=0x40000000
              E: property (line=59)
                A: android:name(0x01010003)="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" (Raw: "x")
                A: android:value(0x01010024)="Keep alive" (Raw: "Keep alive")
"""

checks = 0


def check(label, cond):
    global checks
    checks += 1
    if not cond:
        print("FAIL", label)
        sys.exit(1)


check("manifest baik lolos",
      check_manifest(parse_xmltree(GOOD)) == [])
check("exported berlebih ditolak",
      check_manifest(parse_xmltree(GOOD.replace(
          'A: android:exported(0x01010010)=false\n'
          '            A: android:foregroundServiceType',
          'A: android:exported(0x01010010)=true\n'
          '            A: android:foregroundServiceType', 1))) != [])
check("intent-filter nakal ditolak",
      check_manifest(parse_xmltree(GOOD.replace(
          "android.intent.action.MAIN",
          "android.intent.action.VIEW"))) != [])
check("FGS tanpa property ditolak",
      check_manifest(parse_xmltree(GOOD.replace(
          "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE",
          "android.app.PROPERTY_LAIN", 1))) != [])
check("FGS property kosong ditolak",
      check_manifest(parse_xmltree(GOOD.replace(
          '"Floating bubble"', '""'))) != [])
check("exported hilang ditolak",
      check_manifest(parse_xmltree(GOOD.replace(
          "            A: android:exported(0x01010010)=true\n",
          "", 1))) != [])
check("versi naik lolos",
      check_version_monotonic(433, "4.3.3", 432, "4.3.2") == [])
check("versi sama persis lolos",
      check_version_monotonic(432, "4.3.2", 432, "4.3.2") == [])
check("versi mundur ditolak",
      check_version_monotonic(431, "4.3.1", 432, "4.3.2") != [])
check("code naik name diam ditolak",
      check_version_monotonic(433, "4.3.2", 432, "4.3.2") != [])
check("pasangan code-name beda ditolak",
      check_version_monotonic(432, "4.3.3", 432, "4.3.2") != [])
# Reset skema v1: floor lama 434/4.3.4, penyeberangan >= 1000.
check("floor reset terparse komentar diabaikan",
      parse_version_floor("# catatan\n434 4.3.4 1000\n")
      == (434, "4.3.4", 1000))
check("floor lama terparse tanpa reset",
      parse_version_floor("1000 1.0.0\n") == (1000, "1.0.0", None))
check("skema baru 1000/1.0.0 diterima",
      check_version_monotonic(1000, "1.0.0", 434, "4.3.4", 1000) == [])
check("skema baru lanjut 1001/1.0.1 diterima",
      check_version_monotonic(1001, "1.0.1", 434, "4.3.4", 1000) == [])
check("code mundur dari floor lama ditolak",
      check_version_monotonic(433, "4.3.3", 434, "4.3.4", 1000) != [])
check("code di antara floor dan reset ditolak",
      check_version_monotonic(999, "1.0.0", 434, "4.3.4", 1000) != []
      and check_version_monotonic(435, "4.3.5", 434, "4.3.4", 1000) != [])
check("name di bawah 1.0.0 saat reset ditolak",
      check_version_monotonic(1000, "0.9.9", 434, "4.3.4", 1000) != [])
check("name lama dipertahankan saat reset ditolak",
      check_version_monotonic(1000, "4.3.4", 434, "4.3.4", 1000) != [])
check("setelah floor diganti monoton biasa lagi",
      check_version_monotonic(1001, "1.0.1", 1000, "1.0.0") == []
      and check_version_monotonic(1001, "1.0.0", 1000, "1.0.0") != [])
print("ManifestPolicyTest %d/%d" % (checks, checks))
