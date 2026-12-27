#!/usr/bin/env python3
"""Kebijakan manifest hierarki untuk gate verify-apk (P0 v4.3.3).

Parser lama meratakan `aapt2 dump xmltree` sehingga exported
intent-filter dan property FGS specialUse tidak pernah dicek.
Di sini pohon manifest dibangun dari indentasi:
manifest -> application -> activity/service/receiver/provider
-> intent-filter/property/meta-data, lalu diasert:
- hanya komponen yang memang harus exported yang exported;
- intent-filter sesuai daftar izin per komponen;
- service FGS specialUse wajib property subtype yang benar.
"""
import re

# Komponen yang memang harus exported (beserta alasannya):
# MainActivity launcher, ShizukuProvider API Shizuku,
# ProfileInstallReceiver dilindungi permission DUMP.
ALLOWED_EXPORTED = {
    "id.jek.museng.MainActivity",
    "rikka.shizuku.ShizukuProvider",
    "androidx.profileinstaller.ProfileInstallReceiver",
}

ALLOWED_INTENT_FILTERS = {
    "id.jek.museng.MainActivity": {
        "actions": {"android.intent.action.MAIN"},
        "categories": {"android.intent.category.LAUNCHER"},
    },
    "androidx.profileinstaller.ProfileInstallReceiver": {
        "actions": {
            "androidx.profileinstaller.action.INSTALL_PROFILE",
            "androidx.profileinstaller.action.SKIP_FILE",
            "androidx.profileinstaller.action.SAVE_PROFILE",
            "androidx.profileinstaller.action.BENCHMARK_OPERATION",
        },
        "categories": set(),
    },
}

# Service yang wajib FGS specialUse + property subtype.
REQUIRED_SPECIAL_USE = {
    "id.jek.museng.FloatingService",
    "id.jek.museng.KeepAliveService",
}
SPECIAL_USE_PROPERTY = "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
# foregroundServiceType specialUse = 0x40000000.
SPECIAL_USE_BIT = 0x40000000

COMPONENTS = ("activity", "service", "receiver", "provider",
              "activity-alias")


def parse_xmltree(text):
    """Bangun pohon dari output aapt2 dump xmltree (indentasi)."""
    root = {"name": "#root", "attrs": {}, "children": []}
    stack = [(-1, root)]
    for line in text.splitlines():
        if not line.strip():
            continue
        indent = len(line) - len(line.lstrip(" "))
        m = re.match(r"\s*E: ([\w.-]+) \(line=", line)
        if m:
            node = {"name": m.group(1), "attrs": {}, "children": []}
            while stack and stack[-1][0] >= indent:
                stack.pop()
            stack[-1][1]["children"].append(node)
            stack.append((indent, node))
            continue
        m = re.match(r"\s*A: [^=]*?([\w.-]+)(?:\(0x[0-9a-fA-F]+\))?=(.*)$",
                     line)
        if m and len(stack) > 1:
            value = m.group(2).strip()
            q = re.match(r'"([^"]*)"', value)
            stack[-1][1]["attrs"][m.group(1)] = (
                q.group(1) if q else value.split(" ")[0])
    return root


def _full_name(pkg, name):
    return pkg + name if name.startswith(".") else name


def _is_true(value):
    return str(value).lower() == "true"


