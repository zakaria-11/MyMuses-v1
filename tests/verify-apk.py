#!/usr/bin/env python3
"""Verifikasi silang APK My Muses (v4.0.3).

Gagal (exit 1) bila ada referensi yang hilang:
- dex tidak berurutan / ada celah (sisa dex lama), manifest,
  resources.arsc, atau assets/bridge.js tidak ada;
- package/versionCode/versionName APK != AppVersion.java (satu sumber versi);
- komponen manifest (activity/service/provider/receiver) yang
  class-nya tidak terdefinisi di dex mana pun;
- initializer androidx.startup yang aktif tapi class-nya hilang,
  atau EmojiCompat/ProfileInstaller initializer yang aktif lagi
  (sengaja dihapus di v4.0.3);
- tipe id.jek.museng.* / androidx.* / com.google.android.material.*
  / rikka.* yang direferensikan dex tapi tidak terdefinisi di dex
  (class hilang = NoClassDefFoundError saat runtime);
- resource R.<tipe>.<nama> yang dipakai source tapi tidak ada di
  resources APK;
- class top-level dari source app tidak terdefinisi di dex;
- invoke API insets terlarang (getInsetsIgnoringVisibility) dari
  class app Lid/jek/museng/* (bukti instruksi dex, bukan string):
  method_ids + class_defs/class_data + jalan instruksi invoke
  0x6e-0x72/0x74-0x78 (+polymorphic 0xfa/0xfb); invoke internal
  AndroidX di dex-nya sendiri boleh, tetapi string nama API itu
  tidak boleh ada di dex yang memuat class app.

Jalankan: python3 tests/verify-apk.py <path.apk>
Dipanggil otomatis di akhir build-manual.sh.
"""
import glob
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tests"))
from manifest_policy import (check_manifest,
                             check_version_monotonic,
                             parse_version_floor, parse_xmltree)
def _find_aapt2():
    env = os.environ.get("AAPT2")
    if env:
        return env
    default = os.path.expanduser(
        "~/android-sdk/build-tools/35.0.0/aapt2")
    if os.path.isfile(default):
        return default
    android_home = os.environ.get("ANDROID_HOME")
    if android_home:
        candidates = sorted(glob.glob(os.path.join(
            android_home, "build-tools", "*", "aapt2")))
        if candidates:
            return candidates[-1]
    return shutil.which("aapt2") or default


AAPT2 = _find_aapt2()

failures = []
notes = []


def fail(msg):
    failures.append(msg)


def run(cmd):
    return subprocess.run(cmd, capture_output=True, text=True)


# ---------------------------------------------------------------- dex
def parse_dex(data):
    """Return (defined_types, referenced_types) as descriptor strings."""
    if len(data) < 112 or not data.startswith(b"dex\n"):
        raise ValueError("bukan file dex")
    (string_ids_size, string_ids_off,
     type_ids_size, type_ids_off) = struct.unpack_from("<IIII", data, 56)
    class_defs_size, class_defs_off = struct.unpack_from("<II", data, 96)

    def read_string(idx):
        off = struct.unpack_from("<I", data, string_ids_off + idx * 4)[0]
        # uleb128 panjang, lalu byte MUTF-8 null-terminated.
        pos = off
        while data[pos] & 0x80:
            pos += 1
        pos += 1
        end = data.index(b"\x00", pos)
        return data[pos:end].decode("utf-8", "replace")

    referenced = set()
    type_desc = []
    for i in range(type_ids_size):
        desc_idx = struct.unpack_from(
            "<I", data, type_ids_off + i * 4)[0]
        desc = read_string(desc_idx)
        type_desc.append(desc)
        referenced.add(desc)
    defined = set()
    for i in range(class_defs_size):
        class_idx = struct.unpack_from(
            "<I", data, class_defs_off + i * 32)[0]
        defined.add(type_desc[class_idx])
    return defined, referenced


# ------------------------------------------- invoke API terlarang
BANNED_INSETS_API = "getInsets" + "IgnoringVisibility"
APP_DESCRIPTOR_PREFIX = "Lid/jek/museng/"

