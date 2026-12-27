#!/usr/bin/env python3
"""Fixture dex sintetis untuk bukti invoke API terlarang.

Dex minimal dibangun byte demi byte: class app yang meng-invoke
getInsetsIgnoringVisibility wajib tertangkap, invoke internal
AndroidX tidak dihitung pelanggaran app, dex bersih lolos, dan
payload switch tidak menggeser jalan instruksi.
"""
import importlib.util
import os
import struct
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location(
    "verify_apk", os.path.join(HERE, "verify-apk.py"))
verify_apk = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify_apk)
scan = verify_apk.scan_banned_insets_invokes
BANNED = verify_apk.BANNED_INSETS_API

APP = "Lid/jek/museng/Nakal;"
ANDROIDX = "Landroidx/core/view/WindowInsetsCompat;"
IMPL = "Landroidx/core/view/WindowInsetsCompat$Impl;"


def uleb(n):
    out = bytearray()
    while True:
        byte = n & 0x7f
        n >>= 7
        if n:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def build_dex(app_insns, androidx_insns=None, with_banned=True):
    """Dex 2 class (app + AndroidX), masing-masing 1 method direct.

    method_ids: 0=app.evil, 1=Impl.<banned|ok>, 2=AndroidX.ok."""
    banned_name = BANNED if with_banned else "amanSaja"
    strings = [APP, ANDROIDX, IMPL, "V", "evil", banned_name, "ok"]
    sidx = {s: i for i, s in enumerate(strings)}
    types = [APP, ANDROIDX, IMPL, "V"]
    tidx = {t: i for i, t in enumerate(types)}
    # (class_type, name) per method_id; proto tunggal ()V.
    methods = [(APP, "evil"), (IMPL, banned_name), (ANDROIDX, "ok")]

    header_size = 112
    string_ids_off = header_size
    type_ids_off = string_ids_off + 4 * len(strings)
    proto_ids_off = type_ids_off + 4 * len(types)
    method_ids_off = proto_ids_off + 12
    class_defs_off = method_ids_off + 8 * len(methods)
    data_off = class_defs_off + 32 * 2

    # Data section: string data, lalu code item + class_data per class.
    data = bytearray()
    string_data_offs = []
    for s in strings:
        string_data_offs.append(data_off + len(data))
        raw = s.encode()
        data += uleb(len(raw)) + raw + b"\x00"

    def code_item(insns):
        return struct.pack("<HHHHII", 2, 1, 1, 0, 0, len(insns)) \
            + b"".join(struct.pack("<H", u) for u in insns)

    class_data_offs = []
    for method_idx, insns in ((0, app_insns),
                              (2, androidx_insns or [0x000e])):
        code_off = data_off + len(data)
        data += code_item(insns)
        class_data_offs.append(data_off + len(data))
        # 0 static, 0 instance, 1 direct, 0 virtual,
        # diff=method_idx, access=public static, code_off.
        data += uleb(0) + uleb(0) + uleb(1) + uleb(0)
        data += uleb(method_idx) + uleb(0x9) + uleb(code_off)

    out = bytearray()
    out += b"dex\n035\x00" + b"\x00" * 24  # magic+checksum+signature
    out += struct.pack("<IIIIIIII", data_off + len(data), header_size,
                       0x12345678, 0, 0, 0,
                       len(strings), string_ids_off)
    out += struct.pack("<II", len(types), type_ids_off)
    out += struct.pack("<II", 1, proto_ids_off)
    out += struct.pack("<II", 0, 0)  # field_ids
    out += struct.pack("<II", len(methods), method_ids_off)
    out += struct.pack("<II", 2, class_defs_off)
    out += struct.pack("<II", len(data), data_off)
    assert len(out) == header_size, len(out)
    for off in string_data_offs:
        out += struct.pack("<I", off)
    for t in types:
        out += struct.pack("<I", sidx[t])
    out += struct.pack("<III", sidx["V"], tidx["V"], 0)  # proto ()V
    for cls, name in methods:
        out += struct.pack("<HHI", tidx[cls], 0, sidx[name])
    for cls, cdo in ((APP, class_data_offs[0]),
                     (ANDROIDX, class_data_offs[1])):
        out += struct.pack("<IIIIIIII", tidx[cls], 0x1, 0, 0, 0, 0,
                           cdo, 0)
    out += data
    return bytes(out)


def invoke(opcode, method_idx):
    # 35c/3rc: count=1 di nibble atas, indeks method unit kedua.
    return [0x1000 | opcode, method_idx, 0x0000, 0x000e]


checks = 0


def check(label, cond):
    global checks
    checks += 1
    if not cond:
        print("FAIL", label)
        sys.exit(1)


# App meng-invoke API terlarang (virtual + range) -> tertangkap.
for opcode in (0x6e, 0x71, 0x74, 0x78):
    result = scan(build_dex(invoke(opcode, 1)))
    check("invoke %#04x app ke API terlarang tertangkap" % opcode,
          len(result["violations"]) == 1
          and result["violations"][0][0] == APP
          and result["app_classes"] == 1
          and result["string_present"])

# Invoke internal AndroidX boleh; app invoke method aman.
result = scan(build_dex(invoke(0x6e, 2),
                        androidx_insns=invoke(0x6e, 1)))
check("invoke AndroidX internal bukan pelanggaran app",
      result["violations"] == [] and result["other_invokes"] == 1
      and result["app_invokes"] == 1)

# Dex bersih tanpa string API terlarang sama sekali.
result = scan(build_dex(invoke(0x6e, 1), with_banned=False))
check("dex bersih lolos tanpa string terlarang",
      result["violations"] == [] and not result["string_present"])

# Payload packed-switch sebelum invoke tidak menggeser walk:
# packed-switch v0,+7 ; payload(ident,size=1,key=0,target=0) ;
# invoke terlarang ; return-void.
insns = [0x002b, 7, 0, 0x0100, 1, 0, 0, 0, 0] + invoke(0x6e, 1)
result = scan(build_dex(insns))
check("payload switch tidak menyembunyikan invoke",
      len(result["violations"]) == 1)

# Opcode asing = tidak bisa dibuktikan aman -> ValueError.
try:
    scan(build_dex([0x0073, 0x000e]))
    check("opcode asing ditolak", False)
except ValueError:
    check("opcode asing ditolak", True)

print("VerifyApkDexTest %d/%d" % (checks, checks))
