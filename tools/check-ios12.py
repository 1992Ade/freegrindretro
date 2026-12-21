#!/usr/bin/env python3
"""Lists what a binary asks from iOS that iOS 12.4 does not have.

usage: check-ios12.py <iPhoneOS12.4.sdk> <binary>...
A missing "strong" symbol or library stops the app at launch: exit code 1.
Needs: pip install lief
"""
import glob, os, re, sys
import lief

sdk, binaries = sys.argv[1], sys.argv[2:]
known, libraries = set(), set()
for path in glob.glob(sdk + "/**/*.tbd", recursive=True):
    libraries.add(path[len(sdk):-4])
    text = open(path, encoding="utf-8", errors="replace").read()
    for block, body in re.findall(r"([a-z-]+):\s*\[(.*?)\]", text, re.S):
        names = [n.strip().strip("'\"") for n in body.replace("\n", " ").split(",")]
        if block in ("symbols", "weak-def-symbols", "weak-symbols", "thread-local-symbols", "re-exports"):
            known.update(names)
        elif block == "objc-classes":
            for n in names:
                n = n.lstrip("_")
                known.update(("_OBJC_CLASS_$_" + n, "_OBJC_METACLASS_$_" + n))
        elif block == "objc-ivars":
            known.update("_OBJC_IVAR_$_" + n.lstrip("_") for n in names)
        elif block == "objc-eh-types":
            known.update("_OBJC_EHTYPE_$_" + n.lstrip("_") for n in names)

bad = False
for path in binaries:
    fat = lief.MachO.parse(path)
    b = fat.at(0)
    libs = list(b.libraries)
    print(f"{path}")
    for lib in libs:
        name = lib.name
        if name.startswith("@rpath/") and lib.command != lief.MachO.LoadCommand.TYPE.ID_DYLIB:
            # Must be in the app's Frameworks folder.
            app = path.split(".app/")[0] + ".app"
            if ".app/" in path and not os.path.exists(os.path.join(app, "Frameworks", name[len("@rpath/"):])):
                print("  library STRONG", name, "(not in the app)")
                bad = True
            continue
        if name.startswith("@") or lib.command == lief.MachO.LoadCommand.TYPE.ID_DYLIB:
            continue
        stem = name[:-6] if name.endswith(".dylib") else name
        if stem not in libraries and name not in libraries and not os.path.exists(sdk + name):
            weak = lib.command == lief.MachO.LoadCommand.TYPE.LOAD_WEAK_DYLIB
            print("  library", "weak  " if weak else "STRONG", name)
            bad |= not weak
    own = {x.name for x in b.symbols if x.has_export_info or x.type == lief.MachO.Symbol.TYPE.SECTION}
    missing = {}
    for i in b.bindings:
        if not i.has_symbol:
            continue
        origin = i.library.name if i.has_library else ""
        if origin.startswith("@") or i.symbol.name in known or i.symbol.name in own:
            continue
        missing[i.symbol.name] = (i.weak_import, origin)
    for name, (weak, origin) in sorted(missing.items()):
        print("  symbol ", "weak  " if weak else "STRONG", name, origin)
        bad |= not weak
    if not missing:
        print("  every symbol exists")
sys.exit(1 if bad else 0)