# Panjang instruksi Dalvik dalam code unit per opcode. Opcode
# tak dikenal = dex tidak bisa dibuktikan aman -> ValueError.
_INSN_LENGTHS = {}
for _op, _n in {
        0x00: 1, 0x01: 1, 0x02: 2, 0x03: 3, 0x04: 1, 0x05: 2,
        0x06: 3, 0x07: 1, 0x08: 2, 0x09: 3, 0x0a: 1, 0x0b: 1,
        0x0c: 1, 0x0d: 1, 0x0e: 1, 0x0f: 1, 0x10: 1, 0x11: 1,
        0x12: 1, 0x13: 2, 0x14: 3, 0x15: 2, 0x16: 2, 0x17: 3,
        0x18: 5, 0x19: 2, 0x1a: 2, 0x1b: 3, 0x1c: 2, 0x1d: 1,
        0x1e: 1, 0x1f: 2, 0x20: 2, 0x21: 1, 0x22: 2, 0x23: 2,
        0x24: 3, 0x25: 3, 0x26: 3, 0x27: 1, 0x28: 1, 0x29: 2,
        0x2a: 3, 0x2b: 3, 0x2c: 3, 0xfa: 4, 0xfb: 4, 0xfc: 3,
        0xfd: 3, 0xfe: 2, 0xff: 2}.items():
    _INSN_LENGTHS[_op] = _n
for _lo, _hi, _n in ((0x2d, 0x31, 2), (0x32, 0x3d, 2),
                     (0x44, 0x6d, 2), (0x6e, 0x72, 3),
                     (0x74, 0x78, 3), (0x7b, 0x8f, 1),
                     (0x90, 0xaf, 2), (0xb0, 0xcf, 1),
                     (0xd0, 0xe2, 2)):
    for _op in range(_lo, _hi + 1):
        _INSN_LENGTHS[_op] = _n
# invoke-virtual/super/direct/static/interface (+/range) dan
# invoke-polymorphic (+/range): indeks method di code unit kedua.
_INVOKE_OPS = (set(range(0x6e, 0x73)) | set(range(0x74, 0x79))
               | {0xfa, 0xfb})


def _uleb128(data, pos):
    result = 0
    shift = 0
    while True:
        byte = data[pos]
        pos += 1
        result |= (byte & 0x7f) << shift
        if not byte & 0x80:
            return result, pos
        shift += 7


