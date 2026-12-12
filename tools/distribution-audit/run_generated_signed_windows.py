#!/usr/bin/env python3
"""Run the pinned Linux-adapted signed test on its original Windows fixture platform."""
import os
import pathlib
import subprocess
import sys

root = pathlib.Path.cwd()
runner = root / "tools/backend-execution-runtime/run_patched_fixture.py"
assert sys.platform == "win32" and os.environ.get("GITHUB_ACTIONS") == "true"
expected = os.environ.get("NOOIR_EXPECTED_APPLICATION_COMMIT", "062040ea1de7c885caf7399057d4baa362c43b18")
assert expected in {"062040ea1de7c885caf7399057d4baa362c43b18", "fbd036a2d27cf5c8688152231fbc3cf75e9802f9", "7a5683e09112ea7d5d0aca7d8eb0843022493cc1", "6284639cf45395006c2b0250ce922aad8ceb95d3"}
assert subprocess.check_output(["git","rev-parse","HEAD"], text=True).strip() == expected
original = runner.read_bytes()
source = original.decode("utf-8").replace("\r\n", "\n")
# Preserve original checkout bytes in finally; normalize only the scratch input.
def replace(old, new):
    global source
    assert source.count(old) == 1, old
    source = source.replace(old, new)

replace('sys.platform == "linux"', 'sys.platform == "win32"')
# Keep the original Windows fixture's executable suffixes and cmd.exe wrapper.
replace("""    py = replace_once(py, 'os.name == "nt", "Windows CI only"', 'os.name == "posix", "Linux patched fixture only"')
    for exe in ("java", "keytool", "aapt2", "javac", "jar"):
        py = py.replace(exe + ".exe", exe)
""", "")
replace("""    py = replace_once(py, 'run("cmd.exe", "/d", "/c", "gradle",', 'run("gradle",')
""", "")
# The new source-ID-changing fixture was inserted using POSIX executable names.
replace('run(java_home / "bin/javac", "--release", "8"', 'run(java_home / "bin/javac.exe", "--release", "8"')
replace('run(java_home / "bin/jar", "cf", changed_jar', 'run(java_home / "bin/jar.exe", "cf", changed_jar')
replace('run(tools / "aapt2", "link", "-o", changed_unsigned', 'run(tools / "aapt2.exe", "link", "-o", changed_unsigned')
# The pinned fixture checks this exact marker in its owned backend log.
# Echo it only after that assertion has succeeded, so the packaging log
# can independently require the evidence. No assertion is removed.
if expected == "6284639cf45395006c2b0250ce922aad8ceb95d3":
    replace('''        check(java.nio.file.Files.readString(root.resolve("server-output.log"))
            .contains("PASS: owned backend exited normally through private stdin pipe"))
        val releaseDeadline=''',
        '''        check(java.nio.file.Files.readString(root.resolve("server-output.log"))
            .contains("PASS: owned backend exited normally through private stdin pipe"))
        println("PASS: owned backend exited normally through private stdin pipe")
        val releaseDeadline=''')
compile(source, str(runner), "exec")
try:
    runner.write_text(source, encoding="utf-8", newline="\n")
    subprocess.run([sys.executable, str(runner)], cwd=root, check=True)
finally:
    runner.write_bytes(original)
