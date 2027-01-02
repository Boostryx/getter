#!/usr/bin/env python3
"""Turns the profile that Android 9 and 10 record while an app is used into app/src/main/baseline-prof.txt.

The phone translates the code listed there ahead, so the app starts faster and its tabs open faster.

With Getter's debug build on a phone: start it, open every tab, then
    adb shell run-as com.getter.debug kill -10 $(adb shell pidof com.getter.debug)
    adb exec-out run-as com.getter.debug cat /data/misc/profiles/cur/0/com.getter.debug/primary.prof > used.prof
    tools/start-profile.py used.prof app/build/outputs/apk/debug/app-debug.apk
"""
import struct
import sys
import zipfile
import zlib
from pathlib import Path

MAIN = Path(__file__).resolve().parent.parent / "app/src/main"
# These libraries bring profiles of their own.
HAS_OWN = ("Landroidx/compose/", "Landroidx/activity/", "Landroidx/lifecycle/")


class Dex:
    def __init__(self, data):
        self.data = data
        self.strings, self.types, self.protos, _, self.methods = (
            struct.unpack_from("<II", data, at) for at in (56, 64, 72, 80, 88)
        )

    def string(self, index):
        at, = struct.unpack_from("<I", self.data, self.strings[1] + 4 * index)
        while self.data[at] & 0x80:
            at += 1
        at += 1
        return self.data[at:self.data.index(0, at)].decode("utf-8", "replace")

    def type(self, index):
        return self.string(struct.unpack_from("<I", self.data, self.types[1] + 4 * index)[0])

    def method(self, index):
        owner, proto, name = struct.unpack_from("<HHI", self.data, self.methods[1] + 8 * index)
        _, result, at = struct.unpack_from("<III", self.data, self.protos[1] + 12 * proto)
        count = struct.unpack_from("<I", self.data, at)[0] if at else 0
        params = struct.unpack_from(f"<{count}H", self.data, at + 4) if at else ()
        return f"{self.type(owner)}->{self.string(name)}({''.join(map(self.type, params))}){self.type(result)}"


def read(profile):
    """The used classes and methods of each code file: (checksum, hot methods, classes, start methods, later methods)."""
    if profile[:8] != b"pro\x00010\x00":
        sys.exit("Not a profile of Android 9 or 10")
    files, _, size = struct.unpack_from("<BII", profile, 8)
    data, at, heads = zlib.decompress(profile[17:17 + size]), 0, []
    for _ in range(files):
        name, classes, region, checksum, methods = struct.unpack_from("<HHIII", data, at)
        at += 16 + name
        heads.append((classes, region, checksum, methods))
    for classes, region, checksum, methods in heads:
        end, hot, last = at + region, [], 0
        while at < end:
            step, caches = struct.unpack_from("<HH", data, at)
            at += 4
            last += step
            hot.append(last)
            for _ in range(caches):
                kinds = data[at + 2]
                at += 3
                if kinds in (6, 7):
                    continue
                for _ in range(kinds):
                    at += 2 + 2 * data[at + 1]
        used, last = [], 0
        for step in struct.unpack_from(f"<{classes}H", data, at):
            last += step
            used.append(last)
        at += 2 * classes
        bits = int.from_bytes(data[at:at + (2 * methods + 7) // 8], "little")
        at += (2 * methods + 7) // 8
        start = {i for i in range(methods) if bits >> i & 1}
        later = {i for i in range(methods) if bits >> (methods + i) & 1}
        yield checksum, set(hot), used, start, later


def main():
    with zipfile.ZipFile(sys.argv[2]) as apk:
        code = {entry.CRC: Dex(apk.read(entry)) for entry in apk.infolist() if entry.filename.endswith(".dex")}
    classes, rules = set(), {}
    for checksum, hot, used, start, later in read(Path(sys.argv[1]).read_bytes()):
        dex = code.get(checksum)
        if dex is None:
            sys.exit("The profile is from another build than this APK")
        classes.update(dex.type(i) for i in used)
        for i in hot | start | later:
            # The compiler makes these anew with each build, under other names.
            if "ExternalSynthetic" in dex.method(i) or "$r8$" in dex.method(i):
                continue
            rules[dex.method(i)] = "H" * (i in hot) + "S" * (i in start) + "P" * (i in later)
    own = [c for c in classes if c.startswith("L") and "ExternalSynthetic" not in c and not c.startswith(HAS_OWN)]
    lines = sorted(own) + sorted(flags + m for m, flags in rules.items() if not m.startswith(HAS_OWN))
    (MAIN / "baseline-prof.txt").write_text("\n".join(lines) + "\n")
    print(len(own), "classes,", len(lines) - len(own), "methods")


main()