def scan_banned_insets_invokes(data):
    """Bukti dex: invoke API terlarang DARI class app.

    Return dict: app_classes, app_invokes (total invoke dari
    class app yang benar-benar dijalani instruksinya),
    violations [(class_app, method_app, target)], other_invokes
    (invoke API itu dari class non-app, mis. internal AndroidX),
    string_present (nama API ada di string pool dex ini).
    Dex rusak/opcode asing -> ValueError (gagal, bukan lolos)."""
    if len(data) < 112 or not data.startswith(b"dex\n"):
        raise ValueError("bukan file dex")
    (string_size, string_off, type_size, type_off,
     _proto_size, _proto_off, _field_size, _field_off,
     method_size, method_off,
     class_size, class_off) = struct.unpack_from(
         "<IIIIIIIIIIII", data, 56)

    def read_string(idx):
        off = struct.unpack_from("<I", data, string_off + idx * 4)[0]
        _len, pos = _uleb128(data, off)
        end = data.index(b"\x00", pos)
        return data[pos:end].decode("utf-8", "replace")

    strings = [read_string(i) for i in range(string_size)]
    types = [strings[struct.unpack_from(
        "<I", data, type_off + i * 4)[0]] for i in range(type_size)]
    methods = []
    for i in range(method_size):
        class_idx, _proto_idx, name_idx = struct.unpack_from(
            "<HHI", data, method_off + i * 8)
        methods.append((types[class_idx], strings[name_idx]))

    app_classes = 0
    app_invokes = 0
    violations = []
    other_invokes = 0
    for i in range(class_size):
        class_idx = struct.unpack_from(
            "<I", data, class_off + i * 32)[0]
        class_data_off = struct.unpack_from(
            "<I", data, class_off + i * 32 + 24)[0]
        desc = types[class_idx]
        is_app = desc.startswith(APP_DESCRIPTOR_PREFIX)
        if is_app:
            app_classes += 1
        if not class_data_off:
            continue
        pos = class_data_off
        static_fields, pos = _uleb128(data, pos)
        instance_fields, pos = _uleb128(data, pos)
        direct_methods, pos = _uleb128(data, pos)
        virtual_methods, pos = _uleb128(data, pos)
        for _ in range(static_fields + instance_fields):
            _diff, pos = _uleb128(data, pos)
            _access, pos = _uleb128(data, pos)
        method_idx = 0
        total_methods = direct_methods + virtual_methods
        for k in range(total_methods):
            if k == direct_methods:
                method_idx = 0
            diff, pos = _uleb128(data, pos)
            method_idx += diff
            _access, pos = _uleb128(data, pos)
            code_off, pos = _uleb128(data, pos)
            if not code_off:
                continue
            insns_size = struct.unpack_from(
                "<I", data, code_off + 12)[0]
            base = code_off + 16
            pc = 0
            while pc < insns_size:
                unit = struct.unpack_from(
                    "<H", data, base + pc * 2)[0]
                opcode = unit & 0xff
                if opcode == 0 and (unit >> 8) in (1, 2, 3):
                    # Payload switch/fill-array-data, bukan instruksi.
                    if unit == 0x0100:  # packed-switch
                        size = struct.unpack_from(
                            "<H", data, base + (pc + 1) * 2)[0]
                        pc += 4 + 2 * size
                    elif unit == 0x0200:  # sparse-switch
                        size = struct.unpack_from(
                            "<H", data, base + (pc + 1) * 2)[0]
                        pc += 2 + 4 * size
                    else:  # fill-array-data
                        width = struct.unpack_from(
                            "<H", data, base + (pc + 1) * 2)[0]
                        size = struct.unpack_from(
                            "<I", data, base + (pc + 2) * 2)[0]
                        pc += 4 + (width * size + 1) // 2
                    continue
                if opcode not in _INSN_LENGTHS:
                    raise ValueError(
                        "opcode tak dikenal %#04x di %s pc %d"
                        % (opcode, desc, pc))
                if opcode in _INVOKE_OPS:
                    target_idx = struct.unpack_from(
                        "<H", data, base + (pc + 1) * 2)[0]
                    target_desc, target_name = methods[target_idx]
                    if is_app:
                        app_invokes += 1
                    if target_name == BANNED_INSETS_API:
                        if is_app:
                            violations.append(
                                (desc, methods[method_idx][1],
                                 target_desc))
                        else:
                            other_invokes += 1
                pc += _INSN_LENGTHS[opcode]
            if pc != insns_size:
                raise ValueError(
                    "jalan instruksi %s berakhir pc %d != %d"
                    % (desc, pc, insns_size))
    return {"app_classes": app_classes, "app_invokes": app_invokes,
            "violations": violations, "other_invokes": other_invokes,
            "string_present": BANNED_INSETS_API in strings}


def descriptor(class_name):
    return "L" + class_name.replace(".", "/") + ";"


# ------------------------------------------------------------- manifest
def manifest_elements(apk):
    """Parse `aapt2 dump xmltree` -> list of (element, {attr: value})."""
    out = run([AAPT2, "dump", "xmltree", apk, "--file",
               "AndroidManifest.xml"])
    if out.returncode != 0:
        fail("aapt2 dump xmltree gagal: " + out.stderr.strip()[:200])
        return []
    elements = []
    current = None
    for line in out.stdout.splitlines():
        m = re.search(r"E: ([\w.-]+) \(line=", line)
        if m:
            current = (m.group(1), {})
            elements.append(current)
            continue
        m = re.search(r'A: [^=]*?([\w.-]+)(?:\(0x[0-9a-fA-F]+\))?=(.*)$', line)
        if m and current is not None:
            value = m.group(2).strip()
            q = re.match(r'"([^"]*)"', value)
            current[1][m.group(1)] = q.group(1) if q else value
    return elements


