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
# The unified security patch already adds apksig to this Gradle file.
# Check the original Git object and exact expected post-patch text, not
# the unmodified blob hash against the already-patched worktree.
assert subprocess.check_output(["git","-C",str(root),"rev-parse","HEAD:"+rel],text=True).strip()=="2ac223b644fac2c56d737f28af5f11d1c6625b7d"
pristine=subprocess.check_output(["git","-C",str(root),"show","HEAD:"+rel]).decode("utf-8")
dependency_anchor="    implementation(libs.bundles.shared)\n"
assert pristine.count(dependency_anchor)==1
expected=pristine.replace(dependency_anchor,dependency_anchor+"    implementation(libs.apksig)\n")
original=p.read_text(encoding="utf-8")
assert original==expected, "Unified Gradle patch differs from accepted apksig-only change"
anchor="    shadowJar {\n        isZip64 = true\n"
assert original.count(anchor)==1
replacement=anchor+"""        // Nooir Windows-only embedded backend: omit the Linux GNOME extension
        // archive. Keep Windows tray behavior and all third-party notices.
        exclude("dorkbox/systemTray/gnomeShell/appindicator.zip")
"""
p.write_text(original.replace(anchor,replacement),encoding="utf-8",newline="\n")
subprocess.run(["git","-C",str(root),"diff","--check"],check=True)
