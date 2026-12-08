#!/usr/bin/env bash
# Portable QA reconstruction; derivative of the verified Windows backend source recipe.
# All scripts and build prerequisites are internal to CI, not user instructions.
# Do not distribute without final source/notice review.
# Integrated application pin updated to the accepted Android/shared candidate ca23f00.
# Previous native evidence applies to the historical fbfbb288 app only; revalidate the changed app delta.
# Run from Git Bash on Windows, with Python 3.12, JDK 21, Gradle 8.12.1,
# PowerShell 7 and authenticated read access to pinned GitHub artifacts.
# No APK, release, secret, deployment, ordinary library, or repository mutation.
set -Eeuo pipefail
unset PYTHONOPTIMIZE
export PYTHONUTF8=1
export NOOIR_QA_PLATFORM=windows-x64
case "$(uname -s)" in MINGW*|MSYS*) ;; *) echo 'Run in Git Bash on Windows.' >&2; exit 1;; esac
if [[ $# != 1 ]]; then echo 'Usage: bash build-local-nooir-windows.sh NEW_EMPTY_DIRECTORY' >&2; exit 1; fi
for tool in git gh python java javac gradle pwsh curl sha256sum base64; do command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }; done
python -c 'import sys; assert sys.version_info[:2]==(3,12) and not sys.flags.optimize'
test -n "$JAVA_HOME"
test -n "${NOOIR_CEF_STAGE_DIR:-}"
test -d "$NOOIR_CEF_STAGE_DIR"
NOOIR_CEF_STAGE_DIR="$(cd "$NOOIR_CEF_STAGE_DIR" && pwd -W)"
export NOOIR_CEF_STAGE_DIR
javac -version 2>&1 | grep -E '^javac 21([.]|$)'
gradle --version | grep -F 'Gradle 8.12.1'
if [[ -n "${NOOIR_QA_ARCHIVE_DIR:-}" ]]; then
    test -d "$NOOIR_QA_ARCHIVE_DIR" || { echo 'NOOIR_QA_ARCHIVE_DIR must identify an existing directory.' >&2; exit 1; }
    NOOIR_QA_ARCHIVE_DIR="$(cd "$NOOIR_QA_ARCHIVE_DIR" && pwd -P)"
    export NOOIR_QA_ARCHIVE_DIR
fi
test ! -e "$1" || { echo 'Choose a new directory; existing files are not overwritten.' >&2; exit 1; }
mkdir -p "$1"
cd "$1"
mkdir -p local-scratch
export RUNNER_TEMP="$(cd local-scratch && pwd -W)"
echo 'Building locally; keep the normal Nooir/MihonNooir application closed during the isolated GUI test.'
printf '%s\n' 'Retrieve newly compiled source-verified QA harness and exact historical app baseline'
(
set -euo pipefail
mkdir -p runtime-inputs
# Download exact immutable artifact IDs, verify outer archive digests
# before extracting, and keep the test candidate on this runner only.
recover_exact_archive() {
    local name="$1" id="$2" expected="$3"
    local dest="runtime-inputs/$name.zip"
    if [[ -n "${NOOIR_QA_ARCHIVE_DIR:-}" && -f "$NOOIR_QA_ARCHIVE_DIR/$name.zip" ]]; then
        cp -- "$NOOIR_QA_ARCHIVE_DIR/$name.zip" "$dest"
    else
        gh auth status
        gh api "repos/toshio2011/mihon-nooir/actions/artifacts/$id/zip" > "$dest.tmp" || {
            rm -f -- "$dest.tmp"
            echo "Cannot retrieve exact $name artifact $id. Restore the original archive as $name.zip in NOOIR_QA_ARCHIVE_DIR; do not substitute a regenerated ZIP." >&2
            exit 1
        }
        mv -- "$dest.tmp" "$dest"
    fi
    printf '%s  %s\n' "$expected" "$dest" | sha256sum --strict -c -
}
recover_exact_archive harness 16092500095 e4b6cc33977739986f8dd81858fd5302682f12ab8e2cda30f42911b160c82a1b
recover_exact_archive baseline 15445081508 0e29b6e7fd3f8d210c3fa19ae09d70f2e4beb6d90ad86301b8fa2f0b8bfbbaec
(cd runtime-inputs && printf '%s  %s\n' e4b6cc33977739986f8dd81858fd5302682f12ab8e2cda30f42911b160c82a1b harness.zip 0e29b6e7fd3f8d210c3fa19ae09d70f2e4beb6d90ad86301b8fa2f0b8bfbbaec baseline.zip | sha256sum -c -)
python - <<'PY'
from pathlib import Path
import zipfile,stat
for name in ('harness','baseline'):
    root=Path('runtime-inputs',name).resolve()
    root.mkdir()
    with zipfile.ZipFile(Path('runtime-inputs',name+'.zip')) as archive:
        assert archive.testzip() is None
        assert len(archive.namelist())==len(set(archive.namelist()))
        for entry in archive.infolist():
            assert root in (root/entry.filename).resolve().parents
            assert not stat.S_ISLNK(entry.external_attr>>16)
        archive.extractall(root)
PY
(cd runtime-inputs/harness && sha256sum -c SHA256SUMS && sha256sum -c SOURCE-SHA256SUMS && grep -Fx 'Historical source: ec041ec7258c1cd8ff73ae2baf3a33df0df8b2a5' PROVENANCE.txt && grep -Fx 'Recovery workflow run: 47889859416' PROVENANCE.txt)
# Recovered harness is a new compiled fixture, not the expired byte identity. Its runtime assertions remain unchanged.
test -s runtime-inputs/baseline/mihonnooir-desktop-preview.jar
)

checkout_exact() {
    local url="$1" ref="$2" dest="$3"
    git init -q "$dest"
    git -C "$dest" config core.autocrlf false
    git -C "$dest" config core.longpaths true
    git -C "$dest" remote add origin "$url"
    git -C "$dest" fetch --depth=1 origin "$ref"
    git -C "$dest" checkout --detach FETCH_HEAD
    test "$(git -C "$dest" rev-parse HEAD)" = "$ref"
    test -z "$(git -C "$dest" status --porcelain)"
}
checkout_exact https://github.com/toshio2011/mihon-nooir.git 813e496fd3267052bad99ea301acc7fdd841c79b recipe
checkout_exact https://github.com/Suwayomi/Suwayomi-Server.git 40bc5da57820324ed0ae724cbbc020cc4673b594 upstream
checkout_exact https://github.com/toshio2011/mihon-nooir.git ca23f00aeb6323f2837660fd7635f24ec4aaba4d rebrand

printf '%s\n' 'Fetch exact public API signature and prepare standalone generator'
(
set -euo pipefail
mkdir -p experiment evidence
curl --fail --location --max-time 90 'https://android.googlesource.com/platform/frameworks/base/+/34a1b9c951c38537ab96b69bc308f6e0884823f5/api/current.txt?format=TEXT' | base64 -d > experiment/api.txt
printf '%s  %s\n' 6d47e06890825e07701ab909a2d0d0dd9ce70e2110358b1df353379aa2c38418 experiment/api.txt | sha256sum -c -
cat > experiment/settings.gradle <<'EOF'
rootProject.name = 'source-stub-experiment'
EOF
cat > experiment/build.gradle <<'EOF'
plugins { id 'java' }
repositories { google(); mavenCentral() }
configurations { generator }
dependencies { generator 'com.android.tools.metalava:metalava:1.0.0-alpha12' }
tasks.register('generateStubs', JavaExec) {
    classpath = configurations.generator
    mainClass = 'com.android.tools.metalava.Driver'
    maxHeapSize = '3g'
    args file('api.txt').absolutePath, '--stubs', file('generated').absolutePath
}
tasks.register('generatorIdentity') {
    doLast {
        def md = java.security.MessageDigest.getInstance('SHA-256')
        configurations.generator.files.sort { it.name }.each { f ->
            println(f.name + ' ' + md.digest(f.bytes).encodeHex())
        }
    }
}
EOF
)

printf '%s\n' 'Generate Java source without SDK prebuilt input'
(
set -euo pipefail
gradle -p experiment --no-daemon --console=plain generatorIdentity > evidence/generator-dependencies.txt
gradle -p experiment --no-daemon --console=plain generateStubs 2>&1 | tee evidence/generator.log
python - <<'PY'
import hashlib,json,pathlib
root=pathlib.Path('experiment/generated')
files=sorted(root.rglob('*.java'))
assert len(files)>1000, len(files)
for name in ('android/content/Context.java','android/view/View.java','android/content/res/Configuration.java','android/webkit/RenderProcessGoneDetail.java'):
    assert (root/name).is_file(), name
items=[dict(path=p.relative_to(root).as_posix(),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in files]
pathlib.Path('evidence/generated-source-inventory.json').write_text(json.dumps(items,indent=2))
print('PASS: generated',len(files),'Java source files from pinned public API signature, no SDK jar input')
print('Generation only: not compiled, not behavior-compatible, not licensed for distribution by this experiment.')
PY
)

printf '%s\n' 'Normalize only observed generator defects in a separate compile tree'
(
set -euo pipefail
python - <<'PY'
import hashlib,json,pathlib,re,shutil
original=pathlib.Path('experiment/generated')
root=pathlib.Path('experiment/compile-source')
shutil.copytree(original,root)
changes=[]
def change(name,transform):
    path=root/name
    before=path.read_text()
    after=transform(before)
    assert after!=before,name
    path.write_text(after)
    changes.append(dict(path=name,before=hashlib.sha256(before.encode()).hexdigest(),after=hashlib.sha256(after.encode()).hexdigest()))
def replace_once(s,old,new):
    assert s.count(old)==1,old
    return s.replace(old,new)
def insert_member(s,name,member):
    pattern=r'(?m)^public (?:final )?(?:class|interface) '+re.escape(name)+r'[^\n]*\{\s*\n'
    matches=list(re.finditer(pattern,s))
    assert len(matches)==1,name
    at=matches[0].end()
    return s[:at]+member+'\n'+s[at:]
change('android/hardware/camera2/params/OutputConfiguration.java',lambda s:replace_once(s,
    'public OutputConfiguration(android.util.Size arg1, java.lang.Class<java.lang.T> arg2)',
    'public <T> OutputConfiguration(android.util.Size arg1, java.lang.Class<T> arg2)'))
change('android/content/res/XmlResourceParser.java',lambda s:insert_member(s,'XmlResourceParser',
    'public java.lang.String getAttributeNamespace(int index);'))
layout_classes=['widget/Toolbar','widget/ListView','widget/FrameLayout','app/FragmentBreadCrumbs','widget/LinearLayout','media/tv/TvView','widget/AbsoluteLayout','widget/AdapterViewFlipper','widget/RelativeLayout','widget/Gallery','widget/GridLayout','widget/GridView','widget/SlidingDrawer','widget/Spinner','widget/StackView']
for name in layout_classes:
    change('android/'+name+'.java',lambda s,n=name:insert_member(s,n.rsplit('/',1)[-1],
        'protected void onLayout(boolean changed, int l, int t, int r, int b) { throw new RuntimeException("Stub!"); }'))
for kind in ('Cdma','Gsm','Lte','Tdscdma','Wcdma','Nr'):
    name='CellSignalStrength'+kind
    change('android/telephony/'+name+'.java',lambda s,n=name:insert_member(s,n,
        'public int hashCode() { throw new RuntimeException("Stub!"); }\n'
        'public boolean equals(java.lang.Object other) { throw new RuntimeException("Stub!"); }'))
# Exclude JDK platform replacements, but retain the Android-specific
# OpenGL declarations for this compile-only experiment. Unlike the
# Java platform, the desktop JDK does not provide these packages.
# Preserve org/xmlpull separately; it is not org/xml.
excluded=[]
retained=[]
for package in ('java','javax','org/w3c','org/xml'):
    directory=root/package
    if directory.exists():
        for p in sorted(directory.rglob('*.java')):
            name=p.relative_to(root).as_posix()
            if name.startswith('javax/microedition/khronos/'):
                retained.append(name)
            else:
                excluded.append(name)
                p.unlink()
excluded.sort()
retained.sort()
assert excluded and any(n.startswith('java/') for n in excluded)
assert any(n.startswith('javax/microedition/khronos/egl/') for n in retained)
assert any(n.startswith('javax/microedition/khronos/opengles/') for n in retained)
pathlib.Path('evidence/compile-normalization.json').write_text(json.dumps(dict(changes=changes,excluded_java_platform_sources=excluded,retained_android_specific_javax_sources=retained,note='Throwing compile-only declarations; not runtime implementations. No original SDK class bytes used.'),indent=2))
print('Normalized',len(changes),'observed source defects; excluded',len(excluded),'generated JDK platform sources')
PY
)

printf '%s\n' 'Compile normalized generated API sources using only JDK and record diagnostics'
(
set -euo pipefail
mkdir -p experiment/classes
find experiment/compile-source -type f -name '*.java' | LC_ALL=C sort > experiment/java-sources.txt
test "$(wc -l < experiment/java-sources.txt)" -gt 1000
python - <<'PY'
import hashlib,json,pathlib
base=pathlib.Path('experiment/compile-source')
ev=pathlib.Path('evidence')
originals=json.loads((ev/'generated-source-inventory.json').read_text())
normalization=json.loads((ev/'compile-normalization.json').read_text())
expected={x['path'] for x in originals}-set(normalization['excluded_java_platform_sources'])
files=sorted(base.rglob('*.java'))
actual={p.relative_to(base).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in files}
assert set(actual)==expected,(len(expected),len(actual),sorted(expected-set(actual))[:20],sorted(set(actual)-expected)[:20])
listed={pathlib.Path(p).relative_to(base).as_posix() for p in pathlib.Path('experiment/java-sources.txt').read_text().splitlines()}
assert listed==expected
assert len(actual)>1000
(ev/'normalized-java-input-manifest.json').write_text(json.dumps(actual,sort_keys=True,indent=2))
print('PASS: exact normalized javac source input manifest:',len(actual),'files')
PY
javac -version 2>&1 | tee evidence/javac-version.txt
set +e
javac --release 21 -encoding UTF-8 -proc:none -Xmaxerrs 300 -Xmaxwarns 50 -classpath experiment/classes -sourcepath experiment/compile-source -d experiment/classes @experiment/java-sources.txt > evidence/javac.log 2>&1
rc=$?
set -e
printf '%s\n' "$rc" > evidence/javac-exit-code.txt
tail -120 evidence/javac.log
if [ "$rc" -ne 0 ]; then
  echo 'Compilation incomplete; no replacement binary or compatibility claim.'
  exit "$rc"
fi
python - <<'PY'
import hashlib,json,pathlib
root=pathlib.Path('experiment/classes')
files=sorted(root.rglob('*.class'))
names={p.relative_to(root).as_posix() for p in files}
required={'android/content/Context.class','android/view/View.class','android/view/View$OnClickListener.class','android/content/res/Configuration.class','android/webkit/RenderProcessGoneDetail.class'}
assert required <= names, required-names
assert len(files)>3000
assert not any(n.startswith(('java/','org/w3c/','org/xml/')) or (n.startswith('javax/') and not n.startswith('javax/microedition/khronos/')) for n in names), 'Generated Java platform classes must not be present'
assert 'javax/microedition/khronos/egl/EGL10.class' in names
assert 'javax/microedition/khronos/opengles/GL10.class' in names
inventory=[dict(path=p.relative_to(root).as_posix(),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in files]
pathlib.Path('evidence/compiled-class-inventory.json').write_text(json.dumps(inventory,indent=2))
print('PASS: compiled',len(files),'classes from public API signature without SDK prebuilt on classpath')
print('Compilation alone does not establish binary API, runtime, extension or license compatibility.')
PY
)

printf '%s\n' 'Assemble source-only generated class subset for compatibility compilation'
(
set -euo pipefail
# The existing inventory is text metadata, not the SDK binary.
gh api repos/toshio2011/mihon-nooir/actions/artifacts/15560562217/zip > prior-inventory.zip
printf '%s  %s\n' 553f3069ab4e69ab32c4302705c24793b3c94a18fb9f3af7b4f22f086641dcac prior-inventory.zip | sha256sum -c -
python recipe/desktop/backend-repair/apply_final_verified_patch.py upstream
# Separate experimental startup ordering fix, NOT part of the prior
# two-file bounded upload repair or its original approved digest.
python - <<'PY'
import hashlib,json,pathlib,subprocess
root=pathlib.Path('upstream')
name='server/src/main/kotlin/suwayomi/tachidesk/Main.kt'
path=root/name
original=path.read_bytes()
git=lambda *args:subprocess.check_output(['git','-C',str(root),*args],text=True)
assert git('hash-object',name).strip()=='13f9f36bf64cb99dc6688234b3fd0dcc079facde'
before=b'    // Trigger graphql schema generation as early as possible, takes multiple seconds, delaying the javalin startup otherwise\n    GraphQLSchemaProvider.init()\n    applicationSetup()\n'
after=b'    applicationSetup()\n    // GraphQL reflects database table metadata that depends on registered ServerConfig.\n    GraphQLSchemaProvider.init()\n'
assert original.count(before)==1
path.write_bytes(original.replace(before,after))
assert set(git('diff','--name-only').splitlines())=={name,'AndroidCompat/build.gradle.kts','server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/BackupMutation.kt'}
subprocess.run(['git','-C',str(root),'diff','--check'],check=True)
evidence=pathlib.Path('evidence')
(evidence/'startup-order-experiment.patch').write_text(git('diff','--full-index','--',name),encoding='utf-8',newline='\n')
(evidence/'startup-order-experiment.json').write_text(json.dumps(dict(upstream='40bc5da57820324ed0ae724cbbc020cc4673b594',path=name,old_blob='13f9f36bf64cb99dc6688234b3fd0dcc079facde',new_blob=git('hash-object',name).strip(),old_sha256=hashlib.sha256(original).hexdigest(),new_sha256=hashlib.sha256(path.read_bytes()).hexdigest(),note='New isolated startup-order experiment: register configuration and initialize application before starting GraphQL schema reflection. Requires fresh runtime/package acceptance and updated corresponding-source review.'),indent=2))
PY
mkdir -p upstream/AndroidCompat/lib
python - <<'PY'
import hashlib,json,pathlib,zipfile
root=pathlib.Path('experiment/classes')
generated={p.relative_to(root).as_posix():p for p in root.rglob('*.class')}
with zipfile.ZipFile('prior-inventory.zip') as z:
    original={n for n in z.read('regenerated-stub-entries.txt').decode().splitlines() if n.endswith('.class')}
    assert z.read('regenerated-stub-sha256.txt').decode().split()[0]=='2743be4f4c9ba50f8c86ccc0769e5be5246542488b34e6085a2574ca8ac303e3'
assert len(original)==3101
# Only classes present in the earlier deduplicated stub inventory.
# Do not overwrite Suwayomi's own implementations with generated stubs.
selected=sorted(n for n in original & generated.keys() if n.startswith('android/'))
missing=sorted(original-set(selected))
assert len(selected)>3000
target=pathlib.Path('upstream/AndroidCompat/lib/android.jar')
assert not target.exists(), 'Refusing to overwrite an existing compatibility JAR'
with zipfile.ZipFile(target,'w',compression=zipfile.ZIP_DEFLATED) as jar:
    for n in selected:
        jar.writestr(n,generated[n].read_bytes())
result=dict(selected_count=len(selected),missing=missing,excluded_generated=sorted(generated.keys()-set(selected)),generated_jar_sha256=hashlib.sha256(target.read_bytes()).hexdigest(),note='Compile-only experiment; not a replacement binary trust grant. No SDK class bytes copied, no non-Android platform classes included.')
pathlib.Path('evidence/backend-compile-input.json').write_text(json.dumps(result,indent=2))
print('Selected generated Android classes:',len(selected),'missing original entries:',len(missing))
PY
)

printf '%s\n' 'Attempt actual Suwayomi AndroidCompat compilation with generated classes only'
(
set -euo pipefail
cd upstream
chmod +x gradlew
./gradlew --no-daemon --console=plain --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx4096m -Dfile.encoding=UTF-8' :AndroidCompat:compileKotlin :AndroidCompat:compileJava 2>&1 | tee ../evidence/androidcompat-compile.log
echo 'PASS: actual upstream AndroidCompat compiled against the experimental generated subset; runtime and server acceptance still required.'
)

printf '%s\n' 'Build complete experimental Suwayomi server and verify generated class provenance'
(
set -euo pipefail
cd upstream
./gradlew --no-daemon --console=plain --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx4096m -Dfile.encoding=UTF-8' :server:shadowJar 2>&1 | tee ../evidence/server-build.log
cd ..
python - <<'PY'
import collections,hashlib,json,pathlib,shutil,zipfile
expected=pathlib.Path('upstream/AndroidCompat/lib/android.jar')
candidates=list(pathlib.Path('upstream/server/build').glob('Suwayomi-Server-*.jar'))
assert len(candidates)==1,candidates
server=candidates[0]
normalized=server.with_name('experimental-normalized.jar')
assert not normalized.exists()
def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream,'sha256').hexdigest()
# The producer emitted redundant central-directory records at shared
# offsets. Prove aliases are identical before constructing a separate
# QA archive. Never edit zipfile's offsets or disable overlap/CRC checks.
def metadata(entry):
    return (entry.filename,entry.CRC,entry.file_size,entry.compress_size,
            entry.compress_type,entry.flag_bits,entry.date_time,
            entry.extra,entry.comment,entry.external_attr,entry.internal_attr,
            entry.create_system,entry.create_version,entry.extract_version)
evidence=pathlib.Path('evidence')
with zipfile.ZipFile(expected) as src,zipfile.ZipFile(server) as dst:
    groups=collections.defaultdict(list)
    for entry in dst.infolist():
        groups[entry.header_offset].append(entry)
    aliases=[]
    physical=[]
    for offset,group in groups.items():
        assert all(metadata(entry)==metadata(group[0]) for entry in group),('conflicting central directory records',offset,[e.filename for e in group])
        # Python assigns an empty end range to redundant aliases.
        # Select the original ZipInfo with a nonempty range; its
        # standard ZipFile.open overlap and CRC checks remain active.
        usable=[entry for entry in group if entry._end_offset>offset]
        assert len(usable)==1,('ambiguous physical entry',offset)
        physical.append(usable[0])
        if len(group)>1:
            aliases.append(dict(name=group[0].filename,offset=offset,count=len(group),crc=group[0].CRC,bytes=group[0].file_size))
    counts=collections.Counter(e.filename for e in physical)
    raw_counts=collections.Counter(e.filename for e in dst.infolist())
    alias_report=dict(raw_entries=len(dst.infolist()),physical_entries=len(physical),redundant_aliases=aliases,distinct_duplicate_names={n:c for n,c in counts.items() if c>1})
    (evidence/'server-zip-aliases.json').write_text(json.dumps(alias_report,indent=2))
    assert not any(e.filename.upper().startswith('META-INF/') and e.filename.upper().endswith(('.SF','.RSA','.DSA','.EC')) for e in physical),'Refusing to reconstruct a signed JAR'
    assert counts['META-INF/MANIFEST.MF']==1
    assert b'Main-Class:' in dst.read('META-INF/MANIFEST.MF')
    selected=set(src.namelist())
    assert len(selected)==len(src.namelist())
    assert all(raw_counts[n]==1 for n in selected),'Generated classes must occur exactly once even before normalization'
    # Preserve central-directory ordering of first occurrence of each
    # physical record and every distinct notice/resource, including
    # differing duplicate filenames. No license files are discarded.
    before=[]
    with zipfile.ZipFile(normalized,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=1,allowZip64=True) as out:
        for entry in physical:
            # A new ZipInfo avoids altering the source reader's metadata.
            target=zipfile.ZipInfo(entry.filename,entry.date_time)
            target.compress_type=zipfile.ZIP_STORED if entry.is_dir() else zipfile.ZIP_DEFLATED
            target.external_attr=entry.external_attr
            target.internal_attr=entry.internal_attr
            target.create_system=entry.create_system
            target.comment=entry.comment
            sha=hashlib.sha256()
            count=0
            with dst.open(entry) as member,out.open(target,'w',force_zip64=entry.file_size>=2**31) as writer:
                while block:=member.read(1024*1024):
                    sha.update(block)
                    writer.write(block)
                    count+=len(block)
            assert count==entry.file_size
            before.append((entry.filename,count,sha.hexdigest()))
    with zipfile.ZipFile(normalized) as verified:
        assert len(verified.infolist())==len(physical)
        assert len({entry.header_offset for entry in verified.infolist()})==len(physical)
        for entry,record in zip(verified.infolist(),before):
            with verified.open(entry) as member:
                sha=hashlib.file_digest(member,'sha256').hexdigest()
            assert (entry.filename,entry.file_size,sha)==record,entry.filename
        missing=[n for n in selected if counts[n]!=1]
        mismatch=[n for n in selected if counts[n]==1 and src.read(n)!=verified.read(n)]
    report=dict(original_server_sha256=digest(server),normalized_server_sha256=digest(normalized),normalized_bytes=normalized.stat().st_size,expected_generated_classes=len(selected),missing_or_duplicate=missing,changed=mismatch,verified_physical_entries=len(physical),note='Runner-only normalized QA archive, original retained for comparison. No executable uploaded. No distribution or runtime approval.')
    (evidence/'server-build-provenance.json').write_text(json.dumps(report,indent=2))
    assert not missing and not mismatch,(missing[:20],mismatch[:20])
print('PASS: every distinct physical member and generated class verified in separate normalized archive')
PY
)

printf '%s\n' 'Run isolated native migration, bounds, backup and rollback smoke on generated backend'
(
set -euo pipefail
mkdir -p runtime-inputs/official runtime-inputs/candidate
curl --fail --location --retry 3 --max-time 360 'https://github.com/Suwayomi/Suwayomi-Server/releases/download/v2.4.2366/Suwayomi-Server-v2.4.2366.jar' -o runtime-inputs/official/Suwayomi-Server-v2.4.2366.jar
(cd runtime-inputs/official && printf '%s  %s\n' af9feb20af9d7ebe9e30769e6c6ebc7fc7ab1c447388d42e0280b1da5fe07bfd Suwayomi-Server-v2.4.2366.jar | sha256sum -c -)
cp upstream/server/build/experimental-normalized.jar runtime-inputs/candidate/Suwayomi-Server-v2.4.2366.jar
python - <<'PY'
from pathlib import Path
import hashlib,json,os,socket,subprocess
root=Path('runtime-inputs').resolve()
evidence=Path('evidence')
candidate=root/'candidate'/'Suwayomi-Server-v2.4.2366.jar'
official=root/'official'/'Suwayomi-Server-v2.4.2366.jar'
harness=root/'harness'
baseline=root/'baseline'
app=baseline/'mihonnooir-desktop-preview.jar'
with candidate.open('rb') as f:
    digest=hashlib.file_digest(f,'sha256').hexdigest()
assert digest==json.loads((evidence/'server-build-provenance.json').read_text())['normalized_server_sha256']
cp=os.pathsep.join(map(str,[harness/'smoke.jar',app,baseline/'lib'/'*']))
java=Path(os.environ['JAVA_HOME'])/'bin'/('java.exe' if os.name=='nt' else 'java')
with socket.socket(socket.AF_INET,socket.SOCK_STREAM) as probe:
    probe.bind(('127.0.0.1',0))
    port=probe.getsockname()[1]
log=evidence/'generated-backend-runtime.log'
with log.open('wb') as out:
    run=subprocess.run([str(java),'-Djava.awt.headless=true',f'-Dnooir.qa.port={port}',f'-Dnooir.qa.official={official}',f'-Dnooir.qa.launcher={harness / "managed-launcher.jar"}','-cp',cp,'dev.nooir.desktop.suwayomi.RealSuwayomiServerSmoke',str(candidate)],stdout=out,stderr=subprocess.STDOUT,timeout=600)
body=log.read_text(encoding='utf-8',errors='replace')
print(body,flush=True)
assert run.returncode==0,'Generated backend runtime regression failed'
for marker in ('PASS: real desktop-produced backup reimport, digest-bound review, stale rejection and source immutability','PASS: MihonNooir shut down only its own managed Suwayomi server',f'PASS: isolated server port {port} released after shutdown','PASS: synthetic official-created database preserved through patched','PASS: synthetic official-created database preserved through official rollback','PASS: rejected empty upload without restore ticket','PASS: rejected oversized compressed upload without restore ticket','PASS: rejected oversized expanded upload without restore ticket','NOOIR QA: owned parent pipe closed; requesting normal JVM shutdown'):
    assert marker in body,marker
assert body.count('PASS: owned child exited normally through private stdin pipe')==4
(evidence/'generated-backend-runtime.json').write_text(json.dumps(dict(candidate_sha256=digest,platform=os.environ['NOOIR_QA_PLATFORM'],cycles=1,normal_exits=4,passed=True,note='Synthetic local fixture only. Independently rebuilt runner-local binary, not a byte-identical cross-platform package claim. No external extension test, binary distribution or production trust change.'),indent=2))
PY
)

printf '%s\n' 'Verify actual external legacy extension JAR and Linux APK installation and source execution'
(
set -euo pipefail
python - <<'PY'
import hashlib,json,os,pathlib,socket,subprocess,tempfile,time,urllib.request,uuid,zipfile
root=pathlib.Path('runtime-inputs').resolve()
evidence=pathlib.Path('evidence').resolve()
official=root/'official'/'Suwayomi-Server-v2.4.2366.jar'
candidate=root/'candidate'/'Suwayomi-Server-v2.4.2366.jar'
harness=root/'harness'/'managed-launcher.jar'
java=pathlib.Path(os.environ['JAVA_HOME'])/'bin'/('java.exe' if os.name=='nt' else 'java')
javac=java.with_name('javac.exe' if os.name=='nt' else 'javac')
def digest(p):
    with p.open('rb') as stream:
        return hashlib.file_digest(stream,'sha256').hexdigest()
assert digest(official)=='af9feb20af9d7ebe9e30769e6c6ebc7fc7ab1c447388d42e0280b1da5fe07bfd'
assert digest(candidate)==json.loads((evidence/'generated-backend-runtime.json').read_text())['candidate_sha256']
work=root/'extension-fixture'
work.mkdir()
src=work/'LegacyFixture.java'
src.write_text(r'''
package dev.nooir.qa.extension;
import eu.kanade.tachiyomi.source.online.HttpSource;
import eu.kanade.tachiyomi.source.model.*;
import rx.Observable;
import java.util.*;
// Original synthetic extension, no external website or content.
public final class LegacyFixture extends HttpSource {
    public String getName(){ return "Nooir Legacy Contract"; }
    public String getLang(){ return "en"; }
    public String getBaseUrl(){ return "http://127.0.0.1:1"; }
    public boolean getSupportsLatest(){ return true; }
    private SManga item(){
        SManga m=SManga.Companion.create();
        m.setTitle("Nooir Original Fixture");
        m.setUrl("/original-fixture");
        m.setAuthor("Nooir QA");
        m.setInitialized(true);
        return m;
    }
    private MangasPage listing(){ return new MangasPage(Collections.singletonList(item()),false); }
    public Observable<MangasPage> fetchPopularManga(int page){ return Observable.just(listing()); }
    public Observable<MangasPage> fetchLatestUpdates(int page){ return Observable.just(listing()); }
    public Observable<MangasPage> fetchSearchManga(int page,String query,FilterList filters){ return Observable.just(listing()); }
    public Observable<SManga> fetchMangaDetails(SManga manga){ return Observable.just(item()); }
    public Observable<List<SChapter>> fetchChapterList(SManga manga){
        SChapter c=SChapter.Companion.create();
        c.setName("Original Chapter 1");
        c.setUrl("/original-fixture/chapter-1");
        c.setChapter_number(1f);
        return Observable.just(Collections.singletonList(c));
    }
    public Observable<List<Page>> fetchPageList(SChapter chapter){
        return Observable.just(Arrays.asList(new Page(0,"","http://127.0.0.1:1/page0.png",null),new Page(1,"","http://127.0.0.1:1/page1.png",null)));
    }
}
''',encoding='utf-8')
classes=work/'classes'
classes.mkdir()
subprocess.run([str(javac),'--release','8','-encoding','UTF-8','-cp',str(official),'-d',str(classes),str(src)],check=True)
fixture=work/'nooir-legacy-fixture-1.4.1.jar'
manifest="""<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="dev.nooir.qa.extension" android:versionCode="1" android:versionName="1.4.1"><uses-feature android:name="tachiyomi.extension"/><application android:label="Tachiyomi: Nooir Legacy Contract"><meta-data android:name="tachiyomi.extension.class" android:value=".LegacyFixture"/><meta-data android:name="tachiyomi.extension.nsfw" android:value="0"/></application></manifest>"""
with zipfile.ZipFile(fixture,'w',compression=zipfile.ZIP_DEFLATED) as z:
    z.writestr('AndroidManifest.xml',manifest)
    for p in classes.rglob('*.class'):
        z.write(p,p.relative_to(classes).as_posix())
with zipfile.ZipFile(fixture) as z:
    assert z.testzip() is None
    assert set(z.namelist())=={'AndroidManifest.xml','dev/nooir/qa/extension/LegacyFixture.class'}
# Exercise real Android APK ingestion and dex2jar on Linux first.
# No stable signing credentials or third-party APKs are used.
fixtures=[('jar',fixture)]
if os.environ['NOOIR_QA_PLATFORM']=='linux-x64':
    sdk=pathlib.Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT'])
    tools=[p for p in (sdk/'build-tools').iterdir() if all((p/n).is_file() for n in ('aapt2','d8','apksigner'))]
    assert tools,'No installed Android build tools'
    tools=sorted(tools,key=lambda p:tuple(int(x) for x in p.name.split('-')[0].split('.') if x.isdigit()))[-1]
    platforms=[p/'android.jar' for p in (sdk/'platforms').iterdir() if (p/'android.jar').is_file() and p.name.removeprefix('android-').isdigit()]
    assert platforms,'No installed Android platform'
    platform=max(platforms,key=lambda p:int(p.parent.name.removeprefix('android-')))
    manifest_file=work/'AndroidManifest.xml'
    # Use actual compiled string resources, not an empty aapt2
    # table: official apk-parser rejected the resource-free fixture.
    values=work/'res'/'values'
    values.mkdir(parents=True)
    (values/'strings.xml').write_text('<resources><string name="app_name">Tachiyomi: Nooir Legacy Contract</string><string name="fixture_marker">Nooir synthetic extension</string></resources>',encoding='utf-8')
    apk_manifest=manifest.replace('<uses-feature','<uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><uses-feature',1).replace('android:label="Tachiyomi: Nooir Legacy Contract"','android:label="@string/app_name"')
    manifest_file.write_text(apk_manifest,encoding='utf-8')
    compiled=work/'compiled-res.zip'
    subprocess.run([str(tools/'aapt2'),'compile','--dir',str(work/'res'),'-o',str(compiled)],check=True)
    raw=work/'unsigned-fixture.apk'
    subprocess.run([str(tools/'aapt2'),'link','-I',str(platform),'--manifest',str(manifest_file),'-o',str(raw),str(compiled)],check=True)
    with zipfile.ZipFile(raw) as apk:
        table=apk.read('resources.arsc')
        import struct
        chunk_type,header_size,chunk_size,package_count=struct.unpack_from('<HHII',table)
        assert chunk_type==2 and header_size>=12 and chunk_size==len(table) and package_count>=1
        assert len(table)>header_size
    subprocess.run([str(tools/'aapt2'),'dump','resources',str(raw)],check=True)
    subprocess.run([str(tools/'aapt2'),'dump','badging',str(raw)],check=True)
    dex=work/'dex'
    dex.mkdir()
    subprocess.run([str(tools/'d8'),'--min-api','23','--no-desugaring','--lib',str(platform),'--output',str(dex),str(classes/'dev/nooir/qa/extension/LegacyFixture.class')],check=True)
    assert (dex/'classes.dex').read_bytes().startswith(b'dex\n')
    with zipfile.ZipFile(raw,'a',compression=zipfile.ZIP_DEFLATED) as apk:
        assert 'classes.dex' not in apk.namelist()
        apk.write(dex/'classes.dex','classes.dex')
    key=work/'ephemeral-fixture.p12'
    keytool=java.with_name('keytool')
    subprocess.run([str(keytool),'-genkeypair','-keystore',str(key),'-storetype','PKCS12','-storepass','nooir-fixture-only','-keypass','nooir-fixture-only','-alias','fixture','-keyalg','RSA','-keysize','2048','-validity','2','-dname','CN=Nooir synthetic fixture only'],check=True)
    apk=work/'nooir-legacy-fixture-1.4.1.apk'
    try:
        subprocess.run([str(tools/'apksigner'),'sign','--ks',str(key),'--ks-pass','pass:nooir-fixture-only','--key-pass','pass:nooir-fixture-only','--ks-key-alias','fixture','--v1-signing-enabled','true','--v2-signing-enabled','true','--out',str(apk),str(raw)],check=True)
        subprocess.run([str(tools/'apksigner'),'verify','--verbose',str(apk)],check=True)
    finally:
        key.unlink(missing_ok=True)
    with zipfile.ZipFile(apk) as z:
        assert z.testzip() is None
        assert z.read('AndroidManifest.xml')[:2]==b'\x03\x00'
        assert z.read('classes.dex')==(dex/'classes.dex').read_bytes()
        assert z.read('resources.arsc')==table
    fixtures.append(('apk',apk))
    (evidence/'synthetic-apk-build.json').write_text(json.dumps(dict(sha256=digest(apk),sdk_platform=platform.parent.name,build_tools=tools.name,fixture_only=True),indent=2))
results=[]
for kind,fixture in fixtures:
  for phase,jar in [('official',official),('generated',candidate)]:
    data=work/(kind+'-'+phase)
    data.mkdir()
    with socket.socket() as probe:
        probe.bind(('127.0.0.1',0))
        port=probe.getsockname()[1]
    endpoint=f'http://127.0.0.1:{port}/api/graphql'
    def request(payload,content_type='application/json'):
        req=urllib.request.Request(endpoint,data=payload,headers={'Content-Type':content_type},method='POST')
        with urllib.request.urlopen(req,timeout=90) as response:
            result=json.load(response)
        assert not result.get('errors'),result
        return result['data']
    def query(q):
        return request(json.dumps({'query':q}).encode())
    log=evidence/f'legacy-extension-{kind}-{phase}.log'
    with log.open('wb') as out:
        proc=subprocess.Popen([str(java),'-Djava.awt.headless=true',f'-Dsuwayomi.tachidesk.config.server.rootDir={data}',f'-Dsuwayomi.tachidesk.config.server.port={port}','-Dsuwayomi.tachidesk.config.server.ip=127.0.0.1','-Dsuwayomi.tachidesk.config.server.systemTrayEnabled=false','-Dsuwayomi.tachidesk.config.server.initialOpenInBrowserEnabled=false','-cp',os.pathsep.join([str(jar),str(harness)]),'NooirManagedQaLauncher',str(jar)],cwd=data,stdin=subprocess.PIPE,stdout=out,stderr=subprocess.STDOUT)
        try:
            source_query='{ sources(first:100,offset:0){nodes{id name}} }'
            deadline=time.monotonic()+150
            while True:
                assert proc.poll() is None,'Owned server exited'
                try:
                    sources=query(source_query)['sources']['nodes']
                    break
                except (OSError,AssertionError):
                    if time.monotonic()>deadline: raise
                    time.sleep(1)
            assert any(str(x['id'])=='0' for x in sources)
            assert all(x['name']!='Nooir Legacy Contract' for x in sources)
            boundary='nooir-'+uuid.uuid4().hex
            mutation='mutation($file: Upload!){installExternalExtension(input:{extensionFile:$file}){extension{pkgName isInstalled versionName}}}'
            parts=[('operations',json.dumps({'query':mutation,'variables':{'file':None}}).encode()),('map',b'{"0":["variables.file"]}')]
            payload=b''.join((f'--{boundary}\r\nContent-Disposition: form-data; name="{n}"\r\n\r\n'.encode()+v+b'\r\n') for n,v in parts)
            payload+=f'--{boundary}\r\nContent-Disposition: form-data; name="0"; filename="{fixture.name}"\r\nContent-Type: application/java-archive\r\n\r\n'.encode()+fixture.read_bytes()+f'\r\n--{boundary}--\r\n'.encode()
            ext=request(payload,'multipart/form-data; boundary='+boundary)['installExternalExtension']['extension']
            assert ext=={'pkgName':'dev.nooir.qa.extension','isInstalled':True,'versionName':'1.4.1'},ext
            found=[x for x in query(source_query)['sources']['nodes'] if x['name']=='Nooir Legacy Contract']
            assert len(found)==1,found
            sid=str(found[0]['id'])
            assert sid!='0'
            mangas=query('mutation {fetchSourceManga(input:{source:"'+sid+'",type:SEARCH,page:1,query:"Original"}){mangas{id title author} hasNextPage}}')['fetchSourceManga']['mangas']
            assert len(mangas)==1 and mangas[0]['title']=='Nooir Original Fixture',mangas
            mid=int(mangas[0]['id'])
            query(f'mutation {{fetchMangaAndChapters(input:{{id:{mid},fetchManga:true,fetchChapters:true}}){{manga{{id}}}}}}')
            chapters=query(f'{{manga(id:{mid}){{chapters{{nodes{{id name}}}}}}}}')['manga']['chapters']['nodes']
            assert len(chapters)==1 and chapters[0]['name']=='Original Chapter 1',chapters
            cid=int(chapters[0]['id'])
            pages=query(f'mutation {{fetchChapterPages(input:{{chapterId:{cid}}}){{pages chapter{{id pageCount}}}}}}')['fetchChapterPages']
            assert len(pages['pages'])==2 and pages['chapter']['pageCount']==2,pages
            results.append(dict(format=kind,phase=phase,source_id=sid,manga_count=1,chapter_count=1,page_locations=2))
            print('PASS: actual external legacy 1.4 fixture installed, source search, chapter and page manifest executed:',kind,phase,flush=True)
        finally:
            proc.stdin.close()
            try:
                proc.wait(timeout=60)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
                raise AssertionError('Forced shutdown is a failure')
        assert proc.returncode==0,proc.returncode
    assert 'NOOIR QA: owned parent pipe closed; requesting normal JVM shutdown' in log.read_text(encoding='utf-8',errors='replace')
assert len(results)==2*len(fixtures) and len({x['source_id'] for x in results})==1
(evidence/'legacy-extension-contract.json').write_text(json.dumps(dict(fixture_sha256={kind:digest(p) for kind,p in fixtures},compiled_against='official v2.4.2366',results=results,note='Original synthetic legacy Rx fixture JAR on Windows and Linux, plus real signed synthetic APK/dex ingestion on Linux. No external publisher extensions, real website, image fetch or universal compatibility claim.'),indent=2))
PY
)

printf '%s\n' 'Build disposable rebranded Windows application with exact tested QA backend digest'
(
set -euo pipefail
python - <<'PY'
import hashlib,json,pathlib,subprocess
root=pathlib.Path('rebrand')
assert subprocess.check_output(['git','-C',str(root),'rev-parse','HEAD'],text=True).strip()=='ca23f00aeb6323f2837660fd7635f24ec4aaba4d'
assert not subprocess.check_output(['git','-C',str(root),'status','--porcelain'],text=True).strip()
candidate=pathlib.Path('runtime-inputs/candidate/Suwayomi-Server-v2.4.2366.jar')
with candidate.open('rb') as stream:
    digest=hashlib.file_digest(stream,'sha256').hexdigest()
evidence=json.loads(pathlib.Path('evidence/generated-backend-runtime.json').read_text())
assert evidence['passed'] and evidence['platform']=='windows-x64' and evidence['candidate_sha256']==digest
target=root/'desktop/compose-preview/src/main/kotlin/ComposeBackend.kt'
original=target.read_bytes()
anchor=b'private val qaDigest = "2257819dedbbec1b381a11bd9e1463ee150a829b763796e2b90ccf5a9d88abd1"'
assert original.count(anchor)==1
# The checkout is already pinned and clean; replace only the uniquely named
# QA configuration and its isolation argument. Print explicit diagnostics
# instead of a combined assertion if the exact source shape differs.
import re
qa_pattern=rb'(?m)^([ \t]*private val patchedQa[ \t]*=)[^\r\n]+'
qa_matches=list(re.finditer(qa_pattern,original))
assert len(qa_matches)==1,('patchedQa declaration',len(qa_matches))
assert b'System.getenv(' in qa_matches[0].group(),qa_matches[0].group()
root_anchor=b'System.getenv(DesktopDataHome.ENV_NAME),'
assert original.count(root_anchor)==1,('QA root argument',original.count(root_anchor))
updated=re.sub(qa_pattern,rb'\1 true',original,count=1).replace(anchor,b'private val qaDigest = "'+digest.encode()+b'"').replace(root_anchor,b'DesktopDataHome.root().toString(),')
# The focus probe remains gated by its dedicated log path. Remove only
# the optional environment opt-in at the beginning of this one function,
# if present in the exact frozen source.
focus_pattern=rb'(?m)(^private fun setupFocusEvidence\(name: String\) \{\r?\n)([ \t]+if \(System\.getenv\([^\r\n]+\) != "1"\) return\r?\n)?'
assert len(list(re.finditer(focus_pattern,updated)))==1,'setupFocusEvidence declaration'
updated=re.sub(focus_pattern,rb'\1',updated,count=1)
assert b'private val patchedQa = true' in updated
target.write_bytes(updated)
storage=root/'desktop/storage/DesktopDataHome.kt'
storage_original=storage.read_bytes()
old=b'''    fun root(): Path = rootFor(
        System.getenv(ENV_NAME),
        System.getProperty("user.home") ?: error("Missing home directory"),
    )'''
new=b'''    // Compiled only into the isolated portable QA image. The normal build
    // continues to use rootFor and its existing user-selected storage.
    private val testRoot: Path by lazy {
        val home = java.nio.file.Path.of(System.getProperty("java.home")).toRealPath()
        require(home.fileName.toString() == "runtime") { "Portable QA runtime missing" }
        val image = home.parent
        val backendJava = image.resolve("backend-java/bin/java.exe")
        require(java.nio.file.Files.isRegularFile(backendJava) && backendJava.toRealPath().startsWith(image)) { "Bundled backend runtime missing or external" }
        val data = image.resolve("isolated-test-data")
        fun canonical(p: Path): Path {
            var base = p
            while (!java.nio.file.Files.exists(base, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                base = base.parent ?: error("Cannot resolve library root")
            }
            return base.toRealPath().resolve(base.relativize(p)).normalize()
        }
        val normal = canonical(rootFor(null, System.getProperty("user.home")))
        require(!data.startsWith(normal) && !normal.startsWith(data)) { "QA directory overlaps normal library" }
        // Respect an explicitly configured ordinary library too; never use it.
        val configured = System.getenv(ENV_NAME)?.takeIf { it.isNotBlank() }
        if (configured != null) {
            val other = canonical(rootFor(configured, System.getProperty("user.home")))
            require(other == data || (!data.startsWith(other) && !other.startsWith(data))) { "QA directory overlaps configured library" }
        }
        val marker = data.resolve(".nooir-isolated-backend-qa")
        if (!java.nio.file.Files.exists(data, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            java.nio.file.Files.createDirectory(data)
            java.nio.file.Files.writeString(marker, "NOOIR_ISOLATED_BACKEND_QA_V1", java.nio.file.StandardOpenOption.CREATE_NEW)
        }
        require(java.nio.file.Files.isDirectory(data, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
            data.toRealPath() == data && !java.nio.file.Files.isSymbolicLink(data)) { "Invalid isolated directory" }
        require(java.nio.file.Files.isRegularFile(marker, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
            java.nio.file.Files.size(marker) in 1..128 &&
            java.nio.file.Files.readString(marker).trim() == "NOOIR_ISOLATED_BACKEND_QA_V1") { "Existing test folder lacks marker" }
        java.nio.file.Files.walk(data).use { paths ->
            paths.forEach { p ->
                require(!java.nio.file.Files.isSymbolicLink(p) && p.toRealPath().startsWith(data)) { "Isolated data contains an external link" }
            }
        }
        // Seed the upstream WebView location from the verified bundled
        // publisher image, before any managed backend can start. Never
        // replace an existing runtime or touch the normal data directory.
        val bundled = image.resolve("webview-runtime")
        val release = bundled.resolve("release")
        val expected = "JCEF_VERSION_DETAILED=144.0.15-g72717cf-chromium-144.0.7559.172-api-1.21-262-b52"
        require(java.nio.file.Files.isRegularFile(release) &&
            release.toRealPath().startsWith(image) &&
            java.nio.file.Files.readAllLines(release).any { it == expected }) { "Bundled WebView version mismatch" }
        val cef = data.resolve("managed-suwayomi/bin/kcef")
        if (!java.nio.file.Files.exists(cef, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            java.nio.file.Files.createDirectories(cef.parent)
            require(cef.parent.toRealPath().startsWith(data)) { "Unsafe WebView install directory" }
            val staging = java.nio.file.Files.createTempDirectory(cef.parent, "nooir-cef-")
            java.nio.file.Files.walk(bundled).use { paths ->
                paths.forEach { p ->
                    require(!java.nio.file.Files.isSymbolicLink(p) && p.toRealPath().startsWith(image)) { "Unsafe bundled WebView path" }
                    val to = staging.resolve(bundled.relativize(p))
                    if (java.nio.file.Files.isDirectory(p)) java.nio.file.Files.createDirectories(to)
                    else {
                        require(java.nio.file.Files.isRegularFile(p)) { "Invalid WebView file" }
                        java.nio.file.Files.copy(p, to)
                    }
                }
            }
            java.nio.file.Files.move(staging, cef, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        }
        require(cef.toRealPath().startsWith(data) &&
            java.nio.file.Files.isRegularFile(cef.resolve("libcef.dll")) &&
            java.nio.file.Files.isRegularFile(cef.resolve("jcef.dll")) &&
            java.nio.file.Files.readAllLines(cef.resolve("release")).any { it == expected }) {
            "Isolated WebView installation is missing or differs from the bundled version"
        }
        data
    }

    fun root(): Path = testRoot'''
assert storage_original.count(old)==1
storage.write_bytes(storage_original.replace(old,new))
changed={'desktop/compose-preview/src/main/kotlin/ComposeBackend.kt','desktop/storage/DesktopDataHome.kt'}
assert set(subprocess.check_output(['git','-C',str(root),'diff','--name-only'],text=True).splitlines())==changed
pathlib.Path('evidence/portable-qa-source.patch').write_bytes(subprocess.check_output(['git','-C',str(root),'diff','--full-index','--binary']))
pathlib.Path('evidence/rebranded-qa-backend-pin.json').write_text(json.dumps(dict(rebrand_source='ca23f00aeb6323f2837660fd7635f24ec4aaba4d',backend_sha256=digest,changed_files=sorted(changed),production_trust_changed=False,portable_qa=True),indent=2))
PY
gradle -p rebrand/desktop/compose-preview createDistributable --no-daemon --stacktrace
# Report actual resolved artifacts for the two build classpaths. This captures
# transitive and local dependencies, not merely directly declared versions.
cat > dependency-inventory.init.gradle <<'NOOIR_GRADLE'
allprojects { p ->
    p.tasks.register('nooirResolvedRuntimeInventory') {
        doLast {
            def cfg = p.configurations.findByName('runtimeClasspath')
            if (cfg == null || !cfg.canBeResolved) throw new GradleException("No runtimeClasspath for " + p.path)
            def sha = { File f ->
                def md = java.security.MessageDigest.getInstance('SHA-256')
                f.withInputStream { stream ->
                    byte[] b = new byte[65536]
                    int n
                    while ((n = stream.read(b)) != -1) md.update(b,0,n)
                }
                md.digest().encodeHex().toString()
            }
            def artifacts = cfg.incoming.artifacts.artifacts
            def result = artifacts.collect { a ->
                def f = a.file
                if (!f.isFile()) throw new GradleException("Non-file runtime artifact " + f.name)
                def id = a.id.componentIdentifier
                def record = [component:id.displayName, filename:f.name, sha256:sha(f), bytes:f.length()]
                if (id instanceof org.gradle.api.artifacts.component.ModuleComponentIdentifier) {
                    record.group=id.group
                    record.module=id.module
                    record.version=id.version
                }
                record
            }.sort { a,b -> (a.component <=> b.component) ?: (a.filename <=> b.filename) }
            def output = new File(System.getProperty('nooir.inventory.output'))
            output.text = groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(result))
            println("Resolved " + result.size() + " runtime artifacts for " + p.path)
        }
    }
}
NOOIR_GRADLE
init="$(cygpath -w "$(pwd)/dependency-inventory.init.gradle")"
gradle -p rebrand/desktop/compose-preview -I "$init" "-Dnooir.inventory.output=$(cygpath -w "$(pwd)/evidence/desktop-resolved-runtime.json")" nooirResolvedRuntimeInventory --no-daemon
(cd upstream && ./gradlew -I "$init" "-Dnooir.inventory.output=$(cygpath -w "$(pwd)/../evidence/backend-resolved-runtime.json")" :server:nooirResolvedRuntimeInventory --no-daemon)
)

cat > local-stage-and-test.ps1 <<'NOOIR_STAGE_PS'
$ErrorActionPreference = 'Stop'
$proof = (Resolve-Path evidence).Path
$expected = (Get-Content -LiteralPath "$proof/rebranded-qa-backend-pin.json" -Raw | ConvertFrom-Json).backend_sha256
$jar = (Resolve-Path 'runtime-inputs/candidate/Suwayomi-Server-v2.4.2366.jar').Path
if ((Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash.ToLowerInvariant() -cne $expected) { throw 'Runtime-tested backend digest mismatch' }
$image = (Resolve-Path 'rebrand/desktop/compose-preview/build/compose/binaries/main/app/MihonNooir-Compose-Preview').Path
if (!(Test-Path "$image/MihonNooir-Compose-Preview.exe")) { throw 'Missing rebranded launcher' }
if (Test-Path "$image/backend-repair") { throw 'Unexpected preexisting backend' }
# Reuse the original bundled-runtime layout; retain the entire JDK legal tree.
if (Test-Path -LiteralPath "$image/backend-java") { throw 'Unexpected existing backend JDK' }
Copy-Item -LiteralPath $env:JAVA_HOME -Destination "$image/backend-java" -Recurse
$bundledJava = Join-Path "$image/backend-java" 'bin/java.exe'
$javaVersion = (& $bundledJava -version 2>&1 | Out-String)
if ($LASTEXITCODE -ne 0 -or $javaVersion -notmatch 'version "21(?:[.\-"])') { throw 'Bundled Java 21 required' }
if (!(Test-Path "$image/backend-java/legal")) { throw 'Bundled Java legal material missing' }
@{javaSha256=(Get-FileHash -LiteralPath $bundledJava -Algorithm SHA256).Hash.ToLowerInvariant();version=$javaVersion;bundledBackendJdk=$true} | ConvertTo-Json | Set-Content -LiteralPath "$proof/portable-java-runtime.json"
New-Item -ItemType Directory -Path "$image/backend-repair" | Out-Null
Copy-Item -LiteralPath $jar -Destination "$image/backend-repair/Suwayomi-Server-v2.4.2366.jar"
if (Test-Path -LiteralPath "$image/webview-runtime") { throw 'Unexpected preexisting WebView runtime' }
Copy-Item -LiteralPath $env:NOOIR_CEF_STAGE_DIR -Destination "$image/webview-runtime" -Recurse
if (!(Test-Path -LiteralPath "$image/webview-runtime/libcef.dll")) { throw 'Missing bundled Chromium' }
Copy-Item -LiteralPath "$proof/server-build-provenance.json","$proof/generated-backend-runtime.json" -Destination "$image/backend-repair"
function Get-TreeIdentity([string]$RootPath) {
  $absolute = (Resolve-Path -LiteralPath $RootPath).Path
  @(Get-ChildItem -LiteralPath $absolute -Recurse -Force -File | ForEach-Object {
    $rel = [IO.Path]::GetRelativePath($absolute, $_.FullName).Replace('\','/')
    "$rel $((Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant())"
  } | Sort-Object -CaseSensitive)
}
$staged = @(Get-TreeIdentity $image)
if ($staged.Count -lt 100) { throw 'Incomplete package' }
# Capture exact staged package identities and legal text, not binaries.
$staged | Set-Content -LiteralPath "$proof/rebranded-package-tree-sha256.txt" -Encoding utf8
$env:NOOIR_INVENTORY_IMAGE = $image
$env:NOOIR_INVENTORY_PROOF = $proof
try {
@'
import collections,hashlib,json,os,pathlib,re,zipfile
root=pathlib.Path(os.environ['NOOIR_INVENTORY_IMAGE'])
out=pathlib.Path(os.environ['NOOIR_INVENTORY_PROOF'])
legal=out/'exact-package-legal-text'
legal.mkdir()
def digest(p):
    with p.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()
def is_notice(n):
    parts=pathlib.PurePosixPath(n).parts
    base=parts[-1].upper()
    return any(p.lower()=='legal' for p in parts[:-1]) or bool(re.match(r'^(LICENSE|LICENCE|NOTICE|COPYING|COPYRIGHT|ASSEMBLY_EXCEPTION|ADDITIONAL_LICENSE|THIRD[-_ ]?PARTY)(?:[._ -]|$)',base))
def preserve(data):
    sha=hashlib.sha256(data).hexdigest()
    dest=legal/(sha+'.txt')
    if dest.exists():
        assert dest.read_bytes()==data
    else:
        dest.write_bytes(data)
    return sha
records=[]
jars=[]
runtime={}
for kind in ('runtime','backend-java'):
    base=root/kind
    release=base/'release'
    assert release.is_file(),kind
    raw=release.read_bytes()
    props={}
    for line in raw.decode('utf-8').splitlines():
        match=re.fullmatch(r'([A-Z_]+)="([^"]*)"',line)
        if match: props[match[1]]=match[2]
    assert props.get('JAVA_VERSION'),kind
    jvm=base/'bin/server/jvm.dll'
    assert jvm.is_file()
    runtime[kind]=dict(release=props,release_sha256=preserve(raw),jvm_sha256=digest(jvm),java_exe=(base/'bin/java.exe').is_file())
assert runtime['backend-java']['java_exe'], 'Bundled Java executable missing'
for p in sorted(root.rglob('*')):
    if not p.is_file(): continue
    rel=p.relative_to(root).as_posix()
    if is_notice(rel):
        assert p.stat().st_size<=8*1024*1024,rel
        records.append(dict(container=rel,member=None,bytes=p.stat().st_size,sha256=preserve(p.read_bytes())))
    if p.suffix.lower()!='.jar': continue
    with zipfile.ZipFile(p) as z:
        counts=collections.Counter()
        names=[]
        for i in z.infolist():
            if i.is_dir(): continue
            counts[i.filename]+=1
            if not is_notice(i.filename): continue
            assert i.file_size<=8*1024*1024,(rel,i.filename)
            data=z.read(i)
            assert len(data)==i.file_size
            records.append(dict(container=rel,member=i.filename,occurrence=counts[i.filename],bytes=len(data),sha256=preserve(data)))
            names.append(i.filename)
        jars.append(dict(path=rel,sha256=digest(p),notice_entries=len(names),duplicate_notice_names={n:c for n,c in collections.Counter(names).items() if c>1}))
assert jars and records
assert any(x['path']=='backend-repair/Suwayomi-Server-v2.4.2366.jar' and x['notice_entries']>0 for x in jars)
for kind in runtime:
    assert any(x['container'].startswith(kind+'/') for x in records),kind
report=dict(runtime=runtime,jars=jars,notices=records,unique_notice_and_release_blobs=len(list(legal.glob('*.txt'))),note='Exact disposable package notices and metadata. Raw files preserved by hash including duplicate names; not complete dependency or legal clearance. No executable uploaded.')
(out/'exact-package-distribution-inventory.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print('PASS: exact integrated package inventory:',len(jars),'JARs;',len(records),'notice entries;',report['unique_notice_and_release_blobs'],'unique text blobs')
'@ | python -
if ($LASTEXITCODE -ne 0) { throw 'Exact package legal inventory failed' }
} finally {
  Remove-Item Env:NOOIR_INVENTORY_IMAGE -ErrorAction SilentlyContinue
  Remove-Item Env:NOOIR_INVENTORY_PROOF -ErrorAction SilentlyContinue
}
$scratch = Join-Path $env:RUNNER_TEMP ('nooir-rebrand-qa-' + [guid]::NewGuid().ToString())
New-Item -ItemType Directory -Path $scratch | Out-Null
$zip = Join-Path $scratch 'INTERNAL-QA-NOT-FOR-DISTRIBUTION.zip'
Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::CreateFromDirectory($image,$zip,[IO.Compression.CompressionLevel]::Optimal,$false)
$image = Join-Path $scratch 'extracted'
Expand-Archive -LiteralPath $zip -DestinationPath $image
if (Compare-Object -ReferenceObject $staged -DifferenceObject @(Get-TreeIdentity $image) -CaseSensitive) { throw 'Extracted package differs from staged tree' }
$exe = Join-Path $image 'MihonNooir-Compose-Preview.exe'
@{"archiveSha256"=(Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.ToLowerInvariant();"files"=$staged.Count;"backendSha256"=$expected;"distributable"=$false} | ConvertTo-Json | Set-Content -LiteralPath "$proof/rebranded-archive.json"
Push-Location rebrand
try {
  # Test the extracted exact image, not the staging directory. Public
  # artifact upload is a separate gate in the delivery workflow.
  if (!(Test-Path -LiteralPath "$image/backend-java/bin/java.exe")) { throw 'Bundled backend JDK missing' }
  $oldJavaHome = $env:JAVA_HOME
  $oldPath = $env:Path
  $oldExternalJava = $env:NOOIR_QA_BACKEND_JAVA
  Remove-Item Env:JAVA_HOME,Env:NOOIR_QA_BACKEND_JAVA -ErrorAction SilentlyContinue
  $env:Path = "$env:SystemRoot\System32;$env:SystemRoot"
  if (Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue) { throw 'Unrelated service already listening' }
  $qa = Join-Path $image 'isolated-test-data'
  if (Test-Path -LiteralPath $qa) { throw 'Fresh package unexpectedly contains test data' }
  # Launch from extracted image without QA flag or Java configuration. The
  # executable must itself create the marked test directory.
  Remove-Item Env:MIHONNOIR_PATCHED_BACKEND_QA -ErrorAction SilentlyContinue
  & ./desktop/windows/verify-launcher.ps1 -ExePath $exe -ExpectedTitle 'Nooir Hub · 1.0.22-preview · Compose experiment'
  if (!(Test-Path -LiteralPath (Join-Path $qa '.nooir-isolated-backend-qa'))) { throw 'Direct EXE did not create isolated test root' }
  $cef = Join-Path $qa 'managed-suwayomi/bin/kcef'
  if (!(Test-Path -LiteralPath (Join-Path $cef 'libcef.dll'))) { throw 'Direct EXE did not seed bundled WebView' }
  if (Compare-Object -ReferenceObject @(Get-TreeIdentity "$image/webview-runtime") -DifferenceObject @(Get-TreeIdentity $cef) -CaseSensitive) { throw 'Seeded WebView differs from package' }
  $cache = Join-Path $qa 'server-cache/nooir-owned-upload-qa'
  New-Item -ItemType Directory -Path $cache -Force | Out-Null
  if ((Get-Content -LiteralPath (Join-Path $qa '.nooir-isolated-backend-qa') -Raw).Trim() -cne 'NOOIR_ISOLATED_BACKEND_QA_V1') { throw 'Direct EXE created incorrect isolation marker' }
  $marker = Join-Path $qa 'server-cache/legacy-cache.marker'
  'existing cache must remain untouched' | Set-Content -LiteralPath $marker
  $before = (Get-FileHash -LiteralPath $marker -Algorithm SHA256).Hash
  $env:MIHONNOOIR_PATCHED_BACKEND_QA = '1'
  New-Item -ItemType Directory -Path $proof -Force | Out-Null
  try {
    $title = 'Nooir Hub · 1.0.22-preview · Compose experiment'
    & ./desktop/windows/verify-launcher.ps1 -ExePath $exe -ExpectedTitle $title -ExistingQaDataDir $qa -CancelManagedSetup 2>&1 | Tee-Object -FilePath $proof/cancel-setup.log
    Copy-Item -LiteralPath (Join-Path $qa 'setup-focus.log') -Destination $proof/cancel-focus.log
    if (Test-Path -LiteralPath (Join-Path $cache 'Suwayomi-Server-v2.4.2366.jar')) { throw 'Cancelled setup unexpectedly populated cache' }
    # The fixture lives only inside this newly allocated runner data root.
    Add-Type -AssemblyName System.Drawing
    foreach ($chapter in 1..2) {
      $folder = Join-Path $qa ('managed-suwayomi/local/Nooir Packaged Persistence Contract/Chapter {0:D2}' -f $chapter)
      New-Item -ItemType Directory -Path $folder -Force | Out-Null
      foreach ($page in 1..2) {
        $bitmap = [System.Drawing.Bitmap]::new(64,96)
        $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
        try {
          $graphics.Clear($(if ($page -eq 1) { [System.Drawing.Color]::Red } else { [System.Drawing.Color]::Blue }))
          $bitmap.Save((Join-Path $folder ('page{0:D2}.png' -f $page)),[System.Drawing.Imaging.ImageFormat]::Png)
        } finally { $graphics.Dispose(); $bitmap.Dispose() }
      }
    }
    & ./desktop/windows/verify-launcher.ps1 -ExePath $exe -ExpectedTitle $title -ExistingQaDataDir $qa -RequireManagedBackend -InstallManagedBackend -SeedManagedPersistence 2>&1 | Tee-Object -FilePath $proof/first-setup.log
    if ((Get-FileHash -LiteralPath (Join-Path $cache 'Suwayomi-Server-v2.4.2366.jar') -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expected) { throw 'Fresh setup installed wrong bytes' }
    & ./desktop/windows/verify-launcher.ps1 -ExePath $exe -ExpectedTitle $title -ExistingQaDataDir $qa -RequireManagedBackend -VerifyManagedPersistence 2>&1 | Tee-Object -FilePath $proof/launcher.log
    if ((Get-FileHash -LiteralPath $marker -Algorithm SHA256).Hash -ne $before) { throw 'Existing cache marker changed' }
    if ((Get-FileHash -LiteralPath (Join-Path $cache 'Suwayomi-Server-v2.4.2366.jar') -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expected) { throw 'Patched cache changed' }
    $serverLog = Join-Path $qa 'managed-suwayomi/server-output.log'
    if (!(Test-Path -LiteralPath $serverLog)) { throw 'Missing owned backend log' }
    if (Select-String -LiteralPath $serverLog -SimpleMatch 'Downloading CEF from Github','Failed to set up CEF') { throw 'Bundled WebView attempted a download or initialization failed' }
    $installedRelease = Join-Path $qa 'managed-suwayomi/bin/kcef/release'
    if ((Get-FileHash -LiteralPath $installedRelease -Algorithm SHA256).Hash -cne (Get-FileHash -LiteralPath "$image/webview-runtime/release" -Algorithm SHA256).Hash) { throw 'Bundled WebView release changed' }
    'PASS: bundled WebView seeded byte-for-byte; no CEF download or reported initialization failure during native setup/restart' | Set-Content -LiteralPath "$proof/portable-cef-result.txt"
    $normalExits = @(Select-String -LiteralPath $serverLog -SimpleMatch 'PASS: owned backend exited normally through private stdin pipe').Count
    $parentRequests = @(Select-String -LiteralPath $serverLog -SimpleMatch 'NOOIR: owned parent pipe closed; requesting normal JVM shutdown').Count
    if ($normalExits -ne 2 -or $parentRequests -ne 2) { throw "Expected two actual graceful child exits, got $normalExits exits and $parentRequests requests" }
    # Write-Host is not guaranteed to traverse Tee-Object as file output.
    # The actual probe writes these files only after all identity/flag checks.
    $seedProof = Join-Path $qa 'persistence-seed-proof.txt'
    $restartProof = Join-Path $qa 'persistence-restart-proof.txt'
    if (!(Test-Path -LiteralPath $seedProof) -or !(Test-Path -LiteralPath $restartProof)) { throw 'Missing verified persistence proof' }
    $seedState = Get-Content -LiteralPath (Join-Path $qa 'packaged-persistence.json') -Raw | ConvertFrom-Json
    $expectedSeed = "PASS: actual packaged managed backend seeded and read back manga=$($seedState.mangaId) chapter=$($seedState.chapterId) bookmark=true page=1"
    $expectedRestart = "PASS: actual packaged managed backend preserved manga=$($seedState.mangaId) chapter=$($seedState.chapterId) bookmark=true page=1 across restart"
    if ((Get-Content -LiteralPath $seedProof -Raw).Trim() -cne $expectedSeed -or (Get-Content -LiteralPath $restartProof -Raw).Trim() -cne $expectedRestart) { throw 'Persistence proof identity mismatch' }
    Copy-Item -LiteralPath $seedProof,$restartProof -Destination $proof/
    Copy-Item -LiteralPath (Join-Path $qa 'packaged-persistence.json') -Destination $proof/persistence.json
    'PASS: two actual packaged managed children exited normally through private parent pipes' | Tee-Object -FilePath $proof/graceful-result.txt
    'PASS: verified isolated managed-backend launch, normal close and cache preservation' | Set-Content $proof/result.txt
  } finally {
    Remove-Item Env:MIHONNOOIR_PATCHED_BACKEND_QA -ErrorAction SilentlyContinue
    $env:NOOIR_QA_BACKEND_JAVA = $oldExternalJava
    $env:JAVA_HOME = $oldJavaHome
    $env:Path = $oldPath
    $focusLog = Join-Path $qa 'setup-focus.log'
    if (Test-Path -LiteralPath $focusLog) { Copy-Item -LiteralPath $focusLog -Destination $proof/setup-focus.log }
    $log = Join-Path $qa 'managed-suwayomi/server-output.log'
    if (Test-Path -LiteralPath $log) {
      Get-Content -LiteralPath $log -Tail 160 | Set-Content $proof/server.log
      Get-Content -LiteralPath $log -Tail 80 | Write-Host
    }
  }
} finally { Pop-Location }

# Remove only the test data created in the disposable extracted image.
if (!(Test-Path -LiteralPath (Join-Path $qa '.nooir-isolated-backend-qa'))) { throw 'Missing QA marker before cleanup' }
Remove-Item -LiteralPath $qa -Recurse -Force
# Preserve the locally verified extracted image only after all checks above.
$delivery = Join-Path (Get-Location).Path 'delivery'
if (Test-Path -LiteralPath $delivery) { throw 'Delivery directory already exists' }
New-Item -ItemType Directory -Path $delivery | Out-Null
$package = Join-Path $delivery 'Nooir-Hub-Windows-Isolated-QA'
Copy-Item -LiteralPath $image -Destination $package -Recurse
if (Compare-Object -ReferenceObject $staged -DifferenceObject @(Get-TreeIdentity $package) -CaseSensitive) { throw 'Local delivery tree differs from verified image' }
if (!(Test-Path -LiteralPath "$package/backend-java/bin/java.exe")) { throw 'Bundled JDK missing' }
'PASS: direct EXE creates isolated data and uses bundled Java; no external setup' | Set-Content -LiteralPath "$proof/portable-java-result.txt"

NOOIR_STAGE_PS
pwsh -NoLogo -NoProfile -File local-stage-and-test.ps1

(
set -euo pipefail
python - <<'PY'
import gzip,hashlib,io,json,os,pathlib,shutil,subprocess,tarfile
root=pathlib.Path('upstream')
ev=pathlib.Path('evidence')
review=pathlib.Path('generated-source-review')
review.mkdir()
git=lambda *args:subprocess.check_output(['git','-C',str(root),*args])
paths=['AndroidCompat/build.gradle.kts','server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/BackupMutation.kt','server/src/main/kotlin/suwayomi/tachidesk/Main.kt']
assert git('rev-parse','HEAD').decode().strip()=='40bc5da57820324ed0ae724cbbc020cc4673b594'
assert set(git('diff','--name-only').decode().splitlines())==set(paths)
subprocess.run(['git','-C',str(root),'diff','--check'],check=True)
(review/'tested-source.patch').write_bytes(git('diff','--full-index','--binary'))
for name in paths:
    target=review/'modified-source'/name
    target.parent.mkdir(parents=True,exist_ok=True)
    target.write_bytes((root/name).read_bytes())
subprocess.run(['git','-C',str(root),'add','--',*paths],check=True)
tree=git('write-tree').decode().strip()
assert not git('diff','--name-only').strip()
source=review/'Suwayomi-Server-generated-repair-source.tar.gz'
expected={}
with source.open('wb') as stream,gzip.GzipFile(filename='',fileobj=stream,mode='wb',mtime=0) as compressed,tarfile.open(fileobj=compressed,mode='w|',format=tarfile.PAX_FORMAT) as archive:
    for record in git('ls-tree','-r','-z',tree).split(b'\0'):
        if not record: continue
        meta,name=record.split(b'\t',1)
        mode,kind,oid=meta.split()
        name=name.decode('utf-8')
        assert kind==b'blob' and mode in (b'100644',b'100755',b'120000')
        assert all(part not in ('','.','..') for part in name.split('/'))
        data=git('cat-file','blob',oid.decode())
        assert hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()==oid.decode()
        expected[name]=dict(mode=mode.decode(),git_blob=oid.decode(),sha256=hashlib.sha256(data).hexdigest())
        member=tarfile.TarInfo('Suwayomi-Server-generated-repair/'+name)
        member.mode=0o755 if mode==b'100755' else 0o644
        if mode==b'120000':
            member.type=tarfile.SYMTYPE
            member.linkname=data.decode()
            member.mode=0o777
            archive.addfile(member)
        else:
            member.size=len(data)
            archive.addfile(member,io.BytesIO(data))
seen=set()
with tarfile.open(source,'r:gz') as archive:
    for member in archive:
        name=member.name.removeprefix('Suwayomi-Server-generated-repair/')
        assert name in expected and name not in seen
        record=expected[name]
        if record['mode']=='120000':
            assert member.issym()
            data=member.linkname.encode()
        else:
            assert member.isfile()
            assert bool(member.mode&0o111)==(record['mode']=='100755')
            with archive.extractfile(member) as stream: data=stream.read()
        assert hashlib.sha256(data).hexdigest()==record['sha256']
        seen.add(name)
assert seen==set(expected)
(review/'tracked-source-manifest.json').write_text(json.dumps(dict(tree=tree,files=expected),sort_keys=True,indent=2))
# Keep the actual source input and compile tree, not any SDK JAR,
# compiler binaries, class files or executable server.
generated=review/'generated-android-input'
generated.mkdir()
for name in ('api.txt','settings.gradle','build.gradle'):
    shutil.copyfile(pathlib.Path('experiment')/name,generated/name)
assert hashlib.sha256((generated/'api.txt').read_bytes()).hexdigest()=='6d47e06890825e07701ab909a2d0d0dd9ce70e2110358b1df353379aa2c38418'
base=pathlib.Path('experiment/compile-source')
files=sorted(base.rglob('*.java'))
compile_manifest=json.loads((ev/'normalized-java-input-manifest.json').read_text())
assert {p.relative_to(base).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in files}==compile_manifest
generated_archive=generated/'normalized-java-source.tar.gz'
with generated_archive.open('wb') as stream,gzip.GzipFile(filename='',fileobj=stream,mode='wb',mtime=0) as compressed,tarfile.open(fileobj=compressed,mode='w|') as archive:
    for p in files:
        name=p.relative_to(base).as_posix()
        data=p.read_bytes()
        member=tarfile.TarInfo(name)
        member.size=len(data)
        member.mode=0o644
        archive.addfile(member,io.BytesIO(data))
seen_generated={}
with tarfile.open(generated_archive,'r:gz') as archive:
    for member in archive:
        assert member.isfile() and member.name not in seen_generated and member.name in compile_manifest
        with archive.extractfile(member) as stream:
            seen_generated[member.name]=hashlib.file_digest(stream,'sha256').hexdigest()
assert seen_generated==compile_manifest
print('PASS: source archive matches every normalized javac input byte:',len(seen_generated))
shutil.copyfile(root/'LICENSE',review/'UPSTREAM-MPL-2.0.txt')
shutil.copyfile('recipe/.github/workflows/final-backend-distribution-evidence.yml',review/'build-and-verification-recipe.yml')
shutil.copyfile('recipe/desktop/backend-repair/apply_final_verified_patch.py',review/'apply_final_verified_patch.py')
for name in ('generator-dependencies.txt','generated-source-inventory.json','compile-normalization.json','normalized-java-input-manifest.json','compiled-class-inventory.json','backend-compile-input.json','startup-order-experiment.json','startup-order-experiment.patch','server-build-provenance.json','generated-backend-runtime.json','legacy-extension-contract.json'):
    shutil.copyfile(ev/name,review/name)
provenance=json.loads((review/'server-build-provenance.json').read_text())
runtime=json.loads((review/'generated-backend-runtime.json').read_text())
assert provenance['normalized_server_sha256']==runtime['candidate_sha256']
(review/'REVIEW-ONLY.txt').write_text('Source review only. Three modified upstream files, exact tracked tree, pinned API signature, normalized Java sources, recipe and tested JAR identity. No executable package. Third-party dependency source, generated declaration licensing and Java runtime obligations remain separate. Not redistribution clearance.\n')
entries=sorted(p for p in review.rglob('*') if p.is_file())
assert not any(p.suffix in ('.jar','.class','.apk','.exe','.dll') for p in entries)
(review/'SHA256SUMS.txt').write_text(''.join(hashlib.sha256(p.read_bytes()).hexdigest()+'  '+p.relative_to(review).as_posix()+'\n' for p in entries), encoding='utf-8', newline='\n')
print('PASS: exact tested three-file modified source tree and generated compile-source review archive:',len(expected),'tracked files;',len(files),'generated Java files')
PY
)

cat > delivery/READ-ME.txt <<'NOOIR_PORTABLE_README'
INTERNAL QA BUILD — distribution review still required.
Extract the complete package into a new dedicated folder.
Double-click MihonNooir-Compose-Preview.exe. No separate Java,
PowerShell, or prerequisite download. The repaired service and Java
runtime and WebView are bundled, and the EXE automatically uses isolated-test-data.
Do not copy test data over your ordinary library.
NOOIR_PORTABLE_README

cp -R generated-source-review delivery/
cp -R evidence delivery/build-evidence
# Verify the actual copied source-review archive before announcing completion.
(cd delivery/generated-source-review && sha256sum --strict -c SHA256SUMS.txt)
echo 'LOCAL PORTABLE BUILD COMPLETE. Direct EXE launch verified if all checks passed.'
echo 'Do not distribute this QA package or overwrite the normal library. This is a locally built isolated test only.'