def check_manifest(root, pkg="id.jek.museng"):
    """Kembalikan daftar kegagalan kebijakan manifest."""
    failures = []
    manifests = [n for n in root["children"] if n["name"] == "manifest"]
    if len(manifests) != 1:
        return ["manifest root tidak tunggal: %d" % len(manifests)]
    apps = [n for n in manifests[0]["children"]
            if n["name"] == "application"]
    if len(apps) != 1:
        return ["application tidak tunggal: %d" % len(apps)]
    for comp in apps[0]["children"]:
        if comp["name"] not in COMPONENTS:
            continue
        raw = comp["attrs"].get("name", "")
        if not raw:
            failures.append("%s tanpa android:name" % comp["name"])
            continue
        full = _full_name(pkg, raw)
        exported = comp["attrs"].get("exported")
        if exported is None:
            failures.append(
                "%s %s tanpa android:exported eksplisit"
                % (comp["name"], full))
        elif _is_true(exported) and full not in ALLOWED_EXPORTED:
            failures.append(
                "%s %s exported=true di luar daftar izin"
                % (comp["name"], full))
        elif not _is_true(exported) and full in ALLOWED_EXPORTED:
            failures.append(
                "%s %s harus exported=true" % (comp["name"], full))
        # Intent-filter sesuai daftar izin.
        allowed = ALLOWED_INTENT_FILTERS.get(
            full, {"actions": set(), "categories": set()})
        for filt in comp["children"]:
            if filt["name"] != "intent-filter":
                continue
            for child in filt["children"]:
                name = child["attrs"].get("name", "")
                if child["name"] == "action" \
                        and name not in allowed["actions"]:
                    failures.append(
                        "%s intent-filter action tidak diizinkan: %s"
                        % (full, name))
                if child["name"] == "category" \
                        and name not in allowed["categories"]:
                    failures.append(
                        "%s intent-filter category tidak diizinkan: %s"
                        % (full, name))
        # FGS specialUse: tipe + property subtype wajib benar.
        if comp["name"] == "service":
            fgs = comp["attrs"].get("foregroundServiceType", "")
            try:
                fgs_bits = int(str(fgs), 0)
            except ValueError:
                fgs_bits = 0
            is_special = bool(fgs_bits & SPECIAL_USE_BIT) \
                or "specialUse" in str(fgs)
            if full in REQUIRED_SPECIAL_USE and not is_special:
                failures.append(
                    "%s wajib foregroundServiceType specialUse" % full)
            if is_special:
                props = [c for c in comp["children"]
                         if c["name"] == "property"
                         and c["attrs"].get("name")
                         == SPECIAL_USE_PROPERTY]
                if len(props) != 1 or not props[0]["attrs"].get(
                        "value", "").strip():
                    failures.append(
                        "%s FGS specialUse tanpa property %s "
                        "bernilai" % (full, SPECIAL_USE_PROPERTY))
    return failures


def _name_tuple(name):
    parts = []
    for piece in str(name).split("."):
        digits = re.match(r"\d+", piece)
        parts.append(int(digits.group(0)) if digits else 0)
    return tuple(parts)


def parse_version_floor(text):
    """Parse tests/version-floor.txt -> (code, name, reset_code|None).

    Baris komentar (#) diabaikan. Format lama "434 4.3.4"; format
    reset skema "434 4.3.4 1000" (kolom ketiga = code minimum
    penyeberangan ke skema name baru). Rusak -> ValueError."""
    rows = [ln.split() for ln in str(text).splitlines()
            if ln.strip() and not ln.strip().startswith("#")]
    if len(rows) != 1 or len(rows[0]) not in (2, 3):
        raise ValueError("version-floor harus satu baris 2-3 kolom")
    code = int(rows[0][0])
    reset = int(rows[0][2]) if len(rows[0]) == 3 else None
    if reset is not None and reset <= code:
        raise ValueError("reset code harus di atas floor code")
    return code, rows[0][1], reset


def check_version_monotonic(code, name, floor_code, floor_name,
                            reset_code=None):
    """Versi tidak mundur dari rilis sebelumnya; code naik
    wajib diikuti name naik, pasangan konsisten.

    Reset skema (reset_code terisi, mis. floor lama 434/4.3.4
    menyeberang ke 1000/1.0.0 di repo baru): code tetap wajib
    monoton dan penyeberangan hanya sah pada code >= reset_code
    dengan name restart di [1.0.0, floor_name). Code di antara
    floor dan reset_code ditolak agar tidak ada rilis skema lama
    menyelinap, dan name di bawah 1.0.0 / masih name lama ditolak."""
    failures = []
    try:
        code = int(code)
        floor_code = int(floor_code)
        reset_code = int(reset_code) if reset_code is not None else None
    except (TypeError, ValueError):
        return ["versionCode bukan angka: %r" % (code,)]
    if code < floor_code:
        failures.append(
            "versionCode mundur: %d < rilis sebelumnya %d"
            % (code, floor_code))
        return failures
    if code == floor_code and str(name) != str(floor_name):
        failures.append(
            "pasangan code-name tidak konsisten: %d/%s, "
            "rilis sebelumnya %d/%s"
            % (code, name, floor_code, floor_name))
        return failures
    if code == floor_code:
        return failures
    if reset_code is not None:
        if code < reset_code:
            failures.append(
                "versionCode %d di antara floor lama %d dan reset "
                "skema %d: rilis berikutnya wajib skema baru"
                % (code, floor_code, reset_code))
        elif not ((1, 0, 0) <= _name_tuple(name)
                  < _name_tuple(floor_name)):
            failures.append(
                "versionName reset tidak sah: %s (wajib restart "
                "1.0.0.. di bawah name lama %s)" % (name, floor_name))
        return failures
    if _name_tuple(name) <= _name_tuple(floor_name):
        failures.append(
            "versionName tidak naik mengikuti code: %s <= %s"
            % (name, floor_name))
    return failures
