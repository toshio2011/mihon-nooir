#!/usr/bin/env python3
"""Exclude exactly one Linux GNOME resource from the Windows-only backend variant.

All other classes, archives, and notices remain untouched. Do not apply this
variant to Linux/macOS or production shared backend builds.
"""
import pathlib, subprocess, sys
root=pathlib.Path(sys.argv[1]).resolve(strict=True)
assert subprocess.check_output(["git","-C",str(root),"rev-parse","HEAD"],text=True).strip()=="40bc5da57820324ed0ae724cbbc020cc4673b594"
rel="server/build.gradle.kts"
p=root/rel
assert subprocess.check_output(["git","-C",str(root),"hash-object",rel],text=True).strip()=="2ac223b644fac2c56d737f28af5f11d1c6625b7d"
original=p.read_text(encoding="utf-8")
anchor="    shadowJar {\n        isZip64 = true\n"
assert original.count(anchor)==1
replacement=anchor+"""        // Nooir Windows-only embedded backend: omit the Linux GNOME extension
        // archive. Keep Windows tray behavior and all third-party notices.
        exclude("dorkbox/systemTray/gnomeShell/appindicator.zip")
"""
p.write_text(original.replace(anchor,replacement),encoding="utf-8",newline="\n")
subprocess.run(["git","-C",str(root),"diff","--check"],check=True)