def main():
    if len(sys.argv) < 2:
        print("pakai: verify-apk.py <path.apk>")
        return 2
    apk = sys.argv[1]
    if not os.path.isfile(apk):
        print("FAIL apk tidak ditemukan:", apk)
        return 1

    # Versi yang diharapkan dari gradle (sumber kebenaran bersama).
    gradle = open(os.path.join(ROOT, "app/src/main/java/id/jek/museng/AppVersion.java"), encoding="utf-8").read()
    want_code = re.search(r"CODE = (\d+)", gradle).group(1)
    want_name = re.search(r'NAME = "([^"]+)"', gradle).group(1)

    with zipfile.ZipFile(apk) as z:
        names = z.namelist()
        dex_names = sorted(
            (n for n in names if re.fullmatch(r"classes\d*\.dex", n)),
            key=lambda n: int(re.search(r"(\d*)", n[7:]).group(1) or 1))
        expected = ["classes.dex"] + [
            "classes%d.dex" % i for i in range(2, len(dex_names) + 1)]
        if dex_names != expected:
            fail("dex tidak berurutan: %s (harap %s)"
                 % (dex_names, expected))
        for required in ("AndroidManifest.xml", "resources.arsc",
                         "assets/bridge.js"):
            if required not in names:
                fail("entri wajib hilang dari APK: " + required)
        defined, referenced = set(), set()
        for dex in dex_names:
            dex_data = z.read(dex)
            try:
                d, r = parse_dex(dex_data)
                scan = scan_banned_insets_invokes(dex_data)
            except Exception as e:  # dex rusak harus menggagalkan
                fail("dex %s tidak bisa diparse: %s" % (dex, e))
                continue
            for cls, meth, target in scan["violations"][:5]:
                fail("invoke API insets terlarang dari class app "
                     "%s.%s -> %s.%s di %s"
                     % (cls, meth, target, BANNED_INSETS_API, dex))
            if scan["app_classes"] and scan["string_present"]:
                fail("string %s ada di %s yang memuat %d class app"
                     % (BANNED_INSETS_API, dex, scan["app_classes"]))
            notes.append(
                "%s: class app %d, invoke dari app %d, invoke API "
                "terlarang dari app %d (non-app/AndroidX %d)"
                % (dex, scan["app_classes"], scan["app_invokes"],
                   len(scan["violations"]), scan["other_invokes"]))
            overlap = defined & d
            if overlap:
                fail("class terdefinisi ganda antar-dex: %s"
                     % sorted(overlap)[:5])
            defined |= d
            referenced |= r
    notes.append("dex: %d file, %d class terdefinisi, %d tipe "
                 "direferensikan" % (len(dex_names), len(defined),
                                      len(referenced)))

    # Package + versi.
    badging = run([AAPT2, "dump", "badging", apk]).stdout
    m = re.search(r"package: name='([^']+)' versionCode='([^']+)' "
                  r"versionName='([^']+)'", badging)
    if not m:
        fail("badging tidak terbaca")
    else:
        if m.group(1) != "id.jek.museng":
            fail("package salah: " + m.group(1))
        if m.group(2) != want_code or m.group(3) != want_name:
            fail("versi APK %s/%s != gradle %s/%s"
                 % (m.group(2), m.group(3), want_code, want_name))
        notes.append("package %s versionCode %s versionName %s"
                     % m.groups())

    # Versi monoton terhadap rilis sebelumnya (floor).
    floor_path = os.path.join(ROOT, "tests/version-floor.txt")
    if os.path.isfile(floor_path):
        try:
            floor_code, floor_name, reset = parse_version_floor(
                open(floor_path, encoding="utf-8").read())
        except ValueError as e:
            fail("version-floor.txt rusak: %s" % e)
        else:
            for f in check_version_monotonic(
                    want_code, want_name, floor_code, floor_name,
                    reset):
                fail("versi: " + f)
    # Kebijakan manifest hierarki: exported/intent-filter/FGS.
    xmltree = run([AAPT2, "dump", "xmltree", apk, "--file",
                   "AndroidManifest.xml"])
    if xmltree.returncode != 0:
        fail("aapt2 dump xmltree gagal: "
             + xmltree.stderr.strip()[:200])
    else:
        for f in check_manifest(parse_xmltree(xmltree.stdout)):
            fail("manifest: " + f)
        notes.append("kebijakan manifest hierarki OK")
    # Komponen + initializer dari manifest biner.
    elements = manifest_elements(apk)
    pkg = "id.jek.museng"
    components = []
    active_initializers = []
    for element, attrs in elements:
        name = attrs.get("name", "")
        if element in ("activity", "service", "provider", "receiver",
                       "activity-alias") and name:
            full = pkg + name if name.startswith(".") else name
            components.append((element, full))
            if descriptor(full) not in defined:
                fail("komponen manifest %s %s tidak ada di dex"
                     % (element, full))
        if element == "meta-data" and "value" not in attrs \
                and "resource" not in attrs:
            # PackageParser Android menolak APK ini saat install
            # ("mengurai paket"); aapt2 tidak menangkapnya (v4.0.3).
            fail("meta-data %s tanpa android:value/resource" % name)
        if element == "meta-data" and attrs.get("value") == "androidx.startup":
            active_initializers.append(name)
            if descriptor(name) not in defined:
                fail("initializer aktif %s tidak ada di dex" % name)
    for forbidden in ("androidx.emoji2.text.EmojiCompatInitializer",
                      "androidx.profileinstaller.ProfileInstallerInitializer"):
        if forbidden in active_initializers:
            fail("initializer terlarang aktif lagi: " + forbidden)
    if ("androidx.lifecycle.ProcessLifecycleInitializer"
            not in active_initializers):
        fail("ProcessLifecycleInitializer hilang dari startup provider")
    notes.append("komponen manifest: %d, initializer aktif: %s"
                 % (len(components), ", ".join(active_initializers)))

    # Referensi tipe library/app yang harus terdefinisi di dex.
    # android.*/java.* disediakan framework, tidak dicek.
    bundled_prefixes = ("Lid/jek/museng/", "Landroidx/",
                        "Lcom/google/android/material/", "Lrikka/",
                        "Ldev/rikka/")
    missing = sorted(
        t for t in referenced
        if t.startswith(bundled_prefixes) and t not in defined)
    # Tipe array dsb tidak diawali L; inner class tetap harus ada.
    if missing:
        fail("%d tipe direferensikan tapi tidak terdefinisi, mis. %s"
             % (len(missing), missing[:8]))

    # Class top-level source app harus ada di dex.
    src_root = os.path.join(ROOT, "app/src/main/java")
    app_classes = []
    r_refs = set()
    for dirpath, _dirs, files in os.walk(src_root):
        for f in files:
            if not f.endswith(".java"):
                continue
            path = os.path.join(dirpath, f)
            rel = os.path.relpath(path, src_root)
            cls = rel[:-len(".java")].replace(os.sep, ".")
            app_classes.append(cls)
            if descriptor(cls) not in defined:
                fail("class source %s tidak ada di dex" % cls)
            text = open(path, encoding="utf-8").read()
            # (?<![\w.]) mengecualikan android.R.* (framework).
            for rtype, rname in re.findall(
                    r"(?<![\w.])R\.(\w+)\.(\w+)", text):
                r_refs.add((rtype, rname))
    notes.append("class app: %d" % len(app_classes))

    # Resource yang dipakai source harus ada di APK.
    res_dump = run([AAPT2, "dump", "resources", apk]).stdout
    res_names = set(re.findall(r"resource 0x[0-9a-f]+ ([\w.]+)/([\w.]+)",
                               res_dump))
    # R.id dari library (mis. menu) ikut terdaftar; yang dicek semua
    # referensi R.* di source app.
    missing_res = sorted(r for r in r_refs if r not in res_names)
    if missing_res:
        fail("resource dipakai source tapi hilang: %s" % missing_res[:8])
    notes.append("referensi R.* source: %d, resource APK: %d"
                 % (len(r_refs), len(res_names)))

    for note in notes:
        print("  " + note)
    if failures:
        for f in failures:
            print("FAIL " + f)
        print("VERIFY_APK_FAILED (%d)" % len(failures))
        return 1
    print("VERIFY_APK_OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
